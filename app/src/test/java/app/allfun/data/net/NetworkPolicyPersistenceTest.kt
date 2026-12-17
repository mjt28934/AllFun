package app.allfun.data.net

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Approvals live in SharedPreferences on a real device. Revoking one used to rewrite the
 * stored set from memory plus the old stored set, which put the revoked host straight back
 * and made "Remove" on the Settings screen do nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NetworkPolicyPersistenceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("network_policy", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun revokingAPersistedApprovalRemovesItAcrossRestarts() {
        val first = NetworkPolicy(context)
        first.approveCleartext("media.local")
        assertNull(first.rejection("http://media.local:8096/"))

        val restarted = NetworkPolicy(context)
        assertNull(restarted.rejection("http://media.local:8096/"))

        restarted.revokeCleartext("media.local")

        assertFalse("media.local" in restarted.approvedHosts())
        assertNotNull(restarted.rejection("http://media.local:8096/"))

        val afterRestart = NetworkPolicy(context)
        assertFalse("media.local" in afterRestart.approvedHosts())
        assertNotNull(afterRestart.rejection("http://media.local:8096/"))
    }
}
