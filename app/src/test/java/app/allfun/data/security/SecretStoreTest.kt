package app.allfun.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretStoreTest {

    /** Reversible stand-in for the Keystore cipher; the envelope logic is what matters. */
    private class FakeCipher : SecretCipher {
        override fun encrypt(plain: String): String =
            "iv:" + plain.reversed().map { (it.code + 7).toChar() }.joinToString("")

        override fun decrypt(payload: String): String {
            val (iv, data) = payload.split(':', limit = 2)
                .takeIf { it.size == 2 && it[0].isNotEmpty() }
                ?: error("Malformed secret envelope")
            return data.map { (it.code - 7).toChar() }.joinToString("").reversed()
        }
    }

    private val store = SecretStore(FakeCipher())

    @Test
    fun sealedValuesDoNotContainThePlaintextAndRoundTrip() {
        val token = "jellyfin-token-123456"
        val sealed = store.seal(token)
        assertTrue(store.isSealed(sealed))
        assertFalse(sealed.contains(token))
        assertNotEquals(token, sealed)
        assertEquals(token, store.open(sealed))
    }

    @Test
    fun legacyPlaintextValuesStillOpen() {
        assertEquals("old-token", store.open("old-token"))
        assertFalse(store.isSealed("old-token"))
    }

    @Test
    fun sealingIsIdempotent() {
        val sealed = store.seal("token")
        assertEquals(sealed, store.seal(sealed))
    }

    @Test
    fun corruptEnvelopeFailsClosedInsteadOfReturningCiphertext() {
        assertEquals("", store.open(SecretStore.PREFIX + "not-a-real-envelope"))
    }
}
