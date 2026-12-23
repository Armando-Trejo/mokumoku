package app.mokumoku.ui

import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMark
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.Urbanist
import app.mokumoku.theme.colors
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import eu.kanade.tachiyomi.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the app does, one short scene for each thing. [seconds] leaves time to read once the drawing has ended. */
enum class Scene(@param:StringRes val title: Int, @param:StringRes val text: Int, val seconds: Float) {
    SEARCH(R.string.moku_scene_search, R.string.moku_scene_search_text, 4.8f),
    NOTICES(R.string.moku_scene_notices, R.string.moku_scene_notices_text, 4f),
    DIARY(R.string.moku_scene_diary, R.string.moku_scene_diary_text, 5f),
    FRIENDS(R.string.moku_scene_friends, R.string.moku_scene_friends_text, 4.6f),
    FREE(R.string.moku_scene_free, R.string.moku_scene_free_text, 4f),
}

/** Seconds since the scene began. Read while drawing, so that nothing is composed again on each frame. */
private typealias Clock = () -> Float

private val overshoot = CubicBezierEasing(.2f, 1.4f, .4f, 1f)

private fun Clock.part(from: Float, to: Float, isElastic: Boolean = false): Float {
    val part = ((this() - from) / (to - from)).coerceIn(0f, 1f)
    return if (isElastic) overshoot.transform(part) else FastOutSlowInEasing.transform(part)
}

private fun between(from: Float, to: Float, part: Float) = from + (to - from) * part

