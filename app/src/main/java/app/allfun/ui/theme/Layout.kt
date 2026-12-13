package app.allfun.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much bottom room a scrolling screen must leave for the floating dock.
 *
 * The dock is drawn over the page instead of beside it, so a list runs to the bottom of the
 * screen and passes underneath the dock rather than stopping at a solid band. The value is
 * the dock's own height plus the navigation-bar inset plus a little breathing room: enough
 * that the last row can be scrolled clear of the dock, and nothing is trapped behind it.
 */
val LocalDockInset = compositionLocalOf { 0.dp }

/** The dock's visible height, excluding the navigation-bar inset and the gap around it. */
val DockHeight = 76.dp
