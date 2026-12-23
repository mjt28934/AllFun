package eu.kanade.tachiyomi.network

import android.util.Log
import okhttp3.Interceptor
import okhttp3.Response

/*
 * Application interceptors for the host's default OkHttp client.
 *
 * The class names are part of the contract: extension-lib 1.6 bases (KeiSource and older
 * variants) look up the default client's interceptors by `javaClass.simpleName` and refuse to
 * build their own client unless `UncaughtExceptionInterceptor`, `UserAgentInterceptor` and
 * `CloudflareInterceptor` are present. Do not rename these classes.
 */

/** Mirrors Mihon's interceptor of the same name; keeps OkHttp from dying silently on odd errors. */
class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        try {
            return chain.proceed(chain.request())
        } catch (e: Throwable) {
            if (e is Error) Log.w("UncaughtExceptionInterceptor", "Error during HTTP call", e)
            throw e
        }
    }
}

/** Adds a browser-like User-Agent to requests that don't already carry one. */
class UserAgentInterceptor(
    private val userAgent: String = DEFAULT_USER_AGENT,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header("User-Agent") != null) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("User-Agent", userAgent).build())
    }

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}

/**
 * Placeholder for Mihon's Cloudflare challenge solver. Lorebox does not solve interactive
 * Cloudflare challenges yet, so this passes requests through unchanged. It must stay in the
 * default client because extensions remove and re-add it by name.
 */
class CloudflareInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}
