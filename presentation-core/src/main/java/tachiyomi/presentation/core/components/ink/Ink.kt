// MOKU: the controls of MokuMoku, with the names and parameters of the ones they replace, so every screen of the
// original engine gets them only by changing an import.
package tachiyomi.presentation.core.components.ink

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.progressSemantics as progressOf
import androidx.compose.material3.DropdownMenu as MaterialMenu

/** The screen tone the person chose, for the windows of this file. */
val LocalInkOrnament = staticCompositionLocalOf<@Composable () -> Modifier> { { Modifier } }

private const val OFF = .4f
private val snap = spring<Float>(dampingRatio = .7f, stiffness = Spring.StiffnessMediumLow)

@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val place by animateFloatAsState(if (checked) 1f else 0f, snap, label = "switch")
    val track by animateColorAsState(if (checked) scheme.primary else Color.Transparent, label = "track")
    val knob by animateColorAsState(if (checked) scheme.onPrimary else scheme.onSurfaceVariant, label = "knob")
    val line = if (checked) scheme.primary else scheme.outline
    val touch = if (onCheckedChange == null) {
        Modifier
    } else {
        Modifier.minimumInteractiveComponentSize()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    }
    Canvas(modifier.then(touch).size(50.dp, 30.dp).alpha(if (enabled) 1f else OFF)) {
        val round = CornerRadius(size.height / 2)
        val width = 1.5.dp.toPx()
        drawRoundRect(track, cornerRadius = round)
        drawRoundRect(line, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), round, Stroke(width))
        val radius = (7 + 3 * place.coerceIn(0f, 1f)).dp.toPx()
        val from = size.height / 2
        drawCircle(knob, radius, Offset(from + (size.width - size.height) * place, size.height / 2))
    }
}

@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = TriStateCheckbox(
    ToggleableState(checked),
    onCheckedChange?.let { { it(!checked) } },
    modifier,
    enabled,
)

@Composable
fun TriStateCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val isOn = state != ToggleableState.Off
    val shown by animateFloatAsState(if (isOn) 1f else 0f, snap, label = "check")
    val touch = if (onClick == null) {
        Modifier
    } else {
        Modifier.minimumInteractiveComponentSize()
            .triStateToggleable(state, enabled = enabled, role = Role.Checkbox, onClick = onClick)
    }
    Canvas(modifier.then(touch).size(24.dp).alpha(if (enabled) 1f else OFF)) {
        val round = CornerRadius(7.dp.toPx())
        val width = 1.5.dp.toPx()
        val visible = shown.coerceIn(0f, 1f)
        drawRoundRect(
            if (isOn) scheme.primary else scheme.outline,
            Offset(width / 2, width / 2),
            Size(size.width - width, size.height - width),
            round,
            Stroke(width),
        )
        drawRoundRect(scheme.primary, cornerRadius = round, alpha = visible)
        val mark = Path().apply {
            if (state == ToggleableState.Indeterminate) {
                moveTo(size.width * .28f, size.height * .5f)
                lineTo(size.width * .72f, size.height * .5f)
            } else {
                moveTo(size.width * .27f, size.height * .53f)
                lineTo(size.width * .44f, size.height * .69f)
                lineTo(size.width * .74f, size.height * .34f)
            }
        }
        drawPath(mark, scheme.onPrimary, visible, Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val shown by animateFloatAsState(if (selected) 1f else 0f, snap, label = "radio")
    val touch = if (onClick == null) {
        Modifier
    } else {
        Modifier.minimumInteractiveComponentSize()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    Canvas(modifier.then(touch).size(24.dp).alpha(if (enabled) 1f else OFF)) {
        val width = 1.5.dp.toPx()
        drawCircle(if (selected) scheme.primary else scheme.outline, size.minDimension / 2 - width, style = Stroke(width))
        drawCircle(scheme.primary, 6.5.dp.toPx() * shown.coerceAtLeast(0f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(onDismissRequest, properties) {
        val scheme = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(28.dp)
        val ornament = LocalInkOrnament.current()
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
            Column(
                Modifier.padding(horizontal = if (properties.usePlatformDefaultWidth) 0.dp else 20.dp)
                    .then(modifier).sizeIn(minWidth = 280.dp, maxWidth = 560.dp)
                    .clip(shape).background(scheme.surfaceContainerHigh).then(ornament)
                    .border(1.dp, scheme.outlineVariant, shape)
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
            ) {
                if (icon != null) Box(Modifier.padding(bottom = 14.dp)) { icon() }
                if (title != null) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) { Box(Modifier.padding(bottom = 14.dp)) { title() } }
                }
                if (text != null) {
                    CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
                        ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                            Box(Modifier.weight(1f, fill = false).padding(bottom = 18.dp)) { text() }
                        }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) = MaterialMenu(
    expanded = expanded,
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    offset = offset,
    scrollState = scrollState,
    properties = properties,
    shape = RoundedCornerShape(20.dp),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 0.dp,
    shadowElevation = 10.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content = content,
)

@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp),
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(14.dp))
            .clickable(enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else OFF)
            .heightIn(min = 48.dp).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides (colors?.textColor ?: MaterialTheme.colorScheme.onSurface)) {
            leadingIcon?.invoke()
            ProvideTextStyle(MaterialTheme.typography.titleSmall) { Box(Modifier.weight(1f)) { text() } }
            trailingIcon?.invoke()
        }
    }
}

