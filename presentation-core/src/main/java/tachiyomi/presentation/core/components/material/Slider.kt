package tachiyomi.presentation.core.components.material

import androidx.annotation.IntRange
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun Slider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: IntProgression = 0..1,
    @IntRange(from = 0) steps: Int = with(valueRange) { (last - first) - 1 },
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    // MOKU --> A stroke of ink and its drop
    thumb: @Composable (SliderState) -> Unit = {
        val scheme = MaterialTheme.colorScheme
        Canvas(Modifier.size(28.dp).alpha(if (enabled) 1f else .4f)) {
            drawCircle(scheme.onBackground, 13.dp.toPx())
            drawCircle(scheme.background, 11.dp.toPx())
            drawCircle(scheme.primary, 8.dp.toPx())
        }
    },
    track: @Composable (SliderState) -> Unit = { sliderState ->
        val scheme = MaterialTheme.colorScheme
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Canvas(Modifier.fillMaxWidth().height(5.dp).alpha(if (enabled) 1f else .4f)) {
            val round = CornerRadius(size.height / 2)
            val long = size.width * sliderState.coercedValueAsFraction
            drawRoundRect(scheme.outlineVariant, cornerRadius = round)
            drawRoundRect(
                scheme.primary,
                Offset(if (isRtl) size.width - long else 0f, 0f),
                Size(long, size.height),
                round,
            )
        }
    },
    // MOKU <--
) {
    // KMK -->
    // A range with a single value gives steps = -1, which SliderState rejects
    val validSteps = steps.coerceAtLeast(0)
    // KMK <--
    val state = key(/* KMK --> */validSteps/* KMK <-- */, valueRange) {
        rememberSliderState(
            value = value.toFloat(),
            steps = /* KMK --> */validSteps/* KMK <-- */,
            trackRange = with(valueRange) { first.toFloat()..last.toFloat() },
        )
    }
    state.value = value.toFloat()
    Slider(
        state = state,
        modifier = modifier,
        enabled = enabled,
        onValueChange = { onValueChange(it.roundToInt()) },
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        interactionSource = interactionSource,
        thumb = thumb,
        track = track,
    )
}
