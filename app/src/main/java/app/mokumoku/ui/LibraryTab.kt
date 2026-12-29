package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mokumoku.core.LibraryOrder
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.NewChapters
import app.mokumoku.data.ReadingStatus
import app.mokumoku.data.Traces
import app.mokumoku.data.WorkKinds
import app.mokumoku.data.status
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GuideLayer
import app.mokumoku.theme.GuideState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import app.mokumoku.theme.coverCells
import app.mokumoku.theme.grain
import app.mokumoku.theme.guideTarget
import app.mokumoku.theme.plural
import app.mokumoku.theme.skeleton
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.Collator

enum class Shelf { ALL, READING, PENDING, FINISHED, DOWNLOADED }

class LibraryModel(
    private val preferences: MokuPreferences = Injekt.get(),
) : StateScreenModel<LibraryModel.State>(State(order = preferences.libraryOrder.get())) {
    @Immutable
    data class Item(val entry: LibraryManga, val status: ReadingStatus, val downloads: Int, val isNew: Boolean, val kinds: Set<WorkFormat>)

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val shelf: Shelf = Shelf.ALL,
        val kind: WorkFormat? = null,
        val order: LibraryOrder = LibraryOrder.RECENT,
        val items: List<Item> = emptyList(),
        /** The groups made by the reader that have something. */
        val categories: List<Category> = emptyList(),
        val category: Long? = null,
        /** What was read lately, for a library with nothing yet. */
        val reading: List<Manga> = emptyList(),
    ) {
        val chosenCategory = categories.firstOrNull { it.id == category }

        /** The kinds there are: with a single one there is nothing to choose. */
        val kinds = WorkFormat.KINDS.filter { kind -> items.any { kind in it.kinds } }.takeIf { it.size > 1 }.orEmpty()

        /** They come with the latest first, and that goes on inside of each group. */
        private val inOrder = when (order) {
            LibraryOrder.RECENT -> items
            LibraryOrder.NEW -> items.sortedByDescending { it.isNew }
            LibraryOrder.TITLE -> items.sortedWith(compareBy(byName()) { it.entry.manga.title })
        }
        private val ofKind = inOrder.filter {
            (kind !in kinds || kind in it.kinds) && (chosenCategory == null || chosenCategory.id in it.entry.categories)
        }
        val shown = on(shelf)

        fun on(shelf: Shelf) = when (shelf) {
            Shelf.ALL -> ofKind
            Shelf.READING -> ofKind.filter { it.status == ReadingStatus.READING }
            Shelf.PENDING -> ofKind.filter { it.status == ReadingStatus.PENDING }
            Shelf.FINISHED -> ofKind.filter { it.status == ReadingStatus.FINISHED }
            Shelf.DOWNLOADED -> ofKind.filter { it.downloads > 0 }
        }
    }

    init {
        val downloads: DownloadManager = Injekt.get()
        val kindOf: WorkKinds = Injekt.get()
        val kinds = mutableMapOf<Long, Set<WorkFormat>>()
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            combine(
                Injekt.get<GetLibraryManga>().subscribe(),
                Injekt.get<NewChapters>().worksFlow,
                Injekt.get<GetCategories>().subscribe(),
                Injekt.get<DownloadCache>().changes,
            ) { all, arrived, categories, _ -> Triple(all, arrived, categories) }
                .collectLatest { (all, arrived, categories) ->
                    val items = all.sortedByDescending { maxOf(it.lastRead, it.manga.dateAdded) }
                        .map { Item(it, it.status(), downloads.getDownloadCount(it.manga), it.id in arrived && it.unreadCount > 0, kinds[it.id].orEmpty()) }
                    val used = all.flatMap { it.categories }.toSet()
                    val named = categories.filter { !it.isSystemCategory && it.id in used }
                    mutableState.update { it.copy(isLoading = false, items = items, categories = named) }
                    if (items.all { it.entry.id in kinds }) return@collectLatest
                    // Knowing the kind of each one takes longer, and only the filter needs it.
                    val known = items.map { item -> item.copy(kinds = kinds.getOrPut(item.entry.id) { kindOf.of(item.entry.manga) }) }
                    mutableState.update { it.copy(items = known) }
                }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val getManga: GetManga = Injekt.get()
            Injekt.get<Traces>().works.collectLatest { works ->
                val reading = works.take(MAX_READING).mapNotNull { getManga.await(it.last.mangaId) }
                mutableState.update { it.copy(reading = reading) }
            }
        }
    }

    fun select(shelf: Shelf) = mutableState.update { it.copy(shelf = shelf) }

    fun select(kind: WorkFormat?) = mutableState.update { it.copy(kind = kind) }

    fun selectCategory(id: Long?) = mutableState.update { it.copy(category = id) }

    fun select(order: LibraryOrder) {
        preferences.libraryOrder.set(order)
        mutableState.update { it.copy(order = order) }
    }

    fun showAll() = mutableState.update { it.copy(shelf = Shelf.ALL, kind = null, category = null) }

    private companion object {
        const val MAX_READING = 12
    }
}

