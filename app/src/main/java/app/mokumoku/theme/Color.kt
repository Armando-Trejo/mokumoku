package app.mokumoku.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.mokumoku.core.MokuMode
import app.mokumoku.core.MokuPaper

private val Ink = Color(0xFF0A0A0A)
private val Charcoal = Color(0xFF1A1A1A)
private val Paper = Color(0xFFFAF9F6)

fun mokuColorScheme(mode: MokuMode, warmth: Int): ColorScheme = when (mode) {
    MokuMode.OLED -> oledScheme()
    MokuMode.PAPER -> inkScheme(paper = Paper, ink = Ink)
    MokuMode.KINDLE -> inkScheme(paper = Color(MokuPaper.paperArgb(warmth)), ink = Charcoal)
}

private fun oledScheme(): ColorScheme {
    val soft = Color(0xFFB0B0B0)
    return darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        primaryContainer = Color.White,
        onPrimaryContainer = Color.Black,
        inversePrimary = Color.Black,
        secondary = Color.White,
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF242424),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFFD6D6D6),
        onTertiary = Color.Black,
        tertiaryContainer = Color(0xFF242424),
        onTertiaryContainer = Color.White,
        background = Color.Black,
        onBackground = Color.White,
        surface = Color.Black,
        onSurface = Color.White,
        surfaceVariant = Color(0xFF161616),
        onSurfaceVariant = soft,
        surfaceTint = Color.White,
        inverseSurface = Color.White,
        inverseOnSurface = Color.Black,
        error = Color(0xFFFFB4AB),
        onError = Color.Black,
        errorContainer = Color(0xFF3A1512),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF6A6A6A),
        outlineVariant = Color(0xFF2B2B2B),
        scrim = Color.Black,
        surfaceBright = Color(0xFF1C1C1C),
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0D0D0D),
        surfaceContainer = Color(0xFF0D0D0D),
        surfaceContainerHigh = Color(0xFF141414),
        surfaceContainerHighest = Color(0xFF1C1C1C),
    )
}

private fun inkScheme(paper: Color, ink: Color): ColorScheme {
    fun tone(amount: Float) = lerp(paper, ink, amount)
    return lightColorScheme(
        primary = ink,
        onPrimary = paper,
        primaryContainer = ink,
        onPrimaryContainer = paper,
        inversePrimary = paper,
        secondary = ink,
        onSecondary = paper,
        secondaryContainer = tone(0.10f),
        onSecondaryContainer = ink,
        tertiary = tone(0.80f),
        onTertiary = paper,
        tertiaryContainer = tone(0.10f),
        onTertiaryContainer = ink,
        background = paper,
        onBackground = ink,
        surface = paper,
        onSurface = ink,
        surfaceVariant = tone(0.06f),
        onSurfaceVariant = tone(0.70f),
        surfaceTint = ink,
        inverseSurface = ink,
        inverseOnSurface = paper,
        error = Color(0xFF93000A),
        onError = paper,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = ink,
        outlineVariant = tone(0.18f),
        scrim = Color.Black,
        surfaceBright = paper,
        surfaceDim = tone(0.08f),
        surfaceContainerLowest = paper,
        surfaceContainerLow = tone(0.02f),
        surfaceContainer = tone(0.03f),
        surfaceContainerHigh = tone(0.05f),
        surfaceContainerHighest = tone(0.08f),
    )
}
