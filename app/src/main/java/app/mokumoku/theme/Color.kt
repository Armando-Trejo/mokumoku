package app.mokumoku.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.mokumoku.core.Contrast
import app.mokumoku.core.MokuMode

fun mokuColorScheme(mode: MokuMode, warmth: Int, accent: Int = 0): ColorScheme {
    val base = when (mode) {
        MokuMode.OLED -> oledScheme()
        else -> inkScheme(Color(mode.paper(warmth)), Color(mode.ink), mode.isDark)
    }
    if (accent == 0) return base
    val color = Contrast.legible(accent, mode.paper(warmth), mode.ink)
    return base.copy(
        primary = Color(color),
        onPrimary = Color(Contrast.over(color)),
        primaryContainer = Color(color),
        onPrimaryContainer = Color(Contrast.over(color)),
        surfaceTint = Color(color),
    )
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

private fun inkScheme(paper: Color, ink: Color, isDark: Boolean): ColorScheme {
    // Between dark tones the eye tells fewer steps apart.
    fun soft(amount: Float) = lerp(paper, ink, if (isDark) amount * 1.35f else amount)
    fun tone(amount: Float) = lerp(paper, ink, amount)
    val scheme = if (isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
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
        surfaceVariant = soft(0.06f),
        onSurfaceVariant = tone(0.70f),
        surfaceTint = ink,
        inverseSurface = ink,
        inverseOnSurface = paper,
        error = if (isDark) Color(0xFFFFB4AB) else Color(0xFF93000A),
        onError = paper,
        errorContainer = if (isDark) Color(0xFF3A1512) else Color(0xFFFFDAD6),
        onErrorContainer = if (isDark) Color(0xFFFFDAD6) else Color(0xFF410002),
        outline = if (isDark) tone(0.45f) else ink,
        outlineVariant = tone(0.18f),
        scrim = Color.Black,
        surfaceBright = paper,
        surfaceDim = tone(0.08f),
        surfaceContainerLowest = paper,
        surfaceContainerLow = soft(0.02f),
        surfaceContainer = soft(0.03f),
        surfaceContainerHigh = soft(0.05f),
        surfaceContainerHighest = soft(0.08f),
    )
}
