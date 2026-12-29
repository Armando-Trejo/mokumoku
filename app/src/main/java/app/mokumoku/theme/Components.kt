package app.mokumoku.theme

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mokumoku.core.MokuMode
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ceil
import kotlin.random.Random

// region Texture and lines

private val noise by lazy {
    val size = 160
    val random = Random(7)
    val pixels = IntArray(size * size) {
        val value = random.nextInt(256)
        (random.nextInt(256) shl 24) or (value shl 16) or (value shl 8) or value
    }
    ImageShader(
        android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap(),
        TileMode.Repeated,
        TileMode.Repeated,
    )
}

/** Film grain over black, paper fibre over cream. */
fun Modifier.grain(): Modifier = composed {
    val tokens = moku
    if (!tokens.texture || tokens.mode == MokuMode.PAPER) return@composed this
    val brush = remember { ShaderBrush(noise) }
    val strength = if (tokens.isDark) 0.05f else 0.06f
    drawWithContent {
        drawContent()
        drawRect(brush, alpha = strength)
    }
}

/** A pen stroke that is never quite straight. */
@Composable
fun BrushLine(modifier: Modifier = Modifier, color: Color = colors.outlineVariant) {
    val width = moku.line
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val middle = size.height / 2
        val path = Path().apply {
            moveTo(0f, middle)
            cubicTo(size.width * .25f, middle - size.height * .45f, size.width * .45f, middle + size.height * .4f, size.width * .65f, middle)
            cubicTo(size.width * .8f, middle - size.height * .3f, size.width * .92f, middle + size.height * .1f, size.width, middle)
        }
        drawPath(path, color, style = Stroke(width.toPx(), cap = StrokeCap.Round))
    }
}

/** Fine line that separates the bottom bar from what scrolls behind it. */
@Composable
fun Modifier.topLine(): Modifier {
    val width = moku.line
    val color = colors.outlineVariant
    return drawWithContent {
        drawContent()
        drawLine(color, Offset.Zero, Offset(size.width, 0f), width.toPx())
    }
}

/** Small square stamp with a character. */
@Composable
fun Seal(text: String, modifier: Modifier = Modifier, size: Dp = 34.dp, filled: Boolean = false) {
    val shape = RoundedCornerShape(size * .28f)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (filled) colors.onBackground else Color.Transparent)
            .border(moku.line, if (filled) colors.onBackground else moku.lineColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (filled) colors.background else colors.onBackground
        if (text == "目") {
            MokuEye(size * .5f, color = ink)
            return@Box
        }
        Text(
            text,
            style = TextStyle(
                fontSize = (size.value * if (text.length > 1) .34f else .5f).sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Default,
            ),
            color = ink,
            maxLines = 1,
        )
    }
}

/** LEYENDO, RELECTURA… */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = colors.onSurfaceVariant,
    maxLines: Int = 1,
    /** A little smaller instead of cut, where there is hardly any room. */
    isFitted: Boolean = false,
) {
    Text(
        text.uppercase(Locale.getDefault()),
        modifier,
        style = MokuMeta,
        autoSize = if (isFitted) TextAutoSize.StepBased(7.5.sp, MokuMeta.fontSize, .5.sp) else null,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

// endregion

// region Motion

/** Content rises a little and settles, one after another. System setting "remove animations" is honoured by Compose. */
fun Modifier.appear(order: Int = 0): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order.coerceAtMost(8) * 45L)
        progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1 - progress.value) * 18.dp.toPx()
    }
}

