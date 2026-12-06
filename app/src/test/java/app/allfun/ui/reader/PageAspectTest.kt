package app.allfun.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The placeholder before a page decodes has to reserve roughly the space the page will
 * take. These cover the two ways that can go wrong in the reader: a landscape banner
 * dragging a webtoon back to a comic-shaped box, and a broken size producing an aspect
 * ratio `Modifier.aspectRatio` refuses.
 */
class PageAspectTest {

    private val tolerance = 0.0001f

    @Test
    fun `a normal comic page keeps its ratio`() {
        assertEquals(2f / 3f, PageAspect.of(800, 1200)!!, tolerance)
    }

    @Test
    fun `a webtoon strip reports its tall ratio`() {
        assertEquals(800f / 12_400f, PageAspect.of(800, 12_400)!!, tolerance)
    }

    @Test
    fun `a zero or negative dimension is not a usable ratio`() {
        assertNull(PageAspect.of(0, 1200))
        assertNull(PageAspect.of(800, 0))
        assertNull(PageAspect.of(-800, 1200))
    }

    @Test
    fun `an absurd height is clamped so the list stays navigable`() {
        val ratio = PageAspect.of(800, 1_000_000)!!

        assertEquals(1f / 48f, ratio, tolerance)
        assertTrue(ratio > 0f)
    }

    @Test
    fun `the first real page replaces the default estimate`() {
        val learned = PageAspect.learn(PageAspect.DEFAULT, 800, 12_400)

        assertEquals(800f / 12_400f, learned, tolerance)
    }

    @Test
    fun `the first real page replaces an empty estimate`() {
        val learned = PageAspect.learn(0f, 800, 12_400)

        assertEquals(800f / 12_400f, learned, tolerance)
    }

    @Test
    fun `a later landscape banner does not undo a webtoon estimate`() {
        val strip = PageAspect.learn(PageAspect.DEFAULT, 800, 12_400)
        val afterBanner = PageAspect.learn(strip, 1200, 800)

        assertEquals(strip, afterBanner, tolerance)
    }

    @Test
    fun `a taller page narrows the estimate`() {
        val first = PageAspect.learn(PageAspect.DEFAULT, 800, 6_000)
        val taller = PageAspect.learn(first, 800, 12_000)

        assertEquals(800f / 12_000f, taller, tolerance)
    }

    @Test
    fun `an unusable size leaves the estimate alone`() {
        val strip = PageAspect.learn(PageAspect.DEFAULT, 800, 12_400)

        assertEquals(strip, PageAspect.learn(strip, 0, 0), tolerance)
    }

    @Test
    fun `an unknown estimate falls back to the page default`() {
        assertEquals(PageAspect.DEFAULT, PageAspect.resolve(0f), tolerance)
        assertEquals(PageAspect.DEFAULT, PageAspect.resolve(-1f), tolerance)
        assertEquals(0.25f, PageAspect.resolve(0.25f), tolerance)
    }
}
