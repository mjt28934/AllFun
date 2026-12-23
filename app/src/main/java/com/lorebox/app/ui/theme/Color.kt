package com.lorebox.app.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * "Reading Room" palette. Two sets of the same roles: warm paper (default) and midnight.
 *
 * The short names below the palette (Ink, Paper, Surface1, Ember…) are the app's original token
 * names and are kept so every screen reads from the active theme. In the paper theme `Ink` is the
 * cream canvas and `Paper` is the dark foreground — read them as "canvas" and "ink text".
 */
@Immutable
data class LoreboxPalette(
    val isLight: Boolean,
    val canvas: Color,
    val canvasSoft: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceHigh: Color,
    val line: Color,
    val lineSoft: Color,
    val text: Color,
    val textDim: Color,
    val muted: Color,
    val mutedDim: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentWash: Color,
    val gold: Color,
    val goldWash: Color,
    val tide: Color,
    val tideWash: Color,
    val lavender: Color,
    val error: Color,
)

val PaperPalette = LoreboxPalette(
    isLight = true,
    canvas = Color(0xFFF3EEE4),
    canvasSoft = Color(0xFFECE6D9),
    surface = Color(0xFFFBF8F2),
    surfaceRaised = Color(0xFFEDE7DA),
    surfaceHigh = Color(0xFFE3DBC9),
    line = Color(0xFFD8CFBC),
    lineSoft = Color(0xFFE5DECD),
    text = Color(0xFF1E1B16),
    textDim = Color(0xFF3B362E),
    muted = Color(0xFF6A6459),
    mutedDim = Color(0xFF9A9384),
    accent = Color(0xFFB33A22),
    accentSoft = Color(0xFFD98A73),
    accentWash = Color(0xFFF1DDD2),
    gold = Color(0xFF86590F),
    goldWash = Color(0xFFF0E4C8),
    tide = Color(0xFF19685F),
    tideWash = Color(0xFFD6E9E4),
    lavender = Color(0xFF5B4B9E),
    error = Color(0xFFB3261E),
)

val MidnightPalette = LoreboxPalette(
    isLight = false,
    canvas = Color(0xFF0C0D11),
    canvasSoft = Color(0xFF111318),
    surface = Color(0xFF16181E),
    surfaceRaised = Color(0xFF1E2129),
    surfaceHigh = Color(0xFF282C36),
    line = Color(0xFF2B303A),
    lineSoft = Color(0xFF1D2027),
    text = Color(0xFFF3EEE4),
    textDim = Color(0xFFD5CFC3),
    muted = Color(0xFF9AA1AC),
    mutedDim = Color(0xFF6E7580),
    accent = Color(0xFFFF6E4C),
    accentSoft = Color(0xFFFFB6A2),
    accentWash = Color(0xFF3A1D15),
    gold = Color(0xFFE8B667),
    goldWash = Color(0xFF3B2D14),
    tide = Color(0xFF63D6C6),
    tideWash = Color(0xFF10332F),
    lavender = Color(0xFFB79CFF),
    error = Color(0xFFFF8A80),
)

enum class ThemeMode(val label: String) {
    PAPER("Paper"),
    MIDNIGHT("Midnight");

    fun toggled(): ThemeMode = if (this == PAPER) MIDNIGHT else PAPER
}

val LocalLoreboxPalette = staticCompositionLocalOf { PaperPalette }

/** Remembers the chosen theme mode between launches. Lives in the app's private preferences. */
object ThemePrefs {
    private const val FILE = "lorebox_ui"
    private const val KEY = "theme_mode"

    fun load(context: Context): ThemeMode {
        val name = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        return ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.PAPER
    }

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }
}

// ---- Legacy token names, backed by the active palette --------------------------------

/** The page behind everything. Cream in Paper, near-black in Midnight. */
val Ink: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.canvas
val InkSoft: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.canvasSoft
val Surface1: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.surface
val Surface2: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.surfaceRaised
val Surface3: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.surfaceHigh
val Line: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.line
val LineSoft: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.lineSoft

/** Primary text colour. */
val Paper: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.text
val PaperDim: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.textDim
val Muted: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.muted
val MutedDim: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.mutedDim

/** Cinnabar accent for comics and primary actions. */
val Ember: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.accent
val EmberSoft: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.accentSoft
val Gold: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.gold
val Tide: Color @Composable @ReadOnlyComposable get() = LocalLoreboxPalette.current.tide

/** Fixed dark ink used on top of accent / gold / tide fills, in both themes. */
val OnAccent: Color = Color(0xFF12100D)
val OnAccentPaper: Color = Color(0xFFFBF6ED)

/** Text/icon colour for accent, gold or tide fills in the active theme. */
val AccentInk: Color @Composable @ReadOnlyComposable
    get() = if (LocalLoreboxPalette.current.isLight) OnAccentPaper else OnAccent

val CoverPalettePairs: List<Pair<Color, Color>> = listOf(
    Color(0xFFF3D7A6) to Color(0xFFE0A24B),
    Color(0xFFF5B3A2) to Color(0xFFE5654C),
    Color(0xFFABE3DC) to Color(0xFF4BAFA6),
    Color(0xFFD8CDF0) to Color(0xFF9382C9),
    Color(0xFFCDDBA9) to Color(0xFF8BA35A),
    Color(0xFFB8D3F1) to Color(0xFF5A8CC8),
)

val CoverInkPairs: List<Color> = listOf(
    Color(0xFF2A1D08),
    Color(0xFF2D0E08),
    Color(0xFF062420),
    Color(0xFF1B1234),
    Color(0xFF151F08),
    Color(0xFF09192E),
)