/** The scenes play by themselves. A touch goes to the next one, on the left to the one before, and holding stops them. */
@Composable
fun TourScenes(scene: Scene, isShown: Boolean, onScene: (Scene) -> Unit) {
    val context = LocalContext.current
    val isStill = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
            context.getSystemService<AccessibilityManager>()?.isTouchExplorationEnabled == true
    }
    val clock = remember(scene) { Animatable(if (isStill) 1f else 0f) }
    var isHeld by remember { mutableStateOf(false) }
    fun go(by: Int) = Scene.entries.getOrNull(scene.ordinal + by)?.let(onScene)

    LaunchedEffect(scene, isShown, isHeld) {
        if (isStill || !isShown || isHeld) return@LaunchedEffect
        clock.animateTo(1f, tween(((1 - clock.value) * scene.seconds * 1000).toInt(), easing = LinearEasing))
        go(1)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter).clearAndSetSemantics {},
            Arrangement.spacedBy(6.dp),
        ) {
            Scene.entries.forEach { one ->
                val track = colors.primary.copy(alpha = .2f)
                val ink = colors.primary
                Box(
                    Modifier.weight(1f).height(3.dp).clip(CircleShape).drawBehind {
                        drawRect(track)
                        val part = if (one == scene) {
                            clock.value
                        } else if (one < scene) {
                            1f
                        } else {
                            0f
                        }
                        drawRect(ink, size = Size(size.width * part, size.height))
                    },
                )
            }
        }
        val shape = RoundedCornerShape(24.dp)
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = MokuGutter, vertical = 14.dp)
                .clip(shape).background(colors.surfaceContainerLow).halftone(ToneFrom.BottomEnd, alpha = .9f, cell = 9.dp)
                .border(moku.line * 1.5f, moku.lineColor, shape)
                .pointerInput(scene) {
                    detectTapGestures(
                        onPress = {
                            isHeld = true
                            tryAwaitRelease()
                            isHeld = false
                        },
                        onLongPress = {},
                        onTap = { go(if (it.x < size.width * .3f) -1 else 1) },
                    )
                }
                .clearAndSetSemantics {},
            Alignment.Center,
        ) {
            // Drawn for 320 x 300 and enlarged as a picture, whatever the screen or the size of the text.
            val fit = minOf(constraints.maxWidth / 320f, constraints.maxHeight / 300f)
            CompositionLocalProvider(LocalDensity provides Density(fit, 1f)) {
                AnimatedContent(
                    scene,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
                    label = "scene",
                ) { shown ->
                    val time: Clock = { if (shown == scene) clock.value * shown.seconds else shown.seconds }
                    Box(Modifier.size(320.dp, 300.dp)) {
                        when (shown) {
                            Scene.SEARCH -> SearchScene(time)
                            Scene.NOTICES -> NoticesScene(time)
                            Scene.DIARY -> DiaryScene(time)
                            Scene.FRIENDS -> FriendsScene(time)
                            Scene.FREE -> FreeScene(time)
                        }
                    }
                }
            }
        }
        // As tall as the longest text, so that the drawing does not change its size between scenes.
        Box(Modifier.padding(horizontal = MokuGutter).padding(bottom = 6.dp)) {
            Scene.entries.forEach { one ->
                val isThis = one == scene
                Column(
                    Modifier.widthIn(max = 520.dp).graphicsLayer { alpha = if (isThis) 1f else 0f }
                        .then(if (isThis) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    Text(
                        stringResource(one.title),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        stringResource(one.text),
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// region Scenes

private fun Modifier.leave(time: Clock, at: Float) = graphicsLayer { alpha = 1 - time.part(at, at + .4f) }

/** A title written with mistakes, the work it finds, and its pages. */
@Composable
private fun BoxScope.SearchScene(time: Clock) {
    val query = stringResource(R.string.moku_scene_query)
    val written by remember(query) { derivedStateOf { query.take((time.part(.2f, 1.3f) * query.length).toInt()) } }
    Row(
        Modifier.offset(20.dp, 24.dp).size(280.dp, 46.dp).leave(time, 2.4f).card(23.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(MokuIcons.Search, null, Modifier.size(20.dp), colors.onBackground)
        Words(written, 17, FontWeight.Medium)
    }
    repeat(3) { row ->
        Row(
            Modifier.offset(20.dp, (82 + row * 68).dp).width(280.dp).leave(time, 2.4f).rise(time, 1.45f + row * .12f),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Art(Modifier.size(42.dp, 58.dp), Drawing.entries[row], 8.dp)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (row == 0) {
                    Words("Pepper & Carrot", 17, FontWeight.Bold)
                    Words(stringResource(R.string.moku_scene_result), 13, color = colors.onSurfaceVariant)
                } else {
                    Line(if (row == 1) 130.dp else 100.dp, 10.dp)
                    Line(70.dp, 7.dp)
                }
            }
        }
    }
    Touch(time, 2.1f, 110.dp, 111.dp)
    // The cover opens into its first page, and the page turns.
    val first = time
    Box(Modifier.offset(70.dp, 12.dp).size(180.dp, 276.dp).clip(RoundedCornerShape(10.dp)).clipToBounds()) {
        repeat(2) { page ->
            Page(
                Modifier.fillMaxSize().graphicsLayer {
                    val open = first.part(2.4f, 2.9f)
                    if (page == 0) {
                        alpha = if (open > 0) 1f else 0f
                        scaleX = between(.23f, 1f, open)
                        scaleY = between(.21f, 1f, open)
                        transformOrigin = TransformOrigin(0f, .36f)
                    } else {
                        translationX = -(1 - first.part(3.3f, 3.75f)) * size.width * 1.02f
                    }
                },
                isOther = page == 1,
            )
        }
    }
}

/** Saved with a touch, and the notice arrives. */
@Composable
private fun BoxScope.NoticesScene(time: Clock) {
    val saved by remember { derivedStateOf { time() > .75f } }
    Box(
        Modifier.offset(100.dp, 78.dp).graphicsLayer { translationY = between(0f, 26.dp.toPx(), time.part(1.2f, 1.7f)) },
    ) {
        Art(Modifier.size(120.dp, 168.dp), Drawing.EYE, 14.dp)
        Box(
            Modifier.offset(88.dp, 134.dp).size(46.dp).clip(CircleShape).background(colors.primary),
            Alignment.Center,
        ) {
            Icon(
                if (saved) MokuIcons.BookmarkFilled else MokuIcons.Bookmark,
                null,
                Modifier.size(24.dp).graphicsLayer {
                    val beat = 1 + .35f * sin(time.part(.7f, 1.05f) * PI.toFloat())
                    scaleX = beat
                    scaleY = beat
                },
                colors.onPrimary,
            )
        }
    }
    Touch(time, .45f, 211.dp, 235.dp)
    Row(
        Modifier.offset(16.dp, 18.dp).width(288.dp).graphicsLayer {
            val down = time.part(1.5f, 2f, isElastic = true)
            alpha = time.part(1.5f, 1.65f)
            translationY = (down - 1) * 90.dp.toPx()
        }.card(20.dp).padding(12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF0A0A0A)), Alignment.Center) {
            MokuMark(15.dp, color = Color(0xFFFAF9F6))
        }
        Column(Modifier.weight(1f)) {
            Words(stringResource(R.string.moku_scene_notice), 16, FontWeight.Bold)
            Words(stringResource(R.string.moku_scene_notice_text), 13, color = colors.onSurfaceVariant)
        }
        Icon(
            MokuIcons.Bell,
            null,
            Modifier.size(24.dp).graphicsLayer {
                transformOrigin = TransformOrigin(.5f, .1f)
                val swing = ((time() - 1.9f) / 1.1f).coerceIn(0f, 1f)
                rotationZ = sin(swing * 6 * PI.toFloat()) * 22f * (1 - swing)
            },
            colors.onBackground,
        )
    }
}

/** A panel leaves its page and becomes the picture of a review, with its stars. */
@Composable
private fun BoxScope.DiaryScene(time: Clock) {
    Page(
        Modifier.offset(70.dp, 12.dp).size(180.dp, 276.dp).graphicsLayer {
            alpha = 1 - time.part(1.45f, 1.8f)
            translationY = time.part(1.45f, 1.9f) * 40.dp.toPx()
        },
    )
    Column(
        Modifier.offset(24.dp, 22.dp).size(272.dp, 256.dp).graphicsLayer {
            alpha = time.part(1.45f, 1.8f)
            translationY = (1 - time.part(1.45f, 1.9f)) * 50.dp.toPx()
        }.card(22.dp).padding(start = 16.dp, end = 16.dp, top = 150.dp),
        Arrangement.spacedBy(9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(5) { star ->
                Box {
                    Icon(MokuIcons.Star, null, Modifier.size(26.dp), colors.onBackground)
                    Icon(
                        MokuIcons.StarFilled,
                        null,
                        Modifier.size(26.dp).graphicsLayer {
                            val on = time.part(2f + star * .16f, 2.3f + star * .16f, isElastic = true)
                            scaleX = on
                            scaleY = on
                        },
                        colors.primary,
                    )
                }
            }
        }
        val review = stringResource(R.string.moku_scene_review)
        val written by remember(review) { derivedStateOf { review.take((time.part(2.9f, 3.6f) * review.length).toInt()) } }
        Words(written, 18, FontWeight.Bold)
        Words(stringResource(R.string.moku_scene_review_facts), 13, color = colors.onSurfaceVariant)
    }
    // From its place in the page to its place in the card.
    val ink = colors.primary
    Box(
        Modifier.offset(70.dp, 12.dp).graphicsLayer {
            val go = time.part(1.2f, 1.75f)
            alpha = if (time() > 1.05f) 1f else 0f
            translationX = between(8.dp.toPx(), (-34).dp.toPx(), go)
            translationY = between(176.dp.toPx(), 22.dp.toPx(), go)
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = between(164f / 248f, 1f, go)
            scaleY = between(92f / 116f, 1f, go)
        },
    ) { Art(Modifier.size(248.dp, 116.dp), Drawing.EYE, 12.dp) }
    Canvas(Modifier.fillMaxSize()) {
        val close = time.part(.3f, .95f)
        val gone = time.part(1.1f, 1.3f)
        if (gone == 1f) return@Canvas
        val from = Offset(between(58f, 74f, close).dp.toPx(), between(2f, 184f, close).dp.toPx())
        val to = Offset(between(262f, 246f, close).dp.toPx(), between(298f, 284f, close).dp.toPx())
        corners(from, to, ink.copy(alpha = 1 - gone))
    }
}

/** Who reads along, how far they are, and the comments that wait until the chapter ends. */
@Composable
private fun BoxScope.FriendsScene(time: Clock) {
    val names = listOf("Ana", "Leo", stringResource(R.string.moku_scene_you))
    Column(
        Modifier.offset(20.dp, 18.dp).width(280.dp).card(20.dp).padding(14.dp),
        Arrangement.spacedBy(11.dp),
    ) {
        Words(stringResource(R.string.moku_scene_group), 13, color = colors.onSurfaceVariant)
        names.forEachIndexed { index, name ->
            val ink = colors.primary
            val track = colors.outline
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (index == 2) colors.primary else colors.onBackground),
                    Alignment.Center,
                ) { Words(name.take(1), 14, FontWeight.Bold, if (index == 2) colors.onPrimary else colors.background) }
                Words(name, 15, FontWeight.SemiBold, modifier = Modifier.width(36.dp))
                Box(
                    Modifier.weight(1f).height(8.dp).clip(CircleShape).drawBehind {
                        drawRect(track)
                        val part = when (index) {
                            0 -> time.part(.1f, .8f)
                            1 -> time.part(.2f, 1.3f)
                            else -> between(.25f, 1f, time.part(.9f, 1.9f))
                        }
                        drawRect(ink, size = Size(size.width * part, size.height))
                    },
                )
            }
        }
    }
    Column(
        Modifier.offset(20.dp, 186.dp).size(280.dp, 92.dp).graphicsLayer { alpha = 1 - time.part(2f, 2.2f) }.card(20.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(MokuIcons.Lock, null, Modifier.size(24.dp), colors.onBackground)
        Words(stringResource(R.string.moku_scene_locked), 14, FontWeight.SemiBold)
    }
    Bubble(time, 2.15f, stringResource(R.string.moku_scene_comment_one), Modifier.offset(20.dp, 186.dp), isMine = false)
    Bubble(time, 2.6f, stringResource(R.string.moku_scene_comment_two), Modifier.align(Alignment.TopEnd).offset((-20).dp, 236.dp), isMine = true)
}

/** Three advantages, each with its mark. */
@Composable
private fun BoxScope.FreeScene(time: Clock) {
    val lines = listOf(
        MokuIcons.Heart to R.string.moku_scene_no_payments,
        MokuIcons.Flag to R.string.moku_scene_no_ads,
        MokuIcons.Download to R.string.moku_scene_offline,
    )
    lines.forEachIndexed { index, (icon, text) -> Advantage(time, .2f + index * .65f, index, icon, stringResource(text)) }
}

@Composable
private fun Advantage(time: Clock, from: Float, index: Int, icon: ImageVector, text: String) {
    val ink = colors.primary
    val onInk = colors.onPrimary
    Row(
        Modifier.offset(20.dp, (30 + index * 84).dp).size(280.dp, 72.dp).rise(time, from).card(22.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(28.dp), colors.onBackground)
        Words(text, 19, FontWeight.Bold, modifier = Modifier.weight(1f))
        Canvas(Modifier.size(34.dp)) {
            val round = time.part(from + .25f, from + .6f, isElastic = true)
            drawCircle(ink, size.minDimension / 2 * round)
            val drawn = time.part(from + .5f, from + .8f)
            if (drawn == 0f) return@Canvas
            val a = Offset(size.width * .29f, size.height * .52f)
            val b = Offset(size.width * .44f, size.height * .67f)
            val c = Offset(size.width * .72f, size.height * .36f)
            val down = (drawn * 3).coerceAtMost(1f)
            val up = ((drawn - 1 / 3f) * 1.5f).coerceIn(0f, 1f)
            val stroke = 3.dp.toPx()
            drawLine(onInk, a, a + (b - a) * down, stroke, StrokeCap.Round)
            if (up > 0) drawLine(onInk, b, b + (c - b) * up, stroke, StrokeCap.Round)
        }
    }
}

// endregion

// region Pieces

@Composable
private fun Words(text: String, size: Int, weight: FontWeight = FontWeight.Medium, color: Color = colors.onBackground, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier,
        style = TextStyle(color, size.sp, weight, fontFamily = Urbanist, lineHeight = (size * 1.2f).sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )

@Composable
private fun Line(width: Dp, height: Dp) = Spacer(Modifier.size(width, height).clip(CircleShape).background(colors.outline))

@Composable
private fun Modifier.card(radius: Dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return clip(shape).background(colors.background).border(1.2.dp, moku.lineColor, shape)
}

private fun Modifier.rise(time: Clock, from: Float) = graphicsLayer {
    val part = time.part(from, from + .4f)
    alpha = part
    translationY = (1 - part) * 22.dp.toPx()
}

/** The finger: a circle that lands and spreads. */
@Composable
private fun Touch(time: Clock, at: Float, x: Dp, y: Dp) {
    val ink = colors.primary
    Canvas(Modifier.fillMaxSize()) {
        val part = time.part(at, at + .5f)
        if (part == 0f || part == 1f) return@Canvas
        val center = Offset(x.toPx(), y.toPx())
        drawCircle(ink.copy(alpha = .3f * (1 - part)), between(10f, 34f, part).dp.toPx(), center)
        drawCircle(ink.copy(alpha = 1 - part), between(10f, 34f, part).dp.toPx(), center, style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun Bubble(time: Clock, from: Float, text: String, modifier: Modifier, isMine: Boolean) {
    val shape = RoundedCornerShape(16.dp, 16.dp, if (isMine) 4.dp else 16.dp, if (isMine) 16.dp else 4.dp)
    Box(
        modifier.graphicsLayer {
            val part = time.part(from, from + .4f, isElastic = true)
            transformOrigin = TransformOrigin(if (isMine) 1f else 0f, 1f)
            alpha = time.part(from, from + .15f)
            scaleX = part
            scaleY = part
        }.clip(shape).background(if (isMine) colors.primary else colors.background).border(1.2.dp, moku.lineColor, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { Words(text, 15, FontWeight.SemiBold, if (isMine) colors.onPrimary else colors.onBackground) }
}

/** A page of manga: two panels over a wide one. Always black on white, as on paper. */
@Composable
private fun Page(modifier: Modifier, isOther: Boolean = false) = Box(modifier.background(Color.White, RoundedCornerShape(10.dp))) {
    val drawings = if (isOther) listOf(Drawing.RUSH, Drawing.EYE, Drawing.HILLS) else listOf(Drawing.HILLS, Drawing.RUSH, Drawing.EYE)
    Art(Modifier.offset(8.dp, 8.dp).size(if (isOther) 72.dp else 164.dp, if (isOther) 160.dp else 76.dp), drawings[0], 0.dp)
    if (isOther) {
        Art(Modifier.offset(86.dp, 8.dp).size(86.dp, 76.dp), drawings[1], 0.dp)
        Art(Modifier.offset(86.dp, 92.dp).size(86.dp, 76.dp), drawings[0], 0.dp)
    } else {
        Art(Modifier.offset(8.dp, 92.dp).size(164.dp, 76.dp), drawings[1], 0.dp)
    }
    Art(Modifier.offset(8.dp, 176.dp).size(164.dp, 92.dp), drawings[2], 0.dp)
}

private enum class Drawing { HILLS, RUSH, EYE }

private val pen = Color(0xFF0A0A0A)

/** Small ink drawings, made here so that they weigh nothing and belong to nobody else. */
@Composable
private fun Art(modifier: Modifier, drawing: Drawing, radius: Dp) = Canvas(modifier.clip(RoundedCornerShape(radius)).background(Color.White)) {
    when (drawing) {
        Drawing.HILLS -> hills()
        Drawing.RUSH -> rush()
        Drawing.EYE -> eye()
    }
    drawRoundRect(pen, cornerRadius = CornerRadius(radius.toPx()), style = Stroke(3.dp.toPx()))
}

/** Dots that shrink towards the top. */
private fun DrawScope.tone(from: Float, to: Float, largest: Float = .5f) {
    val cell = 5.dp.toPx()
    var row = 0
    var y = from
    while (y < to) {
        val radius = cell * largest * ((y - from) / (to - from)).coerceIn(.12f, 1f)
        var x = if (row % 2 == 0) 0f else cell / 2
        while (x < size.width + cell) {
            drawCircle(pen, radius, Offset(x, y))
            x += cell
        }
        y += cell * .87f
        row++
    }
}

private fun DrawScope.hills() {
    tone(0f, size.height * .8f, .42f)
    drawCircle(Color.White, size.minDimension * .26f, Offset(size.width * .7f, size.height * .36f))
    drawCircle(pen, size.minDimension * .26f, Offset(size.width * .7f, size.height * .36f), style = Stroke(1.6.dp.toPx()))
    drawPath(
        Path().apply {
            moveTo(0f, size.height * .78f)
            lineTo(size.width * .3f, size.height * .42f)
            lineTo(size.width * .5f, size.height * .72f)
            lineTo(size.width * .66f, size.height * .58f)
            lineTo(size.width, size.height * .86f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        },
        pen,
    )
}

/** Speed lines around what is said. */
private fun DrawScope.rush() {
    val center = Offset(size.width * .5f, size.height * .5f)
    val far = size.width + size.height
    repeat(46) { index ->
        val angle = index / 46f * 2 * PI.toFloat()
        val open = .02f + .022f * ((index * 7) % 5) / 4
        val near = .62f + .16f * ((index * 5) % 7) / 6
        val start = Offset(center.x + cos(angle) * size.width * near / 2, center.y + sin(angle) * size.height * near / 2)
        drawPath(
            Path().apply {
                moveTo(start.x, start.y)
                lineTo(center.x + cos(angle - open) * far, center.y + sin(angle - open) * far)
                lineTo(center.x + cos(angle + open) * far, center.y + sin(angle + open) * far)
                close()
            },
            pen,
        )
    }
    val tall = size.minDimension * .34f
    val wide = tall * .2f
    listOf(-.16f, .16f).forEach {
        val x = center.x + it * tall
        drawPath(
            Path().apply {
                moveTo(x - wide * .7f, center.y - tall * .6f)
                lineTo(x + wide * .7f, center.y - tall * .6f)
                lineTo(x + wide * .3f, center.y + tall * .2f)
                lineTo(x - wide * .3f, center.y + tall * .2f)
                close()
            },
            pen,
        )
        drawCircle(pen, wide * .5f, Offset(x, center.y + tall * .5f))
    }
}

/** A gaze, close up. */
private fun DrawScope.eye() {
    tone(size.height * .5f, size.height, .4f)
    val center = Offset(size.width * .5f, size.height * .54f)
    val w = minOf(size.width * .44f, size.height * .62f)
    val h = w * .62f
    val lid = Path().apply {
        moveTo(center.x - w, center.y + h * .1f)
        quadraticTo(center.x - w * .2f, center.y - h * 1.15f, center.x + w, center.y - h * .1f)
        quadraticTo(center.x + w * .1f, center.y + h * 1.25f, center.x - w, center.y + h * .1f)
        close()
    }
    drawPath(lid, Color.White)
    drawPath(lid, pen, style = Stroke(1.6.dp.toPx()))
    drawCircle(pen, h * .56f, center)
    drawCircle(Color.White, h * .2f, center + Offset(-h * .18f, -h * .22f))
    drawCircle(Color.White, h * .09f, center + Offset(h * .2f, h * .2f))
    drawPath(
        Path().apply {
            moveTo(center.x - w * 1.08f, center.y + h * .12f)
            quadraticTo(center.x - w * .2f, center.y - h * 1.5f, center.x + w * 1.12f, center.y - h * .2f)
            quadraticTo(center.x - w * .1f, center.y - h * .95f, center.x - w * 1.08f, center.y + h * .12f)
            close()
        },
        pen,
    )
    drawPath(
        Path().apply {
            moveTo(center.x - w * .95f, center.y - h * 1.05f)
            quadraticTo(center.x, center.y - h * 1.75f, center.x + w, center.y - h * 1.02f)
            quadraticTo(center.x, center.y - h * 1.42f, center.x - w * .95f, center.y - h * 1.05f)
            close()
        },
        pen,
    )
}

/** The four corners of what is being cut. */
private fun DrawScope.corners(from: Offset, to: Offset, color: Color) {
    val arm = 20.dp.toPx()
    val stroke = 5.dp.toPx()
    listOf(from.x to 1, to.x to -1).forEach { (x, right) ->
        listOf(from.y to 1, to.y to -1).forEach { (y, down) ->
            drawLine(color, Offset(x, y), Offset(x + arm * right, y), stroke, StrokeCap.Round)
            drawLine(color, Offset(x, y), Offset(x, y + arm * down), stroke, StrokeCap.Round)
        }
    }
}

// endregion
