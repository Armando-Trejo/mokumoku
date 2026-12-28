package app.mokumoku.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuSlider
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.MokuTheme
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import eu.kanade.domain.manga.model.readerOrientation
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsScreenModel
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerConfig
import tachiyomi.core.common.preference.Preference
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt

private val ways = listOf(
    Triple(ReadingMode.RIGHT_TO_LEFT, R.string.moku_way_right_left, R.string.moku_way_right_left_text),
    Triple(ReadingMode.LEFT_TO_RIGHT, R.string.moku_way_left_right, R.string.moku_way_left_right_text),
    Triple(ReadingMode.WEBTOON, R.string.moku_way_strip, R.string.moku_way_strip_text),
    Triple(ReadingMode.VERTICAL, R.string.moku_way_down, R.string.moku_way_down_text),
)

private val turns = listOf(
    R.string.moku_turn_free to listOf(ReaderOrientation.FREE, ReaderOrientation.DEFAULT),
    R.string.moku_turn_upright to
        listOf(ReaderOrientation.PORTRAIT, ReaderOrientation.LOCKED_PORTRAIT, ReaderOrientation.REVERSE_PORTRAIT),
    R.string.moku_turn_lying to listOf(ReaderOrientation.LANDSCAPE, ReaderOrientation.LOCKED_LANDSCAPE),
)

private val pagesAtOnce = listOf(
    R.string.moku_pages_auto to PagerConfig.PageLayout.AUTOMATIC,
    R.string.moku_pages_one to PagerConfig.PageLayout.SINGLE_PAGE,
    R.string.moku_pages_two to PagerConfig.PageLayout.DOUBLE_PAGES,
)

private val papers = listOf(
    R.string.moku_paper_black to 1,
    R.string.moku_paper_gray to 2,
    R.string.moku_paper_white to 0,
    R.string.moku_paper_auto to 3,
)

/** What most readers change, in plain words. Everything else is behind [onMore]. */
@Composable
fun ReaderSettingsSheet(
    screenModel: ReaderSettingsScreenModel,
    /** How this work is being read, which can come from its kind and not from a choice. */
    way: ReadingMode,
    autoAdvance: String?,
    onAutoAdvance: (String?) -> Unit,
    onMore: () -> Unit,
    /** Null when the chapter has no page of its own. */
    onWeb: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onDismiss: () -> Unit,
) = MokuTheme {
    val preferences = screenModel.preferences
    MokuSheet(onDismiss, stringResource(R.string.moku_reader_settings)) {
        Heading(R.string.moku_way)
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ways.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (mode, title, text) ->
                        val isChosen = mode == way || (mode == ReadingMode.WEBTOON && way == ReadingMode.CONTINUOUS_VERTICAL)
                        Way(mode, stringResource(title), stringResource(text), isChosen, Modifier.weight(1f).fillMaxHeight()) {
                            if (!isChosen) screenModel.onChangeReadingMode(mode)
                        }
                    }
                }
            }
        }
        val isStrip = !ReadingMode.isPagerType(way.flagValue)
        if (isStrip) {
            AutoAdvance(autoAdvance, onAutoAdvance, Modifier.padding(horizontal = MokuGutter).padding(top = 18.dp))
        }
        Heading(R.string.moku_page_look)
        if (!isStrip) {
            val layout by preferences.pageLayout.collectAsState()
            Chips(R.string.moku_pages_at_once, pagesAtOnce.map { it.first }, pagesAtOnce.indexOfFirst { it.second == layout }) {
                preferences.pageLayout.set(pagesAtOnce[it].second)
            }
        }
        SwitchRow(
            R.string.moku_crop_borders,
            when (way) {
                ReadingMode.WEBTOON -> preferences.cropBordersWebtoon
                ReadingMode.CONTINUOUS_VERTICAL -> preferences.cropBordersContinuousVertical
                else -> preferences.cropBorders
            },
            R.string.moku_crop_borders_summary,
        )
        val hasBrightness by preferences.customBrightness.collectAsState()
        SwitchRow(R.string.moku_brightness, preferences.customBrightness, R.string.moku_brightness_summary)
        if (hasBrightness) {
            val brightness by preferences.customBrightnessValue.collectAsState()
            MokuSlider(
                brightness.toFloat(),
                -75f..100f,
                stringResource(R.string.moku_brightness),
                Modifier.padding(horizontal = MokuGutter - 8.dp),
            ) { preferences.customBrightnessValue.set(it.roundToInt()) }
        }
        val paper by preferences.readerTheme.collectAsState()
        Chips(R.string.moku_paper, papers.map { it.first }, papers.indexOfFirst { it.second == paper }) {
            preferences.readerTheme.set(papers[it].second)
        }
        Heading(R.string.moku_screen)
        val manga by screenModel.mangaFlow.collectAsState()
        val turn = ReaderOrientation.fromPreference(manga?.readerOrientation?.toInt())
        Chips(R.string.moku_turn, turns.map { it.first }, turns.indexOfFirst { turn in it.second }) {
            screenModel.onChangeOrientation(turns[it].second.first())
        }
        SwitchRow(R.string.moku_keep_on, preferences.keepScreenOn)
        SwitchRow(R.string.moku_page_number, preferences.showPageNumber)
        MokuRow(
            stringResource(R.string.moku_more_reader),
            summary = stringResource(R.string.moku_more_reader_summary),
            onClick = onMore,
        )
        if (onWeb != null) MokuRow(stringResource(R.string.moku_chapter_web), onClick = onWeb)
        if (onShare != null) MokuRow(stringResource(R.string.moku_chapter_share), onClick = onShare)
    }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(horizontal = MokuGutter).padding(top = 18.dp, bottom = 8.dp),
    style = MaterialTheme.typography.labelLarge,
    color = colors.onSurfaceVariant,
)

private val ReadingMode.icon
    get() = when (this) {
        ReadingMode.RIGHT_TO_LEFT -> MokuIcons.PagesLeft
        ReadingMode.LEFT_TO_RIGHT -> MokuIcons.PagesRight
        ReadingMode.VERTICAL -> MokuIcons.PagesDown
        else -> MokuIcons.Strip
    }

@Composable
private fun Way(mode: ReadingMode, title: String, text: String, isChosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val ink = if (isChosen) colors.onPrimary else colors.onBackground
    Row(
        modifier.clip(shape)
            .background(if (isChosen) colors.primary else colors.surfaceContainerLow)
            .border(moku.line, if (isChosen) colors.primary else moku.lineColor, shape)
            .selectable(isChosen, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 74.dp).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(mode.icon, null, Modifier.size(24.dp), ink)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .8f))
        }
    }
}

@Composable
private fun SwitchRow(title: Int, preference: Preference<Boolean>, summary: Int? = null) {
    val checked by preference.collectAsState()
    MokuRow(
        stringResource(title),
        summary = summary?.let { stringResource(it) },
        onClick = { preference.set(!checked) },
    ) { MokuSwitch(checked, preference::set) }
}

@Composable
private fun Chips(title: Int, options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 8.dp)) {
        Text(stringResource(title), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEachIndexed { index, text -> MokuChip(stringResource(text), index == selected, { onSelect(index) }) }
        }
    }
}
