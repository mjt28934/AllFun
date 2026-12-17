package app.allfun.ui.theme

import androidx.compose.material3.Shapes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.allfun.data.settings.CornerStyle

/**
 * Component radii, kept separate from Material's [Shapes] so a cover stays at a poster's
 * radius even when a sheet is at 32 dp. The user's corner-style setting shifts the whole
 * scale. ROUNDED is the soft default: covers and groups round off like paper cards, while
 * buttons and chips are almost capsule-shaped so they read as gentle controls rather than
 * outlined boxes.
 */
data class AllFunRadii(
    val cover: Dp,
    val badge: Dp,
    val chip: Dp,
    val button: Dp,
    val field: Dp,
    val group: Dp,
    val sheet: Dp,
    /** The floating navigation dock. */
    val dock: Dp
)

fun radiiFor(style: CornerStyle): AllFunRadii = when (style) {
    CornerStyle.ROUNDED -> AllFunRadii(14.dp, 8.dp, 16.dp, 20.dp, 18.dp, 24.dp, 32.dp, 32.dp)
    CornerStyle.SOFT -> AllFunRadii(18.dp, 10.dp, 20.dp, 24.dp, 22.dp, 28.dp, 36.dp, 36.dp)
    CornerStyle.SHARP -> AllFunRadii(3.dp, 3.dp, 6.dp, 8.dp, 8.dp, 10.dp, 14.dp, 16.dp)
}

val LocalAllFunRadii = staticCompositionLocalOf { radiiFor(CornerStyle.ROUNDED) }

/** Material shapes for the stock components that still use them. */
fun materialShapesFor(style: CornerStyle): Shapes = when (style) {
    CornerStyle.ROUNDED -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(26.dp),
        extraLarge = RoundedCornerShape(32.dp)
    )
    CornerStyle.SOFT -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(30.dp),
        extraLarge = RoundedCornerShape(36.dp)
    )
    CornerStyle.SHARP -> Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(14.dp)
    )
}
