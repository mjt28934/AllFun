package app.allfun.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.allfun.R

/**
 * Three families, each with one job:
 * - Hanken Grotesk (sans) speaks for the interface: screen titles, section headings and
 *   every control. Its semibold weight gives headings a crisp, confident silhouette.
 * - Newsreader (serif) is kept for long-form reading surfaces (detail heroes and sheets),
 *   where a bookish voice suits the content rather than the chrome.
 * - IBM Plex Mono for technical metadata only: versions, domains, counts, file types.
 */
object AllFunFonts {
    val Serif = FontFamily(
        Font(R.font.newsreader_medium, FontWeight.Medium)
    )
    val Sans = FontFamily(
        Font(R.font.hanken_regular, FontWeight.Normal),
        Font(R.font.hanken_medium, FontWeight.Medium),
        Font(R.font.hanken_semibold, FontWeight.SemiBold)
    )
    val Mono = FontFamily(
        Font(R.font.plex_mono_regular, FontWeight.Normal),
        Font(R.font.plex_mono_medium, FontWeight.Medium)
    )
}

/** Extra styles that do not map cleanly onto a Material role. */
object AllFunType {
    /** Technical metadata: versions, hosts, counts, file types. */
    val mono = TextStyle(
        fontFamily = AllFunFonts.Mono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    )

    /** Small all-caps section headers. Apply `uppercase()` at the call site. */
    val overline = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.6.sp
    )

    /** The tiny label above a screen title: "YOUR SHELF", not a second title. */
    val eyebrow = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 1.6.sp
    )

    /** Nav labels are their own size so they never touch the bar edges. */
    val navLabel = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
}

/**
 * The Material scale, rebuilt around the Aurora Ink voice. Headings are bold, tight sans
 * with slightly negative tracking; body copy stays open at 15 sp so a line of meta stays on
 * one line on a 360 dp screen while still breathing at large font scales.
 */
val AllFunTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (-1.0).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontFamily = AllFunFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
)
