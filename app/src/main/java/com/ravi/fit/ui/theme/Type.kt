package com.ravi.fit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Font size for large hero workout numbers and milestone readouts. */
private val DisplaySmallFontSize = 34.sp

/** Line height for large hero workout numbers. */
private val DisplaySmallLineHeight = 40.sp

/** Font size for primary screen headers. */
private val HeadlineMediumFontSize = 26.sp

/** Line height for primary screen headers. */
private val HeadlineMediumLineHeight = 32.sp

/** Font size for compact section headers and BPM band callouts. */
private val HeadlineSmallFontSize = 22.sp

/** Line height for compact section headers. */
private val HeadlineSmallLineHeight = 28.sp

/** Font size for prominent card titles. */
private val TitleLargeFontSize = 20.sp

/** Line height for prominent card titles. */
private val TitleLargeLineHeight = 26.sp

/** Font size for sub-card headings and control labels. */
private val TitleMediumFontSize = 16.sp

/** Line height for sub-card headings and control labels. */
private val TitleMediumLineHeight = 22.sp

/** Letter spacing for medium titles. */
private val TitleMediumLetterSpacing = 0.15.sp

/** Font size for compact metadata headers. */
private val TitleSmallFontSize = 14.sp

/** Line height for compact metadata headers. */
private val TitleSmallLineHeight = 20.sp

/** Letter spacing for small titles. */
private val TitleSmallLetterSpacing = 0.1.sp

/** Font size for primary body copy. */
private val BodyLargeFontSize = 16.sp

/** Line height for primary body copy. */
private val BodyLargeLineHeight = 24.sp

/** Letter spacing for primary body copy. */
private val BodyLargeLetterSpacing = 0.25.sp

/** Font size for secondary descriptions and movement summaries. */
private val BodyMediumFontSize = 14.sp

/** Line height for secondary descriptions and movement summaries. */
private val BodyMediumLineHeight = 20.sp

/** Letter spacing for secondary descriptions. */
private val BodyMediumLetterSpacing = 0.2.sp

/** Font size for helper captions and checklist footnotes. */
private val BodySmallFontSize = 12.sp

/** Line height for helper captions and checklist footnotes. */
private val BodySmallLineHeight = 17.sp

/** Letter spacing for helper captions. */
private val BodySmallLetterSpacing = 0.3.sp

/** Font size for interactive button and pill labels. */
private val LabelLargeFontSize = 14.sp

/** Line height for interactive button and pill labels. */
private val LabelLargeLineHeight = 20.sp

/** Letter spacing for interactive button labels. */
private val LabelLargeLetterSpacing = 0.1.sp

/** Font size for navigation bar labels and compact badges. */
private val LabelMediumFontSize = 12.sp

/** Line height for navigation bar labels and compact badges. */
private val LabelMediumLineHeight = 16.sp

/** Letter spacing for navigation bar labels. */
private val LabelMediumLetterSpacing = 0.4.sp

/** Font size for compact pill badges and metadata tags. */
private val LabelSmallFontSize = 11.sp

/** Line height for compact pill badges and metadata tags. */
private val LabelSmallLineHeight = 16.sp

/** Letter spacing for compact pill badges. */
private val LabelSmallLetterSpacing = 0.5.sp

/**
 * Athletic Material 3 typography scale tuned for glanceable BPM bands, workout cards,
 * and zero clipping on Pixel phone screens.
 */
val FitTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = DisplaySmallFontSize,
        lineHeight = DisplaySmallLineHeight,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = HeadlineMediumFontSize,
        lineHeight = HeadlineMediumLineHeight,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = HeadlineSmallFontSize,
        lineHeight = HeadlineSmallLineHeight,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = TitleLargeFontSize,
        lineHeight = TitleLargeLineHeight,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = TitleMediumFontSize,
        lineHeight = TitleMediumLineHeight,
        letterSpacing = TitleMediumLetterSpacing,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = TitleSmallFontSize,
        lineHeight = TitleSmallLineHeight,
        letterSpacing = TitleSmallLetterSpacing,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = BodyLargeFontSize,
        lineHeight = BodyLargeLineHeight,
        letterSpacing = BodyLargeLetterSpacing,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = BodyMediumFontSize,
        lineHeight = BodyMediumLineHeight,
        letterSpacing = BodyMediumLetterSpacing,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = BodySmallFontSize,
        lineHeight = BodySmallLineHeight,
        letterSpacing = BodySmallLetterSpacing,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = LabelLargeFontSize,
        lineHeight = LabelLargeLineHeight,
        letterSpacing = LabelLargeLetterSpacing,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = LabelMediumFontSize,
        lineHeight = LabelMediumLineHeight,
        letterSpacing = LabelMediumLetterSpacing,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = LabelSmallFontSize,
        lineHeight = LabelSmallLineHeight,
        letterSpacing = LabelSmallLetterSpacing,
    ),
)
