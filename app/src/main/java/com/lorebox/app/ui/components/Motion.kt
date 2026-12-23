package com.lorebox.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Tactile press feedback: the element dips slightly toward the page while held, then springs back.
 * Pass the same [MutableInteractionSource] to the clickable / Surface so it reports presses.
 */
@Composable
fun Modifier.tactileScale(
    source: InteractionSource,
    pressedScale: Float = 0.965f,
): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "tactileScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
