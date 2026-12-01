package eu.kanade.tachiyomi.network

import android.content.Context
import app.allfun.data.net.NetworkPolicy
import app.allfun.data.net.NetworkPolicyInterceptor
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Network service handed to extensions. One instance is created for the process and
 * reused by every [eu.kanade.tachiyomi.source.online.HttpSource].
 *
 * The default client carries the same marker interceptors Mihon installs
 * ([UncaughtExceptionInterceptor], [UserAgentInterceptor], [CloudflareInterceptor]);
 * modern Keiyoushi sources verify their presence by class name before deriving a client
 * of their own.
 *
 * It also carries [NetworkPolicyInterceptor], which matters because this is the client
 * extensions use for their own traffic. The platform used to refuse cleartext app-wide as
 * a second line of defence, but the network security config has to permit it so a LAN
 * server the user approves can work (see res/xml/network_security_config.xml), so the
 * runtime policy is now the only thing standing between an extension and plain HTTP.
 * Extensions that derive a client with `client.newBuilder()` inherit the interceptor.
 */
class NetworkHelper(context: Context, policy: NetworkPolicy? = null) {

    private val appContext = context.applicationContext

    private val cookieJar = MemoryCookieJar()

    private val policy = policy

    val client: OkHttpClient = buildClient()

    @Deprecated(
        message = "The provided regular client should have cloudflare handling capability",
        replaceWith = ReplaceWith("client"),
    )
    val cloudflareClient: OkHttpClient
        get() = client

    private fun buildClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor())
            .addInterceptor(CloudflareInterceptor(appContext, cookieJar))
            .apply {
                policy?.let { guard ->
                    // Same pairing as Http: application interceptors see the original
                    // request, network interceptors run again on every redirect hop.
                    addInterceptor(NetworkPolicyInterceptor(guard))
                    addNetworkInterceptor(NetworkPolicyInterceptor(guard))
                }
            }
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
