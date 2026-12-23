package eu.kanade.tachiyomi.network

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Host network service. Lorebox supplies its own OkHttp client with an in-memory cookie jar so
 * extension requests (including redirects, gzip/brotli decoding and cookies) behave like they
 * do in the apps the extensions were built for.
 */
@Suppress("Unused")
class NetworkHelper(context: Context) {

    private val appContext = context.applicationContext

    /**
     * Default client shared by extension sources. Besides the usual HTTP setup it must carry
     * the three named application interceptors below: extension-lib 1.6 bases check for them
     * and throw "UncaughtExceptionInterceptor must be present in default client" otherwise.
     * Network interceptors must stay free of IgnoreGzipInterceptor and BrotliInterceptor for
     * the same reason (KeiSource adds its own compression handling).
     */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(SessionCookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor())
            .addInterceptor(CloudflareInterceptor())
            .build()
    }

    /** Older extensions (and Komikku) ask for a second client for Cloudflare-protected hosts. */
    val cloudflareClient: OkHttpClient
        get() = client
}

/** Cookies live for the lifetime of the process. */
internal object SessionCookieJar : CookieJar {
    private val lock = Any()
    private val cookies = LinkedHashMap<String, Cookie>()

    private fun key(cookie: Cookie): String = "${cookie.name}|${cookie.domain}|${cookie.path}"

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                val k = key(cookie)
                if (cookie.expiresAt <= now) this.cookies.remove(k) else this.cookies[k] = cookie
            }
            // Bound the jar so a chatty site can't grow it without limit.
            if (this.cookies.size > 600) {
                val iterator = this.cookies.entries.iterator()
                repeat(this.cookies.size - 500) {
                    if (iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            return cookies.values.filter { it.expiresAt > now && it.matches(url) }
        }
    }
}
