package app.allfun.ui.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The genre rule decides which reader a chapter opens in, so both directions matter: a
 * manhwa has to land in the long strip, and a title the user set to paged has to stay
 * paged even when it carries the tag.
 */
class LongStripTest {

    @Test
    fun `webtoon manhwa and manhua are long strips`() {
        assertTrue(LongStrip.isLongStrip(listOf("Webtoon")))
        assertTrue(LongStrip.isLongStrip(listOf("Drama", "Manhwa")))
        assertTrue(LongStrip.isLongStrip(listOf("manhua")))
    }

    @Test
    fun `case does not matter`() {
        assertTrue(LongStrip.isLongStrip(listOf("MANHWA")))
        assertTrue(LongStrip.isLongStrip(listOf("webToon")))
    }

    @Test
    fun `an ordinary manga is not a long strip`() {
        assertFalse(LongStrip.isLongStrip(listOf("Shounen", "Action")))
        assertFalse(LongStrip.isLongStrip(emptyList()))
    }

    @Test
    fun `a title with its own mode keeps it`() {
        assertFalse(LongStrip.shouldUseVertical(listOf("Manhwa"), hasOwnMode = true))
        assertTrue(LongStrip.shouldUseVertical(listOf("Manhwa"), hasOwnMode = false))
    }

    @Test
    fun `a title without the tag is unaffected`() {
        assertFalse(LongStrip.shouldUseVertical(listOf("Comedy"), hasOwnMode = false))
    }
}
