package com.collector.inventory.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

private fun heading(size: Int, lineHeight: Int) = TextStyle(
    fontFamily = Oxanium,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
)

private fun body(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = OpenSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
)

// MINSTREL type scale recalibrated to sp (headings 1.2, body 1.6; labels 1.2).
val CollectorTypography = Typography(
    displayLarge = heading(48, 58),
    displayMedium = heading(36, 43),
    displaySmall = heading(30, 36),
    headlineLarge = heading(30, 36),
    headlineMedium = heading(24, 29),
    headlineSmall = heading(24, 29),
    titleLarge = heading(20, 24),
    titleMedium = body(16, 19, FontWeight.SemiBold),
    titleSmall = body(14, 17, FontWeight.SemiBold),
    bodyLarge = body(16, 26),
    bodyMedium = body(14, 22),
    bodySmall = body(12, 19),
    labelLarge = body(14, 17, FontWeight.Medium),
    labelMedium = body(12, 14, FontWeight.Medium),
    labelSmall = body(12, 14, FontWeight.Medium),
)
