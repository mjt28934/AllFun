package eu.kanade.tachiyomi.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.allfun.data.net.NetworkPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The client extensions make their own requests with has to obey the same cleartext rules
 * as the rest of the app. It used to build a plain [okhttp3.OkHttpClient] with no policy,
 * which meant an extension could reach any plain-HTTP host once the static network
 * security config stopped denying cleartext.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NetworkHelperPolicyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val policy = NetworkPolicy(context)

    @Test
    fun theExtensionClientCarriesThePolicyInterceptor() {
        val helper = NetworkHelper(context, policy)

        val interceptors = helper.client.interceptors.map { it.javaClass.name }
        val networkInterceptors = helper.client.networkInterceptors.map { it.javaClass.name }

        assertTrue(
            "application interceptors: $interceptors",
            interceptors.any { it.contains("NetworkPolicyInterceptor") }
        )
        // The network interceptor is what runs again on every redirect hop.
        assertTrue(
            "network interceptors: $networkInterceptors",
            networkInterceptors.any { it.contains("NetworkPolicyInterceptor") }
        )
    }

    @Test
    fun withoutAPolicyTheClientStillBuildsForTestsAndTooling() {
        val interceptors = NetworkHelper(context, null).client.interceptors
            .map { it.javaClass.name }

        assertFalse(interceptors.any { it.contains("NetworkPolicyInterceptor") })
    }

    @Test
    fun aClientDerivedByAnExtensionInheritsTheGuard() {
        // Keiyoushi sources commonly do `network.client.newBuilder()...build()`, so the
        // guard has to survive that, not just sit on the base client.
        val derived = NetworkHelper(context, policy).client.newBuilder().build()

        assertTrue(
            derived.interceptors.any { it.javaClass.name.contains("NetworkPolicyInterceptor") }
        )
    }
}
