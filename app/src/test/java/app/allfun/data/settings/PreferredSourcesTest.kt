package app.allfun.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferredSourcesTest {

    @Test
    fun twoTitlesInTheSameCategoryKeepSeparatePreferences() {
        val stored = mapOf(
            "MOVIES|one piece" to "stremio-a",
            "MOVIES|dune" to "stremio-b",
            "MANGA|berserk" to "komikku-c"
        )

        val decoded = PreferredSources.decode(PreferredSources.encode(stored))

        assertEquals(stored, decoded)
    }

    @Test
    fun encodingThenDecodingIsStableAcrossRuns() {
        val once = PreferredSources.encode(mapOf("MOVIES|dune" to "stremio-a"))

        assertEquals(once, PreferredSources.encode(PreferredSources.decode(once)))
    }

    @Test
    fun legacyEntryWrittenByTheOldSplitStillDecodes() {
        // The buggy encoder wrote the same shape but the decoder read parts[0], so every
        // title collapsed to the category name. The stored text is still readable.
        val decoded = PreferredSources.decode("MOVIES|one piece|stremio-a")

        assertEquals(mapOf("MOVIES|one piece" to "stremio-a"), decoded)
    }

    @Test
    fun linesWithoutACategoryPrefixAreIgnored() {
        val decoded = PreferredSources.decode("stremio-a\nnot a preference\nMOVIES|dune|stremio-b")

        assertEquals(mapOf("MOVIES|dune" to "stremio-b"), decoded)
    }

    @Test
    fun blankInputIsAnEmptyMap() {
        assertTrue(PreferredSources.decode(null).isEmpty())
        assertTrue(PreferredSources.decode("").isEmpty())
        assertTrue(PreferredSources.decode("  \n \n").isEmpty())
    }

    @Test
    fun emptyMapEncodesToEmptyString() {
        assertEquals("", PreferredSources.encode(emptyMap()))
    }

    @Test
    fun aBackupWithNoChoicesLeavesTheDevicesOwnChoicesAlone() {
        val current = mapOf("MOVIES|dune" to "stremio-a")

        // A backup written before this preference was included decodes to an empty map.
        assertEquals(current, PreferredSources.restored(current, emptyMap()))
    }

    @Test
    fun aBackupWithChoicesRestoresThemOverTheCurrentOnes() {
        val current = mapOf("MOVIES|dune" to "stremio-a", "MANGA|berserk" to "komikku-c")
        val restored = mapOf("MOVIES|dune" to "stremio-b", "BOOKS|emma" to "lnreader-d")

        val actual = PreferredSources.restored(current, restored)

        // The file wins for titles it names, and a title only this device knew about stays.
        assertEquals("stremio-b", actual["MOVIES|dune"])
        assertEquals("lnreader-d", actual["BOOKS|emma"])
        assertEquals("komikku-c", actual["MANGA|berserk"])
    }
}
