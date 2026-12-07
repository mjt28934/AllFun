package app.allfun.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A long strip either tiles exactly or it does not. These cover both halves of that:
 * the pieces must cover every source row with no gap or overlap, and an ordinary page
 * must be left alone so slicing cannot change how a comic reads.
 */
class PageSlicerTest {

    private fun assertTiles(width: Int, height: Int, sliceHeight: Int) {
        val slices = PageSlicer.plan(width, height, sliceHeight)
        assertTrue("a tall page must slice", slices.isNotEmpty())
        assertEquals("first slice starts at the top", 0, slices.first().top)
        assertEquals("last slice ends at the bottom", height, slices.last().bottom)
        slices.zipWithNext { a, b ->
            assertEquals("slices must meet without a gap", a.bottom, b.top)
        }
        slices.forEach {
            assertTrue("a slice cannot be empty", it.height > 0)
            assertTrue("a slice cannot exceed its band", it.height <= maxOf(sliceHeight, 1) ||
                it == slices.last())
        }
        assertEquals("indexes are contiguous", (0 until slices.size).toList(), slices.map { it.index })
        assertTrue("width is carried by the caller", width > 0)
    }

    @Test
    fun `an ordinary comic page is not sliced`() {
        assertFalse(PageSlicer.isTall(800, 1200))
        assertTrue(PageSlicer.plan(800, 1200, 2000).isEmpty())
    }

    @Test
    fun `a page exactly three times tall is not sliced yet`() {
        assertFalse(PageSlicer.isTall(800, 2400))
    }

    @Test
    fun `a manhwa strip is sliced`() {
        assertTrue(PageSlicer.isTall(800, 12_400))
        assertTiles(800, 12_400, 2400)
    }

    @Test
    fun `a very tall strip is split into equal bands plus a remainder`() {
        val slices = PageSlicer.plan(1080, 19_000, 2400)
        // ceil(19000 / 2400) = 8 pieces.
        assertEquals(8, slices.size)
        assertEquals(0, slices.first().top)
        assertEquals(19_000, slices.last().bottom)
    }

    @Test
    fun `the last slice absorbs the division remainder`() {
        val slices = PageSlicer.plan(800, 10_000, 2000)
        // ceil(10000 / 2000) = 5, per piece 2000, so the last is exactly 2000 too.
        assertEquals(5, slices.size)
        assertEquals(2000, slices.last().height)

        // An uneven height. ceil(10001 / 2000) = 6 pieces, so 10001 / 6 = 1666 with
        // five rows left over: the last piece is 1671 and the five before it are 1666.
        val uneven = PageSlicer.plan(800, 10_001, 2000)
        assertEquals(6, uneven.size)
        assertEquals(10_001, uneven.last().bottom)
        assertEquals(1671, uneven.last().height)
        assertTiles(800, 10_001, 2000)
    }

    @Test
    fun `a strip that is just over the threshold slices`() {
        assertTiles(800, 2401, 2000)
    }

    @Test
    fun `a nonsense slice height cannot loop or divide by zero`() {
        // A band of zero is clamped to one row, so this is the worst case: every row its
        // own piece. It must still terminate and cover the page.
        val slices = PageSlicer.plan(400, 1600, 0)
        assertEquals(1600, slices.size)
        assertEquals(1600, slices.last().bottom)
        assertTiles(400, 1600, 0)
    }

    @Test
    fun `a zero or negative size is not tall`() {
        assertFalse(PageSlicer.isTall(0, 5000))
        assertFalse(PageSlicer.isTall(800, 0))
        assertTrue(PageSlicer.plan(800, 0, 2000).isEmpty())
    }

    @Test
    fun `a page drawn at its own width is not downsampled`() {
        assertEquals(1, PageSlicer.sampleSize(800, 12_400, 800))
        // A page smaller than the box it is drawn in is never upsampled either.
        assertEquals(1, PageSlicer.sampleSize(800, 12_400, 1080))
    }

    @Test
    fun `a page drawn smaller is halved by powers of two`() {
        // 4000 -> 1080 is between a half and a quarter, so the larger of the two.
        assertEquals(2, PageSlicer.sampleSize(4000, 2000, 1080))
        // 8000 -> 1080 fits in an eighth (1000 px), still above the target.
        assertEquals(4, PageSlicer.sampleSize(8000, 2000, 1080))
    }

    @Test
    fun `sampling never goes below one pixel of the page`() {
        // A display width of 1 px would ask for an enormous sample; the guard has to stop
        // before the page decodes to nothing, so the sample stays within the page's size.
        val sample = PageSlicer.sampleSize(800, 12_400, 1)
        assertTrue("sample $sample must leave the page at least a pixel wide", 800 / sample >= 1)
        // A width of zero (nothing measured yet) must not sample at all.
        assertEquals(1, PageSlicer.sampleSize(800, 12_400, 0))
        assertEquals(1, PageSlicer.sampleSize(0, 12_400, 1080))
    }
}
