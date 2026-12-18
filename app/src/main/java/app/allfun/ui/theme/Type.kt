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
 * - Newsreader (serif) is the editorial voice: screen titles, sheet headings and other
 *   display moments, the way a printed contents page carries its sections. Its warm,
 *   slightly literary shapes are what keep the app from reading like a stock component kit.
 *   The italic cut is the aside voice - notes, blurbs and standfirsts that sit beside the
 *   main text the way an italic caption sits under a plate in a printed book.
 * - Hanken Grotesk (sans) is the working voice: body copy, controls, labels and list rows.
 * - IBM Plex Mono for technical metadata only: versions, domains, counts, file types.
 */
object AllFunFonts {
    val Serif = FontFamily(
        Font(R.font.newsreader_medium, FontWeight.Medium)
    )
    val SerifItalic = FontFamily(
        Font(R.font.newsreader_italic_medium, FontWeight.Medium)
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

    /**
     * The editorial aside: a short note in serif italic that sits beside the main copy -
     * a welcome standfirst, the explanation under a setting, a dialog's blurb. Kept at body
     * size so it reads as a quieter voice, not a second heading.
     */
    val aside = TextStyle(
        fontFamily = AllFunFonts.SerifItalic,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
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
 * The Material scale, rebuilt around the Margin Notes voice. Display and heading roles are
 * set in Newsreader at a measured medium weight with slightly loose tracking (serifs want
 * air, not the tight negative tracking a grotesk takes); titles in lists and controls stay
 * sans, and body copy stays open at 15 sp so a line of meta fits a 360 dp screen while still
 * breathing at large font scales.
 */
val AllFunTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = AllFunFonts.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 39.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = AllFunFonts.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 30.sp,
        lineHeight = 37.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = AllFunFonts.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = AllFunFonts.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp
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
