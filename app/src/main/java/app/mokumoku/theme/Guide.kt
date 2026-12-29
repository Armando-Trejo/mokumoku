package app.mokumoku.theme

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** How long a page has to be still before its guide starts. */
private const val CALM = 700L

/** How long a button is waited for. */
private const val PATIENCE = 900L

/**
 * One button of a page: its name and, in one line, what it is for.
 * [reveal] brings it into sight when it may be further down, and says when the page starts to move.
 */
@Immutable
class GuideStep(
    val key: String,
    @StringRes val title: Int,
    @StringRes val text: Int,
    val reveal: (suspend (onMove: () -> Unit) -> Unit)? = null,
)

/** Goes through the buttons of a page, once. */
@Stable
class GuideState internal constructor(start: String? = null, route: List<String> = emptyList()) {
    internal var steps by mutableStateOf(emptyList<GuideStep>())
    internal var onSeen: () -> Unit = {}

    /** Not seen yet. */
    var isPending by mutableStateOf(false)
        internal set

    /** The buttons it goes through this time. */
    internal var route by mutableStateOf(route)
        private set

    /** The button it is on, also while the page moves towards it. */
    internal var current by mutableStateOf(start)
        private set

    /** The button in its place, with its label. */
    internal var shown by mutableStateOf<String?>(null)
        private set

    /** Where the buttons are: only those that can be seen whole. */
    internal val places = mutableStateMapOf<String, Rect>()
    private val nodes = mutableMapOf<String, GuideTargetNode>()
    private var touchedAt = 0L

    val isShowing get() = current != null

    /** It ended because the button was touched. */
    internal var wasUsed = false
        private set

    internal val hasButtons get() = steps.any { isThere(it.key) }

    private fun isThere(key: String) = key in places || steps.any { it.key == key && it.reveal != null }

    internal fun begin() {
        refresh()
        shown = null
        wasUsed = false
        route = steps.map { it.key }.filter(::isThere)
        current = route.firstOrNull()
    }

    /** Goes to the next button. Two quick touches count as one. */
    internal fun next() {
        val now = SystemClock.uptimeMillis()
        if (shown == null || shown != current || now - touchedAt < 350) return
        touchedAt = now
        onSeen()
        skip()
    }

    private fun skip() {
        current = current?.let { nextStep(route, it, ::isThere) }
    }

    fun close() {
        onSeen()
        current = null
    }

    internal fun use() {
        wasUsed = true
        close()
    }

    /** Waits for the button to be in its place. One that does not turn up is passed over. */
    internal suspend fun goToCurrent() {
        val key = current ?: return
        val step = withTimeoutOrNull(PATIENCE) {
            snapshotFlow { steps.firstOrNull { it.key == key } }.filterNotNull().first()
        } ?: return skip()
        try {
            step.reveal?.invoke { shown = null }
        } catch (_: CancellationException) {
            // Something else moved the page: the button is looked for where it is.
            currentCoroutineContext().ensureActive()
        }
        refresh()
        snapshotFlow { places[key] }.collectLatest { place ->
            if (place != null) {
                shown = key
            } else {
                delay(PATIENCE)
                skip()
            }
        }
    }

    private fun refresh() = nodes.values.toList().forEach { it.refresh() }

    /** [rect] is null while the button is cut or out of sight. */
    internal fun place(key: String, node: GuideTargetNode, rect: Rect?) {
        if (rect != null) {
            nodes[key] = node
            if (places[key] != rect) places[key] = rect
        } else if (key !in nodes || nodes[key] === node) {
            nodes[key] = node
            places.remove(key)
        }
    }

    internal fun leave(key: String, node: GuideTargetNode) {
        if (nodes[key] !== node) return
        nodes.remove(key)
        places.remove(key)
    }
}

private val GuideSaver = listSaver<GuideState, String>(
    save = { listOf(it.current.orEmpty()) + it.route },
    restore = { GuideState(it.first().ifEmpty { null }, it.drop(1)) },
)

/** The guide of a page. It lives on when the phone is turned or unfolded. */
@Composable
fun rememberGuideState(isPending: Boolean, steps: List<GuideStep>, onSeen: () -> Unit): GuideState {
    val guide = rememberSaveable(saver = GuideSaver) { GuideState() }
    SideEffect {
        guide.steps = steps
        guide.isPending = isPending
        guide.onSeen = onSeen
    }
    return guide
}

/** Tells the guide where this button is. */
fun Modifier.guideTarget(guide: GuideState?, key: String): Modifier =
    if (guide != null && (guide.isPending || guide.isShowing)) then(GuideTarget(guide, key)) else this

private data class GuideTarget(val guide: GuideState, val key: String) : ModifierNodeElement<GuideTargetNode>() {
    override fun create() = GuideTargetNode(guide, key)

    override fun update(node: GuideTargetNode) = node.move(guide, key)

    override fun InspectorInfo.inspectableProperties() {
        name = "guideTarget"
    }
}

