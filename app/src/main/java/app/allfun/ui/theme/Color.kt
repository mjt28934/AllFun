package app.allfun.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.allfun.data.settings.ThemeTone

/**
 * The "Aurora Ink" palette.
 *
 * These are semantic roles, not shades: a screen asks for `hairline` or `textSecondary` and
 * gets the right value for the current theme. Material roles are derived from them in
 * [Theme.kt] so stock components inherit the same colours.
 *
 * Compared with the earlier paper palette, dark pages sit lower and the cards lift off them
 * in bigger steps, so a list of covers reads as artwork floating on ink rather than print on
 * cream. Accents are brighter and more saturated in the dark, deeper and richer in the
 * light, so the same hue still carries the eye in both themes.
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
) {
    /** The accent at a chosen alpha, for the soft washes behind headers and controls. */
    fun glow(alpha: Float = 0.18f): Color = accent.copy(alpha = alpha)
}

/** A vivid, single-hue accent family. Amber is the default; the rest stay in the same key. */
internal data class AccentFamily(
    val accent: Color,
    val onAccent: Color,
    val container: Color
)

internal fun accentFamily(name: String, dark: Boolean): AccentFamily = when (name) {
    "OCEAN" -> if (dark) {
        AccentFamily(Color(0xFF6FB8FF), Color(0xFF03182E), Color(0xFF12304F))
    } else {
        AccentFamily(Color(0xFF1F5C99), Color(0xFFFFFFFF), Color(0xFFD5E8FA))
    }
    "TEAL" -> if (dark) {
        AccentFamily(Color(0xFF5FE0D0), Color(0xFF00201C), Color(0xFF0C3A35))
    } else {
        AccentFamily(Color(0xFF0F6B60), Color(0xFFFFFFFF), Color(0xFFCDEFEA))
    }
    "EMERALD" -> if (dark) {
        AccentFamily(Color(0xFF7FE0A0), Color(0xFF00210F), Color(0xFF0F3A22))
    } else {
        AccentFamily(Color(0xFF1F6E3D), Color(0xFFFFFFFF), Color(0xFFD3F0DE))
    }
    "LIME" -> if (dark) {
        AccentFamily(Color(0xFFC8E86A), Color(0xFF151E00), Color(0xFF2E3908))
    } else {
        AccentFamily(Color(0xFF4F6400), Color(0xFFFFFFFF), Color(0xFFE6F2BE))
    }
    "CYAN" -> if (dark) {
        AccentFamily(Color(0xFF63D8FF), Color(0xFF001B26), Color(0xFF0B3445))
    } else {
        AccentFamily(Color(0xFF006E96), Color(0xFFFFFFFF), Color(0xFFCDEFFA))
    }
    "INDIGO" -> if (dark) {
        AccentFamily(Color(0xFF94A6FF), Color(0xFF060B45), Color(0xFF1E2866))
    } else {
        AccentFamily(Color(0xFF3448C4), Color(0xFFFFFFFF), Color(0xFFDCE2FF))
    }
    "VIOLET" -> if (dark) {
        AccentFamily(Color(0xFFC2A8FF), Color(0xFF1A0B3D), Color(0xFF32225E))
    } else {
        AccentFamily(Color(0xFF5A34C9), Color(0xFFFFFFFF), Color(0xFFE8DEFC))
    }
    "ROSE" -> if (dark) {
        AccentFamily(Color(0xFFFF9EC2), Color(0xFF330B1C), Color(0xFF4A1930))
    } else {
        AccentFamily(Color(0xFFB0245A), Color(0xFFFFFFFF), Color(0xFFFAD9E6))
    }
    "CORAL" -> if (dark) {
        AccentFamily(Color(0xFFFF977A), Color(0xFF330D00), Color(0xFF4A1D10))
    } else {
        AccentFamily(Color(0xFFB23A1F), Color(0xFFFFFFFF), Color(0xFFFBDCD3))
    }
    "STONE" -> if (dark) {
        AccentFamily(Color(0xFFD6CFC2), Color(0xFF1A1712), Color(0xFF34302A))
    } else {
        AccentFamily(Color(0xFF5C5548), Color(0xFFFFFFFF), Color(0xFFE7E1D6))
    }
    else -> if (dark) {
        // The default accent: a bright tangerine gold, readable on the deep warm ink page.
        AccentFamily(Color(0xFFFFB454), Color(0xFF1F1300), Color(0xFF3D2708))
    } else {
        AccentFamily(Color(0xFF9A4A00), Color(0xFFFFFFFF), Color(0xFFFFE2C2))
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
        danger = if (dark) Color(0xFFE87F6D) else Color(0xFFBF2F24),
        success = if (dark) Color(0xFF7FD68C) else Color(0xFF2E7D45),
        markMovies = if (dark) Color(0xFF7FB4FF) else Color(0xFF2F63C8),
        markBooks = if (dark) Color(0xFFFFC66B) else Color(0xFF8A6410),
        markManga = if (dark) Color(0xFFFF9A85) else Color(0xFFB04A32)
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

/**
 * A single colour that stands for a base tone in a swatch: the lifted card tone, so the four
 * choices (warm paper, cool slate, deep midnight, forest) are visibly different from one
 * another in both themes. AMOLED is ignored here on purpose - a true-black dot would tell
 * the four tones apart not at all.
 */
internal fun toneSwatch(tone: ThemeTone, dark: Boolean): Color =
    toneSurfaces(tone, dark, amoled = false).surface2

private fun toneSurfaces(tone: ThemeTone, dark: Boolean, amoled: Boolean): ToneSurfaces {
    if (dark) {
        // Outside AMOLED the page is a deep tinted ink rather than near-black: dark enough
        // to read in bed, rich enough that the lifted cards and accent glow read as layers.
        // AMOLED keeps a true-black page and only lifts the cards off it.
        return when (tone) {
            ThemeTone.WARM -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF13100D),
                surface1 = if (amoled) Color(0xFF14110D) else Color(0xFF1C1813),
                surface2 = if (amoled) Color(0xFF1C1813) else Color(0xFF26211A),
                surface3 = if (amoled) Color(0xFF25201A) else Color(0xFF322B22),
                hairline = if (amoled) Color(0xFF3A3329) else Color(0xFF40382C),
                outlineStrong = if (amoled) Color(0xFF584E40) else Color(0xFF5F5343),
                textPrimary = Color(0xFFF7F1E6),
                textSecondary = Color(0xFFCBBFAE),
                textTertiary = Color(0xFFA09583)
            )
            ThemeTone.SLATE -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF0F1216),
                surface1 = if (amoled) Color(0xFF101418) else Color(0xFF171B21),
                surface2 = if (amoled) Color(0xFF181D23) else Color(0xFF20252D),
                surface3 = if (amoled) Color(0xFF20262E) else Color(0xFF2A3039),
                hairline = if (amoled) Color(0xFF323A44) else Color(0xFF37404B),
                outlineStrong = if (amoled) Color(0xFF4C5765) else Color(0xFF546070),
                textPrimary = Color(0xFFF0F3F8),
                textSecondary = Color(0xFFB9C3D0),
                textTertiary = Color(0xFF93A0AE)
            )
            ThemeTone.MIDNIGHT -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF0C0F1C),
                surface1 = if (amoled) Color(0xFF0D1120) else Color(0xFF131829),
                surface2 = if (amoled) Color(0xFF141A2D) else Color(0xFF1A2138),
                surface3 = if (amoled) Color(0xFF1C243C) else Color(0xFF232C48),
                hairline = if (amoled) Color(0xFF2E3858) else Color(0xFF303B5C),
                outlineStrong = if (amoled) Color(0xFF44537E) else Color(0xFF46557F),
                textPrimary = Color(0xFFF1F2FC),
                textSecondary = Color(0xFFBEC4DE),
                textTertiary = Color(0xFF969EBC)
            )
            ThemeTone.FOREST -> ToneSurfaces(
                bg = if (amoled) Color(0xFF000000) else Color(0xFF0C1510),
                surface1 = if (amoled) Color(0xFF0D1712) else Color(0xFF13201A),
                surface2 = if (amoled) Color(0xFF14231B) else Color(0xFF1A2B23),
                surface3 = if (amoled) Color(0xFF1B2D24) else Color(0xFF22372D),
                hairline = if (amoled) Color(0xFF2A3F33) else Color(0xFF30473A),
                outlineStrong = if (amoled) Color(0xFF425C4C) else Color(0xFF4A6656),
                textPrimary = Color(0xFFEDF5EF),
                textSecondary = Color(0xFFB5C9BA),
                textTertiary = Color(0xFF90A898)
            )
        }
    }
    return when (tone) {
        ThemeTone.WARM -> ToneSurfaces(
            bg = Color(0xFFF6F1E8),
            surface1 = Color(0xFFFFFCF7),
            surface2 = Color(0xFFECE4D5),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFDCD2C0),
            outlineStrong = Color(0xFFB0A490),
            textPrimary = Color(0xFF191612),
            textSecondary = Color(0xFF544C3D),
            textTertiary = Color(0xFF6A6253)
        )
        ThemeTone.SLATE -> ToneSurfaces(
            bg = Color(0xFFF2F5F8),
            surface1 = Color(0xFFFAFCFD),
            surface2 = Color(0xFFE8EEF3),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD2DAE2),
            outlineStrong = Color(0xFFA3AFBC),
            textPrimary = Color(0xFF141A20),
            textSecondary = Color(0xFF48535F),
            textTertiary = Color(0xFF5C6874)
        )
        ThemeTone.MIDNIGHT -> ToneSurfaces(
            bg = Color(0xFFF0F3FB),
            surface1 = Color(0xFFF9FAFE),
            surface2 = Color(0xFFE6EBF7),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD0D8EC),
            outlineStrong = Color(0xFF9FAAC9),
            textPrimary = Color(0xFF111527),
            textSecondary = Color(0xFF474F70),
            textTertiary = Color(0xFF5B6486)
        )
        ThemeTone.FOREST -> ToneSurfaces(
            bg = Color(0xFFF0F5F0),
            surface1 = Color(0xFFF9FCF8),
            surface2 = Color(0xFFE6EEE7),
            surface3 = Color(0xFFFFFFFF),
            hairline = Color(0xFFD0DCD1),
            outlineStrong = Color(0xFFA2B3A4),
            textPrimary = Color(0xFF111A13),
            textSecondary = Color(0xFF475549),
            textTertiary = Color(0xFF59685B)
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
