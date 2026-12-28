package app.mokumoku.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.theme.GuideLayer
import app.mokumoku.theme.GuideState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuSlider
import app.mokumoku.theme.MokuTheme
import app.mokumoku.theme.colors
import app.mokumoku.theme.guideTarget
import app.mokumoku.theme.moku
import app.mokumoku.ui.Guides
import app.mokumoku.ui.rememberGuide
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where the reader is. [page] counts from one, and [pageText] is what is said of it, as two can be in sight. */
data class ReaderPlace(
    val work: String,
    val chapter: String,
    val page: Int,
    val pageText: String,
    val pages: Int,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** The next page is on the left. */
    val isRightToLeft: Boolean,
    val isStrip: Boolean,
    val isBookmarked: Boolean,
    val hasTwoPages: Boolean,
    /** Seconds between moves of a strip that goes down by itself. Null is off. */
    val autoAdvance: String?,
)

interface ReaderActions {
    fun onBack()
    fun onWork()
    fun onBookmark()
    fun onPage(index: Int)
    fun onPreviousChapter()
    fun onNextChapter()
    fun onChapters()
    fun onComments()
    fun onCrop()
    fun onToggleStrip()
    fun onSettings()
    fun onMovePair()
    fun onAutoAdvance(seconds: String?)
}

/**
 * Above, what is being read. Below, within reach of the thumb, all that can be done with it.
 * [isCovered] tells whether something else is still explaining itself on top of the page.
 */
@Composable
fun ReaderBars(isVisible: Boolean, place: ReaderPlace, actions: ReaderActions, isCovered: () -> Boolean = { false }) {
    MokuTheme {
        val guide = rememberGuide(Guides.READER, Guides.reader)
        // The help about where to touch goes first, and leaves with the first touch.
        val isClear by produceState(false, isVisible, guide.isPending) {
            value = false
            while (isVisible && guide.isPending) {
                value = !isCovered()
                delay(250)
            }
        }
        val slide = tween<IntOffset>(200)
        val fade = tween<Float>(150)
        val sides = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                isVisible,
                Modifier.align(Alignment.TopCenter),
                enter = slideInVertically(slide) { -it } + fadeIn(fade),
                exit = slideOutVertically(slide) { -it } + fadeOut(fade),
            ) {
                Top(
                    place,
                    actions,
                    Modifier.background(colors.background)
                        .windowInsetsPadding(sides.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                )
            }
            AnimatedVisibility(
                isVisible,
                Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(slide) { it } + fadeIn(fade),
                exit = slideOutVertically(slide) { it } + fadeOut(fade),
            ) {
                val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                Box(
                    Modifier.fillMaxWidth()
                        .clip(shape)
                        .background(colors.background)
                        .border(moku.line, moku.lineColor, shape)
                        // The page behind does not turn with a tap between two buttons.
                        .pointerInput(Unit) {}
                        .windowInsetsPadding(sides.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Bottom(place, actions, guide)
                }
            }
            GuideLayer(guide, isReady = isClear && place.pages > 0)
        }
    }
}

@Composable
private fun Top(place: ReaderPlace, actions: ReaderActions, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MokuIconButton(MokuIcons.Back, stringResource(R.string.moku_back), actions::onBack)
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = actions::onWork)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Text(
                place.work,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                place.chapter,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        MokuIconButton(
            if (place.isBookmarked) MokuIcons.BookmarkFilled else MokuIcons.Bookmark,
            stringResource(if (place.isBookmarked) R.string.moku_unmark_chapter else R.string.moku_mark_chapter),
            actions::onBookmark,
        )
    }
}

