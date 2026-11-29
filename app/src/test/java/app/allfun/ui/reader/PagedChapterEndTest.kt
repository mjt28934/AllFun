package app.allfun.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class PagedChapterEndTest {

    @Test
    fun pagedModeAddsExactlyOneChapterEndSlot() {
        assertEquals(1, pagedPageCount(0))
        assertEquals(2, pagedPageCount(1))
        assertEquals(21, pagedPageCount(20))
    }
}
