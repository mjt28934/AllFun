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
    fun `tones produce different page colours`() {
        val backgrounds = ThemeTone.entries.map { tone ->
            paletteFor(AccentPalette.AMBER.name, dark = true, amoled = false, tone = tone).bg
        }
        assertEquals(ThemeTone.entries.size, backgrounds.toSet().size)
    }
}
