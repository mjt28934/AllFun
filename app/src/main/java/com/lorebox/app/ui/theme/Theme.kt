package com.lorebox.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

/** Tighter, more editorial corners than a stock Material app: covers 10dp, cards 14dp, sheets 22dp. */
private val LoreboxShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun schemeFor(p: LoreboxPalette) = if (p.isLight) {
    lightColorScheme(
        primary = p.accent,
        onPrimary = OnAccentPaper,
        primaryContainer = p.accentWash,
        onPrimaryContainer = p.text,
        secondary = p.tide,
        onSecondary = OnAccentPaper,
        secondaryContainer = p.tideWash,
        onSecondaryContainer = p.text,
        tertiary = p.gold,
        onTertiary = OnAccentPaper,
        tertiaryContainer = p.goldWash,
        onTertiaryContainer = p.text,
        background = p.canvas,
        onBackground = p.text,
        surface = p.canvas,
        onSurface = p.text,
        surfaceVariant = p.surfaceRaised,
        onSurfaceVariant = p.textDim,
        outline = p.line,
        outlineVariant = p.lineSoft,
        error = p.error,
        onError = OnAccentPaper,
        surfaceContainerLowest = p.surface,
        surfaceContainerLow = p.canvasSoft,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.surfaceHigh,
    )
} else {
    darkColorScheme(
        primary = p.accent,
        onPrimary = OnAccent,
        primaryContainer = p.accentWash,
        onPrimaryContainer = p.text,
        secondary = p.tide,
        onSecondary = OnAccent,
        secondaryContainer = p.tideWash,
        onSecondaryContainer = p.text,
        tertiary = p.gold,
        onTertiary = OnAccent,
        tertiaryContainer = p.goldWash,
        onTertiaryContainer = p.text,
        background = p.canvas,
        onBackground = p.text,
        surface = p.canvas,
        onSurface = p.text,
        surfaceVariant = p.surfaceRaised,
        onSurfaceVariant = p.textDim,
        outline = p.line,
        outlineVariant = p.lineSoft,
        error = p.error,
        onError = OnAccent,
        surfaceContainerLowest = p.canvas,
        surfaceContainerLow = p.canvasSoft,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.surfaceHigh,
    )
}

@Composable
fun LoreboxTheme(
    mode: ThemeMode = ThemeMode.PAPER,
    content: @Composable () -> Unit,
) {
    val palette = if (mode == ThemeMode.PAPER) PaperPalette else MidnightPalette
    CompositionLocalProvider(LocalLoreboxPalette provides palette) {
        MaterialTheme(
            colorScheme = schemeFor(palette),
            typography = LoreboxTypography,
            shapes = LoreboxShapes,
            content = content,
        )
    }
}

/** Pins a subtree (the video player, the comic reader overlay) to the dark theme whatever the app theme is. */
@Composable
fun MidnightArea(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLoreboxPalette provides MidnightPalette, content = content)
}
