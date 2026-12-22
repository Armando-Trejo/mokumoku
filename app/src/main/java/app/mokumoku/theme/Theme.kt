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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuMode
import app.mokumoku.core.MokuPreferences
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
) {
    val isDark get() = mode == MokuMode.OLED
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MokuTheme(content: @Composable () -> Unit) {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val mode by preferences.mode.collectAsState()
    val warmth by preferences.warmth.collectAsState()
    val texture by preferences.texture.collectAsState()

    val scheme: ColorScheme = remember(mode, warmth) { mokuColorScheme(mode, warmth) }
    val tokens = remember(mode, texture, scheme) {
        MokuTokens(
            mode = mode,
            line = if (mode == MokuMode.OLED) 1.dp else 1.5.dp,
            lineColor = if (mode == MokuMode.OLED) Color(0xFF5A5A5A) else scheme.onBackground,
            texture = texture,
        )
    }
    CompositionLocalProvider(LocalMoku provides tokens) {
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
    val tokens = MokuTokens(texture = moku.texture)
    CompositionLocalProvider(LocalMoku provides tokens) {
        MaterialTheme(colorScheme = remember { mokuColorScheme(MokuMode.OLED, 0) }, content = content)
    }
}

val moku: MokuTokens
    @Composable get() = LocalMoku.current

val colors: ColorScheme
    @Composable get() = MaterialTheme.colorScheme
