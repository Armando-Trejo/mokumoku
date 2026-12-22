package app.mokumoku.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mokumoku.core.Halftone
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** Where the screen tone is dense; it thins out towards the opposite side. */
enum class ToneFrom {
    TopEnd,
    BottomEnd,
    Top,
    Bottom,
    End,

    /** Around the centre, as behind a character that has just realised something. */
    Center,

    /** Even, as a shadow. */
    All,
}

/**
 * Screen tone of printed manga behind the content. Each tone is drawn once into a small mask that is reused, so
 * scrolling over it costs the same as any other image.
 */
fun Modifier.halftone(
    from: ToneFrom,
    alpha: Float = 1f,
    cell: Dp = 7.dp,
    color: Color = Color.Unspecified,
    tokens: MokuTokens? = null,
): Modifier = composed {
    val tokens = tokens ?: moku
    if (tokens.halftone == Halftone.NONE || tokens.halftoneStrength <= 0f) return@composed this
    val tint = if (color == Color.Unspecified) tokens.halftoneColor else color
    drawWithCache {
        val width = size.width.toInt()
        val height = size.height.toInt()
        val mask = if (width < 2 || height < 2) null else Tones.get(width, height, cell.toPx(), tokens.halftone, from)
        val filter = ColorFilter.tint(tint)
        // At the default strength it is felt more than seen, and never competes with text.
        val strength = alpha * (.06f + tokens.halftoneStrength * .44f)
        onDrawBehind { if (mask != null) drawImage(mask, Offset.Zero, strength.coerceIn(0f, 1f), colorFilter = filter) }
    }
}

private object Tones {
    private const val MAX_BYTES = 10 * 1024 * 1024
    private val ANGLE = sqrt(.5f)

    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun get(width: Int, height: Int, cell: Float, pattern: Halftone, from: ToneFrom) =
        "$width·$height·$cell·$pattern·$from".let { key ->
            cache.get(key) ?: draw(width, height, cell, pattern, from).also { cache.put(key, it) }
        }.asImageBitmap()

    /** How much ink there is at a point, from 0 to 1. */
    private fun ink(x: Float, y: Float, w: Float, h: Float, from: ToneFrom): Float {
        val reach = min(w, h * 1.6f)
        return when (from) {
            ToneFrom.TopEnd -> 1f - hypot(w - x, y) / hypot(reach, h) * 1.25f
            ToneFrom.BottomEnd -> 1f - hypot(w - x, h - y) / hypot(reach, h) * 1.25f
            ToneFrom.Top -> 1f - y / h
            ToneFrom.Bottom -> y / h
            ToneFrom.End -> x / w
            ToneFrom.Center -> 1f - hypot(x - w / 2, y - h / 2) / (min(w, h) / 2)
            ToneFrom.All -> .5f
        }.coerceIn(0f, 1f)
    }

    private fun draw(width: Int, height: Int, cell: Float, pattern: Halftone, from: ToneFrom): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        val w = width.toFloat()
        val h = height.toFloat()
        when (pattern) {
            Halftone.DOTS -> {
                // Rows at 45 degrees, as in print.
                val step = cell * ANGLE
                var row = 0
                var y = 0f
                while (y <= h + cell) {
                    var x = if (row % 2 == 0) 0f else cell / 2
                    while (x <= w + cell) {
                        // The dots never touch, as a flat grey would look like a box and not like a page.
                        val radius = cell * .41f * sqrt(ink(x, y, w, h, from))
                        if (radius > cell * .07f) canvas.drawCircle(x, y, radius, paint)
                        x += cell
                    }
                    y += step
                    row++
                }
            }
            Halftone.LINES -> hatch(canvas, paint, w, h, cell, from, isBack = false)
            Halftone.CROSS -> {
                hatch(canvas, paint, w, h, cell * 1.25f, from, isBack = false)
                hatch(canvas, paint, w, h, cell * 1.25f, from, isBack = true)
            }
            Halftone.WAVES -> {
                paint.style = Paint.Style.STROKE
                val radius = cell * 1.7f
                var row = 0
                var y = 0f
                while (y <= h + radius) {
                    var x = if (row % 2 == 0) 0f else radius
                    while (x <= w + radius) {
                        val ink = ink(x, y, w, h, from)
                        if (ink > .04f) {
                            paint.strokeWidth = cell * .2f * ink + .4f
                            for (ring in 1..3) {
                                val r = radius * ring / 3f
                                canvas.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, false, paint)
                            }
                        }
                        x += radius * 2
                    }
                    y += radius * .5f
                    row++
                }
            }
            Halftone.NONE -> Unit
        }
        return bitmap
    }

    /** Diagonal strokes that get thinner as the tone fades. */
    private fun hatch(canvas: Canvas, paint: Paint, w: Float, h: Float, cell: Float, from: ToneFrom, isBack: Boolean) {
        paint.strokeCap = Paint.Cap.BUTT
        val piece = cell
        var start = -h
        while (start <= w) {
            var t = 0f
            while (t < h) {
                val x = if (isBack) start + t else start + h - t
                val end = if (isBack) x + piece else x - piece
                if (maxOf(x, end) >= 0 && minOf(x, end) <= w) {
                    val ink = ink(x, t, w, h, from)
                    if (ink > .03f) {
                        paint.strokeWidth = cell * .5f * ink
                        canvas.drawLine(x, t, end, t + piece, paint)
                    }
                }
                t += piece
            }
            start += cell
        }
    }
}
