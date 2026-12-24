package com.lorebox.app.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/**
 * Material 3 motion tokens: the easing curves, durations and reusable screen transitions the
 * app shares so every movement has the same weight and timing.
 */
object Motion {
    // Easing curves from the Material 3 motion system.
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val StandardDecelerate: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)
    val StandardAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    // Duration tokens in milliseconds.
    const val Short1 = 50
    const val Short2 = 100
    const val Short3 = 150
    const val Short4 = 200
    const val Medium1 = 250
    const val Medium2 = 300
    const val Medium3 = 350
    const val Medium4 = 400

    // Fade through: the outgoing screen fades quickly, then the incoming one fades in while
    // growing slightly from 92% to full size.
    const val FadeThroughOut = 90
    const val FadeThroughIn = 210
    const val FadeThroughScale = 0.92f

    // Shared axis X: how far a page travels while crossfading (a twelfth of the screen).
    const val SharedAxisFraction = 12

    /** Enter for top-level destinations: fade in after the old screen has faded out. */
    val fadeThroughEnter: EnterTransition
        get() = fadeIn(
            tween(
                durationMillis = FadeThroughIn,
                delayMillis = FadeThroughOut,
                easing = EmphasizedDecelerate,
            ),
        ) + scaleIn(
            animationSpec = tween(
                durationMillis = FadeThroughIn,
                delayMillis = FadeThroughOut,
                easing = EmphasizedDecelerate,
            ),
            initialScale = FadeThroughScale,
        )

    /** Exit for top-level destinations: a quick fade out. */
    val fadeThroughExit: ExitTransition
        get() = fadeOut(tween(durationMillis = FadeThroughOut, easing = Standard))

    /** Fade-through as an [androidx.compose.animation.AnimatedContent] transition. */
    fun fadeThrough(): ContentTransform = fadeThroughEnter togetherWith fadeThroughExit

    /** Fade-through that snaps its height instead of growing it, for content inside a list. */
    fun fadeThroughSnapSize(): ContentTransform = ContentTransform(
        targetContentEnter = fadeThroughEnter,
        initialContentExit = fadeThroughExit,
        targetContentZIndex = 0f,
        sizeTransform = SizeTransform(clip = true, sizeAnimationSpec = { _, _ -> snap() }),
    )

    /** Enter for a pushed page (forward = true) or a revealed page when popping back. */
    fun sharedAxisXIn(forward: Boolean): EnterTransition {
        val direction = if (forward) 1 else -1
        return slideInHorizontally(
            animationSpec = tween(durationMillis = Medium2, easing = EmphasizedDecelerate),
        ) { direction * (it / SharedAxisFraction) } + fadeIn(
            tween(durationMillis = Short4, delayMillis = Short2, easing = StandardDecelerate),
        )
    }

    /** Exit for the page being covered when pushing (forward = true) or popped away from. */
    fun sharedAxisXOut(forward: Boolean): ExitTransition {
        val direction = if (forward) 1 else -1
        return slideOutHorizontally(
            animationSpec = tween(durationMillis = Medium2, easing = EmphasizedAccelerate),
        ) { -direction * (it / SharedAxisFraction) } + fadeOut(
            tween(durationMillis = Short3, easing = StandardAccelerate),
        )
    }
}
