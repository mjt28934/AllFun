package com.lorebox.app.data.source.lnreader

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import com.lorebox.app.data.SourceException
import com.quickjs.JSArray
import com.quickjs.JSContext
import com.quickjs.JavaCallback
import com.quickjs.QuickJS
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs LNReader-format novel plugins (JavaScript) that the user installed from the in-app store.
 *
 * Each plugin gets its own QuickJS runtime on a dedicated single thread: the engine's Java
 * bindings insist that every call for a runtime comes from the thread that created it. The JS
 * side lives in `assets/lnreader/` — `lnreader_libs.js` (cheerio, htmlparser2, dayjs) and
 * `host.js` (Promise shim, URL/URLSearchParams/FormData/fetch, storage, console and the
 * `__lbRegister` / `__lbInvoke` entry points the Kotlin side talks to). Network, storage and
 * logging are bridged back into blocking Kotlin callbacks (`__lbHttp`, `__lbStore`, `__lbLog`).
 *
 * All host calls block (host.js drains its own microtask queue before returning), so a plugin
 * call is a plain blocking function call on the plugin's thread.
 */
object LnReaderRuntime {

    private const val LOG_TAG = "LnReaderRuntime"
    private const val DIR = "lnreader"
    private const val ASSET_LIBS = "lnreader/lnreader_libs.js"
    private const val ASSET_HOST = "lnreader/host.js"

    /** A plugin call is bounded by this; store browsing sites can be slow but not this slow. */
    const val DEFAULT_TIMEOUT_MS = 150_000L

    @Volatile
    private var appContext: Context? = null

    private val lock = Any()
    private val sessions = ConcurrentHashMap<String, Session>()

    fun install(context: Context) {
        appContext = context.applicationContext
    }

    private fun requireContext(): Context =
        appContext ?: throw SourceException("Novel plugin support isn't ready yet. Restart Lorebox and try again.")

    fun pluginsDir(): File = File(requireContext().filesDir, DIR).apply { mkdirs() }

    fun pluginDir(id: String): File = File(pluginsDir(), id)

    fun pluginFile(id: String): File = File(pluginDir(id), "plugin.js")

    fun isDownloaded(id: String): Boolean = pluginFile(id).isFile

