package app.allfun.ui.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterPreloadTest {

    @Test
    fun `an empty chapter never triggers a prefetch`() {
        assertFalse(ChapterPreload.shouldPrefetch(0, 0))
        assertFalse(ChapterPreload.shouldPrefetch(5, -1))
    }

    @Test
    fun `the start of a long chapter does not prefetch`() {
        assertFalse(ChapterPreload.shouldPrefetch(0, 40))
        assertFalse(ChapterPreload.shouldPrefetch(20, 40))
    }

    @Test
    fun `the last two pages trigger the prefetch`() {
        assertFalse(ChapterPreload.shouldPrefetch(37, 40))
        assertTrue(ChapterPreload.shouldPrefetch(38, 40))
        assertTrue(ChapterPreload.shouldPrefetch(39, 40))
    }

    @Test
    fun `a chapter shorter than the trigger window prefetches from its first page`() {
        assertTrue(ChapterPreload.shouldPrefetch(0, 2))
        assertTrue(ChapterPreload.shouldPrefetch(0, 1))
    }
}