@Composable
private fun Bottom(place: ReaderPlace, actions: ReaderActions, guide: GuideState) {
    BoxWithConstraints(Modifier.widthIn(max = 860.dp).padding(horizontal = 10.dp)) {
        // Lying down there is width to spare and hardly any height.
        val isWide = maxWidth > 560.dp
        Column(Modifier.padding(top = 8.dp, bottom = 6.dp)) {
            if (place.autoAdvance != null) {
                AutoAdvance(place.autoAdvance, actions::onAutoAdvance, Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The next chapter is on the side to which the pages go.
                Neighbour(isNext = place.isRightToLeft, isLeft = true, place, actions, guide)
                if (isWide) {
                    Seek(place, actions::onPage, Modifier.weight(1f))
                    PageText(place)
                } else {
                    PageText(place, Modifier.weight(1f))
                }
                Neighbour(isNext = !place.isRightToLeft, isLeft = false, place, actions, guide)
            }
            if (!isWide) Seek(place, actions::onPage)
            Row(Modifier.fillMaxWidth()) {
                val each = Modifier.weight(1f)
                Action(MokuIcons.ListIcon, stringResource(R.string.moku_chapters), actions::onChapters, each)
                Action(
                    MokuIcons.Comment,
                    stringResource(R.string.moku_comments),
                    actions::onComments,
                    each.guideTarget(guide, Guides.COMMENTS),
                )
                Action(
                    MokuIcons.Crop,
                    stringResource(R.string.moku_crop_short),
                    actions::onCrop,
                    each,
                    stringResource(R.string.moku_crop_panel),
                    enabled = place.pages > 0,
                )
                // Says what it changes to.
                Action(
                    if (place.isStrip) MokuIcons.Pages else MokuIcons.Strip,
                    stringResource(if (place.isStrip) R.string.moku_by_pages else R.string.moku_as_strip),
                    actions::onToggleStrip,
                    each,
                    stringResource(if (place.isStrip) R.string.moku_read_pages else R.string.moku_read_strip),
                )
                if (place.hasTwoPages) {
                    Action(
                        MokuIcons.Swap,
                        stringResource(R.string.moku_move_pair),
                        actions::onMovePair,
                        each,
                        stringResource(R.string.moku_move_pair_long),
                    )
                }
                Action(
                    MokuIcons.Settings,
                    stringResource(R.string.moku_settings),
                    actions::onSettings,
                    each.guideTarget(guide, Guides.SETTINGS),
                )
            }
        }
    }
}

@Composable
private fun PageText(place: ReaderPlace, modifier: Modifier = Modifier) {
    // On the outer screen of a foldable two page numbers leave no room for words.
    val isTight = place.hasTwoPages && LocalConfiguration.current.screenWidthDp < 380
    Text(
        when {
            place.pages <= 0 -> ""
            isTight -> "${place.pageText}/${place.pages}"
            else -> stringResource(R.string.moku_page_of, place.pageText, place.pages)
        },
        modifier.padding(horizontal = if (isTight) 0.dp else 4.dp),
        autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.labelLarge.fontSize, .5.sp),
        style = MaterialTheme.typography.labelLarge,
        color = colors.onBackground,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

/** The way to the chapter before or after. */
@Composable
private fun Neighbour(isNext: Boolean, isLeft: Boolean, place: ReaderPlace, actions: ReaderActions, guide: GuideState) {
    val isEnabled = if (isNext) place.hasNext else place.hasPrevious
    val label = stringResource(if (isNext) R.string.moku_next_chapter else R.string.moku_previous_chapter)
    Row(
        Modifier.guideTarget(guide.takeIf { isEnabled && (isNext || !place.hasNext) }, Guides.CHAPTER)
            .clip(CircleShape)
            .clickable(isEnabled, role = Role.Button, onClick = if (isNext) actions::onNextChapter else actions::onPreviousChapter)
            .graphicsLayer { alpha = if (isEnabled) 1f else .35f }
            .heightIn(min = 44.dp).padding(horizontal = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val arrow = @Composable {
            Icon(
                MokuIcons.Chevron,
                null,
                Modifier.size(18.dp).graphicsLayer { scaleX = if (isLeft) -1f else 1f },
                colors.onBackground,
            )
        }
        if (isLeft) arrow()
        Text(
            stringResource(if (isNext) R.string.moku_next_short else R.string.moku_previous_short),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onBackground,
        )
        if (!isLeft) arrow()
    }
}

@Composable
private fun Seek(place: ReaderPlace, onPage: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (place.pages < 2) return
    val haptic = LocalHapticFeedback.current
    MokuSlider(
        value = place.page.toFloat(),
        range = 1f..place.pages.toFloat(),
        label = stringResource(R.string.moku_page_slider),
        // Goes the way the pages do.
        modifier = modifier.graphicsLayer { scaleX = if (place.isRightToLeft) -1f else 1f },
    ) {
        val page = it.roundToInt()
        if (page != place.page) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onPage(page - 1)
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
    enabled: Boolean = true,
) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else .35f }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(24.dp), colors.onBackground)
        // Shrinks instead of being cut on the outer screen of a foldable.
        Text(
            label,
            autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelSmall.fontSize, .5.sp),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Moves the strip by itself. Null is off. */
@Composable
fun AutoAdvance(seconds: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val current = seconds?.toFloatOrNull()
    Column(modifier) {
        Text(
            stringResource(R.string.moku_auto_advance),
            Modifier.padding(bottom = 6.dp),
            color = colors.onBackground,
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MokuChip(stringResource(R.string.moku_off), current == null, { onSelect(null) })
            listOf(2, 4, 7).forEach { time ->
                MokuChip(stringResource(R.string.moku_every_seconds, time), current == time.toFloat(), { onSelect(time.toString()) })
            }
        }
    }
}
