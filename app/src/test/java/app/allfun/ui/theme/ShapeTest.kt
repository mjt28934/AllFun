package app.allfun.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import app.allfun.data.settings.CornerStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The corner-style setting shifts one shared scale. These checks keep the soft default
 * genuinely softer than the sharp option, and keep buttons and chips capsule-like without
 * turning covers into circles.
 */
class ShapeTest {

    @Test
    fun `every radius grows from sharp to rounded to soft`() {
        val sharp = radiiFor(CornerStyle.SHARP)
        val rounded = radiiFor(CornerStyle.ROUNDED)
        val soft = radiiFor(CornerStyle.SOFT)
        val pairs = listOf(
            "cover" to Triple(sharp.cover, rounded.cover, soft.cover),
            "badge" to Triple(sharp.badge, rounded.badge, soft.badge),
            "chip" to Triple(sharp.chip, rounded.chip, soft.chip),
            "button" to Triple(sharp.button, rounded.button, soft.button),
            "field" to Triple(sharp.field, rounded.field, soft.field),
            "group" to Triple(sharp.group, rounded.group, soft.group),
            "sheet" to Triple(sharp.sheet, rounded.sheet, soft.sheet),
            "dock" to Triple(sharp.dock, rounded.dock, soft.dock)
        )
        for ((name, values) in pairs) {
            assertTrue("$name sharp < rounded", values.first < values.second)
            assertTrue("$name rounded < soft", values.second < values.third)
        }
    }

    @Test
    fun `rounded controls are soft but covers stay poster-shaped`() {
        val rounded = radiiFor(CornerStyle.ROUNDED)
        assertTrue("button radius ${rounded.button}", rounded.button >= 18.dp)
        assertTrue("chip radius ${rounded.chip}", rounded.chip >= 14.dp)
        assertTrue("cover radius ${rounded.cover}", rounded.cover in 12.dp..20.dp)
        assertTrue("sheet radius ${rounded.sheet}", rounded.sheet >= 28.dp)
    }

    @Test
    fun `material shapes follow the same corner scale`() {
        val rounded = materialShapesFor(CornerStyle.ROUNDED)
        val soft = materialShapesFor(CornerStyle.SOFT)
        val sharp = materialShapesFor(CornerStyle.SHARP)

        assertEquals(RoundedCornerShape(20.dp), rounded.medium)
        assertEquals(RoundedCornerShape(32.dp), rounded.extraLarge)
        assertEquals(RoundedCornerShape(24.dp), soft.medium)
        assertEquals(RoundedCornerShape(36.dp), soft.extraLarge)
        assertEquals(RoundedCornerShape(8.dp), sharp.medium)

        assertNotEquals(sharp.medium, rounded.medium)
        assertNotEquals(rounded.medium, soft.medium)
    }
}