internal class GuideTargetNode(private var guide: GuideState, private var key: String) :
    Modifier.Node(),
    GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    fun move(guide: GuideState, key: String) {
        if (guide === this.guide && key == this.key) return
        this.guide.leave(this.key, this)
        this.guide = guide
        this.key = key
        refresh()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        refresh()
    }

    fun refresh() {
        val spot = coordinates?.takeIf { it.isAttached } ?: return
        val seen = spot.boundsInRoot()
        val isWhole = !seen.isEmpty && seen.width >= spot.size.width * .9f && seen.height >= spot.size.height * .9f
        guide.place(key, this, seen.takeIf { isWhole })
    }

    override fun onDetach() {
        guide.leave(key, this)
        coordinates = null
    }
}

/**
 * The guide on top of a page: it goes last inside the box that fills it.
 * It starts by itself when [isReady], unless there is something open over the page.
 */
@Composable
fun GuideLayer(guide: GuideState, isReady: Boolean, modifier: Modifier = Modifier, onEnd: suspend () -> Unit = {}) {
    val isFocused = LocalWindowInfo.current.isWindowFocused
    var hasTried by remember { mutableStateOf(false) }
    val canBegin = isReady && isFocused && guide.isPending && !guide.isShowing && !hasTried
    LaunchedEffect(guide, canBegin) {
        if (canBegin) {
            delay(CALM)
            snapshotFlow { guide.hasButtons }.first { it }
            hasTried = true
            guide.begin()
        }
    }
    LaunchedEffect(guide, guide.current) { guide.goToCurrent() }
    val latestEnd by rememberUpdatedState(onEnd)
    LaunchedEffect(guide) {
        snapshotFlow { guide.isShowing }.dropWhile { !it }.collectLatest { if (!it && !guide.wasUsed) latestEnd() }
    }
    BackHandler(guide.isShowing, guide::close)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    AnimatedVisibility(guide.isShowing, modifier.fillMaxSize(), fadeIn(tween(240)), fadeOut(tween(180))) {
        GuideVeil(guide) { at ->
            guide.use()
            scope.launch {
                // The page takes touches again once this is gone.
                repeat(2) { withFrameNanos {} }
                view.press(at)
            }
        }
    }
}

/** Dims the page around the button. A touch anywhere goes on; on the button, it also does what it does. */
@Composable
private fun GuideVeil(guide: GuideState, onUse: (Offset) -> Unit) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val opening = remember { Animatable(0f) }
    val target = guide.shown?.let { guide.places[it] }
    LaunchedEffect(target) {
        if (target == null) {
            opening.animateTo(0f, tween(160))
        } else if (opening.value == 0f) {
            hole.snapTo(target)
            opening.animateTo(1f, tween(260))
        } else {
            launch { opening.animateTo(1f, tween(260)) }
            hole.animateTo(target, tween(340))
        }
    }
    val shade = if (moku.isDark) .74f else .56f
    val press = Modifier.pointerInput(guide) {
        detectTapGestures { at ->
            val spot = hole.value.translate(-origin).inflate(6.dp.toPx())
            if (opening.value < 1f || !spot.contains(at)) guide.next() else onUse(at + origin)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .then(if (guide.isShowing) press else Modifier)
            .drawBehind {
                if (opening.value == 0f) return@drawBehind drawRect(Color.Black, alpha = shade)
                val spot = hole.value.translate(-origin).inflate(6.dp.toPx())
                val corner = CornerRadius(min(spot.height / 2, 36.dp.toPx()))
                val around = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addRoundRect(RoundRect(spot, corner))
                }
                drawPath(around, Color.Black, shade)
                drawRoundRect(Color.Black, spot.topLeft, spot.size, corner, alpha = shade * (1 - opening.value))
                drawRoundRect(Color.White, spot.topLeft, spot.size, corner, Stroke(1.5.dp.toPx()), opening.value)
            },
    ) {
        AnimatedContent(
            guide.shown,
            Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(tween(200, 140)) togetherWith fadeOut(tween(110)) },
            label = "guide",
        ) { key ->
            val step = guide.steps.firstOrNull { it.key == key }
            // The label that leaves stays where it was.
            val last = remember { arrayOf(Rect.Zero) }
            guide.places[key.orEmpty()]?.let { last[0] = it }
            // Always as big as the page, or the label would slide in from the middle.
            Box(Modifier.fillMaxSize()) {
                if (step != null) {
                    GuideLabelPlace(last[0].translate(-origin)) {
                        GuideLabel(step, guide.route.indexOf(step.key), guide.route.size, guide::next, guide::close)
                    }
                }
            }
        }
    }
}

