package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.model.UnitStub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that decides "this title has new chapters". It has to be quiet about a provider
 * re-uploading its whole list, or a long-running series shows a badge of 300 the day a
 * scanlation group re-numbers everything.
 */
class LibraryUpdateTest {

    private fun stored(number: Double, title: String = "") = EpisodeEntity(
        mediaId = "m1",
        id = "e-$number",
        orderIndex = 0,
        title = title.ifBlank { "Chapter $number" },
        number = number
    )

    private fun fetched(number: Double, title: String = "") = UnitStub(
        id = "u-$number",
        index = 0,
        title = title.ifBlank { "Chapter $number" },
        number = number
    )

    private fun storedRange(from: Int, to: Int): List<EpisodeEntity> =
        (from..to).map { stored(it.toDouble()) }

    private fun fetchedRange(from: Int, to: Int): List<UnitStub> =
        (from..to).map { fetched(it.toDouble()) }

    @Test
    fun chaptersBeyondTheStoredListAreNew() {
        val stored = storedRange(1, 10)

        val result = LibraryUpdate.added(stored, fetchedRange(1, 13))

        assertEquals(
            listOf("Chapter 11.0", "Chapter 12.0", "Chapter 13.0"),
            result.added.map { it.title }
        )
        assertFalse(result.looksRenumbered)
    }

    @Test
    fun theSameListReportsNothing() {
        val stored = storedRange(1, 10)

        assertTrue(LibraryUpdate.added(stored, fetchedRange(1, 10)).isEmpty)
    }

    @Test
    fun aProviderThatDroppedChaptersDoesNotMakeTheRestLookNew() {
        // The stored list keeps chapters 1..10; the provider now lists 6..10 only. Nothing is
        // new, and nothing the reader had saved may disappear because of a check.
        val result = LibraryUpdate.added(storedRange(1, 10), fetchedRange(6, 10))

        assertTrue(result.isEmpty)
        assertFalse(result.looksRenumbered)
    }

    @Test
    fun aRenumberedListIsTreatedAsAReuploadNotAnUpdate() {
        // 9 of 10 stored chapters look new (only chapter 10 survived), which is over the
        // share limit: the provider re-numbered instead of publishing nine releases.
        val stored = storedRange(1, 10)
        val fetched = fetchedRange(21, 30)

        val result = LibraryUpdate.added(stored, fetched)

        assertTrue(result.isEmpty)
        assertTrue(result.looksRenumbered)
    }

    @Test
    fun aLargeJumpOnALongRunningTitleIsStillReported() {
        // 10 new chapters on a 100-chapter title is 10%, far below the guard, so a weekly
        // batch upload of a popular series still produces a badge.
        val stored = storedRange(1, 100)

        val result = LibraryUpdate.added(stored, fetchedRange(1, 110))

        assertEquals(10, result.added.size)
        assertFalse(result.looksRenumbered)
    }

    @Test
    fun anEmptyStoredListMakesEverythingNew() {
        // The first check after adding a title: it has no chapters yet, so every fetched
        // chapter is genuinely new. That is not a re-numbering.
        val result = LibraryUpdate.added(emptyList(), fetchedRange(1, 5))

        assertEquals(5, result.added.size)
        assertFalse(result.looksRenumbered)
    }

    @Test
    fun anEmptyFetchIsNotANewChapter() {
        assertTrue(LibraryUpdate.added(storedRange(1, 5), emptyList()).isEmpty)
    }

    @Test
    fun aNameThatMatchesAStoredChapterIsNotNew() {
        // Chapter numbers are the identity, so a renamed-but-same-number chapter stays put.
        val stored = listOf(stored(12.0, "Vol. 3 Ch. 12"))
        val fetched = listOf(fetched(12.0, "Volume 3, Chapter 12 - end"))

        assertTrue(LibraryUpdate.added(stored, fetched).isEmpty)
    }

    @Test
    fun unnumberedChaptersMatchByTitle() {
        val stored = listOf(stored(0.0, "One-shot: The Beach"))
        val fetched = listOf(fetched(0.0, "One Shot - The Beach!"))

        assertTrue(LibraryUpdate.added(stored, fetched).isEmpty)
    }

    @Test
    fun anUnreadableStoredListDoesNotTriggerTheRenumberingGuard() {
        // Every stored chapter has no number and a blank title, so nothing can be matched.
        // Every fetched chapter then looks new; reporting that as a re-numbering would hide
        // a real first sync, and the guard must not fire on an unreadable list.
        val stored = List(4) { index ->
            EpisodeEntity(mediaId = "m1", id = "e$index", orderIndex = index, title = "", number = 0.0)
        }

        val result = LibraryUpdate.added(stored, fetchedRange(1, 4))

        assertFalse(result.looksRenumbered)
        assertEquals(4, result.added.size)
    }

    @Test
    fun theBadgeSurvivesQuietChecks() {
        // A quiet check must not clear what an earlier check found; the badge is cleared by
        // opening the title, not by silence.
        assertEquals(5, LibraryUpdate.nextCount(previous = 5, added = 0))
        assertEquals(2, LibraryUpdate.nextCount(previous = 0, added = 2))
    }

    @Test
    fun theBadgeDoesNotCountTheSameChaptersTwice() {
        // A check counts against the chapters stored in the database and never stores what
        // it found, so the next check reports the same unreported chapters again. Adding
        // them turned a three-chapter update into 3, 6, 9 over three quiet days.
        assertEquals(3, LibraryUpdate.nextCount(previous = 3, added = 3))
        // Two genuinely new chapters on top of the three already reported: the fresh count
        // already includes them.
        assertEquals(5, LibraryUpdate.nextCount(previous = 3, added = 5))
        // A provider that briefly returns a shorter list must not shrink a badge either.
        assertEquals(5, LibraryUpdate.nextCount(previous = 5, added = 2))
    }

    @Test
    fun openingATitleClearsTheBadge() {
        assertEquals(0, LibraryUpdate.countAfterOpen())
    }

    @Test
    fun theSummaryNamesChaptersAndTitles() {
        val one = MediaEntity(
            id = "m1",
            kind = MediaKind.MANGA,
            sourceId = "s",
            sourceKey = "k",
            title = "Berserk",
            newChapterCount = 1
        )
        val two = MediaEntity(
            id = "m2",
            kind = MediaKind.MANGA,
            sourceId = "s",
            sourceKey = "k2",
            title = "Vagabond",
            newChapterCount = 3
        )

        assertEquals("No new chapters", LibraryUpdate.summary(emptyList()))
        assertEquals("1 new chapter in 1 title", LibraryUpdate.summary(listOf(one)))
        assertEquals("4 new chapters in 2 titles", LibraryUpdate.summary(listOf(one, two)))
    }
}
