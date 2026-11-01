package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Bundled fonts only (all SIL OFL). The app works offline, so nothing is downloaded.
 *
 * Source Serif 4 is a variable font with an optical-size axis: small text gets sturdier shapes, big
 * headings get finer ones. Compose doesn't set that axis from the text size, so each role below
 * picks its own `opsz`.
 */
public object DeskFonts {
    private fun serif(opsz: Float): FontFamily = FontFamily(
        listOf(400, 500, 600, 700).flatMap { weight ->
            listOf(
                Font(
                    R.font.source_serif_4,
                    FontWeight(weight),
                    FontStyle.Normal,
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opsz)),
                ),
                Font(
                    R.font.source_serif_4_italic,
                    FontWeight(weight),
                    FontStyle.Italic,
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opsz)),
                ),
            )
        },
    )

    /** For running text, about 16 to 20 sp. */
    public val ReadingText: FontFamily = serif(opsz = 18f)

    /** For large headings, about 28 sp and up. */
    public val ReadingDisplay: FontFamily = serif(opsz = 40f)

    /** UI text. IBM Plex Sans (variable weight; the width axis stays at normal). */
    public val Ui: FontFamily = FontFamily(
        listOf(400, 500, 600, 700).map { weight ->
            Font(
                R.font.ibm_plex_sans,
                FontWeight(weight),
                FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(100f)),
            )
        },
    )

    /** Kickers and labels such as "ISSUE 5 · THU 29 OCT". */
    public val Label: FontFamily = FontFamily(
        Font(R.font.ibm_plex_sans_condensed_medium, FontWeight.Medium),
        Font(R.font.ibm_plex_sans_condensed_semibold, FontWeight.SemiBold),
    )

    /** arXiv IDs and DOIs. */
    public val Mono: FontFamily = FontFamily(Font(R.font.ibm_plex_mono_regular, FontWeight.Normal))
}

/** Text styles that Material 3's slots don't cover. Read them with `DeskTheme.type`. */
public class DeskTypography(
    /** Body text in the reader, cover screen (18 sp, line height 1.6). */
    public val readingBody: TextStyle,
    /** Body text in the reader, inner screen (19 sp). */
    public val readingBodyInner: TextStyle,
    public val readingHeading: TextStyle,
    public val readingDisplay: TextStyle,
    /** Small caps kicker. Callers pass already-uppercased text. */
    public val kicker: TextStyle,
    public val mono: TextStyle,
)

internal fun deskTypography(): DeskTypography {
    val body = TextStyle(
        fontFamily = DeskFonts.ReadingText,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = (18 * 1.6f).sp,
    )
    return DeskTypography(
        readingBody = body,
        readingBodyInner = body.copy(fontSize = 19.sp, lineHeight = (19 * 1.6f).sp),
        readingHeading = TextStyle(
            fontFamily = DeskFonts.ReadingDisplay,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
        ),
        readingDisplay = TextStyle(
            fontFamily = DeskFonts.ReadingDisplay,
            fontWeight = FontWeight.SemiBold,
            fontSize = 34.sp,
            lineHeight = 40.sp,
        ),
        kicker = TextStyle(
            fontFamily = DeskFonts.Label,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.08.em,
        ),
        mono = TextStyle(
            fontFamily = DeskFonts.Mono,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
    )
}

/** Material 3 slots mapped to our fonts: serif for titles, Plex Sans for interface text. */
internal fun materialTypography(): Typography {
    val ui = DeskFonts.Ui
    return Typography(
        displayLarge = TextStyle(fontFamily = DeskFonts.ReadingDisplay, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 46.sp),
        displayMedium = TextStyle(fontFamily = DeskFonts.ReadingDisplay, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp),
        displaySmall = TextStyle(fontFamily = DeskFonts.ReadingDisplay, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp),
        headlineLarge = TextStyle(fontFamily = DeskFonts.ReadingDisplay, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
        headlineMedium = TextStyle(fontFamily = DeskFonts.ReadingDisplay, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
        headlineSmall = TextStyle(fontFamily = DeskFonts.ReadingText, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp),
        titleLarge = TextStyle(fontFamily = DeskFonts.ReadingText, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = TextStyle(fontFamily = ui, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = TextStyle(fontFamily = ui, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = TextStyle(fontFamily = DeskFonts.Label, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.04.em),
        labelSmall = TextStyle(fontFamily = DeskFonts.Label, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.08.em),
    )
}