fun Modifier.pressable(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .965f else 1f, tween(130), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun Modifier.skeleton(radius: Dp = 18.dp): Modifier = composed {
    val alpha by rememberInfiniteTransition("skeleton")
        .animateFloat(.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "skeleton")
    graphicsLayer { this.alpha = alpha }.clip(RoundedCornerShape(radius)).background(colors.surfaceContainerHighest)
}

// endregion

// region Actions

@Composable
fun MokuPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
    busy: Boolean = false,
    maxLines: Int = 1,
) {
    val source = remember { MutableInteractionSource() }
    // Off, it is still a button: grey ink, since anything paler passes for one more field.
    val isOff = !enabled && filled
    val background = if (isOff) {
        colors.onBackground.copy(alpha = .62f)
    } else if (filled) {
        colors.primary
    } else {
        Color.Transparent
    }
    val foreground = if (isOff) {
        colors.background
    } else if (filled) {
        colors.onPrimary
    } else {
        colors.onBackground
    }
    Row(
        modifier
            .pressable(source)
            .graphicsLayer { alpha = if (enabled || isOff) 1f else .4f }
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(background)
            .then(if (filled) Modifier else Modifier.border(moku.line, moku.lineColor, CircleShape))
            .clickable(source, null, enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            Spinner(foreground, Modifier.size(18.dp))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(19.dp), foreground)
        }
        Text(
            text,
            color = foreground,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Spinner(color: Color = colors.onBackground, modifier: Modifier = Modifier) {
    val angle by rememberInfiniteTransition("spinner").animateFloat(0f, 360f, infiniteRepeatable(tween(1100)), "angle")
    // A size given by the caller wins over this one.
    Canvas(modifier.size(28.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = Offset(stroke, stroke)
        drawArc(
            color,
            angle,
            250f,
            false,
            inset,
            Size(size.width - stroke * 2, size.height - stroke * 2),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

enum class IconStyle { Plain, Outlined, Filled, OnImage }

@Composable
fun MokuIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: IconStyle = IconStyle.Plain,
    enabled: Boolean = true,
    size: Dp = 46.dp,
    ink: Color = colors.onBackground,
) {
    val source = remember { MutableInteractionSource() }
    val tint = when (style) {
        IconStyle.Filled -> colors.onPrimary
        IconStyle.OnImage -> Color.White
        else -> ink
    }
    Box(
        modifier
            .pressable(source)
            .graphicsLayer { alpha = if (enabled) 1f else .35f }
            .size(size)
            .clip(CircleShape)
            .then(
                when (style) {
                    IconStyle.Plain -> Modifier
                    IconStyle.Outlined -> Modifier.border(moku.line, moku.lineColor, CircleShape)
                    IconStyle.Filled -> Modifier.background(colors.primary)
                    IconStyle.OnImage -> Modifier.background(Color.Black.copy(alpha = .68f))
                },
            )
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint)
    }
}

@Composable
fun MokuChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    /** For rows that should be seen whole. */
    isTight: Boolean = false,
) {
    val background by animateColorAsState(if (selected) colors.primary else Color.Transparent, label = "chip")
    val foreground = if (selected) colors.onPrimary else colors.onBackground
    val position = remember { BringIntoViewRequester() }
    val wasSelected = remember { mutableStateOf(selected) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { MokuGutter.toPx() }
    LaunchedEffect(selected) {
        // Chosen half hidden at the edge of its row, it is shown whole.
        if (selected && !wasSelected.value) {
            position.bringIntoView(Rect(-margin, 0f, size.width + margin, size.height.toFloat()))
        }
        wasSelected.value = selected
    }
    Row(
        modifier
            .bringIntoViewRequester(position)
            .onSizeChanged { size = it }
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(background)
            .border(moku.line, if (selected) colors.primary else colors.outlineVariant, CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (isTight) 12.dp else 17.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(17.dp), foreground)
        Text(text, color = foreground, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = colors.onSurfaceVariant) {
    Box(
        modifier.heightIn(min = 44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

// endregion

// region Structure

@Composable
fun MokuTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().background(colors.background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                MokuIconButton(MokuIcons.Back, stringResource(R.string.moku_back), onBack)
            } else {
                Spacer(Modifier.width(10.dp))
            }
            Text(
                title,
                Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}

/** Base of every secondary screen. */
@Composable
fun MokuPage(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Column(Modifier.fillMaxSize().grain()) {
            Box(Modifier.halftone(ToneFrom.TopEnd, alpha = .8f)) { MokuTopBar(title, onBack, actions = actions) }
            Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    seal: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = MokuGutter).padding(bottom = 4.dp).heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (seal != null) Seal(seal, size = 27.dp)
        Text(
            title,
            // Without an action, the title takes the width it needs and the drawing only what is left.
            (if (action != null) Modifier.weight(1f) else Modifier).padding(vertical = 6.dp).semantics { heading() },
            style = if (isNarrow()) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            // Some works have titles of three lines, and a heading is not the place to read them whole.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (action != null) {
            TextAction(action, onAction)
        } else {
            Box(
                Modifier.weight(1f).layout { tone, constraints ->
                    val placed = tone.measure(constraints)
                    // Next to a long title only a crumb of it is left, and it looks like a three-dots button.
                    layout(placed.width, placed.height) { if (placed.width >= 40.dp.roundToPx()) placed.place(0, 0) }
                },
                Alignment.CenterEnd,
            ) {
                Box(Modifier.width(84.dp).height(24.dp).halftone(ToneFrom.End, alpha = 1.2f, cell = 6.dp))
            }
        }
    }
}

@Composable
fun EmptyState(
    seal: String,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 32.dp).appear(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(190.dp, 132.dp).halftone(ToneFrom.Center, cell = 9.dp), Alignment.Center) { Seal(seal, size = 62.dp) }
        Spacer(Modifier.height(22.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            Modifier.widthIn(max = 340.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            MokuPill(action, onAction)
        }
    }
}

@Composable
fun MokuCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .border(moku.line, colors.outlineVariant, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** One line of a settings page or an actions sheet. */
@Composable
fun MokuRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {
        if (onClick != null) Icon(MokuIcons.Chevron, null, Modifier.size(18.dp), colors.onSurfaceVariant)
    },
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = MokuGutter, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary != null) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
fun MokuSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val position by animateFloatAsState(if (checked) 1f else 0f, tween(180), label = "switch")
    val track by animateColorAsState(if (checked) colors.primary else Color.Transparent, label = "track")
    val thumb = if (checked) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = .6f)
    Box(
        modifier.size(56.dp, 46.dp).clip(CircleShape)
            .clickable(role = Role.Switch) { onChange(!checked) }
            .semantics { selected = checked },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(50.dp, 30.dp).clip(CircleShape).background(track)
                .border(moku.line, if (checked) colors.primary else moku.lineColor, CircleShape),
        ) {
            Box(
                Modifier.align(Alignment.CenterStart)
                    .graphicsLayer { translationX = (5.dp + 20.dp * position).toPx() }
                    .size(20.dp).clip(CircleShape).background(thumb),
            )
        }
    }
}

@Composable
fun MokuTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    /** In forms: the name of the field stays visible above what was written. */
    isLabelled: Boolean = false,
    isWrong: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(if (singleLine) 26.dp else 22.dp)
    BasicTextField(
        value = value,
        onValueChange = { onChange(it.take(maxLength)) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onBackground),
        singleLine = singleLine,
        minLines = minLines,
        maxLines = if (singleLine) 1 else 8,
        cursorBrush = SolidColor(colors.onBackground),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
    ) { field ->
        Row(
            Modifier.heightIn(min = 52.dp).clip(shape).background(colors.surfaceContainerLow)
                .border(moku.line, if (isWrong) colors.error else colors.outlineVariant, shape)
                .padding(start = 18.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(20.dp), colors.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(vertical = if (singleLine) 0.dp else 11.dp)) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isLabelled && value.isNotEmpty()) {
                    Column(Modifier.padding(vertical = if (singleLine) 5.dp else 0.dp)) {
                        Tag(placeholder)
                        field()
                    }
                } else {
                    field()
                }
            }
            trailing()
        }
    }
}

/** How fast a swipe down has to end, per second, to mean "close" and not "go up a little". */
private val QuickSwipe = 900.dp

/** A sheet that a quick swipe down always closes: from the title, or from its content when the swipe would reach the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MokuSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    scrollable: Boolean = true,
    /** The list inside goes down to the edge of the screen, and leaves its own room below. */
    isToEdge: Boolean = false,
    /** What stays in sight below a long content, such as the button that saves it. */
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val decay = rememberSplineBasedDecay<Float>()
    val density = LocalDensity.current
    val latestDismiss by rememberUpdatedState(onDismiss)
    val gap = with(density) { (LocalWindowInfo.current.containerSize.height * .14f).toDp() }
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) latestDismiss() } }
    val swipe = remember(sheet, scroll, density) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                val isQuick = available.y > with(density) { QuickSwipe.toPx() }
                // Not scrolled, the sheet itself follows the finger and closes.
                if (!isQuick || scroll.value == 0 || decay.calculateTargetValue(0f, available.y) < scroll.value) {
                    return Velocity.Zero
                }
                close()
                return available
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        // On a wide screen it stays a panel: each switch next to its name and the page in sight on both sides.
        sheetMaxWidth = 480.dp,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = if (moku.isDark) colors.surfaceContainerLow else colors.background,
        contentColor = colors.onBackground,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = if (moku.isDark) .7f else .45f),
        // A tall sheet leaves some of the screen behind in sight: touching there closes it too.
        modifier = Modifier.statusBarsPadding().padding(top = gap),
        contentWindowInsets = { WindowInsets(0) },
        // White clock and icons: the area behind is dimmed in every mode.
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = false,
            isAppearanceLightNavigationBars = !moku.isDark,
        ),
        dragHandle = {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 12.dp, bottom = 8.dp).size(38.dp, 4.dp).clip(CircleShape)
                        .background(colors.outline),
                )
                if (title == null) SheetClose(close, Modifier.align(Alignment.TopEnd).padding(top = 6.dp))
            }
        },
    ) {
        // Outside of the scroll, so there is always somewhere to drag from.
        if (title != null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f).padding(start = MokuGutter, top = 8.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                SheetClose(close)
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .then(if (footer != null) Modifier.weight(1f, fill = false) else Modifier)
                .then(if (scrollable) Modifier.nestedScroll(swipe).verticalScroll(scroll) else Modifier)
                .then(if (footer == null && !isToEdge) Modifier.navigationBarsPadding() else Modifier)
                .then(if (footer == null) Modifier.imePadding() else Modifier)
                .padding(bottom = if (isToEdge) 0.dp else 18.dp),
            content = content,
        )
        if (footer != null) {
            Column(
                Modifier.fillMaxWidth().topLine().navigationBarsPadding().imePadding()
                    .padding(horizontal = MokuGutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = footer,
            )
        }
    }
}

