package app.mokumoku.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.data.AdminRepository
import app.mokumoku.data.DayFigure
import app.mokumoku.data.Newcomer
import app.mokumoku.data.PanelFigures
import app.mokumoku.data.PanelMath
import app.mokumoku.data.PersonUse
import app.mokumoku.data.ReadTitle
import app.mokumoku.data.VersionFigure
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GutterPadding
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.colors
import app.mokumoku.theme.isWide
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** How much the app is used, for the owner of the project. The server refuses these figures to everybody else. */
class PanelScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val panel = remember { Injekt.get<AdminRepository>() }
        val isAdmin by panel.isAdmin.collectAsStateFlow()
        val state by panel.state.collectAsStateFlow()
        val figures = state.figures
        LaunchedEffect(isAdmin) { panel.load() }
        MokuPage(
            stringResource(R.string.moku_panel),
            navigator::pop,
            actions = {
                if (figures != null && state.isLoading) {
                    Box(Modifier.size(46.dp), Alignment.Center) { Spinner(modifier = Modifier.size(22.dp)) }
                } else if (figures != null) {
                    MokuIconButton(
                        MokuIcons.Reread,
                        stringResource(R.string.moku_panel_refresh),
                        { panel.load(isForced = true) },
                    )
                }
            },
        ) {
            when {
                figures != null -> Figures(
                    figures,
                    isOld = state.hasFailed,
                    onReview = { navigator.push(ModerationScreen()) },
                    onPerson = { navigator.push(FriendScreen(it)) },
                )
                state.hasFailed && !state.isLoading -> EmptyState(
                    "目",
                    stringResource(R.string.moku_offline_title),
                    stringResource(R.string.moku_error_network),
                    Modifier.align(Alignment.Center),
                    action = stringResource(R.string.moku_try_again),
                    onAction = { panel.load(isForced = true) },
                )
                else -> Spinner(modifier = Modifier.align(Alignment.Center).size(28.dp))
            }
        }
    }
}

/** The way into the panel. It draws nothing for anybody who is not the admin. */
@Composable
fun PanelEntry(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val panel = remember { Injekt.get<AdminRepository>() }
    val isAdmin by panel.isAdmin.collectAsStateFlow()
    if (!isAdmin) return
    MokuCard(
        modifier.padding(horizontal = MokuGutter).fillMaxWidth(),
        onClick = onOpen,
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Seal("数")
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.moku_panel), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.moku_panel_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(MokuIcons.Chevron, null, Modifier.size(18.dp), colors.onSurfaceVariant)
        }
    }
}

/** Figures and dates as they are written in the language of the phone. */
@Immutable
private class Labels(
    private val today: Long,
    private val todayName: String,
    private val yesterdayName: String,
    locale: Locale,
) {
    private val numbers = NumberFormat.getIntegerInstance(locale)
    private val short = formatter("dMMM", locale)
    private val withWeekday = formatter("EEEdMMM", locale)

    fun number(value: Int?): String = if (value == null) "–" else numbers.format(value.toLong())

    fun date(day: Long): String = LocalDate.ofEpochDay(day).format(short)

    fun day(day: Long): String = when (day) {
        today -> todayName
        today - 1 -> yesterdayName
        else -> LocalDate.ofEpochDay(day).format(withWeekday)
    }

    private fun formatter(skeleton: String, locale: Locale) =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

@Composable
private fun rememberLabels(today: Long): Labels {
    val todayName = stringResource(R.string.moku_today)
    val yesterdayName = stringResource(R.string.moku_yesterday)
    val locale = LocalConfiguration.current.locales[0]
    return remember(today, todayName, yesterdayName, locale) { Labels(today, todayName, yesterdayName, locale) }
}

@Composable
private fun Figures(figures: PanelFigures, isOld: Boolean, onReview: () -> Unit, onPerson: (String) -> Unit) {
    val labels = rememberLabels(figures.today)
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isWide = isWide()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp + navigationBar)) {
        item { Summary(figures, isOld, labels) }
        item { ToReview(figures, onReview) }
        val use = figures.use
        // Without anybody's use there is nothing to draw, and the summary already says when it arrives.
        if (use != null && use.isNotEmpty()) {
            item { SideBySide({ PeoplePerDay(use, figures.today, labels) }, { ChaptersPerDay(use, figures.today, labels) }) }
        }
        if (!isWide) {
            if (use != null && use.isNotEmpty()) item { NewAccounts(use, figures.today, labels) }
            item { Titles(figures.titles) }
            if (use != null && use.isNotEmpty()) item { VersionsInUse(use, labels) }
            item { DownloadsPerVersion(figures.downloads, labels) }
        } else {
            // The ten titles are about as tall as these three together.
            item {
                SideBySide(
                    {
                        Column {
                            if (use != null && use.isNotEmpty()) {
                                NewAccounts(use, figures.today, labels)
                                VersionsInUse(use, labels)
                            }
                            DownloadsPerVersion(figures.downloads, labels)
                        }
                    },
                    { Titles(figures.titles) },
                )
            }
        }
        item {
            SideBySide(
                { Community(figures, labels) },
                if (figures.newcomers.isNotEmpty()) {
                    { LatestAccounts(figures, labels, onPerson) }
                } else {
                    null
                },
            )
        }
    }
}

