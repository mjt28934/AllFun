package app.allfun.ui.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a chapter counts as finished.
 *
 * The rules are small, but getting them wrong is the difference between a next-chapter card
 * and a card that pops up over a strip that was still downloading its images. These pin both
 * what counts and, more importantly, what must not.
 */
class ChapterEndTest {

    @Test
    fun `the scroll threshold is the very bottom, not most of the way`() {
        // The page hands this number to the injected script. If it slipped to something like
        // 0.9 the card would appear while there were still paragraphs to read.
        assertTrue(ChapterEnd.THRESHOLD >= 0.99f)
        assertTrue(ChapterEnd.THRESHOLD <= 1f)
    }

    @Test
    fun `the last page of a paged chapter is the end`() {
        assertTrue(ChapterEnd.reachedLastPage(3, 3))
        assertTrue(ChapterEnd.reachedLastPage(7, 4))
        assertFalse(ChapterEnd.reachedLastPage(2, 3))
    }

    @Test
    fun `an empty chapter has no end card`() {
        assertFalse(ChapterEnd.reachedLastPage(1, 0))
        assertFalse(ChapterEnd.reachedLastPage(0, 0))
    }
}
