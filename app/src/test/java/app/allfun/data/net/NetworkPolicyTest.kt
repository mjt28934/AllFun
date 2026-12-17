package app.allfun.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkPolicyTest {

    private val policy = NetworkPolicy()

    @Test
    fun httpsIsAllowedForEveryHost() {
        assertNull(policy.rejection("https://example.com/manifest.json"))
        assertNull(policy.rejection("https://jellyfin.example.org:8920/"))
    }

    @Test
    fun plainHttpIsDeniedForRemoteHostsByDefault() {
        assertNotNull(policy.rejection("http://example.com/catalog"))
        assertNotNull(policy.rejection("http://192.168.1.20:8096/"))
    }

    @Test
    fun loopbackAndEmulatorHostMayUseCleartext() {
        assertNull(policy.rejection("http://localhost:8096/"))
        assertNull(policy.rejection("http://127.0.0.1:8096/"))
        assertNull(policy.rejection("http://10.0.2.2:8096/"))
    }

    @Test
    fun nonHttpSchemesAndEmbeddedCredentialsAreRejected() {
        assertNotNull(policy.rejection("file:///etc/passwd"))
        assertNotNull(policy.rejection("javascript:alert(1)"))
        assertNotNull(policy.rejection("https://user:secret@example.com/"))
        assertNotNull(policy.rejection("not a url"))
    }

    @Test
    fun anExplicitApprovalOnlyUnlocksThatHost() {
        policy.approveCleartext("media.local")
        assertNull(policy.rejection("http://media.local:8096/"))
        assertNotNull(policy.rejection("http://other.local:8096/"))
        assertNotNull(policy.rejection("http://media.local.evil.test/"))
    }

    @Test
    fun revokingAnApprovalLocksTheHostAgain() {
        policy.approveCleartext("media.local")
        assertNull(policy.rejection("http://media.local:8096/"))

        policy.revokeCleartext("media.local")

        assertNotNull(policy.rejection("http://media.local:8096/"))
        assertFalse("media.local" in policy.approvedHosts())
        // HTTPS for that host is never affected by the approval system.
        assertNull(policy.rejection("https://media.local:8920/"))
    }

    @Test
    fun approvedHostsOnlyListsExplicitApprovals() {
        // Loopback works without an approval, so it must not appear in a list the user
        // is meant to be able to clear.
        policy.approveCleartext("media.local")

        assertEquals(listOf("media.local"), policy.approvedHosts().toList())
    }

    @Test
    fun revokingAlsoRemovesTheHostFromTheStoredCopy() {
        val stored = setOf("media.local", "other.local")
        val afterRevoke = NetworkPolicy.cleartextHostsAfter(
            stored = stored,
            memory = emptySet(),
            key = "media.local",
            approved = false
        )

        assertEquals(setOf("other.local"), afterRevoke)
        assertEquals(
            setOf("other.local", "new.local"),
            NetworkPolicy.cleartextHostsAfter(
                stored = stored,
                memory = setOf("new.local"),
                key = "media.local",
                approved = false
            )
        )
    }
}
