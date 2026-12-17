package app.allfun.data.net

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Default-deny network policy for AllFun's own traffic.
 *
 * Android's network security config is static, so it cannot name a LAN server the user
 * adds at runtime. This class is the runtime half of the policy: plain HTTP is refused
 * unless the exact host was approved by the user (the "add server" flow), while HTTPS is
 * always allowed. It is installed on every OkHttp client AllFun builds, including the
 * ones Coil, downloads, updates and extensions derive from, and it runs again on every
 * redirect so a permitted host cannot bounce the app onto a cleartext one.
 *
 * This is the only layer that can enforce the rule: the network security config in
 * `res/xml/network_security_config.xml` is fixed at build time and cannot name a LAN
 * server the user adds later, so it permits cleartext and leaves the decision here.
 */
class NetworkPolicy(context: Context? = null) {

    private val prefs = context?.applicationContext
        ?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Kept alongside prefs so approvals also work in tests and before first write. */
    private val memory = mutableSetOf<String>()

    /** Hosts the user explicitly accepted over plain HTTP. */
    fun approvedHosts(): Set<String> = synchronized(LOCK) {
        memory + prefs?.getStringSet(KEY_APPROVED, emptySet()).orEmpty()
    }

    fun approveCleartext(host: String) {
        val key = normalizeHost(host) ?: return
        synchronized(LOCK) {
            memory += key
            persist(cleartextHostsAfter(storedHosts(), memory, key, approved = true))
        }
    }

    fun revokeCleartext(host: String) {
        val key = normalizeHost(host) ?: return
        synchronized(LOCK) {
            memory -= key
            // The stored set still contains the revoked host, so it must be removed on disk
            // too rather than written back from approvedHosts(), which would keep it alive.
            persist(cleartextHostsAfter(storedHosts(), memory, key, approved = false))
        }
    }

    private fun storedHosts(): Set<String> =
        prefs?.getStringSet(KEY_APPROVED, emptySet()).orEmpty()

    private fun persist(hosts: Set<String>) {
        prefs?.edit()?.putStringSet(KEY_APPROVED, hosts)?.apply()
    }

    fun isCleartextAllowed(host: String): Boolean {
        val key = normalizeHost(host) ?: return false
        if (key in LOCAL_HOSTS) return true
        return key in approvedHosts()
    }

    /**
     * Returns a user-facing reason when [raw] is not allowed, or null when it is.
     * Anything that is not a plain `http`/`https` URL with a real host is refused.
     */
    fun rejection(raw: String): String? {
        // OkHttp's parser is the one that will open the request, so a URL it can encode
        // (a space in a filename, say) is not rejected here as malformed.
        val url = raw.trim().toHttpUrlOrNull()
            ?: return "That address is not a valid URL."
        val scheme = url.scheme.lowercase()
        if (scheme != "http" && scheme != "https") {
            return "Only http and https addresses can be used."
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return "Addresses with a username or password inside the URL are not allowed."
        }
        val host = normalizeHost(url.host)
            ?: return "That address has no server name."
        if (scheme == "http" && !isCleartextAllowed(host)) {
            return "AllFun requires HTTPS for $host. Plain HTTP is only allowed for " +
                "servers you explicitly added on your own device."
        }
        return null
    }

    fun requireAllowed(raw: String) {
        rejection(raw)?.let { throw IOException(it) }
    }

    companion object {
        private const val PREFS = "network_policy"
        private const val KEY_APPROVED = "approved_cleartext_hosts"
        private val LOCK = Any()

        /** Loopback and the Android emulator's host alias; both are local by definition. */
        private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "10.0.2.2")

        /**
         * The set to persist after one host is approved or revoked. Kept pure so the rule
         * that a revocation removes the host from the stored copy as well as memory is
         * covered without SharedPreferences.
         */
        internal fun cleartextHostsAfter(
            stored: Set<String>,
            memory: Set<String>,
            key: String,
            approved: Boolean
        ): Set<String> {
            val base = stored + memory
            return if (approved) base + key else base - key
        }

        internal fun normalizeHost(raw: String?): String? {
            val host = raw?.trim()?.lowercase()?.trimEnd('.') ?: return null
            if (host.isEmpty()) return null
            if (host.any { it.isWhitespace() || it == '/' || it == '\\' || it == '@' }) return null
            return host
        }
    }
}

/** Application-level guard: runs before a connection and on every redirect hop. */
class NetworkPolicyInterceptor(private val policy: NetworkPolicy) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        policy.requireAllowed(chain.request().url.toString())
        return chain.proceed(chain.request())
    }
}