    /** Writes the plugin script to app storage (atomically) and drops any loaded copy of it. */
    fun savePlugin(id: String, code: String) {
        if (!LnReaderStore.VALID_ID.matches(id)) throw SourceException("This plugin has an invalid id.")
        discard(id)
        val dir = pluginDir(id).apply { mkdirs() }
        val temp = File(dir, "plugin.js.tmp")
        temp.writeText(code, Charsets.UTF_8)
        Files.move(temp.toPath(), pluginFile(id).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** Deletes the plugin script, its saved data and its loaded engine. */
    fun remove(id: String) {
        discard(id)
        runCatching { pluginDir(id).deleteRecursively() }
        runCatching {
            requireContext().getSharedPreferences(prefsName(id), Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    fun unload(id: String) = discard(id)

    private fun discard(id: String) {
        val old = synchronized(lock) { sessions.remove(id) }
        old?.shutdown()
    }

    private fun drop(id: String, session: Session) {
        synchronized(lock) { if (sessions[id] === session) sessions.remove(id) }
    }

    private fun prefsName(id: String) = "lnreader_$id"

    private fun session(id: String): Session = synchronized(lock) {
        if (!LnReaderStore.VALID_ID.matches(id)) throw SourceException("This plugin has an invalid id.")
        sessions[id] ?: Session(id, requireContext(), pluginFile(id)).also { sessions[id] = it }
    }

    /**
     * Calls a method on the plugin's default export with JSON arguments and waits for the reply.
     * Returns the bridge reply `{ok, value}` or `{ok:false, error, code, challenge}`.
     */
    fun invoke(
        id: String,
        method: String,
        args: JSONArray = JSONArray(),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): JSONObject = session(id).invoke(method, args.toString(), timeoutMs)

    /** Reads the plugin's own `info` (name, site, version, icon…) by loading it once. */
    fun info(id: String): JSONObject {
        val reply = invoke(id, "__info", JSONArray(), timeoutMs = 60_000L)
        if (!reply.optBoolean("ok")) {
            throw SourceException(reply.optString("error").takeIf { it.isNotBlank() && it != "null" } ?: "This plugin couldn't be started.")
        }
        return reply.optJSONObject("value") ?: JSONObject()
    }

    /** One plugin: a single-thread executor that owns the QuickJS runtime, plus its HTTP and storage. */
    class Session internal constructor(
        val id: String,
        context: Context,
        private val pluginFile: File,
    ) {
        private val appContext = context.applicationContext
        private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lnreader-$id").apply { isDaemon = true }
        }
        private val prefs: SharedPreferences = appContext.getSharedPreferences(prefsName(id), Context.MODE_PRIVATE)

        @Volatile
        private var abandoned = false

        @Volatile
        private var broken: String? = null

        // Touched only on the executor thread.
        private var runtime: QuickJS? = null
        private var jsContext: JSContext? = null

        private val cookies = object : CookieJar {
            private val store = HashMap<String, MutableList<Cookie>>()

            @Synchronized
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val bucket = store.getOrPut(url.host) { ArrayList() }
                for (cookie in cookies) bucket.removeAll { it.name == cookie.name && it.path == cookie.path }
                bucket.addAll(cookies)
            }

            @Synchronized
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val bucket = store[url.host] ?: return emptyList()
                val now = System.currentTimeMillis()
                bucket.removeAll { it.expiresAt < now }
                return bucket.filter { it.matches(url) }
            }
        }

        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .cookieJar(cookies)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        fun shutdown() {
            abandoned = true
            runCatching { executor.shutdown() }
            runCatching { client.dispatcher.executorService.shutdown() }
        }

        fun invoke(method: String, argsJson: String, timeoutMs: Long): JSONObject {
            if (abandoned) throw SourceException("This plugin was reloaded. Try again.")
            val future = executor.submit(Callable { invokeOnThread(method, argsJson) })
            return try {
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                // The engine is still busy inside the call; leave that thread to finish on its own
                // (it will release the runtime when it returns) and start fresh next time.
                abandoned = true
                future.cancel(true)
                LnReaderRuntime.drop(id, this)
                runCatching { executor.shutdown() }
                throw SourceException("The source took too long to answer. The site may be slow or blocking Lorebox; try again in a moment.")
            } catch (e: ExecutionException) {
                val cause = e.cause
                if (cause is SourceException) throw cause
                Log.w(LOG_TAG, "invoke $method failed for $id", cause)
                throw SourceException("This plugin hit an unexpected error (${cause?.javaClass?.simpleName ?: "unknown"}). Try installing it again from the store.")
            } catch (e: InterruptedException) {
                future.cancel(true)
                Thread.currentThread().interrupt()
                throw SourceException("The request was cancelled.")
            }
        }

        // ---- everything below runs on the plugin's own thread --------------------------------

        private fun invokeOnThread(method: String, argsJson: String): JSONObject {
            ensureEngine()
            val ctx = jsContext ?: throw SourceException(broken ?: "This plugin couldn't be started.")
            val script = "__lbInvoke(" + JSONObject.quote(id) + "," + JSONObject.quote(method) + "," + JSONObject.quote(argsJson) + ")"
            val raw = try {
                ctx.executeScript(script, "invoke.js") as? String
            } catch (t: Throwable) {
                Log.w(LOG_TAG, "script failed for $id ($method)", t)
                return JSONObject()
                    .put("ok", false)
                    .put("error", "The plugin's script stopped unexpectedly: ${firstLine(t)}")
                    .put("code", JSONObject.NULL)
            } ?: return JSONObject()
                .put("ok", false)
                .put("error", "The plugin didn't send a reply.")
                .put("code", JSONObject.NULL)
            return runCatching { JSONObject(raw) }.getOrElse {
                JSONObject()
                    .put("ok", false)
                    .put("error", "The plugin sent a reply Lorebox couldn't read.")
                    .put("code", JSONObject.NULL)
            }
        }

        private fun ensureEngine() {
            if (jsContext != null) return
            broken?.let { throw SourceException(it) }
            if (!pluginFile.isFile) {
                broken = "This plugin isn't on this device any more. Reinstall it from the store."
                throw SourceException(broken!!)
            }
            try {
                val rt = QuickJS.createRuntime()
                var created: JSContext? = null
                try {
                    val ctx = rt.createContext()
                    created = ctx
                    ctx.registerJavaMethod(JavaCallback { _, args -> httpBridge(args) }, "__lbHttp")
                    ctx.registerJavaMethod(JavaCallback { _, args -> storeBridge(args) }, "__lbStore")
                    ctx.registerJavaMethod(JavaCallback { _, args -> logBridge(args); null }, "__lbLog")

                    ctx.executeScript(asset(ASSET_LIBS), "lnreader_libs.js")
                    ctx.executeScript(asset(ASSET_HOST), "host.js")

                    val code = pluginFile.readText(Charsets.UTF_8)
                    val wrapped = "__lbRegister(" + JSONObject.quote(id) + ", function (require, module, exports) {\n" + code + "\n})"
                    ctx.executeScript(wrapped, "$id.js")
                    runtime = rt
                    jsContext = ctx
                } catch (t: Throwable) {
                    runCatching { created?.close() }
                    runCatching { rt.close() }
                    throw t
                }
            } catch (t: Throwable) {
                Log.w(LOG_TAG, "couldn't start plugin $id", t)
                val message = "This plugin couldn't be started: ${firstLine(t)}"
                broken = message
                throw SourceException(message)
            }
        }

        private fun asset(path: String): String =
            appContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

        // ---- bridges ---------------------------------------------------------------------------

        /** `__lbHttp(method, url, headersJson, body|null, charset|null)` → reply JSON. */
        private fun httpBridge(args: JSArray): String {
            val method = (args.get(0) as? String)?.trim()?.uppercase()?.ifEmpty { "GET" } ?: "GET"
            val url = args.get(1) as? String ?: return bridgeError("No address was given.")
            val headersJson = args.get(2) as? String ?: "{}"
            val payload = args.get(3) as? String
            val charsetHint = args.get(4) as? String

            val headers = runCatching { JSONObject(headersJson) }.getOrDefault(JSONObject())
            val requestHeaders = LinkedHashMap<String, String>()
            var contentType: String? = null
            val names = headers.keys()
            while (names.hasNext()) {
                val name = names.next()
                val value = headers.opt(name)?.toString() ?: continue
                if (name.equals("accept-encoding", true) || name.equals("connection", true) ||
                    name.equals("content-length", true) || name.equals("host", true) ||
                    name.equals("transfer-encoding", true)
                ) continue
                if (name.equals("content-type", true)) contentType = value
                requestHeaders[name] = value
            }

            val builder = try {
                Request.Builder().url(url)
            } catch (e: IllegalArgumentException) {
                return bridgeError("That address isn't valid: $url")
            }
            for ((name, value) in requestHeaders) {
                runCatching { builder.header(name, value) }
            }
            if (method != "GET" && method != "HEAD") {
                val body = (payload ?: "").toByteArray(Charsets.UTF_8)
                builder.method(method, body.toRequestBody(contentType?.toMediaTypeOrNull()))
            } else {
                builder.method(method, null)
            }

            return try {
                client.newCall(builder.build()).execute().use { response -> describe(response, url, charsetHint) }
            } catch (e: Throwable) {
                bridgeError(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
            }
        }

        private fun describe(response: okhttp3.Response, requestedUrl: String, charsetHint: String?): String {
            val finalUrl = response.request.url.toString()
            val responseHeaders = JSONObject()
            val headerNames = response.headers
            for (name in headerNames.names().distinct()) {
                responseHeaders.put(name.lowercase(), headerNames.values(name).joinToString(", "))
            }
            val contentType = response.header("Content-Type") ?: ""
            val bytes = response.body.bytes()
            val textual = isTextual(contentType)
            val body = if (textual) {
                String(bytes, charsetOf(charsetHint, contentType))
            } else {
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
            return JSONObject()
                .put("ok", true)
                .put("status", response.code)
                .put("url", finalUrl)
                .put("redirected", finalUrl != requestedUrl)
                .put("statusText", response.message)
                .put("headers", responseHeaders)
                .put("body", body)
                .put("binary", !textual)
                .toString()
        }

        private fun isTextual(contentType: String): Boolean {
            if (contentType.isBlank()) return true
            val type = contentType.lowercase()
            if (type.startsWith("text/")) return true
            return Regex("json|xml|javascript|ecmascript|x-www-form-urlencoded|html|x-sh|rss|atom").containsMatchIn(type)
        }

        private fun charsetOf(hint: String?, contentType: String): Charset {
            val fromHeader = Regex("charset=[\"']?([\\w-]+)", RegexOption.IGNORE_CASE).find(contentType)?.groupValues?.getOrNull(1)
            return when (val name = (hint ?: fromHeader)?.trim()?.lowercase()) {
                null, "" -> Charsets.UTF_8
                "gb2312", "gbk", "gbk2312" -> runCatching { Charset.forName("GBK") }.getOrDefault(Charsets.UTF_8)
                else -> runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
            }
        }

        private fun bridgeError(message: String): String =
            JSONObject().put("ok", false).put("error", message).toString()

        /** `__lbStore(op, key, value)` with ops get / set / del / keys; scoped to this plugin. */
        @Synchronized
        private fun storeBridge(args: JSArray): String? {
            val op = args.get(0) as? String ?: return null
            val key = args.get(1) as? String ?: ""
            val value = args.get(2) as? String
            return when (op) {
                "get" -> prefs.getString(key, null)
                "set" -> {
                    if (value != null) prefs.edit().putString(key, value).apply() else prefs.edit().remove(key).apply()
                    null
                }
                "del" -> {
                    prefs.edit().remove(key).apply()
                    null
                }
                "keys" -> JSONArray(prefs.all.keys.toList()).toString()
                else -> null
            }
        }

        /** `__lbLog(level, message)` → logcat (debug builds only). */
        private fun logBridge(args: JSArray) {
            val level = args.get(0) as? String ?: "log"
            val message = args.get(1) as? String ?: return
            if (com.lorebox.app.BuildConfig.DEBUG) {
                Log.d(LOG_TAG, "[$id/$level] ${message.take(1000)}")
            }
        }
    }

    private fun firstLine(t: Throwable): String {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        return raw.lineSequence().firstOrNull()?.trim()?.take(240) ?: t.javaClass.simpleName
    }
}
