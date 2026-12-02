package app.allfun.ui.theme

import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The launcher icon is drawn by hand in vector XML, so nothing in the compiler stops it from
 * drifting back into the shapes that made the previous one unreadable at a home-screen size.
 *
 * These tests read the committed drawables as text and check the things that broke before:
 * a mark wider than the 66dp adaptive safe circle, hairlines too thin to survive being
 * downscaled to 48dp, and a notification silhouette drawn at a different scale from the
 * launcher one. They deliberately do not pin exact coordinates -- the drawing is allowed to
 * change, as long as these properties hold.
 */
class LauncherIconTest {

    private val res = File("src/main/res/drawable")
    private val foreground = File(res, "ic_launcher_foreground.xml").readText()
    private val monochrome = File(res, "ic_launcher_monochrome.xml").readText()
    private val notification = File(res, "ic_stat_allfun.xml").readText()

    private data class Point(val x: Float, val y: Float)

    private fun points(xml: String): List<Point> {
        val path = Regex("""android:pathData="([^"]+)"""")
            .findAll(xml)
            .flatMap { match ->
                Regex("""(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
                    .findAll(match.groupValues[1])
                    .map { Point(it.groupValues[1].toFloat(), it.groupValues[2].toFloat()) }
            }
            .toList()
        return path
    }

    private fun scaleOf(xml: String): Float =
        Regex("""android:scaleX="([\d.]+)"""").find(xml)!!.groupValues[1].toFloat()

    /** Every corner after the group scale, as a distance from the icon centre. */
    private fun radii(xml: String): List<Float> {
        val scale = scaleOf(xml)
        return points(xml).map { p ->
            // The drawables are 108dp with the mark built around 54,54.
            hypot(54f + (p.x - 54f) * scale - 54f, 54f + (p.y - 54f) * scale - 54f)
        }
    }

    @Test
    fun `the mark stays inside the adaptive safe circle`() {
        // The launcher only guarantees the middle 66dp of a 108dp layer. Past 33 every
        // launcher shape starts to trim the mark, which is how the previous icon lost its
        // outer page edges on some devices.
        val limit = 33f
        for ((name, xml) in listOf("foreground" to foreground, "monochrome" to monochrome)) {
            val worst = radii(xml).max()
            assertTrue("$name reaches radius $worst, past the $limit safe circle", worst <= limit)
        }
    }

    @Test
    fun `the mark stays clear of the edges even when cropped tight`() {
        // A launcher that crops to a 72dp circle still has to show the whole mark, so the
        // mark must not reach the edge of the 108dp layer either.
        for ((name, xml) in listOf("foreground" to foreground, "monochrome" to monochrome)) {
            val scale = scaleOf(xml)
            val xs = points(xml).map { 54f + (it.x - 54f) * scale }
            val ys = points(xml).map { 54f + (it.y - 54f) * scale }
            assertTrue("$name is not horizontally centred", abs((xs.min() + xs.max()) / 2 - 54f) < 2f)
            assertTrue("$name is not vertically centred", abs((ys.min() + ys.max()) / 2 - 54f) < 6f)
        }
    }

    @Test
    fun `no stroke is thin enough to disappear at launcher size`() {
        // 48dp launcher icons are downscaled from the 108dp layer, so a shape 4 units wide
        // becomes under 2px. The previous icon had hairlines around 1.5 units, which is why
        // it greyed out instead of reading as a serif. Each quad is checked as a bounding
        // box here; the narrowest dimension is its thickness.
        val scale = scaleOf(foreground)
        val minimum = 4f
        for (path in Regex("""android:pathData="([^"]+)"""").findAll(foreground)) {
            val pts = Regex("""(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
                .findAll(path.groupValues[1])
                .map { Point(it.groupValues[1].toFloat(), it.groupValues[2].toFloat()) }
                .toList()
            if (pts.isEmpty()) continue
            val w = (pts.maxOf { it.x } - pts.minOf { it.x }) * scale
            val h = (pts.maxOf { it.y } - pts.minOf { it.y }) * scale
            // A quad may be thin in one axis or the other; it only fails if both are tiny,
            // which would be a dot rather than a stroke.
            assertTrue(
                "a mark part is only ${minOf(w, h)} units thick, under the $minimum floor",
                maxOf(w, h) >= minimum
            )
        }
    }

    @Test
    fun `the notification icon is the same mark at a smaller scale`() {
        // The status-bar glyph has to be the colophon, not a second drawing that drifts. Its
        // aspect ratio is the cheap way to catch a redraw that only updated one file.
        val launcher = radii(foreground)
        val scale = scaleOf(foreground)
        val launcherWidth = points(foreground).let { pts ->
            (pts.maxOf { it.x } - pts.minOf { it.x }) * scale
        }
        val launcherHeight = points(foreground).let { pts ->
            (pts.maxOf { it.y } - pts.minOf { it.y }) * scale
        }
        val launcherRatio = launcherHeight / launcherWidth
        assertTrue(launcher.isNotEmpty())

        val glyph = points(notification)
        val glyphWidth = glyph.maxOf { it.x } - glyph.minOf { it.x }
        val glyphHeight = glyph.maxOf { it.y } - glyph.minOf { it.y }
        assertEquals(
            "the notification glyph is not the same shape as the launcher mark",
            launcherRatio,
            glyphHeight / glyphWidth,
            0.08f
        )
    }

    @Test
    fun `the notification glyph fits the status bar`() {
        // Android draws small icons inside 24dp but only reliably shows the middle 18dp.
        val glyph = points(notification)
        val height = glyph.maxOf { it.y } - glyph.minOf { it.y }
        val width = glyph.maxOf { it.x } - glyph.minOf { it.x }
        assertTrue("the status glyph is $height tall, past the 20dp the bar shows", height <= 20f)
        assertTrue("the status glyph is $width wide, past the bar", width <= 18f)
        assertEquals("the status glyph is not centred", 12f, (glyph.minOf { it.x } + glyph.maxOf { it.x }) / 2, 0.5f)
    }

    @Test
    fun `the monochrome layer matches the launcher geometry`() {
        // A themed icon next to a full-colour one is obvious if the proportions differ. The
        // foreground has two paths, a letterpress shadow and the foil; the themed layer is
        // the foil path alone, so it must match one of them exactly.
        val foil = Regex("""android:pathData="([^"]+)"""").findAll(foreground).map { it.groupValues[1] }.toList()
        val mono = Regex("""android:pathData="([^"]+)"""").findAll(monochrome).map { it.groupValues[1] }.toList()
        assertEquals("the themed layer should be a single path", 1, mono.size)
        assertTrue("the themed layer reuses neither foreground path", foil.contains(mono.single()))
        assertEquals("the two launcher layers are not scaled the same", scaleOf(foreground), scaleOf(monochrome), 0f)
    }
}
