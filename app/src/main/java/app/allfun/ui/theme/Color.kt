package app.allfun.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.allfun.data.settings.ThemeTone

/**
 * The "quiet reading room" palette.
 *
 * These are semantic roles, not shades: a screen asks for `hairline` or `textSecondary` and
 * gets the right value for the current theme. Material roles are derived from them in
 * [Theme.kt] so stock components inherit the same colours.
 */
data class AllFunPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val outlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val danger: Color,
    val success: Color,
    val markMovies: Color,
    val markBooks: Color,
    val markManga: Color
)

/** A muted, single-hue accent family. Amber is the default; the rest stay in the same key. */
internal data class AccentFamily(
    val accent: Color,
    val onAccent: Color,
    val container: Color
)

internal fun accentFamily(name: String, dark: Boolean): AccentFamily = when (name) {
    "OCEAN" -> if (dark) {
        AccentFamily(Color(0xFF7FB3D9), Color(0xFF0A1620), Color(0xFF1D3040))
    } else {
        AccentFamily(Color(0xFF2E5F80), Color(0xFFFFFFFF), Color(0xFFD6E7F2))
    }
    "TEAL" -> if (dark) {
        AccentFamily(Color(0xFF6FC7BE), Color(0xFF04110F), Color(0xFF123330))
    } else {
        AccentFamily(Color(0xFF1F6B63), Color(0xFFFFFFFF), Color(0xFFD2EDE9))
    }
    "EMERALD" -> if (dark) {
        AccentFamily(Color(0xFF8FBE9A), Color(0xFF0D1A11), Color(0xFF1F3326))
    } else {
        AccentFamily(Color(0xFF3F6B4A), Color(0xFFFFFFFF), Color(0xFFD9E8DC))
    }
    "LIME" -> if (dark) {
        AccentFamily(Color(0xFFB6C97A), Color(0xFF111506), Color(0xFF2C3317))
    } else {
        AccentFamily(Color(0xFF55631F), Color(0xFFFFFFFF), Color(0xFFE4EBCB))
    }
    "CYAN" -> if (dark) {
        AccentFamily(Color(0xFF7CC6E8), Color(0xFF06141C), Color(0xFF14313F))
    } else {
        AccentFamily(Color(0xFF1D647F), Color(0xFFFFFFFF), Color(0xFFD3EBF4))
    }
    "INDIGO" -> if (dark) {
        AccentFamily(Color(0xFF9AA8F0), Color(0xFF0A0D22), Color(0xFF222A52))
    } else {
        AccentFamily(Color(0xFF3A4A9E), Color(0xFFFFFFFF), Color(0xFFDCE1F7))
    }
    "VIOLET" -> if (dark) {
        AccentFamily(Color(0xFFB49BE8), Color(0xFF170F26), Color(0xFF2E2444))
    } else {
        AccentFamily(Color(0xFF5B4385), Color(0xFFFFFFFF), Color(0xFFE6DDF3))
    }
    "ROSE" -> if (dark) {
        AccentFamily(Color(0xFFE0A0B4), Color(0xFF241016), Color(0xFF3C2029))
    } else {
        AccentFamily(Color(0xFF8C4157), Color(0xFFFFFFFF), Color(0xFFF2DDE3))
    }
    "CORAL" -> if (dark) {
        AccentFamily(Color(0xFFEC9A86), Color(0xFF1E0D08), Color(0xFF3D211A))
    } else {
        AccentFamily(Color(0xFF8E4534), Color(0xFFFFFFFF), Color(0xFFF5DDD7))
    }
    "STONE" -> if (dark) {
        AccentFamily(Color(0xFFB9B2A6), Color(0xFF16130E), Color(0xFF2F2A22))
    } else {
        AccentFamily(Color(0xFF5C5548), Color(0xFFFFFFFF), Color(0xFFE7E1D6))
    }
    else -> if (dark) {
        // The default accent: a soft honey amber, readable on the warm charcoal page.
        AccentFamily(Color(0xFFE6AE68), Color(0xFF1F1506), Color(0xFF3B2C18))
    } else {
        AccentFamily(Color(0xFF8A5209), Color(0xFFFFF8EC), Color(0xFFF2DEBF))
    }
}

internal fun paletteFor(
    accent: String,
    dark: Boolean,
    amoled: Boolean,
    tone: ThemeTone = ThemeTone.WARM
): AllFunPalette {
    val family = accentFamily(accent, dark)
    val base = toneSurfaces(tone, dark, amoled)
    return AllFunPalette(
        isDark = dark,
        bg = base.bg,
        surface1 = base.surface1,
        surface2 = base.surface2,
        surface3 = base.surface3,
        hairline = base.hairline,
        outlineStrong = base.outlineStrong,
        textPrimary = base.textPrimary,
        textSecondary = base.textSecondary,
        textTertiary = base.textTertiary,
        accent = family.accent,
        onAccent = family.onAccent,
        accentContainer = family.container,
        danger = if (dark) Color(0xFFE87F6D) else Color(0xFFB3402F),
        success = if (dark) Color(0xFF8FB573) else Color(0xFF4F6B39),
        markMovies = if (dark) Color(0xFF86A8C4) else Color(0xFF456B8A),
        markBooks = if (dark) Color(0xFFA9B58A) else Color(0xFF5E6B3F),
        markManga = if (dark) Color(0xFFC99A86) else Color(0xFF8A5B45)
    )
}

