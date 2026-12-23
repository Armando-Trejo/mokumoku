package app.mokumoku.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mokumoku.data.Avatars
import app.mokumoku.data.CoverChoice
import app.mokumoku.data.Covers
import app.mokumoku.data.MokuProfile
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SocialRepository
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.NightTheme
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Side of the photo that is saved. Enough for the profile, and light enough to live in the free plan. */
private const val PHOTO_SIDE = 256
private const val CORNER = .28f

/** The shape an image is framed with: [ratio] is width over height, and [corner] a part of the width. */
enum class CropShape(val ratio: Float, val corner: Float, val done: Int) {
    Photo(1f, CORNER, R.string.moku_use_photo),
    Cover(2f / 3f, .1f, R.string.moku_use_cover),
}

/** The photo of [uid], or null. Whoever has no account yet, or is signed in, is on this device. */
@Composable
fun rememberAvatar(uid: String, since: Long = 0): File? {
    val avatars = remember { Injekt.get<Avatars>() }
    val social = remember { Injekt.get<SocialRepository>() }
    val profile by remember { Injekt.get<MokuStore>() }.profile.collectAsState()
    val user by social.user.collectAsState()
    if (uid.isEmpty() || uid == user?.uid) return profile.avatarPath?.let(::File)
    val files by avatars.files.collectAsState()
    LaunchedEffect(uid, since) { avatars.load(uid, since) }
    return files[uid]?.takeIf { it.length() > 0 }
}

/** The image behind the header of a profile. [uid] is null for one's own. */
@Composable
fun rememberBanner(uid: String?, profile: MokuProfile): Any? {
    val covers = remember { Injekt.get<Covers>() }
    val arrived by covers.arrived.collectAsState()
    val choice = CoverChoice.banner(profile.bannerAt) ?: return profile.bannerUrl
    LaunchedEffect(uid, choice) { covers.load(uid, choice) }
    return remember(uid, choice, arrived) { covers.file(uid, choice) } ?: profile.bannerUrl
}

/** The photo of a person, or the first letter of the name. */
@Composable
fun Avatar(uid: String, name: String, modifier: Modifier = Modifier, size: Dp = 40.dp, filled: Boolean = false) {
    val photo = rememberAvatar(uid)
    Box(modifier) {
        Seal(name.trimStart('@').take(1).uppercase(), size = size, filled = filled)
        if (photo != null) AvatarPhoto(photo, size, if (filled) colors.onBackground else moku.lineColor, if (filled) 2.dp else moku.line)
    }
}

@Composable
fun AvatarPhoto(photo: File, size: Dp, line: Color, width: Dp) {
    val shape = RoundedCornerShape(size * CORNER)
    AsyncImage(photo, null, Modifier.size(size).clip(shape).border(width, line, shape), contentScale = ContentScale.Crop)
}

/** Over the banner of the profile, which is always dark. [onClick] is there only in one's own. */
@Composable
fun HeaderAvatar(photo: File?, onClick: (() -> Unit)?) {
    if (photo == null && onClick == null) return
    val size = 72.dp
    val shape = RoundedCornerShape(size * CORNER)
    val label = stringResource(R.string.moku_change_photo)
    Box(
        Modifier.size(size).clip(shape).background(Color.Black.copy(alpha = .55f)).then(
            if (onClick != null) {
                Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }
            } else {
                Modifier
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            AvatarPhoto(photo, size, Color.White.copy(alpha = .85f), 1.5.dp)
        } else {
            Box(Modifier.fillMaxSize().border(1.5.dp, Color.White.copy(alpha = .85f), shape))
            Icon(MokuIcons.Profile, null, Modifier.size(32.dp), Color.White)
        }
    }
}

