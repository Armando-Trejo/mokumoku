package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import app.mokumoku.core.StartGuard
import app.mokumoku.data.NewChapters
import app.mokumoku.data.ReadingStatus
import app.mokumoku.data.WorkKinds
import app.mokumoku.data.status
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GuideLayer
import app.mokumoku.theme.GuideState
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.ReadingProgress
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
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

enum class Shelf { ALL, READING, PENDING, FINISHED, DOWNLOADED }

class LibraryModel : StateScreenModel<LibraryModel.State>(State()) {
    @Immutable
    data class Item(val entry: LibraryManga, val status: ReadingStatus, val downloads: Int, val isNew: Boolean, val kinds: Set<WorkFormat>)

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val shelf: Shelf = Shelf.ALL,
        val kind: WorkFormat? = null,
        val items: List<Item> = emptyList(),
    ) {
        /** The kinds there are: with a single one there is nothing to choose. */
        val kinds = WorkFormat.KINDS.filter { kind -> items.any { kind in it.kinds } }.takeIf { it.size > 1 }.orEmpty()

        private val ofKind = if (kind in kinds) items.filter { kind in it.kinds } else items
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
                Injekt.get<DownloadCache>().changes,
            ) { all, arrived, _ -> all to arrived }
                .collectLatest { (all, arrived) ->
                    val items = all.sortedByDescending { maxOf(it.lastRead, it.manga.dateAdded) }
                        .map { Item(it, it.status(), downloads.getDownloadCount(it.manga), it.id in arrived, kinds[it.id].orEmpty()) }
                    mutableState.update { it.copy(isLoading = false, items = items) }
                    if (items.all { it.entry.id in kinds }) return@collectLatest
                    // Knowing the kind of each one takes longer, and only the filter needs it.
                    val known = items.map { item -> item.copy(kinds = kinds.getOrPut(item.entry.id) { kindOf.of(item.entry.manga) }) }
                    mutableState.update { it.copy(items = known) }
                }
        }
    }

    fun select(shelf: Shelf) = mutableState.update { it.copy(shelf = shelf) }

    fun select(kind: WorkFormat?) = mutableState.update { it.copy(kind = kind) }

    fun showAll() = mutableState.update { it.copy(shelf = Shelf.ALL, kind = null) }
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
                            if (state.items.isEmpty()) {
                                EmptyState(
                                    "読",
                                    stringResource(R.string.moku_library_empty_title),
                                    stringResource(R.string.moku_library_empty_text),
                                    Modifier.padding(top = emptyTop),
                                    action = stringResource(R.string.moku_search_manga),
                                    onAction = { navigator.push(SearchScreen()) },
                                )
                            } else {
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

    /** What is on the shelf, in one line. The choices open on top, so that the covers have the screen. */
    @Composable
    private fun ShelfPicker(state: LibraryModel.State, model: LibraryModel, guide: GuideState) {
        var isOpen by rememberSaveable { mutableStateOf(false) }
        val kind = state.kind.takeIf { it in state.kinds }
        val name = listOfNotNull(stringResource(state.shelf.label()), kind?.let { stringResource(it.label) }).joinToString(" · ")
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
            if (state.shelf != Shelf.ALL || kind != null) {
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
                        else -> stringResource(R.string.moku_library_read, read, total)
                    },
                    Modifier.weight(1f),
                    maxLines = 2,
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
