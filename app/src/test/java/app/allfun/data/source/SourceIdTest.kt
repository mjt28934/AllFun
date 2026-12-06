package app.allfun.data.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source ids for URL-keyed servers.
 *
 * These key a saved Jellyfin login and a Stremio addon's config, so a collision does not
 * merely look wrong: the second install overwrites the first source's row. The old 32-bit
 * `String.hashCode()` made that a birthday problem across the addons a user has installed.
 */
class SourceIdTest {

    @Test
    fun digestIsStableForTheSameUrl() {
        val a = sourceIdDigest("https://jellyfin.example.com")
        val b = sourceIdDigest("https://jellyfin.example.com")

        assertEquals(a, b)
    }

    @Test
    fun digestIsHexOfTheRequestedLength() {
        val digest = sourceIdDigest("https://jellyfin.example.com")

        // 16 bytes rendered as hex; the id is used as a map key and in logs, so the shape
        // matters as much as the value.
        assertEquals(32, digest.length)
        assertTrue(digest.all { it in "0123456789abcdef" })
    }

    @Test
    fun oneCharacterApartIsADifferentId() {
        // The URLs users actually type differ in small ways (trailing path, port, host
        // letter), and those must never share a row.
        val a = sourceIdDigest("https://jellyfin.example.com")
        val b = sourceIdDigest("https://jellyfin.example.org")

        assertNotEquals(a, b)
    }

    @Test
    fun aTrailingSlashChangesTheIdButTheLookupDoesNotRelyOnIt() {
        // The id is derived from the normalised base, so the pair below is only a check
        // that the digest is not trimming input on its own. Normalisation happens before
        // this point, and an existing row is found by base URL rather than by digest.
        assertNotEquals(
            sourceIdDigest("https://host.example"),
            sourceIdDigest("https://host.example/")
        )
    }

    @Test
    fun emptyInputStillProducesAUsableId() {
        // A malformed manifest can reach this with an empty base; the id must stay a key.
        assertEquals(32, sourceIdDigest("").length)
    }
}