/** The touch that was meant for what is under the guide. */
private fun View.press(at: Offset) {
    val start = SystemClock.uptimeMillis()
    listOf(MotionEvent.ACTION_DOWN to start, MotionEvent.ACTION_UP to start + 60).forEach { (action, time) ->
        val event = MotionEvent.obtain(start, time, action, at.x, at.y, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }
}

/** Puts the label next to the button, whole and without covering it. */
@Composable
private fun GuideLabelPlace(button: Rect, content: @Composable () -> Unit) {
    val insets = WindowInsets.safeDrawing
    Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 12.dp.roundToPx()
        val gap = 10.dp.roundToPx()
        val hole = button.inflate(6.dp.toPx()).roundToIntRect()
        val area = IntRect(
            left = insets.getLeft(this, layoutDirection) + margin,
            top = insets.getTop(this) + margin,
            right = constraints.maxWidth - insets.getRight(this, layoutDirection) - margin,
            bottom = constraints.maxHeight - insets.getBottom(this) - margin,
        )
        val width = min(320.dp.roundToPx(), area.width).coerceAtLeast(0)
        val room = labelRoom(hole, width, area, gap)
        val label = measurables.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = room))
        layout(constraints.maxWidth, constraints.maxHeight) {
            label.place(labelSpot(hole, IntSize(label.width, label.height), area, gap))
        }
    }
}

@Composable
private fun GuideLabel(step: GuideStep, index: Int, count: Int, onNext: () -> Unit, onSkip: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val title = stringResource(step.title)
    val position = stringResource(R.string.moku_guide_place, index + 1, count)
    val isLast = index == count - 1
    Column(
        Modifier
            .clip(shape)
            .background(if (moku.isDark) colors.surfaceContainerHigh else colors.background)
            .border(moku.line, moku.lineColor, shape)
            .semantics {
                paneTitle = "$title. $position"
                isTraversalGroup = true
                traversalIndex = -1f
            }
            .padding(start = 18.dp, top = 16.dp, end = 12.dp, bottom = 12.dp),
    ) {
        Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                color = colors.onBackground,
                style = MaterialTheme.typography.titleMedium,
            )
            if (count > 1) GuideDots(index, count, position)
        }
        Text(
            stringResource(step.text),
            Modifier
                .padding(top = 4.dp, end = 6.dp)
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isLast) TextAction(stringResource(R.string.moku_skip), onSkip, Modifier.offset(x = (-10).dp))
            Spacer(Modifier.weight(1f))
            MokuPill(stringResource(if (isLast) R.string.moku_done else R.string.moku_next), onNext)
        }
    }
}

@Composable
private fun GuideDots(index: Int, count: Int, position: String) {
    Row(
        Modifier.padding(start = 12.dp).clearAndSetSemantics { contentDescription = position },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) {
            val isHere = it == index
            Box(
                Modifier
                    .size(if (isHere) 16.dp else 6.dp, 6.dp)
                    .background(if (isHere) colors.primary else colors.onSurfaceVariant.copy(alpha = .35f), CircleShape),
            )
        }
    }
}

/** Moves the list, only if it has to, until the item called [key] and what follows it can be seen. */
suspend fun LazyListState.bring(key: Any, onMove: () -> Unit) {
    withTimeoutOrNull(PATIENCE) { snapshotFlow { layoutInfo.totalItemsCount }.first { it > 0 } } ?: return
    if (layoutInfo.visibleItemsInfo.none { it.key == key } && canScrollBackward) {
        onMove()
        scrollToItem(0)
    }
    repeat(8) {
        val height = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (item != null && item.offset <= height * .6f) return
        onMove()
        val moved = animateScrollBy(if (item == null) height * .6f else item.offset - height * .35f, tween(420))
        if (abs(moved) < 1f) return
    }
}

/** The next button that is on the page, or null after the last one. */
internal fun nextStep(route: List<String>, current: String, isThere: (String) -> Boolean): String? {
    val at = route.indexOf(current)
    return if (at < 0) null else route.drop(at + 1).firstOrNull(isThere)
}

/** How tall the label can be without covering the button. */
internal fun labelRoom(hole: IntRect, width: Int, area: IntRect, gap: Int): Int {
    val fitsBeside = hole.right + gap + width <= area.right || hole.left - gap - width >= area.left
    val room = if (fitsBeside) area.height else max(area.bottom - hole.bottom, hole.top - area.top) - gap
    return room.coerceIn(0, max(area.height, 0))
}

/** Where the label goes: under the button, over it or beside it, always inside [area]. */
internal fun labelSpot(hole: IntRect, label: IntSize, area: IntRect, gap: Int): IntOffset {
    val lowest = max(area.top, area.bottom - label.height)
    val x = (hole.center.x - label.width / 2).coerceIn(area.left, max(area.left, area.right - label.width))
    val y = (hole.center.y - label.height / 2).coerceIn(area.top, lowest)
    return when {
        hole.bottom + gap + label.height <= area.bottom -> IntOffset(x, max(hole.bottom + gap, area.top))
        hole.top - gap - label.height >= area.top -> IntOffset(x, min(hole.top - gap - label.height, lowest))
        hole.right + gap + label.width <= area.right -> IntOffset(hole.right + gap, y)
        hole.left - gap - label.width >= area.left -> IntOffset(hole.left - gap - label.width, y)
        // There is no room on any side: as far from the button as it can be.
        else -> IntOffset(x, if (hole.center.y < area.center.y) lowest else area.top)
    }
}