/** One under the other, or beside it in an open foldable and in a tablet. */
@Composable
private fun SideBySide(first: (@Composable () -> Unit)?, second: (@Composable () -> Unit)?) {
    if (first != null && second != null && isWide()) {
        Row {
            Box(Modifier.weight(1f)) { first() }
            Box(Modifier.weight(1f)) { second() }
        }
    } else {
        Column {
            first?.invoke()
            second?.invoke()
        }
    }
}

@Composable
private fun Section(
    title: String,
    note: String? = null,
    padding: PaddingValues = GutterPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
        SectionTitle(title)
        Column(Modifier.fillMaxWidth().padding(padding)) {
            content()
            if (note != null) Note(note, Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}

private class Tile(val label: String, val value: Int?, val change: String?)

@Composable
private fun Summary(figures: PanelFigures, isOld: Boolean, labels: Labels) {
    val context = LocalContext.current
    val today = figures.today
    val week = today - 6..today
    val use = figures.use
    val yesterday = use?.let { PanelMath.active(it, today - 1..today - 1) }
    val lastWeek = use?.let { PanelMath.active(it, today - 13..today - 7) }
    val newAccounts = use?.count { it.joinedDay in week } ?: 0
    val newDownloads = figures.newDownloads ?: 0
    val tiles = listOf(
        Tile(
            stringResource(R.string.moku_panel_accounts),
            figures.accounts,
            if (newAccounts > 0) stringResource(R.string.moku_panel_more_this_week, labels.number(newAccounts)) else null,
        ),
        Tile(
            stringResource(R.string.moku_panel_active_today),
            use?.let { PanelMath.active(it, today..today) },
            yesterday?.let { stringResource(R.string.moku_panel_yesterday, labels.number(it)) },
        ),
        Tile(
            stringResource(R.string.moku_panel_active_week),
            use?.let { PanelMath.active(it, week) },
            lastWeek?.let { stringResource(R.string.moku_panel_last_week, labels.number(it)) },
        ),
        Tile(
            stringResource(R.string.moku_panel_downloads),
            figures.downloads?.sumOf { it.value },
            if (newDownloads > 0) stringResource(R.string.moku_panel_more_this_week, labels.number(newDownloads)) else null,
        ),
    )
    Column(Modifier.fillMaxWidth().padding(GutterPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val time = DateFormat.getTimeFormat(context).format(Date(figures.loadedAt))
        Text(
            stringResource(if (isOld) R.string.moku_panel_old else R.string.moku_panel_updated, time),
            style = MokuMeta,
            color = colors.onSurfaceVariant,
        )
        tiles.chunked(if (isWide()) 4 else 2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { FigureTile(it, labels, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        val accounts = figures.accounts
        if (use != null && use.isEmpty()) {
            Note(stringResource(R.string.moku_panel_no_use))
        } else if (use != null && accounts != null && use.size < accounts) {
            Note(stringResource(R.string.moku_panel_coverage, labels.number(use.size), labels.number(accounts)))
        }
    }
}

@Composable
private fun FigureTile(tile: Tile, labels: Labels, modifier: Modifier = Modifier) {
    val change = if (tile.value == null) stringResource(R.string.moku_panel_missing) else tile.change
    MokuCard(modifier.semantics(mergeDescendants = true) {}, padding = PaddingValues(16.dp)) {
        Text(labels.number(tile.value), style = MaterialTheme.typography.displaySmall, maxLines = 1)
        Text(tile.label, style = MaterialTheme.typography.labelMedium)
        if (change != null) {
            Spacer(Modifier.weight(1f))
            Note(change, Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun ToReview(figures: PanelFigures, onReview: () -> Unit) {
    val reports = figures.pendingReports
    val suspended = figures.suspended ?: 0
    Section(stringResource(R.string.moku_panel_review), padding = PaddingValues(0.dp)) {
        MokuRow(
            when (reports) {
                null -> stringResource(R.string.moku_panel_missing)
                0 -> stringResource(R.string.moku_panel_no_reports)
                else -> plural(R.string.moku_panel_one_report, R.string.moku_panel_many_reports, reports)
            },
            icon = MokuIcons.Flag,
            summary = if (suspended > 0) {
                plural(R.string.moku_panel_one_suspended, R.string.moku_panel_many_suspended, suspended)
            } else {
                null
            },
            onClick = onReview,
        )
    }
}

@Composable
private fun PeoplePerDay(use: List<PersonUse>, today: Long, labels: Labels) {
    val title = stringResource(R.string.moku_panel_people_day)
    Section(title) {
        BarChart(
            title,
            remember(use, today) { PanelMath.peoplePerDay(use, today) },
            labels,
            amount = { plural(R.string.moku_panel_one_person, R.string.moku_panel_many_people, it) },
            name = labels::day,
        )
    }
}

@Composable
private fun ChaptersPerDay(use: List<PersonUse>, today: Long, labels: Labels) {
    val title = stringResource(R.string.moku_panel_chapters_day)
    Section(title, note = stringResource(R.string.moku_panel_chapters_note)) {
        BarChart(
            title,
            remember(use, today) { PanelMath.chaptersPerDay(use, today) },
            labels,
            amount = { plural(R.string.moku_panel_one_chapter, R.string.moku_panel_many_chapters, it) },
            name = labels::day,
        )
    }
}

@Composable
private fun NewAccounts(use: List<PersonUse>, today: Long, labels: Labels) {
    val title = stringResource(R.string.moku_panel_new_accounts)
    val thisWeek = stringResource(R.string.moku_panel_this_week)
    val weekOf = stringResource(R.string.moku_panel_week_of)
    val current = PanelMath.weekOf(today)
    Section(title) {
        BarChart(
            title,
            remember(use, today) { PanelMath.newPerWeek(use.filter { it.joinedAt > 0 }.map { it.joinedDay }, today) },
            labels,
            amount = { plural(R.string.moku_panel_one_account, R.string.moku_panel_many_accounts, it) },
            name = { if (it == current) thisWeek else weekOf.format(labels.date(it)) },
        )
    }
}

/** A single series in one ink. Touching a bar, or sliding over them, says above how much it is and of when. */
@Composable
private fun BarChart(
    title: String,
    bars: List<DayFigure>,
    labels: Labels,
    amount: @Composable (Int) -> String,
    name: (Long) -> String,
) {
    if (bars.all { it.value == 0 }) {
        Note(stringResource(R.string.moku_panel_nothing))
        return
    }
    var saved by rememberSaveable(bars.size) { mutableIntStateOf(bars.lastIndex) }
    val chosen = saved.coerceIn(bars.indices)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val top = remember(bars) { PanelMath.niceTop(bars.maxOf { it.value }) }
    val marks = remember(top, labels, density) {
        listOf(top, top / 2, 0).map { it to measurer.measure(labels.number(it), MokuMeta) }
    }
    val gutter = with(density) { marks.maxOf { (_, text) -> text.size.width }.toDp() } + 8.dp
    val ink = colors.onBackground
    val quietInk = colors.onBackground.copy(alpha = .5f)
    val textInk = colors.onSurfaceVariant
    val gridInk = colors.outlineVariant
    val description = remember(title, bars, labels) {
        title + ". " + bars.filter { it.value > 0 }.joinToString { "${name(it.day)}: ${labels.number(it.value)}" }
    }

    fun PointerInputScope.choose(x: Float) {
        val slot = (size.width - gutter.toPx()) / bars.size
        val index = (x / slot).toInt().coerceIn(bars.indices)
        if (index == saved) return
        saved = index
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(amount(bars[chosen].value), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        Text(name(bars[chosen].day), style = MokuMeta, color = textInk)
    }
    Canvas(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(148.dp)
            .semantics { contentDescription = description }
            .pointerInput(bars, gutter) { detectTapGestures { choose(it.x) } }
            .pointerInput(bars, gutter) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    choose(change.position.x)
                }
            },
    ) {
        val halfText = marks.first().second.size.height / 2f
        val width = size.width - gutter.toPx()
        val height = size.height - halfText * 2
        val base = halfText + height
        marks.forEach { (value, text) ->
            val y = base - height * value / top
            drawLine(gridInk, Offset(0f, y), Offset(width, y), 1.dp.toPx())
            drawText(text, textInk, Offset(size.width - text.size.width, y - halfText))
        }
        val slot = width / bars.size
        val thickness = (slot - 2.dp.toPx()).coerceIn(1f, 24.dp.toPx())
        bars.forEachIndexed { index, bar ->
            val isChosen = index == chosen
            if (bar.value == 0 && !isChosen) return@forEachIndexed
            val left = slot * index + (slot - thickness) / 2
            val length = (height * bar.value / top).coerceAtLeast(2.dp.toPx())
            val corner = CornerRadius(minOf(4.dp.toPx(), thickness / 3, length))
            val shape = Path().apply {
                addRoundRect(RoundRect(Rect(left, base - length, left + thickness, base), topLeft = corner, topRight = corner))
            }
            drawPath(shape, if (isChosen) ink else quietInk)
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 4.dp, end = gutter)) {
        Text(labels.date(bars.first().day), style = MokuMeta, color = textInk)
        // With a few wide bars there is no room for a third date.
        if (bars.size > 20) {
            Text(labels.date(bars[bars.size / 2].day), Modifier.align(Alignment.Center), style = MokuMeta, color = textInk)
        }
        Text(name(bars.last().day), Modifier.align(Alignment.CenterEnd), style = MokuMeta, color = textInk)
    }
}

@Composable
private fun Titles(titles: List<ReadTitle>?) {
    val note = if (titles.isNullOrEmpty()) null else stringResource(R.string.moku_panel_titles_note)
    Section(stringResource(R.string.moku_panel_titles), note) {
        if (titles == null) {
            Note(stringResource(R.string.moku_panel_missing))
        } else if (titles.isEmpty()) {
            Note(stringResource(R.string.moku_panel_no_titles))
        } else {
            titles.forEachIndexed { index, title -> TitleRow(index + 1, title) }
        }
    }
}

@Composable
private fun TitleRow(place: Int, title: ReadTitle) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // As wide as two figures, also with large letters.
        val width = with(LocalDensity.current) { 16.sp.toDp() }
        Text(place.toString(), Modifier.width(width), style = MokuMeta, color = colors.onSurfaceVariant, maxLines = 1)
        Cover(title.coverUrl, title.title, Modifier.width(40.dp), 8.dp)
        Text(
            title.title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Note(plural(R.string.moku_panel_one_reader, R.string.moku_panel_many_readers, title.readers))
    }
}

@Composable
private fun VersionsInUse(use: List<PersonUse>, labels: Labels) {
    Section(stringResource(R.string.moku_panel_versions)) {
        VersionBars(remember(use) { PanelMath.versions(use) }, labels) {
            plural(R.string.moku_panel_one_account, R.string.moku_panel_many_accounts, it)
        }
    }
}

/** The latest ones; what came before goes together. */
private const val VERSIONS = 5

@Composable
private fun DownloadsPerVersion(downloads: List<VersionFigure>?, labels: Labels) {
    val note = if (downloads.isNullOrEmpty()) null else stringResource(R.string.moku_panel_downloads_note)
    Section(stringResource(R.string.moku_panel_by_version), note) {
        if (downloads == null) {
            Note(stringResource(R.string.moku_panel_missing))
        } else {
            // The newest one always, and of the rest those that somebody downloaded.
            val shown = downloads.filterIndexed { index, figure -> index == 0 || figure.value > 0 }
            val others = shown.drop(VERSIONS).sumOf { it.value }
            val rest = if (others > 0) listOf(VersionFigure(stringResource(R.string.moku_panel_other_versions), others)) else emptyList()
            VersionBars(shown.take(VERSIONS) + rest, labels) { labels.number(it) }
        }
    }
}

/** The figure goes at the tip of its bar. A bar alone compares nothing, so then [alone] is all there is. */
@Composable
private fun VersionBars(versions: List<VersionFigure>, labels: Labels, alone: @Composable (Int) -> String) {
    if (versions.isEmpty()) {
        Note(stringResource(R.string.moku_panel_nothing))
        return
    }
    val highest = versions.maxOf { it.value }.coerceAtLeast(1)
    versions.forEach { (version, value) ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                version,
                Modifier.width(72.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (versions.size > 1) {
                    Box(
                        // The rest of the width is for the figure.
                        Modifier.widthIn(min = 2.dp).fillMaxWidth(.78f * value / highest).height(12.dp)
                            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                            .background(colors.onBackground),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (versions.size > 1) labels.number(value) else alone(value),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Community(figures: PanelFigures, labels: Labels) {
    Section(stringResource(R.string.moku_panel_community)) {
        Amount(R.string.moku_panel_posts, figures.posts, labels, isFirst = true)
        Amount(R.string.moku_panel_comments, figures.comments, labels)
        Amount(R.string.moku_panel_reviews, figures.reviews, labels)
        Amount(R.string.moku_panel_lists, figures.lists, labels)
        Amount(R.string.moku_panel_groups, figures.groups, labels)
    }
}

@Composable
private fun Amount(@StringRes label: Int, value: Int?, labels: Labels, isFirst: Boolean = false) {
    if (!isFirst) HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 11.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (value == null) {
            Note(stringResource(R.string.moku_panel_missing))
        } else {
            Text(labels.number(value), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun LatestAccounts(figures: PanelFigures, labels: Labels, onPerson: (String) -> Unit) {
    Section(stringResource(R.string.moku_panel_latest), padding = PaddingValues(0.dp)) {
        figures.newcomers.forEach { person -> NewcomerRow(person, figures.today, labels) { onPerson(person.uid) } }
    }
}

@Composable
private fun NewcomerRow(person: Newcomer, today: Long, labels: Labels, onClick: () -> Unit) {
    val name = person.name.ifBlank { stringResource(R.string.moku_panel_no_name) }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = MokuGutter, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person.uid, name, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Note(stringResource(R.string.moku_panel_joined, epochDayLabel(person.joinedDay)))
            Note(
                when (person.lastDay) {
                    today -> stringResource(R.string.moku_panel_seen_today)
                    today - 1 -> stringResource(R.string.moku_panel_seen_yesterday)
                    else -> stringResource(R.string.moku_panel_seen_on, labels.date(person.lastDay))
                },
            )
        }
        Icon(MokuIcons.Chevron, null, Modifier.size(18.dp), colors.onSurfaceVariant)
    }
}