data object BibliotecaTab : Tab {
    private fun readResolve(): Any = BibliotecaTab

    private val toTop = Channel<Unit>(Channel.CONFLATED)

    override val options: TabOptions
        @Composable get() =
            TabOptions(1u, stringResource(R.string.moku_tab_library), rememberVectorPainter(MokuIcons.Library))

    override suspend fun onReselect(navigator: Navigator) {
        toTop.send(Unit)
    }

    @Composable
    override fun Content() {
        val model = rememberScreenModel { LibraryModel() }
        val state by model.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow
        val showOptions = rememberWorkMenu { navigator.push(MangaScreen(it)) }
        val grid = rememberLazyGridState()
        LaunchedEffect(Unit) { toTop.receiveAsFlow().collect { grid.animateScrollToItem(0) } }
        // Another shelf or another order starts from the top. Coming back from a title stays where it was.
        LaunchedEffect(Unit) {
            snapshotFlow { listOf(state.shelf, state.kind, state.category, state.order) }.drop(1).collect { grid.scrollToItem(0) }
        }
        val guide = rememberGuide(Guides.LIBRARY, Guides.library)
        val isAtTop by remember {
            derivedStateOf { grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset < 24 && !grid.isScrollInProgress }
        }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.fillMaxSize().grain().statusBarsPadding()) {
                TabHeader(stringResource(R.string.moku_tab_library)) {
                    MokuIconButton(MokuIcons.Search, stringResource(R.string.moku_search_manga), { navigator.push(SearchScreen()) })
                    MokuIconButton(MokuIcons.Download, stringResource(R.string.moku_downloads), { navigator.push(DownloadQueueScreen) })
                }
                if (state.items.isNotEmpty()) ShelfPicker(state, model, guide)
                // On a short screen the button must stay above the bar.
                val emptyTop = if (LocalConfiguration.current.screenHeightDp < 720) 0.dp else 72.dp
                if (!state.isLoading && state.items.isEmpty()) {
                    EmptyLibrary(state.reading, emptyTop)
                    return@Column
                }
                LazyVerticalGrid(
                    coverCells(),
                    Modifier.fillMaxSize(),
                    grid,
                    contentPadding = PaddingValues(MokuGutter, 2.dp, MokuGutter, 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (state.isLoading) {
                        items(9) { Box(Modifier.fillMaxWidth().height(160.dp).skeleton()) }
                    } else if (state.shown.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyState(
                                "間",
                                stringResource(R.string.moku_shelf_empty_title),
                                stringResource(state.shelf.emptyText()),
                                Modifier.padding(top = emptyTop),
                                action = stringResource(R.string.moku_library_see_all),
                                onAction = model::showAll,
                            )
                        }
                    }
                    items(state.shown, key = { it.entry.id }) { item ->
                        LibraryCell(
                            item,
                            Modifier.animateItem(),
                            guide.takeIf { item.entry.id == state.shown.firstOrNull()?.entry?.id },
                            { showOptions(item.entry.id, item.entry.manga.title) },
                        ) { navigator.push(MangaScreen(item.entry.id)) }
                    }
                }
            }
            GuideLayer(guide, isReady = !state.isLoading && state.items.isNotEmpty() && isAtTop)
        }
    }

    /** Nothing saved yet. What is being read is shown, since many expect to find it here. */
    @Composable
    private fun EmptyLibrary(reading: List<Manga>, top: Dp) {
        val navigator = LocalNavigator.currentOrThrow
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            EmptyState(
                "読",
                stringResource(R.string.moku_library_empty_title),
                stringResource(if (reading.isEmpty()) R.string.moku_library_empty_text else R.string.moku_library_empty_reading),
                Modifier.padding(horizontal = MokuGutter).padding(top = if (reading.isEmpty()) top else 0.dp),
                action = stringResource(R.string.moku_search_manga),
                onAction = { navigator.push(SearchScreen()) },
            )
            if (reading.isNotEmpty()) {
                SectionTitle(stringResource(R.string.moku_reading_now), seal = "読")
                Spacer(Modifier.height(8.dp))
                WorkRail(reading) { navigator.push(MangaScreen(it.id)) }
            }
        }
    }

    /** What is on the shelf, in one line. The choices open on top, so that the covers have the screen. */
    @Composable
    private fun ShelfPicker(state: LibraryModel.State, model: LibraryModel, guide: GuideState) {
        var isOpen by rememberSaveable { mutableStateOf(false) }
        val kind = state.kind.takeIf { it in state.kinds }
        val name = listOfNotNull(
            stringResource(state.shelf.label()).takeIf { state.shelf != Shelf.ALL || state.chosenCategory == null },
            state.chosenCategory?.name,
            kind?.let { stringResource(it.label) },
        ).joinToString(" · ")
        val hint = stringResource(R.string.moku_library_show)
        Row(
            Modifier.fillMaxWidth().padding(start = MokuGutter - 12.dp, end = 10.dp).offset(y = (-8).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f, fill = false).guideTarget(guide, Guides.SHELF).clip(CircleShape)
                    .clickable(onClickLabel = hint, role = Role.DropdownList) { isOpen = true }
                    .heightIn(min = 44.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Tag(state.shown.size.toString())
                Icon(MokuIcons.ChevronDown, null, Modifier.size(18.dp))
            }
            if (state.shelf != Shelf.ALL || kind != null || state.chosenCategory != null) {
                MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_library_see_all), model::showAll, size = 44.dp)
            }
        }
        if (isOpen) {
            MokuSheet({ isOpen = false }, hint) {
                Shelf.entries.forEach { shelf ->
                    val isChosen = state.shelf == shelf
                    MokuRow(
                        stringResource(shelf.label()),
                        Modifier.semantics { selected = isChosen },
                        onClick = {
                            model.select(shelf)
                            isOpen = false
                        },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Tag(state.on(shelf).size.toString())
                            if (isChosen) Icon(MokuIcons.Check, null, Modifier.size(20.dp)) else Spacer(Modifier.size(20.dp))
                        }
                    }
                }
                if (state.kinds.isNotEmpty()) {
                    Text(
                        stringResource(R.string.moku_library_kind),
                        Modifier.padding(start = MokuGutter, end = MokuGutter, top = 14.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    KindChips(
                        kind,
                        {
                            model.select(it)
                            isOpen = false
                        },
                        kinds = state.kinds,
                        all = R.string.moku_any_kind,
                    )
                }
                if (state.categories.isNotEmpty()) {
                    Text(
                        stringResource(R.string.moku_library_categories),
                        Modifier.padding(start = MokuGutter, end = MokuGutter, top = 20.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = MokuGutter),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fun choose(id: Long?) {
                            model.selectCategory(id)
                            isOpen = false
                        }
                        MokuChip(stringResource(R.string.moku_library_all), state.chosenCategory == null, { choose(null) }, isTight = true)
                        state.categories.forEach { category ->
                            val isChosen = state.chosenCategory == category
                            MokuChip(category.name, isChosen, { choose(category.id.takeIf { !isChosen }) }, isTight = true)
                        }
                    }
                }
                Text(
                    stringResource(R.string.moku_library_order),
                    Modifier.padding(start = MokuGutter, end = MokuGutter, top = 20.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                FlowRow(
                    Modifier.padding(horizontal = MokuGutter),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LibraryOrder.entries.forEach { order ->
                        MokuChip(
                            stringResource(order.label),
                            state.order == order,
                            {
                                model.select(order)
                                isOpen = false
                            },
                            isTight = true,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    @Composable
    private fun LibraryCell(item: LibraryModel.Item, modifier: Modifier, guide: GuideState?, onMore: () -> Unit, onClick: () -> Unit) {
        val manga = item.entry.manga
        val total = item.entry.totalChapters.toInt()
        val read = item.entry.readCount.toInt()
        Column(modifier) {
            Box {
                Cover(manga.asMangaCover(), manga.title, Modifier.fillMaxWidth(), radius = 12.dp, onLongClick = onMore, onClick = onClick)
                if (item.isNew) {
                    Tag(
                        stringResource(R.string.moku_library_new_chapter),
                        Modifier.padding(6.dp).clip(CircleShape).background(colors.primary).padding(horizontal = 8.dp, vertical = 4.dp),
                        color = colors.onPrimary,
                        isFitted = true,
                    )
                }
            }
            // The same room with or without the bar, so the titles of a row line up.
            Box(Modifier.fillMaxWidth().height(13.dp), Alignment.Center) {
                if (read > 0 && total > 0) ReadingProgress(read.toFloat() / total)
            }
            Text(manga.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(
                    when {
                        total == 0 -> stringResource(item.status.label())
                        // The whole word does not fit on the outer screen of a foldable.
                        read == 0 && LocalConfiguration.current.screenWidthDp < 380 ->
                            plural(R.string.moku_library_chapter_short, R.string.moku_library_chapters_short, total)
                        read == 0 -> pluralStringResource(MR.plurals.manga_num_chapters, total, total)
                        item.entry.unreadCount > 0 -> stringResource(R.string.moku_library_unread, item.entry.unreadCount.toInt())
                        manga.isOver -> stringResource(R.string.moku_finished)
                        else -> stringResource(R.string.moku_up_to_date)
                    },
                    Modifier.weight(1f),
                    maxLines = 2,
                    isFitted = true,
                )
                MokuIconButton(
                    MokuIcons.More,
                    stringResource(R.string.moku_options_of, manga.title),
                    onMore,
                    Modifier.offset(x = 8.dp).guideTarget(guide, Guides.OPTIONS),
                    size = 38.dp,
                    ink = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private val Manga.isOver get() = status in listOf(SManga.COMPLETED.toLong(), SManga.PUBLISHING_FINISHED.toLong())

/** The way a dictionary does it: capitals and accents make no difference. */
private fun byName(): Collator = Collator.getInstance().apply { strength = Collator.PRIMARY }

private fun Shelf.label() = when (this) {
    Shelf.ALL -> R.string.moku_library_all
    Shelf.READING -> R.string.moku_reading
    Shelf.PENDING -> R.string.moku_library_pending
    Shelf.FINISHED -> R.string.moku_library_finished
    Shelf.DOWNLOADED -> R.string.moku_library_downloaded
}

private fun Shelf.emptyText() = when (this) {
    Shelf.READING -> R.string.moku_reading_empty
    Shelf.FINISHED -> R.string.moku_finished_empty
    Shelf.DOWNLOADED -> R.string.moku_downloaded_empty
    else -> R.string.moku_pending_empty
}

fun ReadingStatus.label() = when (this) {
    ReadingStatus.READING -> R.string.moku_reading
    ReadingStatus.PENDING -> R.string.moku_pending
    ReadingStatus.FINISHED -> R.string.moku_finished
}

@Composable
fun TabHeader(title: String, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = MokuGutter, end = 10.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.displaySmall, maxLines = 1)
        actions()
    }
}
