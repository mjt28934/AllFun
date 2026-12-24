package com.lorebox.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Rounder Material You shape scale than the stock Material 3 defaults: cards and dialogs have
 * generous corners, small pieces stay softly rounded.
 */
private val LoreboxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * The app's colour scheme. On Android 12+ this is the wallpaper-derived Material You scheme;
 * older devices get the stock Material 3 baseline in light or dark.
 */
@Composable
fun materialYouScheme(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
}

/** Whether [mode] means the dark look right now; "System" follows the device setting. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.PAPER -> false
    ThemeMode.MIDNIGHT -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/** Material You theme: dynamic colour, stock Material 3 type scale, rounder [LoreboxShapes]. */
@Composable
fun LoreboxTheme(
    mode: ThemeMode = ThemeMode.PAPER,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = materialYouScheme(dark = mode.isDark()),
        typography = Typography(),
        shapes = LoreboxShapes,
        content = content,
    )
}

/** Pins a subtree (the video player, the comic reader overlay) to the dark theme whatever the app theme is. */
@Composable
fun MidnightArea(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = materialYouScheme(dark = true),
        typography = Typography(),
        shapes = LoreboxShapes,
        content = content,
    )
}
