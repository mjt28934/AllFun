package app.allfun.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Counts how many full-screen destinations are currently asking for the bars to be gone.
 * Navigation Compose keeps the outgoing screen composed during its transition, so a plain
 * show-on-dispose would flash the status bar on the way from one reader to another.
 */
private object ImmersiveHold {
    var count: Int = 0
}

/**
 * Hides the status and navigation bars while a player or reader is on screen, exactly the
 * way a printed page or a cinema frame should fill the display. A swipe from an edge brings
 * the bars back for a moment (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`) and they leave again
 * on their own. Disposing restores them for the rest of the app.
 */
@Composable
fun ImmersiveMode() {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }
    DisposableEffect(window, view) {
        val host = window
        if (host == null) {
            return@DisposableEffect onDispose { }
        }
        val controller = WindowCompat.getInsetsController(host, view)
        val previousBehavior = controller.systemBarsBehavior
        ImmersiveHold.count++
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            ImmersiveHold.count = (ImmersiveHold.count - 1).coerceAtLeast(0)
            controller.systemBarsBehavior = previousBehavior
            if (ImmersiveHold.count == 0) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

/**
 * The activity behind any context, so window-level decoration can be changed from inside a
 * composition. Returns null in previews and tests, where there is no window to touch.
 */
internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