/** The neutral surfaces for one tone, with AMOLED collapsing them toward true black. */
private data class ToneSurfaces(
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val outlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color
)

private fun toneSurfaces(tone: ThemeTone, dark: Boolean, amoled: Boolean): ToneSurfaces {
    if (dark) {
        // Outside AMOLED the page is a lifted warm charcoal rather than near-black: dark
        // enough to read in bed, soft enough that edges do not cut like black glass. AMOLED
        // keeps a true-black page and only lifts the cards off it.
        return when (tone) {
            ThemeTone.WARM -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF17130E),
                surface1 = if (amoled) Color(0xFF15120E) else Color(0xFF201C16),
                surface2 = if (amoled) Color(0xFF1D1914) else Color(0xFF29241C),
                surface3 = if (amoled) Color(0xFF26211A) else Color(0xFF332D23),
                hairline = if (amoled) Color(0xFF38322A) else Color(0xFF3E372C),
                outlineStrong = if (amoled) Color(0xFF52493C) else Color(0xFF5A5042),
                textPrimary = Color(0xFFF5EFE3),
                textSecondary = Color(0xFFC1B6A5),
                textTertiary = Color(0xFF9A8F7E)
            )
            ThemeTone.SLATE -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF15181C),
                surface1 = if (amoled) Color(0xFF13161A) else Color(0xFF1E2228),
                surface2 = if (amoled) Color(0xFF1B1F25) else Color(0xFF282D34),
                surface3 = if (amoled) Color(0xFF242A31) else Color(0xFF323840),
                hairline = if (amoled) Color(0xFF343B44) else Color(0xFF3D444D),
                outlineStrong = if (amoled) Color(0xFF4D5763) else Color(0xFF57616D),
                textPrimary = Color(0xFFEDF0F5),
                textSecondary = Color(0xFFB6C0CB),
                textTertiary = Color(0xFF909BA7)
            )
            ThemeTone.MIDNIGHT -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF101724),
                surface1 = if (amoled) Color(0xFF101622) else Color(0xFF182133),
                surface2 = if (amoled) Color(0xFF192235) else Color(0xFF202B41),
                surface3 = if (amoled) Color(0xFF222E46) else Color(0xFF28354F),
                hairline = if (amoled) Color(0xFF32415C) else Color(0xFF34435E),
                outlineStrong = if (amoled) Color(0xFF485B7C) else Color(0xFF4C5F81),
                textPrimary = Color(0xFFEAF0FA),
                textSecondary = Color(0xFFB4C1D7),
                textTertiary = Color(0xFF8F9DB7)
            )
            ThemeTone.FOREST -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF111914),
                surface1 = if (amoled) Color(0xFF111813) else Color(0xFF19231C),
                surface2 = if (amoled) Color(0xFF19231C) else Color(0xFF212E26),
                surface3 = if (amoled) Color(0xFF222F27) else Color(0xFF2A3A30),
                hairline = if (amoled) Color(0xFF33473A) else Color(0xFF35483B),
                outlineStrong = if (amoled) Color(0xFF4A6252) else Color(0xFF4D6554),
                textPrimary = Color(0xFFE9F1EA),
                textSecondary = Color(0xFFB4C5B7),
                textTertiary = Color(0xFF90A393)
            )
        }
    }
    return when (tone) {
        ThemeTone.WARM -> ToneSurfaces(
            bg = Color(0xFFF5F0E7),
            surface1 = Color(0xFFFCFAF5),
            surface2 = Color(0xFFEDE6D8),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFDFD6C6),
            outlineStrong = Color(0xFFB3A896),
            textPrimary = Color(0xFF1C1915),
            textSecondary = Color(0xFF57503F),
            textTertiary = Color(0xFF6B6353)
        )
        ThemeTone.SLATE -> ToneSurfaces(
            bg = Color(0xFFF3F5F7),
            surface1 = Color(0xFFF9FAFB),
            surface2 = Color(0xFFEAEEF2),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD5DCE3),
            outlineStrong = Color(0xFFA9B4BF),
            textPrimary = Color(0xFF1A1F24),
            textSecondary = Color(0xFF4E5863),
            textTertiary = Color(0xFF5F6A75)
        )
        ThemeTone.MIDNIGHT -> ToneSurfaces(
            bg = Color(0xFFF1F4F9),
            surface1 = Color(0xFFF8FAFD),
            surface2 = Color(0xFFE8EDF5),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD3DBE8),
            outlineStrong = Color(0xFFA6B2C6),
            textPrimary = Color(0xFF171E2A),
            textSecondary = Color(0xFF4C5668),
            textTertiary = Color(0xFF5C687B)
        )
        ThemeTone.FOREST -> ToneSurfaces(
            bg = Color(0xFFF2F5F1),
            surface1 = Color(0xFFF9FBF7),
            surface2 = Color(0xFFE9EEE6),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD5DED2),
            outlineStrong = Color(0xFFAAB8A6),
            textPrimary = Color(0xFF1A211B),
            textSecondary = Color(0xFF4F5A50),
            textTertiary = Color(0xFF5F6B60)
        )
    }
}

/** Fallback used by previews and by any composable read outside [AllFunTheme]. */
val LocalAllFunPalette = staticCompositionLocalOf {
    paletteFor("AMBER", dark = true, amoled = false, tone = ThemeTone.WARM)
}

/** Shorthand for the semantic palette inside composables. */
object AllFun {
    val colors: AllFunPalette
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalAllFunPalette.current
}
