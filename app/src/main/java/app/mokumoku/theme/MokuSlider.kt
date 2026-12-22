package app.mokumoku.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/** A pen stroke that is dragged or touched. With [track], the stroke shows the colours that can be chosen. */
@Composable
fun MokuSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    modifier: Modifier = Modifier,
    track: List<Color>? = null,
    thumb: Color = Color.Unspecified,
    onDone: () -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val ink = colors.onBackground
    val paper = colors.background
    val rest = colors.outlineVariant
    val fill = if (thumb == Color.Unspecified) colors.primary else thumb
    val span = range.endInclusive - range.start
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = label
                setProgress {
                    change(it.coerceIn(range))
                    done()
                    true
                }
            }
            .progressSemantics(value.coerceIn(range), range)
            .focusable()
            .pointerInput(range) {
                val edge = 14.dp.toPx()
                fun at(x: Float) = change(range.start + ((x - edge) / (size.width - edge * 2)).coerceIn(0f, 1f) * span)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Waits for a sideways move, so that the page still scrolls when the finger starts here.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { pointer, _ -> pointer.consume() }
                    if (drag == null) {
                        val last = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (last != null && !last.isConsumed && !last.pressed) {
                            at(last.position.x)
                            done()
                        }
                    } else {
                        at(drag.position.x)
                        horizontalDrag(drag.id) {
                            at(it.position.x)
                            it.consume()
                        }
                        done()
                    }
                }
            },
    ) {
        val edge = 14.dp.toPx()
        val middle = size.height / 2
        val x = edge + (size.width - edge * 2) * ((value - range.start) / span).coerceIn(0f, 1f)
        val thick = (if (track == null) 5.dp else 12.dp).toPx()
        val corner = CornerRadius(thick / 2)
        val from = Offset(edge - thick / 2, middle - thick / 2)
        val whole = Size(size.width - edge * 2 + thick, thick)
        if (track != null) {
            drawRoundRect(Brush.horizontalGradient(track, edge, size.width - edge), from, whole, corner)
        } else {
            drawRoundRect(rest, from, whole, corner)
            drawRoundRect(fill, from, Size(x - edge + thick, thick), corner)
        }
        drawCircle(ink, 13.dp.toPx(), Offset(x, middle))
        drawCircle(paper, 11.dp.toPx(), Offset(x, middle))
        drawCircle(fill, 8.dp.toPx(), Offset(x, middle))
    }
}