/** From the phone or from a saved panel. */
@Composable
fun PhotoSheet(onDismiss: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val store = remember { Injekt.get<MokuStore>() }
    val panels by store.panels.collectAsState()
    val profile by store.profile.collectAsState()
    var chosen by remember { mutableStateOf<Any?>(null) }
    // The system picker hands over one image: the app needs no permission to see the gallery.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) chosen = uri
    }
    chosen?.let {
        PhotoCropper(it, { chosen = null }, onDismiss)
        return
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_photo)) {
        MokuRow(
            stringResource(R.string.moku_photo_phone),
            icon = MokuIcons.Image,
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        )
        if (profile.avatarPath != null) {
            MokuRow(stringResource(R.string.moku_remove_photo), icon = MokuIcons.Trash, onClick = {
                social.removeAvatar()
                onDismiss()
            }, trailing = {})
        }
        Column(Modifier.padding(top = 10.dp)) { SectionTitle(stringResource(R.string.moku_photo_panel), seal = "絵") }
        if (panels.isEmpty()) {
            Text(
                stringResource(R.string.moku_panels_empty),
                Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        } else {
            LazyRow(
                Modifier.padding(vertical = 10.dp),
                contentPadding = PaddingValues(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(panels, key = { it.id }) { panel ->
                    val shape = RoundedCornerShape(20.dp)
                    AsyncImage(
                        File(panel.path),
                        stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter),
                        Modifier.size(120.dp).clip(shape).border(moku.line, colors.outlineVariant, shape)
                            .clickable(role = Role.Button) { chosen = File(panel.path) },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}

/** Moves and enlarges the image behind a frame with the shape of the photo. */
@Composable
fun PhotoCropper(source: Any, onClose: () -> Unit, onDone: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    PhotoCropper(source, onClose, onDone, CropShape.Photo, PHOTO_SIDE, onUntouched = null) { social.setAvatar(it) }
}

/** [onSave] gets an image [width] pixels wide. [onUntouched] is used instead when nothing was moved. */
@Composable
fun PhotoCropper(
    source: Any,
    onClose: () -> Unit,
    onDone: () -> Unit,
    shape: CropShape,
    width: Int,
    onUntouched: (() -> Unit)?,
    onSave: suspend (Bitmap) -> Unit,
) = NightTheme { CropperDialog(source, onClose, onDone, shape, width, onUntouched, onSave) }

@Composable
private fun CropperDialog(
    source: Any,
    onClose: () -> Unit,
    onDone: () -> Unit,
    shape: CropShape,
    target: Int,
    onUntouched: (() -> Unit)?,
    onSave: suspend (Bitmap) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.moku_photo_failed)
    var mono by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Through Coil, which turns photos the way they were taken and never loads them whole.
    val loaded by produceState<Result<Bitmap>?>(null, source) {
        value = runCatching {
            val request = ImageRequest.Builder(context).data(source).size(1600).allowHardware(false).build()
            checkNotNull(context.imageLoader.execute(request).image).toBitmap()
        }
    }
    LaunchedEffect(loaded) {
        if (loaded?.isFailure == true) {
            context.toast(failed)
            onClose()
        }
    }
    val bitmap = loaded?.getOrNull()

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (bitmap == null) {
                Spinner(modifier = Modifier.align(Alignment.Center))
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val across = with(LocalDensity.current) { min((maxWidth - MokuGutter * 2).toPx(), maxHeight.toPx() * .6f * shape.ratio) }
                    val down = across / shape.ratio
                    val base = max(across / bitmap.width, down / bitmap.height)

                    fun limited(value: Offset, scale: Float): Offset {
                        val x = max(0f, (bitmap.width * base * scale - across) / 2)
                        val y = max(0f, (bitmap.height * base * scale - down) / 2)
                        return Offset(value.x.coerceIn(-x, x), value.y.coerceIn(-y, y))
                    }
                    val image = remember(bitmap) { bitmap.asImageBitmap() }
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(bitmap, across) {
                            detectTransformGestures { centroid, pan, change, _ ->
                                val next = (zoom * change).coerceIn(1f, 6f)
                                // What is between the fingers stays between the fingers.
                                val finger = centroid - Offset(size.width / 2f, size.height / 2f)
                                offset = limited(finger - (finger - offset) * (next / zoom) + pan, next)
                                zoom = next
                            }
                        },
                    ) {
                        val scale = base * zoom
                        val width = bitmap.width * scale
                        val height = bitmap.height * scale
                        clipRect {
                            drawImage(
                                image,
                                dstOffset = IntOffset(
                                    (center.x + offset.x - width / 2).toInt(),
                                    (center.y + offset.y - height / 2).toInt(),
                                ),
                                dstSize = IntSize(width.toInt(), height.toInt()),
                                colorFilter = if (mono) InkOnly else null,
                            )
                        }
                        val frame = RoundRect(
                            center.x - across / 2,
                            center.y - down / 2,
                            center.x + across / 2,
                            center.y + down / 2,
                            CornerRadius(across * shape.corner),
                        )
                        val veil = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(Offset.Zero, Size(size.width, size.height)))
                            addRoundRect(frame)
                        }
                        drawPath(veil, Color.Black.copy(alpha = .72f))
                        drawPath(Path().apply { addRoundRect(frame) }, Color.White, style = Stroke(2.dp.toPx()))
                    }
                    Row(
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp)
                            .background(Color(0xE6000000), RoundedCornerShape(32.dp)).padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MokuChip(stringResource(R.string.moku_mono), mono, { mono = !mono })
                        MokuPill(
                            stringResource(shape.done),
                            {
                                isSaving = true
                                scope.launch {
                                    runCatching {
                                        if (onUntouched != null && !mono && zoom == 1f && offset == Offset.Zero) {
                                            onUntouched()
                                        } else {
                                            onSave(bitmap.framed(target, shape.ratio, across / (base * zoom), offset / (base * zoom), mono))
                                        }
                                    }
                                        .onSuccess { onDone() }
                                        .onFailure {
                                            isSaving = false
                                            context.toast(failed)
                                        }
                                }
                            },
                            icon = MokuIcons.Check,
                            busy = isSaving,
                            enabled = !isSaving,
                        )
                    }
                }
            }
            Row(
                // A tall image reaches up here.
                Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Black, .7f to Color.Black, 1f to Color.Transparent))
                    .statusBarsPadding().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_close), onClose, style = IconStyle.OnImage)
                Text(
                    stringResource(R.string.moku_photo_hint),
                    Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
        }
    }
}

/** The frame [across] pixels wide whose centre is [offset] away from that of the image, made [target] pixels wide. */
private fun Bitmap.framed(target: Int, ratio: Float, across: Float, offset: Offset, mono: Boolean): Bitmap {
    val out = Bitmap.createBitmap(target, (target / ratio).toInt(), Bitmap.Config.ARGB_8888)
    val scale = target / across
    val left = out.width / 2f + (offset.x - width / 2f) * scale
    val top = out.height / 2f + (offset.y - height / 2f) * scale
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    if (mono) {
        paint.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
    }
    // Halving first keeps the lines of a panel clean when it is made much smaller.
    var image = this
    while (image.width * .5f >= width * scale && image.width > 1 && image.height > 1) {
        image = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
    }
    val whole = RectF(left, top, left + width * scale, top + height * scale)
    android.graphics.Canvas(out).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(image, null, whole, paint)
    }
    return out
}
