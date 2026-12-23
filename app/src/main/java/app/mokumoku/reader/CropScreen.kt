package app.mokumoku.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.data.SocialRepository
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.NightTheme
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.min

/** Draws a frame over a panel and adjusts it, side by side, before keeping it. */
@Composable
internal fun CropScreen(crop: ReaderPanel.Crop, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(crop) { crop.page.asImageBitmap() }
    // In pixels of the page, so it stays in place when the phone is turned.
    var area by remember(crop) { mutableStateOf<Rect?>(null) }
    var held by remember { mutableStateOf<Held?>(null) }
    var mono by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val saved = stringResource(R.string.moku_panel_saved)
    val failed = stringResource(R.string.moku_panel_failed)
    val page = Size(image.width.toFloat(), image.height.toFloat())
    val isReady = area != null && held?.isNew != true
    BackHandler(onBack = onClose)

    NightTheme {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // The page is a little smaller than the screen: every corner of it can be reached, away from the buttons
            // and from the edges where the phone goes back.
            Canvas(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(start = 24.dp, top = 76.dp, end = 24.dp, bottom = 100.dp)
                    .pointerInput(crop) {
                        val view = View(page, Size(size.width.toFloat(), size.height.toFloat()))
                        val least = LEAST.toPx() / view.scale
                        var from = Offset.Zero
                        var before: Rect? = null
                        detectDragGestures(
                            onDragStart = { finger ->
                                from = view.toPage(finger)
                                before = area
                                held = Held(before?.let { CropFrame.grip(it, from, REACH.toPx() / view.scale) }, from)
                            },
                            onDragCancel = {
                                area = before
                                held = null
                            },
                            onDragEnd = {
                                // A tap that slipped is not a panel.
                                if (held?.isNew == true) area = area?.takeIf { it.width >= least && it.height >= least }
                                held = null
                            },
                        ) { change, _ ->
                            change.consume()
                            val finger = view.toPage(change.position)
                            val grip = held?.grip
                            val start = before
                            area = if (grip == null || start == null) {
                                CropFrame.between(from, finger, page)
                            } else {
                                CropFrame.drag(start, grip, finger - from, page, least)
                            }
                            held = held?.copy(finger = finger)
                        }
                    },
            ) {
                val view = View(page, size)
                val selection = area
                drawPage(image, view, selection, mono)
                if (selection != null) {
                    val frame = view.toScreen(selection)
                    if (held != null) drawThirds(frame)
                    if (held?.isNew != true) drawHandles(frame)
                    held?.takeIf { it.grip?.isMove != true }?.let { drawLoupe(image, view, selection, it, mono) }
                }
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MokuIconButton(
                    icon = MokuIcons.Close,
                    description = stringResource(R.string.moku_close),
                    onClick = onClose,
                    style = IconStyle.OnImage,
                )
                Text(
                    stringResource(if (isReady) R.string.moku_crop_adjust else R.string.moku_crop_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
            if (isReady) {
                Row(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MokuIconButton(
                        icon = MokuIcons.Reread,
                        description = stringResource(R.string.moku_crop_again),
                        onClick = { area = null },
                        style = IconStyle.OnImage,
                    )
                    MokuChip(stringResource(R.string.moku_mono), mono, { mono = !mono })
                    MokuPill(
                        text = stringResource(R.string.moku_save_panel),
                        icon = MokuIcons.Bookmark,
                        busy = isSaving,
                        enabled = !isSaving,
                        onClick = {
                            val selected = area ?: return@MokuPill
                            isSaving = true
                            scope.launch {
                                runCatching {
                                    Injekt.get<SocialRepository>().savePanel(crop.page.cut(selected, mono), crop.work, crop.chapter)
                                }.onSuccess {
                                    context.toast(saved)
                                    onClose()
                                }.onFailure {
                                    isSaving = false
                                    context.toast(failed)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

/** What the finger is doing. Without a [grip] it is drawing a new frame. */
private data class Held(val grip: Grip?, val finger: Offset) {
    val isNew get() = grip == null
}

/** Where the page is inside the space it has. */
private class View(page: Size, space: Size) {
    val scale = min(space.width / page.width, space.height / page.height)
    private val origin = Offset((space.width - page.width * scale) / 2, (space.height - page.height * scale) / 2)
    val frame = Rect(origin, page * scale)

    fun toPage(point: Offset) = (point - origin) / scale
    fun toScreen(area: Rect) = Rect(area.topLeft * scale + origin, area.size * scale)
}

private fun DrawScope.drawPage(image: ImageBitmap, view: View, selection: Rect?, mono: Boolean) {
    withTransform({
        translate(view.frame.left, view.frame.top)
        scale(view.scale, view.scale, Offset.Zero)
    }) { drawImage(image, colorFilter = if (mono) MONO else null) }
    val veil = Color.Black.copy(alpha = if (selection == null) .35f else .66f)
    // One veil with a hole: four pieces side by side leave a thin line at the seams.
    val hole = selection?.let(view::toScreen) ?: Rect.Zero
    clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) { drawRect(veil, view.frame.topLeft, view.frame.size) }
    if (selection != null) {
        // Black under white: it is seen over paper and over ink.
        drawRect(Color.Black, hole.topLeft, hole.size, style = Stroke(4.dp.toPx()))
        drawRect(Color.White, hole.topLeft, hole.size, style = Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.drawThirds(frame: Rect) {
    for (third in 1..2) {
        val x = frame.left + frame.width * third / 3
        val y = frame.top + frame.height * third / 3
        for ((color, width) in listOf(Color.Black.copy(alpha = .4f) to 2.dp, Color.White.copy(alpha = .7f) to 1.dp)) {
            drawLine(color, Offset(x, frame.top), Offset(x, frame.bottom), width.toPx())
            drawLine(color, Offset(frame.left, y), Offset(frame.right, y), width.toPx())
        }
    }
}

private fun DrawScope.drawHandles(frame: Rect) {
    val radius = 9.dp.toPx()
    val ring = 2.dp.toPx()
    for (corner in listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight)) {
        drawCircle(Color.Black, radius + ring, corner)
        drawCircle(Color.White, radius, corner)
    }
    val long = 26.dp.toPx()
    val short = 7.dp.toPx()

    fun bar(center: Offset, width: Float, height: Float) {
        for ((color, extra) in listOf(Color.Black to ring, Color.White to 0f)) {
            val size = Size(width + extra * 2, height + extra * 2)
            drawRoundRect(color, center - Offset(size.width / 2, size.height / 2), size, CornerRadius(size.minDimension / 2))
        }
    }
    // Only where they do not touch the corners.
    if (frame.width > long * 3) {
        bar(frame.topCenter, long, short)
        bar(frame.bottomCenter, long, short)
    }
    if (frame.height > long * 3) {
        bar(frame.centerLeft, short, long)
        bar(frame.centerRight, short, long)
    }
}

/** What is under the finger, enlarged at the other end of the page. */
private fun DrawScope.drawLoupe(image: ImageBitmap, view: View, selection: Rect, held: Held, mono: Boolean) {
    val finger = held.finger
    val grip = held.grip
    // The side it adjusts, at the height of the finger. When drawing, the corner that follows it.
    val point = Offset(
        when {
            grip == null -> finger.x.coerceIn(selection.left, selection.right)
            grip.left -> selection.left
            grip.right -> selection.right
            else -> finger.x.coerceIn(selection.left, selection.right)
        },
        when {
            grip == null -> finger.y.coerceIn(selection.top, selection.bottom)
            grip.top -> selection.top
            grip.bottom -> selection.bottom
            else -> finger.y.coerceIn(selection.top, selection.bottom)
        },
    )
    val side = min(132.dp.toPx(), view.frame.width * .42f)
    val gap = 10.dp.toPx()
    val onScreen = finger * view.scale + view.frame.topLeft
    val isFingerLeft = onScreen.x < view.frame.center.x
    val box = Rect(
        Offset(if (isFingerLeft) view.frame.right - side - gap else view.frame.left + gap, view.frame.top + gap),
        Size(side, side),
    )
    val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius(side * .2f))) }
    val zoom = view.scale * LOUPE
    clipPath(shape) {
        drawRect(Color.Black, box.topLeft, box.size)
        withTransform({
            translate(box.center.x - point.x * zoom, box.center.y - point.y * zoom)
            scale(zoom, zoom, Offset.Zero)
        }) { drawImage(image, colorFilter = if (mono) MONO else null) }
        val hole = Rect(box.center + (selection.topLeft - point) * zoom, selection.size * zoom)
        clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) {
            drawRect(Color.Black.copy(alpha = .55f), box.topLeft, box.size)
        }
        drawRect(Color.Black, hole.topLeft, hole.size, style = Stroke(4.dp.toPx()))
        drawRect(Color.White, hole.topLeft, hole.size, style = Stroke(2.dp.toPx()))
    }
    drawPath(shape, Color.Black, style = Stroke(5.dp.toPx()))
    drawPath(shape, Color.White, style = Stroke(2.dp.toPx()))
}

private val MONO = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private val REACH = 32.dp
private val LEAST = 44.dp
private const val LOUPE = 2.6f

private fun Bitmap.cut(area: Rect, mono: Boolean): Bitmap {
    val left = area.left.toInt().coerceIn(0, width - 1)
    val top = area.top.toInt().coerceIn(0, height - 1)
    val w = area.width.toInt().coerceIn(1, width - left)
    val h = area.height.toInt().coerceIn(1, height - top)
    val cut = Bitmap.createBitmap(this, left, top, w, h)
    if (!mono) return cut
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint().apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix().apply { setSaturation(0f) },
        )
    }
    android.graphics.Canvas(out).drawBitmap(cut, 0f, 0f, paint)
    return out
}
