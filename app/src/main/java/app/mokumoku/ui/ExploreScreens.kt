package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.Audience
import app.mokumoku.source.Category
import app.mokumoku.source.CategoryOrder
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.GenreTags
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.SourceShelf
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.coverCells
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import app.mokumoku.theme.pressable
import app.mokumoku.theme.skeleton
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Every way in without knowing a title: who it is for, its format and its genre. */
class ExploreScreen(
    /** The kind of works that was being looked at, for the shelves that do not name one. */
    private val kind: WorkFormat? = null,
) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        fun open(category: Category) = navigator.push(CategoryScreen(category.copy(format = category.format ?: kind)))
        MokuPage(stringResource(R.string.moku_explore), navigator::pop, actions = {
            MokuIconButton(MokuIcons.Search, stringResource(R.string.moku_search), { navigator.push(SearchScreen()) })
        }) {
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = MokuGutter, end = MokuGutter, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                wide("audience") { SectionTitle(stringResource(R.string.moku_audience), Modifier.bleed(), "読") }
                items(Audience.entries, key = { it.key }) {
                    ShelfTile(stringResource(it.label), it.kanji, stringResource(it.summary), 122.dp) { open(Category(it.key)) }
                }
                wide("format") {
                    SectionTitle(stringResource(R.string.moku_format), Modifier.bleed().padding(top = 16.dp), "形")
                }
                items(WorkFormat.entries, key = { it.name }) {
                    ShelfTile(stringResource(it.label), it.kanji, stringResource(it.summary), 122.dp) { open(Category(format = it)) }
                }
                wide("genre") {
                    SectionTitle(stringResource(R.string.moku_genres), Modifier.bleed().padding(top = 16.dp), "類")
                }
                items(GenreTags.all, key = { it.id }) {
                    ShelfTile(genreLabel(it.name), it.kanji, null, 78.dp) { open(Category(genres = listOf(it.name))) }
                }
                wide("end") { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** A panel with screen tone and the character of the shelf. */
@Composable
fun ShelfTile(title: String, kanji: String, summary: String?, height: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.pressable(source).fillMaxWidth().height(height).clip(shape).background(colors.surfaceContainerLow)
            .halftone(ToneFrom.BottomEnd, alpha = if (summary == null) 1.1f else .8f)
            .border(moku.line, colors.outlineVariant, shape)
            .clickable(source, null, role = Role.Button, onClick = onClick),
    ) {
        Text(
            kanji,
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 4.dp).clearAndSetSemantics {},
            fontSize = if (summary == null) 38.sp else 40.sp,
            lineHeight = 46.sp,
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            color = colors.onBackground,
            maxLines = 1,
        )
        Column(Modifier.align(Alignment.TopStart).padding(14.dp).padding(end = if (summary == null) 38.dp else 0.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary != null) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun Category.title(): String {
    val parts = Audience.entries.filter { it.key == demographic }.map { stringResource(it.label) } +
        listOfNotNull(format?.let { stringResource(it.label) }) + genres.map { genreLabel(it) } +
        listOfNotNull(if (isFinished) stringResource(R.string.moku_finished_works) else null)
    return if (parts.isEmpty()) stringResource(R.string.moku_catalogue) else parts.joinToString(" · ")
}

class CategoryModel(initial: Category) : StateScreenModel<CategoryModel.State>(State(initial)) {
    @Immutable
    data class State(
        val category: Category,
        val order: CategoryOrder = CategoryOrder.POPULAR,
        val works: List<Manga> = emptyList(),
        val isLoading: Boolean = true,
        val hasMore: Boolean = true,
        val failed: Boolean = false,
        /** The reader has sources in their languages. */
        val hasSources: Boolean = false,
    )

    private val opener: WorkOpener = Injekt.get()
    private val sources: SourceManager = Injekt.get()
    private val finder: EditionFinder = Injekt.get()
    private var shelf: SourceShelf? = null
    private var page = 0

    /** What the list inside the app already knows can be read, still to be shown. */
    private var known: List<String>? = null
    private var loading: Job? = null

    init {
        more()
    }

    fun show(category: Category = state.value.category, order: CategoryOrder = state.value.order) {
        if (category == state.value.category && order == state.value.order) return
        loading?.cancel()
        page = 0
        known = null
        shelf = null
        val isPossible = order != CategoryOrder.SOURCES || category.isStrip
        mutableState.update { State(category, if (isPossible) order else CategoryOrder.POPULAR, hasSources = it.hasSources) }
        more()
    }

    fun more() {
        val current = state.value
        if (loading?.isActive == true || !current.hasMore) return
        loading = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            mutableState.update { it.copy(isLoading = true, failed = false) }
            try {
                sources.isInitialized.first { it }
                val isAny = finder.hasReadable()
                mutableState.update { it.copy(hasSources = isAny) }
                val format = current.category.format
                if (current.order == CategoryOrder.SOURCES && format != null) {
                    val from = shelf ?: SourceShelf(finder, Injekt.get(), opener, Injekt.get()).also { shelf = it }
                    val hasMore = from.page(++page, format) { works ->
                        mutableState.update { now -> now.copy(works = (now.works + works).distinctBy { it.id }) }
                    }
                    mutableState.update { it.copy(isLoading = false, hasMore = hasMore) }
                    return@launch
                }
                val native = sources.get(MangaDexNative.ID) as MangaDexNative
                var shown = 0
                suspend fun show(found: List<SManga>) {
                    if (found.isEmpty()) return
                    val works = opener.save(found, MangaDexNative.ID)
                    shown += works.size
                    mutableState.update { now -> now.copy(works = (now.works + works).distinctBy { it.id }) }
                }
                var hasMore = true
                var asked = 0
                // The list inside the app does not know what has ended.
                if (current.order == CategoryOrder.POPULAR && !current.category.isFinished) {
                    val waiting = known ?: native.getKnownCategory(current.category, isAny).let { (ids, size) ->
                        // The catalogue goes on where the list ends.
                        page = size / MangaDexNative.CATEGORY_SIZE
                        ids
                    }
                    show(native.getByIds(waiting.take(KNOWN_SIZE)))
                    known = waiting.drop(KNOWN_SIZE)
                }
                while (shown < ENOUGH && hasMore && asked++ < 3) {
                    val found = native.getCategory(page + 1, current.category, current.order)
                    // Each group appears as soon as it is known that it can be read.
                    for (group in found.mangas.chunked(GROUP)) {
                        val reach = native.reach(group.map { it.url.substringAfterLast('/') })
                        show(
                            group.filter {
                                val own = reach[it.url.substringAfterLast('/')]
                                own == MangaDexNative.Reach.COMPLETE || own == MangaDexNative.Reach.SHORT
                            },
                        )
                    }
                    page++
                    hasMore = found.hasNextPage && page < MAX_PAGES
                }
                mutableState.update { it.copy(isLoading = false, hasMore = hasMore) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.update { it.copy(isLoading = false, failed = true) }
            }
        }
    }

    private companion object {
        /** The catalogue does not go beyond its first ten thousand works. */
        const val MAX_PAGES = 160

        /** Fills the first screen. */
        const val ENOUGH = 12

        const val KNOWN_SIZE = 24
        const val GROUP = 9
    }
}

class CategoryScreen(private val initial: Category) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val showOptions = rememberWorkMenu { navigator.push(MangaScreen(it, fromSource = true)) }
        val model = rememberScreenModel { CategoryModel(initial) }
        val state by model.state.collectAsState()
        val grid = rememberLazyGridState()
        var showFilters by remember { mutableStateOf(false) }

        LaunchedEffect(grid) {
            snapshotFlow {
                val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val total = grid.layoutInfo.totalItemsCount
                // The total goes along so that it asks again when a page brought few works.
                (last >= total - 9 && total > 1) to total
            }.collect { (isNear, _) -> if (isNear && !model.state.value.failed) model.more() }
        }
        LaunchedEffect(state.category, state.order) { grid.scrollToItem(0) }

        MokuPage(state.category.title(), navigator::pop, actions = {
            MokuIconButton(MokuIcons.Settings, stringResource(R.string.moku_filters), { showFilters = true })
        }) {
            Column {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = MokuGutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val orders = CategoryOrder.entries.filter {
                        it != CategoryOrder.SOURCES || (state.hasSources && state.category.isStrip)
                    }
                    orders.forEach {
                        MokuChip(stringResource(it.label), state.order == it, { model.show(order = it) })
                    }
                }
                LazyVerticalGrid(
                    coverCells(),
                    Modifier.fillMaxSize(),
                    grid,
                    contentPadding = PaddingValues(start = MokuGutter, end = MokuGutter, top = 8.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(state.works, key = { it.id }) { manga ->
                        Column {
                            Cover(
                                manga.asMangaCover(),
                                manga.title,
                                Modifier.fillMaxWidth(),
                                onLongClick = { showOptions(manga.id, manga.title) },
                            ) { navigator.push(MangaScreen(manga.id, fromSource = true)) }
                            Text(
                                manga.title,
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                minLines = 2,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (state.isLoading && state.works.isEmpty()) {
                        items(12) { Box(Modifier.fillMaxWidth().aspectRatio(2 / 3f).skeleton()) }
                    } else if (state.isLoading) {
                        wide("more") { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { Spinner() } }
                    }
                    if (!state.isLoading && state.failed) {
                        wide("failed") {
                            EmptyState(
                                "目",
                                stringResource(R.string.moku_offline_title),
                                stringResource(R.string.moku_offline_text),
                                action = stringResource(R.string.moku_try_again),
                                onAction = model::more,
                            )
                        }
                    } else if (!state.isLoading && state.works.isEmpty()) {
                        wide("none") {
                            EmptyState(
                                "無",
                                stringResource(R.string.moku_category_none_title),
                                stringResource(R.string.moku_category_none_text),
                                action = stringResource(R.string.moku_filters),
                                onAction = { showFilters = true },
                            )
                        }
                    }
                    wide("end") { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
        if (showFilters) {
            FilterSheet(state.category, { showFilters = false }) {
                showFilters = false
                model.show(it)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(current: Category, onDismiss: () -> Unit, onApply: (Category) -> Unit) {
    var draft by remember { mutableStateOf(current) }

    @Composable
    fun group(title: Int, content: @Composable () -> Unit) {
        Tag(stringResource(title), Modifier.padding(start = MokuGutter, top = 18.dp, bottom = 10.dp))
        FlowRow(
            Modifier.padding(horizontal = MokuGutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_filters), scrollable = false) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            group(R.string.moku_audience) {
                Audience.entries.forEach {
                    val isOn = draft.demographic == it.key
                    MokuChip(stringResource(it.label), isOn, { draft = draft.copy(demographic = if (isOn) null else it.key) })
                }
            }
            group(R.string.moku_format) {
                WorkFormat.entries.forEach {
                    val isOn = draft.format == it
                    MokuChip(stringResource(it.label), isOn, { draft = draft.copy(format = if (isOn) null else it) })
                }
            }
            group(R.string.moku_status) {
                val isOn = draft.isFinished
                MokuChip(stringResource(R.string.moku_finished_works), isOn, { draft = draft.copy(isFinished = !isOn) })
            }
            group(R.string.moku_genres) {
                GenreTags.all.forEach {
                    val isOn = it.name in draft.genres
                    MokuChip(
                        genreLabel(it.name),
                        isOn,
                        { draft = draft.copy(genres = if (isOn) draft.genres - it.name else draft.genres + it.name) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(
            Modifier.padding(start = MokuGutter, end = MokuGutter, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MokuPill(stringResource(R.string.moku_clear), { draft = Category() }, Modifier.weight(1f), filled = false, enabled = !draft.isEmpty)
            MokuPill(stringResource(R.string.moku_apply), { onApply(draft) }, Modifier.weight(1f))
        }
    }
}

/** Takes back the margins of the grid, so titles line up with its edges. */
private fun Modifier.bleed() = layout { measurable, constraints ->
    val margin = MokuGutter.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + margin * 2))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-margin, 0) }
}
