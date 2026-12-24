package com.lorebox.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** Light ("Paper") or dark ("Midnight") appearance. On first launch it follows the system setting. */
enum class ThemeMode(val label: String) {
    PAPER("Paper"),
    MIDNIGHT("Midnight");

    fun toggled(): ThemeMode = if (this == PAPER) MIDNIGHT else PAPER
}

/** Remembers the chosen appearance between launches. Lives in the app's private preferences. */
object ThemePrefs {
    private const val FILE = "lorebox_ui"
    private const val KEY = "theme_mode"

    fun load(context: Context): ThemeMode {
        val name = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        if (name != null) return ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.PAPER
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) ThemeMode.MIDNIGHT else ThemeMode.PAPER
    }

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }
}

// ---- Short token names, backed by the active Material 3 colour scheme ----------------------
// Screens read their colours through these names; each one is a Material You role, so they follow
// the wallpaper palette on Android 12+ and the baseline Material 3 palette below that.

/** The page behind everything (`surface`). */
val Ink: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface
val InkSoft: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow
val Surface1: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow
val Surface2: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh
val Surface3: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.inverseSurface
val Line: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant
val LineSoft: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant

/** Primary text colour (`onSurface`). */
val Paper: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val PaperDim: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val Muted: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Accent roles: primary for actions, tertiary and secondary for the other two media kinds. */
val Ember: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
val Gold: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
val Tide: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary

/** Text/icon colour that sits on top of a primary fill. */
val AccentInk: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimary

/** Fixed dark ink used on top of accent fills inside the always-dark video overlay. */
val OnAccent: Color = Color(0xFF12100D)

/** Soft artwork gradients for placeholder covers (cover art, not UI chrome). */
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
