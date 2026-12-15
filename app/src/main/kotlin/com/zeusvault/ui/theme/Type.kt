package com.zeusvault.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.zeusvault.R

private fun nunito(weight: Int) = Font(
    R.font.nunito,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Nunito, a rounded typeface, in bold weights (variable font bundled in res/font). */
val Nunito = FontFamily(nunito(500), nunito(600), nunito(700), nunito(800))

private fun style(size: Int, weight: Int, lineHeight: Int = (size * 1.3f).toInt()) = TextStyle(
    fontFamily = Nunito,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
)

val ZeusTypography = Typography(
    displayLarge = style(34, 800),
    displayMedium = style(30, 800),
    displaySmall = style(26, 800),
    headlineLarge = style(26, 800),
    headlineMedium = style(22, 800),
    headlineSmall = style(20, 800),
    titleLarge = style(18, 800),
    titleMedium = style(15, 800),
    titleSmall = style(13, 800),
    bodyLarge = style(15, 700),
    bodyMedium = style(13, 700),
    bodySmall = style(12, 700),
    labelLarge = style(14, 800),
    labelMedium = style(12, 800),
    labelSmall = style(11, 700),
)

/** Amounts are always set in tabular figures. */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

val SingleLine = TextOverflow.Ellipsis
