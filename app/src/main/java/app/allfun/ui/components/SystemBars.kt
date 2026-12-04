package app.allfun.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Keeps the clock, battery and gesture pill legible against the app's own background.
 *
 * [androidx.activity.enableEdgeToEdge] picks the icon tint from the *system* light/dark
 * setting, but AllFun's theme can be the opposite of it (a dark app on a light phone, or the
 * reverse). That left black clock digits on the warm page-black everywhere. This reads the
 * palette instead, so the choice follows what is actually drawn, and it re-runs whenever the
 * theme does.
 */
@Composable
fun SystemBarAppearance(darkBackground: Boolean) {
    val view = LocalView.current
    val window = view.context.findActivity()?.window ?: return
    LaunchedEffect(window, view, darkBackground) {
        val controller = WindowCompat.getInsetsController(window, view)
        // Light icons on a dark background and dark icons on a light one.
        controller.isAppearanceLightStatusBars = !darkBackground
        controller.isAppearanceLightNavigationBars = !darkBackground
    }
}
