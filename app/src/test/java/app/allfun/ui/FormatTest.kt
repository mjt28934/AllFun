package app.allfun.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The small text helpers shared by the library cards and rows. A badge is the only thing a
 * reader sees of the background check before opening the app, so its wording is pinned.
 */
class FormatTest {

    @Test
    fun aBadgeCountsFromOneAndCapsAtNinetyNine() {
        assertEquals("+1", newChapterLabel(1))
        assertEquals("+9", newChapterLabel(9))
        assertEquals("+10", newChapterLabel(10))
        assertEquals("+99", newChapterLabel(99))
        assertEquals("+99", newChapterLabel(100))
        assertEquals("+99", newChapterLabel(1_400))
    }

    @Test
    fun countLabelSingularAndPlural() {
        assertEquals("1 chapter", countLabel(1, "Chapter"))
        assertEquals("2 chapters", countLabel(2, "Chapter"))
        assertEquals("1 episode", countLabel(1, "Episode"))
        assertEquals("0 chapters", countLabel(0, "Chapter"))
    }

    @Test
    fun countLabelUsesTheGivenIrregularPlural() {
        assertEquals("1 repository", countLabel(1, "Repository", "Repositories"))
        assertEquals("2 repositories", countLabel(2, "Repository", "Repositories"))
        assertEquals("1 result", countLabel(1, "result"))
        assertEquals("3 results", countLabel(3, "result"))
    }

    @Test
    fun pagesLabelMatchesTheChapterRowAndSheet() {
        assertEquals("1 page", pagesLabel(1))
        assertEquals("14 pages", pagesLabel(14))
    }

    @Test
    fun pagesLabelSaysNothingWhenTheProviderSentNoSize() {
        assertEquals("", pagesLabel(null))
        assertEquals("", pagesLabel(0))
        // A provider that sends -1 for "unknown" must not print "-1 pages".
        assertEquals("", pagesLabel(-3))
    }
}
