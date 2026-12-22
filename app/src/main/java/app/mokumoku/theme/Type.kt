package app.mokumoku.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.R

@OptIn(ExperimentalTextApi::class)
private fun variable(resource: Int, vararg weights: Int) = FontFamily(
    weights.map {
        Font(
            resId = resource,
            weight = FontWeight(it),
            variationSettings = FontVariation.Settings(FontVariation.weight(it)),
        )
    },
)

val Urbanist = variable(R.font.urbanist, 400, 500, 600, 700, 800)
val AzeretMono = variable(R.font.azeret_mono, 400, 500)

private fun text(size: Int, line: Int, weight: Int, tracking: TextUnit = 0.em) = TextStyle(
    fontFamily = Urbanist,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking,
)

val MokuTypography = Typography(
    displayLarge = text(52, 54, 700, (-0.03).em),
    displayMedium = text(42, 45, 700, (-0.03).em),
    displaySmall = text(34, 38, 700, (-0.025).em),
    headlineLarge = text(30, 34, 700, (-0.02).em),
    headlineMedium = text(26, 30, 700, (-0.02).em),
    headlineSmall = text(22, 27, 700, (-0.015).em),
    titleLarge = text(20, 25, 600, (-0.01).em),
    titleMedium = text(17, 22, 600),
    titleSmall = text(15, 20, 600),
    bodyLarge = text(16, 24, 500),
    bodyMedium = text(15, 22, 500),
    bodySmall = text(13, 18, 500),
    labelLarge = text(15, 20, 600),
    labelMedium = text(13, 17, 600),
    labelSmall = text(12, 16, 600),
)

/** Dates, chapter numbers and other small data. */
val MokuMeta = TextStyle(
    fontFamily = AzeretMono,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.02.em,
)
