package app.allfun.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-title reader settings. The important property is that a title the user never
 * configured is absent entirely, and a blank entry means "follows the app" rather than an
 * entry made of today's defaults that would stop tracking later global changes.
 */
class ReaderPreferencesTest {

    @Test
    fun oneTitleRemembersOnlyWhatWasChanged() {
        val stored = mapOf(
            "m1" to ReaderPreferences.Entry(mode = ReaderMode.PAGED),
            "m2" to ReaderPreferences.Entry(fit = MangaFit.HEIGHT, direction = ReadingDirection.RTL)
        )

        val decoded = ReaderPreferences.decode(ReaderPreferences.encode(stored))

        assertEquals(stored, decoded)
    }

    @Test
    fun encodingThenDecodingIsStable() {
        val once = ReaderPreferences.encode(
            mapOf("m1" to ReaderPreferences.Entry(mode = ReaderMode.VERTICAL))
        )

        assertEquals(once, ReaderPreferences.encode(ReaderPreferences.decode(once)))
    }

    @Test
    fun anEmptyEntryIsNotStored() {
        val encoded = ReaderPreferences.encode(
            mapOf(
                "m1" to ReaderPreferences.Entry(),
                "m2" to ReaderPreferences.Entry(mode = ReaderMode.PAGED)
            )
        )

        assertEquals("m2|PAGED||", encoded)
        assertEquals(
            mapOf("m2" to ReaderPreferences.Entry(mode = ReaderMode.PAGED)),
            ReaderPreferences.decode(encoded)
        )
    }

    @Test
    fun aLineWithABlankFieldMeansFollowTheAppForThatField() {
        val decoded = ReaderPreferences.decode("m1|PAGED||RTL")

        val entry = decoded.getValue("m1")
        assertEquals(ReaderMode.PAGED, entry.mode)
        assertEquals(null, entry.fit)
        assertEquals(ReadingDirection.RTL, entry.direction)
    }

    @Test
    fun anUnknownValueIsIgnoredInsteadOfDroppingTheLine() {
        // A settings file written by a newer build may name a mode this one does not know;
        // the fit and direction on the same line still apply.
        val decoded = ReaderPreferences.decode("m1|SOMETHING_NEW|WIDTH|")

        assertEquals(MangaFit.WIDTH, decoded.getValue("m1").fit)
    }

    @Test
    fun malformedLinesAreSkipped() {
        val decoded = ReaderPreferences.decode(
            "garbage\nm1|PAGED\nm2||||\n\nm3|PAGED|WIDTH|LTR"
        )

        assertEquals(setOf("m3"), decoded.keys)
    }

    @Test
    fun blankInputIsEmptyAndEncodesEmpty() {
        assertTrue(ReaderPreferences.decode(null).isEmpty())
        assertTrue(ReaderPreferences.decode("   ").isEmpty())
        assertEquals("", ReaderPreferences.encode(emptyMap()))
    }

    @Test
    fun aMediaIdContainingTheSeparatorIsNeverEncoded() {
        // Ids are generated UUIDs, so this cannot happen today; writing it would produce a
        // line that decodes to a different title.
        val encoded = ReaderPreferences.encode(
            mapOf("bad|id" to ReaderPreferences.Entry(mode = ReaderMode.PAGED))
        )

        assertEquals("", encoded)
    }

    @Test
    fun backupRoundTripsTheSameOverrides() {
        val values = mapOf(
            "m1" to ReaderPreferences.Entry(mode = ReaderMode.PAGED, fit = MangaFit.WHOLE_PAGE),
            "m2" to ReaderPreferences.Entry(direction = ReadingDirection.LTR)
        )

        val backup = ReaderPreferences.toBackup(values)

        assertEquals(values, ReaderPreferences.fromBackup(backup))
    }

    @Test
    fun aBackupWithNoOverrideForATitleLeavesTheDevicesEntryAlone() {
        val current = mapOf("m1" to ReaderPreferences.Entry(mode = ReaderMode.PAGED))
        val restored = mapOf("m2" to ReaderPreferences.Entry(mode = ReaderMode.VERTICAL))

        val actual = ReaderPreferences.restored(current, restored)

        assertEquals(mapOf("m1" to ReaderPreferences.Entry(mode = ReaderMode.PAGED), "m2" to ReaderPreferences.Entry(mode = ReaderMode.VERTICAL)), actual)
    }

    @Test
    fun anEmptyBackupMapChangesNothing() {
        val current = mapOf("m1" to ReaderPreferences.Entry(mode = ReaderMode.PAGED))

        assertEquals(current, ReaderPreferences.restored(current, emptyMap()))
    }

    @Test
    fun aWriteToOneFieldLeavesTheOthersAlone() {
        // The reader's three chips each know only their own field, so a fit change must not
        // wipe the mode that was chosen earlier.
        val kept = ReaderPreferences.Edit.Keep.resolved(ReaderMode.PAGED)
        val set = ReaderPreferences.Edit.Set(MangaFit.HEIGHT).resolved(MangaFit.WIDTH)

        assertEquals(ReaderMode.PAGED, kept)
        assertEquals(MangaFit.HEIGHT, set)
    }

    @Test
    fun aClearDropsOnlyThatField() {
        val current = ReaderPreferences.Entry(
            mode = ReaderMode.PAGED,
            fit = MangaFit.WIDTH,
            direction = ReadingDirection.RTL
        )

        val next = ReaderPreferences.Entry(
            mode = ReaderPreferences.Edit.Clear.resolved(current.mode),
            fit = ReaderPreferences.Edit.Keep.resolved(current.fit),
            direction = ReaderPreferences.Edit.Keep.resolved(current.direction)
        )

        // This is the behaviour that did not exist: before, null meant "unchanged", so the
        // only way to unset a mode was to clear the title's fit and direction as well.
        assertEquals(ReaderPreferences.Entry(fit = MangaFit.WIDTH, direction = ReadingDirection.RTL), next)
    }

    @Test
    fun clearingTheLastFieldRemovesTheTitleEntirely() {
        val current = ReaderPreferences.Entry(mode = ReaderMode.PAGED)

        val next = ReaderPreferences.Entry(mode = ReaderPreferences.Edit.Clear.resolved(current.mode))

        assertTrue(next.isEmpty)
        assertEquals("", ReaderPreferences.encode(mapOf("m1" to next)))
    }

    @Test
    fun aClearOnATitleWithNoOverrideIsHarmless() {
        val resolved = ReaderPreferences.Edit.Clear.resolved<ReaderMode>(null)

        assertEquals(null, resolved)
    }
}
