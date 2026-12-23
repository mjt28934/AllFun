package eu.kanade.tachiyomi.network

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.ValueCallback
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * Evaluates JavaScript for extensions in a headless WebView. Used by some sources to solve
 * simple anti-bot challenges — it is not a browser and does not carry cookies from [NetworkHelper].
 */
@Suppress("Unused")
class JavaScriptEngine(context: Context) {

    private val appContext = context.applicationContext

    /**
     * Evaluate arbitrary JavaScript code and get the result as a primitive type
     * (e.g., String, Int).
     *
     * @since tachiyomix 1.4
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T> evaluate(script: String): T = withContext(Dispatchers.Main) {
        val webView = @SuppressLint("SetJavaScriptEnabled") WebView(appContext)
        webView.settings.javaScriptEnabled = true
        try {
            suspendCancellableCoroutine<T> { cont ->
                cont.invokeOnCancellation { runCatching { webView.destroy() } }
                webView.evaluateJavascript(script) { raw ->
                    if (cont.isActive) cont.resume(parseResult(raw) as T)
                }
            }
        } finally {
            runCatching { webView.destroy() }
        }
    }

    private fun parseResult(raw: String?): Any? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return runCatching {
            when (val value = JSONTokener(raw).nextValue()) {
                is JSONObject -> value.toString()
                is Number -> if (value.toDouble() % 1.0 == 0.0) value.toInt() else value.toDouble()
                else -> value
            }
        }.getOrDefault(raw)
    }
}