@Composable
private fun SheetClose(onClick: () -> Unit, modifier: Modifier = Modifier) =
    MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_close), onClick, modifier.padding(horizontal = 10.dp))

private const val SHORT_ANSWER = 13

/** Question with a clear answer. */
@Composable
fun MokuDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** A second answer that is not to leave it. */
    other: String? = null,
    onOther: () -> Unit = {},
) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.padding(26.dp).widthIn(max = 420.dp).clip(shape)
                .background(if (moku.isDark) colors.surfaceContainerHigh else colors.background)
                .border(moku.line, moku.lineColor, shape).padding(24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.onBackground)
            Spacer(Modifier.height(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(22.dp))
            // Side by side only when both fit whole.
            if (other == null && confirm.length <= SHORT_ANSWER) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MokuPill(stringResource(R.string.moku_cancel), onDismiss, Modifier.weight(1f), filled = false)
                    MokuPill(confirm, onConfirm, Modifier.weight(1f))
                }
            } else {
                MokuPill(confirm, onConfirm, Modifier.fillMaxWidth())
                if (other != null) {
                    Spacer(Modifier.height(10.dp))
                    MokuPill(other, onOther, Modifier.fillMaxWidth(), filled = false)
                }
                TextAction(stringResource(R.string.moku_cancel), onDismiss, Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
            }
        }
    }
}

