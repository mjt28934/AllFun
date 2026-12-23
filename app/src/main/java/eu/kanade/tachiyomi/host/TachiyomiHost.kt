package eu.kanade.tachiyomi.host

import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json

/**
 * Process-wide services that Tachiyomi-style extensions expect from their host app.
 * Installed once from [com.lorebox.app.LoreboxApp] before any extension is loaded.
 */
object TachiyomiHost {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var networkHelper: NetworkHelper? = null

    val network: NetworkHelper
        get() = networkHelper ?: throw IllegalStateException("Extension host is not initialised")

    val context: Context
        get() = appContext ?: throw IllegalStateException("Extension host is not initialised")

    /**
     * Shared [Json] that Keiyoushi-based extensions pull from Injekt (`jsonInstance`). It must be
     * permissive about unknown keys and omit nulls, matching what those extensions are built against.
     */
    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
            coerceInputValues = true
        }
    }

    fun install(context: Context) {
        if (networkHelper != null && appContext != null) return
        val app = context.applicationContext
        appContext = app
        networkHelper = NetworkHelper(app)
    }
}
