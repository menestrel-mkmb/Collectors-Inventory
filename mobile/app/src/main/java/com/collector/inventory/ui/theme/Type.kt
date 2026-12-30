package com.collector.inventory.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.collector.inventory.R

private val Oxanium = FontFamily(
    Font(R.font.oxanium_600, FontWeight.SemiBold),
    Font(R.font.oxanium_700, FontWeight.Bold),
)

private val OpenSans = FontFamily(
    Font(R.font.open_sans_400, FontWeight.Normal),
    Font(R.font.open_sans_500, FontWeight.Medium),
    Font(R.font.open_sans_600, FontWeight.SemiBold),
)

private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)
private val CenteredLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

// MINSTREL scale recalibrated to Android font metrics (Oxanium 1.25em, Open Sans 1.36em):
// line heights >= natural height so labels/buttons center without clipping; body uses 1.6.
private fun heading(size: Int, lineHeight: Int) = TextStyle(
    fontFamily = Oxanium,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
    platformStyle = NoFontPadding,
    lineHeightStyle = CenteredLineHeight,
)

private fun body(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = OpenSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
    platformStyle = NoFontPadding,
    lineHeightStyle = CenteredLineHeight,
)

val CollectorTypography = Typography(
    displayLarge = heading(48, 60),
    displayMedium = heading(36, 45),
    displaySmall = heading(30, 38),
    headlineLarge = heading(30, 38),
    headlineMedium = heading(24, 30),
    headlineSmall = heading(24, 30),
    titleLarge = heading(20, 26),
    titleMedium = body(16, 22, FontWeight.SemiBold),
    titleSmall = body(14, 20, FontWeight.SemiBold),
    bodyLarge = body(16, 26),
    bodyMedium = body(14, 22),
    bodySmall = body(12, 19),
    labelLarge = body(14, 20, FontWeight.Medium),
    labelMedium = body(12, 17, FontWeight.Medium),
    labelSmall = body(12, 17, FontWeight.Medium),
)
