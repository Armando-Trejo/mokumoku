package app.mokumoku.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mokumoku.core.Halftone
import app.mokumoku.core.MokuMode
import app.mokumoku.core.MokuPreferences
import tachiyomi.presentation.core.components.ink.LocalInkOrnament
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Immutable
data class MokuTokens(
    val mode: MokuMode = MokuMode.OLED,
    /** Pen width: 1.5 on paper, 1 on black. */
    val line: Dp = 1.dp,
    /** Colour of the pen on buttons, chips and seals. */
    val lineColor: Color = Color(0xFF5A5A5A),
    val texture: Boolean = true,
    val halftone: Halftone = Halftone.DOTS,
    /** 0 to 1. */
    val halftoneStrength: Float = .55f,
    /** Colour of the dots: the accent, or grey ink. */
    val halftoneColor: Color = Color.White,
) {
    val isDark get() = mode.isDark
}

val LocalMoku = staticCompositionLocalOf { MokuTokens() }

/** Side margin shared by every screen. */
val MokuGutter = 20.dp

private val MokuShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MokuTheme(content: @Composable () -> Unit) {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val mode by preferences.mode.collectAsState()
    val warmth by preferences.warmth.collectAsState()
    val texture by preferences.texture.collectAsState()

    val accent by preferences.accent.collectAsState()
    val halftone by preferences.halftone.collectAsState()
    val strength by preferences.halftoneStrength.collectAsState()
    MokuLook(mode, warmth, accent, halftone, strength, texture, content)
}

/** A look without saving it: the theme of the app and the samples of Apariencia are drawn by the same code. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MokuLook(
    mode: MokuMode,
    warmth: Int,
    accent: Int,
    halftone: Halftone,
    strength: Int,
    texture: Boolean,
    content: @Composable () -> Unit,
) {
    val scheme: ColorScheme = remember(mode, warmth, accent) { mokuColorScheme(mode, warmth, accent) }
    val tokens = remember(scheme, texture, halftone, strength) {
        MokuTokens(
            mode = mode,
            line = if (mode.isDark) 1.dp else 1.5.dp,
            lineColor = if (mode.isDark) scheme.outline else scheme.onBackground,
            texture = texture,
            halftone = halftone,
            halftoneStrength = strength / 100f,
            halftoneColor = if (accent == 0) scheme.onBackground else scheme.primary,
        )
    }
    CompositionLocalProvider(LocalMoku provides tokens, LocalInkOrnament provides { Modifier.halftone(ToneFrom.TopEnd, alpha = .8f) }) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            typography = MokuTypography,
            shapes = MokuShapes,
            content = content,
        )
    }
}

/** Night colours in any mode, for what is drawn on a black screen. */
@Composable
fun NightTheme(content: @Composable () -> Unit) {
    val tokens = MokuTokens(texture = moku.texture, halftone = moku.halftone, halftoneStrength = moku.halftoneStrength)
    CompositionLocalProvider(LocalMoku provides tokens) {
        MaterialTheme(colorScheme = remember { mokuColorScheme(MokuMode.OLED, 0) }, content = content)
    }
}

val moku: MokuTokens
    @Composable get() = LocalMoku.current

val colors: ColorScheme
    @Composable get() = MaterialTheme.colorScheme
