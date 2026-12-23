package app.mokumoku.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp

/** The size of one 目, the space between the two and every stroke: x, y, width and height, in the order they are drawn. */
private const val WIDTH = 72f
private const val HEIGHT = 88f
private const val NEXT = 92f
private val strokes = listOf(
    floatArrayOf(0f, 0f, 14f, 88f),
    floatArrayOf(0f, 0f, 72f, 13f),
    floatArrayOf(58f, 0f, 14f, 88f),
    floatArrayOf(0f, 23f, 72f, 13f),
    floatArrayOf(0f, 46f, 72f, 13f),
    floatArrayOf(0f, 69f, 72f, 13f),
)

/** 目目, the logo. The icon, the splash and the website use the same drawing. [drawn] goes from 0 to 1 to write it. */
@Composable
fun MokuMark(height: Dp, modifier: Modifier = Modifier, color: Color = colors.onBackground, drawn: () -> Float = { 1f }) {
    Canvas(modifier.size(height * ((NEXT + WIDTH) / HEIGHT), height)) {
        val done = drawn()
        eye(0f, color, done * 1.25f)
        eye(NEXT, color, done * 1.25f - .25f)
    }
}

/** 目 alone, for the seals. */
@Composable
fun MokuEye(height: Dp, modifier: Modifier = Modifier, color: Color = colors.onBackground) {
    Canvas(modifier.size(height * (WIDTH / HEIGHT), height)) { eye(0f, color, 1f) }
}

private fun DrawScope.eye(left: Float, color: Color, drawn: Float) {
    val unit = size.height / HEIGHT
    strokes.forEachIndexed { index, (x, y, width, height) ->
        val part = (drawn * strokes.size - index).coerceIn(0f, 1f)
        if (part == 0f) return
        // A brush goes down the tall strokes and to the right on the others.
        val length = if (height > width) Size(width, height * part) else Size(width * part, height)
        drawRect(color, Offset((left + x) * unit, y * unit), length * unit)
    }
}
