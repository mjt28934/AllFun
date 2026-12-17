package app.allfun.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.allfun.data.settings.AccentPalette
import app.allfun.data.settings.ThemeTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every accent/tone combination has to stay readable. These are cheap guards against a new
 * palette shipping with, say, grey body text on a grey card.
 */
class ThemePaletteTest {

    private fun contrast(a: Color, b: Color): Double {
        val hi = maxOf(a.luminance(), b.luminance()).toDouble() + 0.05
        val lo = minOf(a.luminance(), b.luminance()).toDouble() + 0.05
        return hi / lo
    }

    @Test
    fun `every accent and tone keeps text readable`() {
        for (tone in ThemeTone.entries) {
            for (accent in AccentPalette.entries) {
                for (dark in listOf(true, false)) {
                    val palette = paletteFor(accent.name, dark, amoled = false, tone = tone)
                    val label = "$accent/$tone/dark=$dark"

                    assertNotEquals("$label bg and surface1", palette.bg, palette.surface1)
                    assertNotEquals("$label surface1 and surface2", palette.surface1, palette.surface2)
                    assertNotEquals("$label surface2 and surface3", palette.surface2, palette.surface3)
                    assertNotEquals("$label primary and secondary", palette.textPrimary, palette.textSecondary)

                    assertTrue(
                        "$label primary text contrast ${contrast(palette.textPrimary, palette.bg)}",
                        contrast(palette.textPrimary, palette.bg) >= 7.0
                    )
                    assertTrue(
                        "$label secondary text contrast ${contrast(palette.textSecondary, palette.bg)}",
                        contrast(palette.textSecondary, palette.bg) >= 4.5
                    )
                }
            }
        }
    }

    @Test
    fun `amoled dark uses true black whatever the tone`() {
        for (tone in ThemeTone.entries) {
            val palette = paletteFor(AccentPalette.AMBER.name, dark = true, amoled = true, tone = tone)
            assertEquals(Color.Black, palette.bg)
        }
    }

    @Test
    fun `dark pages are lifted off black unless the user asks for AMOLED`() {
        for (tone in ThemeTone.entries) {
            val dark = paletteFor(AccentPalette.AMBER.name, dark = true, amoled = false, tone = tone)
            val amoled = paletteFor(AccentPalette.AMBER.name, dark = true, amoled = true, tone = tone)
            assertTrue("$tone dark page should not be pure black", dark.bg.luminance() > 0.004f)
            assertTrue(
                "$tone cards should separate from the page",
                dark.surface2.luminance() > dark.bg.luminance()
            )
            assertEquals("$tone AMOLED page stays black", Color.Black, amoled.bg)
            assertTrue(
                "$tone AMOLED cards should lift off black",
                amoled.surface2.luminance() > amoled.bg.luminance()
            )
        }
    }

    @Test
    fun `tones produce different page colours`() {
        val backgrounds = ThemeTone.entries.map { tone ->
            paletteFor(AccentPalette.AMBER.name, dark = true, amoled = false, tone = tone).bg
        }
        assertEquals(ThemeTone.entries.size, backgrounds.toSet().size)
    }

    /**
     * Destructive buttons outline in [AllFunPalette.danger] and label in the same colour, so
     * a "Remove"/"Delete" confirm is never mistaken for the accent "go ahead" action. A
     * filled `danger` primary puts the page colour on that red. Both only help if the red
     * itself is readable, hence the checks below.
     */
    @Test
    fun `destructive button colour stays readable on every surface`() {
        for (tone in ThemeTone.entries) {
            for (dark in listOf(true, false)) {
                for (amoled in listOf(true, false)) {
                    if (amoled && !dark) continue
                    val palette = paletteFor(
                        AccentPalette.AMBER.name,
                        dark = dark,
                        amoled = amoled,
                        tone = tone
                    )
                    val label = "$tone/dark=$dark/amoled=$amoled"
                    for ((name, surface) in listOf(
                        "bg" to palette.bg,
                        "surface2" to palette.surface2
                    )) {
                        val ratio = contrast(palette.danger, surface)
                        assertTrue("$label danger outline on $name is $ratio", ratio >= 4.5)
                    }
                    // Text on a filled danger button.
                    val onDanger = contrast(palette.bg, palette.danger)
                    assertTrue("$label label on filled danger is $onDanger", onDanger >= 4.5)
                }
            }
        }
    }
}