@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) scheme.primary else Color.Transparent, label = "chip")
    Row(
        modifier.minimumInteractiveComponentSize().clip(CircleShape).background(fill)
            .border(1.dp, if (selected) scheme.primary else scheme.outline, CircleShape)
            .selectable(selected, enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .alpha(if (enabled) 1f else OFF).defaultMinSize(minHeight = 36.dp).padding(horizontal = 15.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) scheme.onPrimary else scheme.onSurface) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                leadingIcon?.invoke()
                label()
                trailingIcon?.invoke()
            }
        }
    }
}

/** A brush circle that closes as it advances. */
@Composable
fun CircularProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
    strokeCap: StrokeCap = StrokeCap.Round,
) {
    val value = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }
    Canvas(modifier.progressOf(value).size(40.dp)) {
        val width = strokeWidth.toPx()
        val box = Size(size.width - width, size.height - width)
        val from = Offset(width / 2, width / 2)
        drawArc(trackColor, 0f, 360f, false, from, box, style = Stroke(width / 2))
        drawArc(color, -90f, 360f * value, false, from, box, style = Stroke(width, cap = strokeCap))
    }
}

@Composable
fun CircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = Color.Transparent,
    strokeCap: StrokeCap = StrokeCap.Round,
) {
    val turn by rememberInfiniteTransition(label = "enso")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn")
    Canvas(modifier.progressOf().size(40.dp)) {
        val width = strokeWidth.toPx()
        val from = Offset(width / 2, width / 2)
        val box = Size(size.width - width, size.height - width)
        if (trackColor != Color.Transparent) drawArc(trackColor, 0f, 360f, false, from, box, style = Stroke(width / 2))
        // The stroke loses ink towards its end
        repeat(STEPS) { step ->
            val amount = (step + 1f) / STEPS
            drawArc(
                color,
                turn + 290f * step / STEPS,
                290f / STEPS + 1f,
                false,
                from,
                box,
                alpha = amount,
                style = Stroke(width * (.35f + .65f * amount), cap = if (step == STEPS - 1) strokeCap else StrokeCap.Butt),
            )
        }
    }
}

private const val STEPS = 14

@Composable
fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val value = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }
    Canvas(modifier.progressOf(value).widthIn(min = 40.dp).size(240.dp, 6.dp)) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(trackColor, cornerRadius = round)
        if (value > 0f) drawRoundRect(color, size = Size((size.width * value).coerceAtLeast(size.height), size.height), cornerRadius = round)
    }
}

@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val place by rememberInfiniteTransition(label = "line")
        .animateFloat(-.4f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "place")
    Canvas(modifier.progressOf().size(240.dp, 6.dp).clip(CircleShape)) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(trackColor, cornerRadius = round)
        drawRoundRect(color, Offset(size.width * place, 0f), Size(size.width * .4f, size.height), round)
    }
}

/** Tabs marked with a stroke of ink below the chosen one. */
@Composable
fun InkTabs(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup()) {
        repeat(count) { index ->
            val isSelected = index == selected
            val stroke by animateFloatAsState(if (isSelected) 1f else 0f, label = "tab")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .selectable(isSelected, role = Role.Tab) { onSelect(index) }
                    .drawBehind {
                        if (stroke > 0f) {
                            val half = 16.dp.toPx() * stroke
                            val y = size.height - 6.dp.toPx()
                            drawLine(
                                scheme.primary,
                                Offset(center.x - half, y + 1.dp.toPx()),
                                Offset(center.x + half, y - 1.dp.toPx()),
                                3.dp.toPx(),
                                StrokeCap.Round,
                            )
                        }
                    }
                    .padding(horizontal = 4.dp, vertical = 14.dp),
                Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides if (isSelected) scheme.onSurface else scheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.labelLarge) { label(index) }
                }
            }
        }
    }
}