// endregion

// region Works

@Composable
fun Cover(
    model: Any?,
    title: String,
    modifier: Modifier = Modifier,
    radius: Dp = 16.dp,
    /** Holding it: the options of the work. */
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(radius)
    val source = remember { MutableInteractionSource() }
    val options = stringResource(R.string.moku_options)
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressable(source) else Modifier)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(colors.surfaceContainerHighest)
            .border(1.dp, if (moku.isDark) colors.outlineVariant else colors.onBackground.copy(alpha = .8f), shape)
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        source,
                        null,
                        role = Role.Button,
                        onLongClickLabel = options.takeIf { onLongClick != null },
                        onLongClick = onLongClick,
                        onClick = onClick,
                    ).semantics { contentDescription = title }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        var isMissing by remember(model) { mutableStateOf(model == null) }
        if (isMissing) {
            TypeCover(title)
        } else {
            // Shows through while loading.
            Text(
                title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "目",
                style = MaterialTheme.typography.displaySmall,
                color = colors.outline,
            )
            AsyncImage(
                model,
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { isMissing = true },
            )
        }
    }
}

/** The cover of a work that has none: its title, set like the spine of a paperback. */
@Composable
private fun TypeCover(title: String) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleLarge.copy(
        color = colors.onBackground,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 1.05.em,
        letterSpacing = (-.02).em,
    )
    BoxWithConstraints(Modifier.fillMaxSize().halftone(ToneFrom.BottomEnd, 1.2f)) {
        val edge = maxWidth * .1f
        val rule = maxWidth * .22f
        val density = LocalDensity.current
        // As large as it can be without splitting a word.
        val size = remember(title, maxWidth, maxHeight, density, style) {
            val width = with(density) { (maxWidth - edge * 2).roundToPx() }.coerceAtLeast(1)
            val height = with(density) { (maxHeight - edge * 2).roundToPx() }.coerceAtLeast(1)
            val words = title.split(' ')
            (34 downTo 6).firstOrNull { size ->
                val sized = style.copy(fontSize = size.sp)
                words.all { measurer.measure(it, sized, softWrap = false, maxLines = 1).size.width <= width } &&
                    measurer.measure(title, sized, constraints = Constraints(maxWidth = width)).size.height <= height
            } ?: 6
        }
        Column(Modifier.fillMaxSize().padding(edge)) {
            BasicText(
                title,
                Modifier.weight(1f).fillMaxWidth(),
                style = style.copy(fontSize = size.sp),
                overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.width(rule).height(2.dp).background(colors.onBackground))
        }
    }
}

