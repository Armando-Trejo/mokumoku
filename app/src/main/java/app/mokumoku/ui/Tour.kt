package app.mokumoku.ui

import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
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
import kotlin.math.sin

/** What the app does, one short scene for each thing. [seconds] leaves time to read once the drawing has ended, before [PACE]. */
enum class Scene(@param:StringRes val title: Int, @param:StringRes val text: Int, val seconds: Float) {
    SEARCH(R.string.moku_scene_search, R.string.moku_scene_search_text, 5.4f),
    NOTICES(R.string.moku_scene_notices, R.string.moku_scene_notices_text, 4f),
    DIARY(R.string.moku_scene_diary, R.string.moku_scene_diary_text, 5f),
    FRIENDS(R.string.moku_scene_friends, R.string.moku_scene_friends_text, 4.6f),
    FREE(R.string.moku_scene_free, R.string.moku_scene_free_text, 4f),
}

/** Seconds since the scene began. Read while drawing, so that nothing is composed again on each frame. */
private typealias Clock = () -> Float

/** How much slower than written everything plays: the text and the pages have to be read at ease. */
private const val PACE = 1.7f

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
        clock.animateTo(1f, tween(((1 - clock.value) * scene.seconds * PACE * 1000).toInt(), easing = LinearEasing))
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
            val credit = with(LocalDensity.current) { 26.dp.toPx() }
            val fit = minOf(constraints.maxWidth / 320f, (constraints.maxHeight - credit * 2) / 300f)
            CompositionLocalProvider(LocalDensity provides Density(fit, 1f)) {
                AnimatedContent(
                    scene,
                    transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(260)) },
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
            // Its author lets anyone use the manga as long as this is said next to it.
            Text(
                "Give My Regards to Black Jack · SHUHO SATO",
                Modifier.align(Alignment.BottomStart).padding(8.dp).clip(CircleShape).background(colors.surfaceContainerLow)
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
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
    val chapter = R.string.moku_history_chapter
    listOf(
        Triple(R.drawable.moku_tour_cover, "Give My Regards to Black Jack", stringResource(R.string.moku_scene_result)),
        Triple(R.drawable.moku_tour_page_one, stringResource(chapter, "1"), null),
        Triple(R.drawable.moku_tour_page_two, stringResource(chapter, "2"), null),
    ).forEachIndexed { row, (picture, title, facts) ->
        Row(
            Modifier.offset(20.dp, (82 + row * 68).dp).width(280.dp).leave(time, 2.4f).rise(time, 1.45f + row * .12f),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Art(picture, Modifier.size(42.dp, 58.dp), 6.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Words(title, 15, FontWeight.Bold)
                if (facts != null) Words(facts, 13, color = colors.onSurfaceVariant)
            }
        }
    }
    Touch(time, 2.1f, 90.dp, 179.dp)
    // The chapter opens into its first page, and the page turns to the right, as manga is read.
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.offset(70.dp, 12.dp).size(180.dp, 276.dp)) {
        Art(
            R.drawable.moku_tour_page_one,
            Modifier.fillMaxSize().graphicsLayer {
                val open = time.part(2.4f, 2.9f)
                alpha = if (open > 0) 1f else 0f
                scaleX = between(.23f, 1f, open)
                scaleY = between(.21f, 1f, open)
                transformOrigin = TransformOrigin(-.362f, .633f)
            },
            10.dp,
        )
        Box(Modifier.fillMaxSize().clip(shape)) {
            Art(
                R.drawable.moku_tour_page_two,
                Modifier.fillMaxSize().graphicsLayer { translationX = -(1 - time.part(3.6f, 4.05f)) * size.width * 1.02f },
                10.dp,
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
        Art(R.drawable.moku_tour_cover, Modifier.size(120.dp, 168.dp), 14.dp)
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
        Arrangement.spacedBy(9.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF0A0A0A)), Alignment.Center) {
            MokuMark(15.dp, color = Color(0xFFFAF9F6))
        }
        Column(Modifier.weight(1f)) {
            Words(stringResource(R.string.moku_scene_notice), 16, FontWeight.Bold)
            Words("Give My Regards to Black Jack", 12, color = colors.onSurfaceVariant)
        }
        Icon(
            MokuIcons.Bell,
            null,
            Modifier.size(20.dp).graphicsLayer {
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
    Art(
        R.drawable.moku_tour_page_three,
        Modifier.offset(70.dp, 12.dp).size(180.dp, 276.dp).graphicsLayer {
            alpha = 1 - time.part(1.45f, 1.8f)
            translationY = time.part(1.45f, 1.9f) * 40.dp.toPx()
        },
        10.dp,
    )
    Column(
        Modifier.offset(24.dp, 6.dp).size(272.dp, 288.dp).graphicsLayer {
            alpha = time.part(1.45f, 1.8f)
            translationY = (1 - time.part(1.45f, 1.9f)) * 50.dp.toPx()
        }.card(22.dp).padding(start = 16.dp, end = 16.dp, top = 188.dp),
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
    val paper = colors.onPrimary
    Box(
        Modifier.offset(70.dp, 12.dp).graphicsLayer {
            val go = time.part(1.2f, 1.75f)
            alpha = if (time() > 1.05f) 1f else 0f
            translationX = between(17.2.dp.toPx(), (-30).dp.toPx(), go)
            translationY = between(0f, 8.dp.toPx(), go)
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = between(145.5f / 240f, 1f, go)
            scaleY = between(96.4f / 159f, 1f, go)
        },
    ) { Art(R.drawable.moku_tour_panel, Modifier.size(240.dp, 159.dp), 12.dp) }
    Canvas(Modifier.fillMaxSize()) {
        val close = time.part(.3f, .95f)
        val gone = time.part(1.1f, 1.3f)
        if (gone == 1f) return@Canvas
        val from = Offset(between(66f, 84.2f, close).dp.toPx(), between(4f, 9f, close).dp.toPx())
        val to = Offset(between(254f, 235.7f, close).dp.toPx(), between(296f, 111.4f, close).dp.toPx())
        // The rest of the page goes dark, as when cropping, and the marks are seen on the white of the paper.
        clipRect(from.x, from.y, to.x, to.y, ClipOp.Difference) {
            drawRoundRect(
                Color.Black.copy(alpha = .5f * close * (1 - gone)),
                Offset(70.dp.toPx(), 12.dp.toPx()),
                Size(180.dp.toPx(), 276.dp.toPx()),
                CornerRadius(10.dp.toPx()),
            )
        }
        corners(from, to, paper.copy(alpha = 1 - gone), 9.dp.toPx())
        corners(from, to, ink.copy(alpha = 1 - gone), 5.dp.toPx())
    }
}

/** Who reads along, how far they are, and the comments that wait until the chapter ends. */
@Composable
private fun BoxScope.FriendsScene(time: Clock) {
    val people = listOf(
        "Ana" to R.drawable.moku_tour_ana,
        "Leo" to R.drawable.moku_tour_leo,
        stringResource(R.string.moku_scene_you) to R.drawable.moku_tour_you,
    )
    Column(
        Modifier.offset(20.dp, 18.dp).width(280.dp).card(20.dp).padding(14.dp),
        Arrangement.spacedBy(11.dp),
    ) {
        Words(stringResource(R.string.moku_scene_group), 13, color = colors.onSurfaceVariant)
        people.forEachIndexed { index, (name, face) ->
            val ink = colors.primary
            // The outline is as dark as the ink in the light themes, and the bars looked full.
            val track = colors.primary.copy(alpha = .16f)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(face, Modifier.size(30.dp), 15.dp)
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
        Modifier.offset(20.dp, 198.dp).size(280.dp, 88.dp).graphicsLayer { alpha = 1 - time.part(2f, 2.2f) }.card(20.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(MokuIcons.Lock, null, Modifier.size(24.dp), colors.onBackground)
        Words(stringResource(R.string.moku_scene_locked), 14, FontWeight.SemiBold)
    }
    Bubble(time, 2.15f, stringResource(R.string.moku_scene_comment_one), Modifier.offset(20.dp, 198.dp), isMine = false)
    Bubble(time, 2.6f, stringResource(R.string.moku_scene_comment_two), Modifier.align(Alignment.TopEnd).offset((-20).dp, 246.dp), isMine = true)
}

/** A city to read in, and three advantages, each with its mark. */
@Composable
private fun BoxScope.FreeScene(time: Clock) {
    val lines = listOf(
        MokuIcons.Heart to R.string.moku_scene_no_payments,
        MokuIcons.Flag to R.string.moku_scene_no_ads,
        MokuIcons.Download to R.string.moku_scene_offline,
    )
    Art(R.drawable.moku_tour_city, Modifier.offset(20.dp, 12.dp).size(280.dp, 108.dp).rise(time, 0f), 18.dp)
    lines.forEachIndexed { index, (icon, text) -> Advantage(time, .2f + index * .65f, index, icon, stringResource(text)) }
}

@Composable
private fun Advantage(time: Clock, from: Float, index: Int, icon: ImageVector, text: String) {
    val ink = colors.primary
    val onInk = colors.onPrimary
    Row(
        Modifier.offset(20.dp, (130 + index * 55).dp).size(280.dp, 48.dp).rise(time, from).card(16.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), colors.onBackground)
        Words(text, 17, FontWeight.Bold, modifier = Modifier.weight(1f))
        Canvas(Modifier.size(28.dp)) {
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

/** Pages of a real manga, "Give My Regards to Black Jack" by Shuho Sato, who lets anyone use them with this credit. */
@Composable
private fun Art(@DrawableRes picture: Int, modifier: Modifier, radius: Dp) = Image(
    painterResource(picture),
    null,
    modifier.clip(RoundedCornerShape(radius)).background(Color.White).border(1.2.dp, Color(0xFF0A0A0A), RoundedCornerShape(radius)),
    contentScale = ContentScale.Crop,
)

/** The four corners of what is being cut. */
private fun DrawScope.corners(from: Offset, to: Offset, color: Color, stroke: Float) {
    val arm = 20.dp.toPx()
    listOf(from.x to 1, to.x to -1).forEach { (x, right) ->
        listOf(from.y to 1, to.y to -1).forEach { (y, down) ->
            drawLine(color, Offset(x, y), Offset(x + arm * right, y), stroke, StrokeCap.Round)
            drawLine(color, Offset(x, y), Offset(x, y + arm * down), stroke, StrokeCap.Round)
        }
    }
}

// endregion