@Composable
fun ReadingProgress(progress: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(500), label = "progress")
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(colors.outlineVariant)) {
        Box(Modifier.fillMaxWidth(shown).height(3.dp).background(colors.onBackground))
    }
}

/** Stars with halves, read only. */
@Composable
fun Stars(rating: Double, modifier: Modifier = Modifier, size: Dp = 15.dp, color: Color = LocalContentColor.current) {
    val spoken = stringResource(R.string.moku_rating_spoken, ratingLabel(rating))
    Row(modifier.semantics { contentDescription = spoken }) {
        repeat(5) { index -> StarShape((rating - index).coerceIn(0.0, 1.0).toFloat(), size, color) }
    }
}

@Composable
private fun StarShape(fill: Float, size: Dp, color: Color) {
    Box(Modifier.size(size)) {
        Icon(MokuIcons.Star, null, Modifier.fillMaxSize(), color.copy(alpha = .55f))
        if (fill > 0) {
            Icon(
                MokuIcons.StarFilled,
                null,
                Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (fill < 1f) {
                            drawRect(
                                Color.Black,
                                topLeft = Offset(this.size.width * fill, 0f),
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    },
                color,
            )
        }
    }
}

/** A tap gives whole stars. Sliding also gives the halves, and none at the left end. */
@Composable
fun StarsInput(rating: Double, onChange: (Double) -> Unit, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.moku_rating_spoken, ratingLabel(rating))
    val change = androidx.compose.runtime.rememberUpdatedState(onChange)
    fun at(x: Float, width: Int) = (ceil(x / width * 10) / 2.0).coerceIn(.0, 5.0)
    Row(
        modifier
            .semantics {
                contentDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(rating.toFloat(), 0f..5f, 9)
                setProgress { value ->
                    onChange((value * 2).toInt() / 2.0)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset -> change.value(ceil(at(offset.x, size.width)).coerceAtLeast(1.0)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { event, _ ->
                    change.value(at(event.position.x, size.width))
                }
            },
    ) {
        repeat(5) { index ->
            Box(Modifier.padding(horizontal = 4.dp)) {
                StarShape((rating - index).coerceIn(0.0, 1.0).toFloat(), 44.dp, colors.onBackground)
            }
        }
    }
}

fun ratingLabel(rating: Double): String =
    if (rating % 1.0 == 0.0) rating.toInt().toString() else String.format(Locale.US, "%.1f", rating)

// endregion

@Composable
fun plural(@StringRes one: Int, @StringRes many: Int, count: Int): String =
    stringResource(if (count == 1) one else many, count)

val GutterPadding = PaddingValues(horizontal = MokuGutter)
