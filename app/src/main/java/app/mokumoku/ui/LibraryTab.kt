package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.moku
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
        val shown = when (shelf) {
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
                        .map { Item(it, it.status(), downloads.getDownloadCount(it.manga), it.id in arrived, kinds.getOrPut(it.id) { kindOf.of(it.manga) }) }
                    mutableState.update { it.copy(isLoading = false, items = items) }
                }
        }
    }

    fun select(shelf: Shelf) = mutableState.update { it.copy(shelf = shelf) }

    fun select(kind: WorkFormat?) = mutableState.update { it.copy(kind = kind) }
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
        val grid = rememberLazyGridState()
        LaunchedEffect(Unit) { toTop.receiveAsFlow().collect { grid.animateScrollToItem(0) } }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.fillMaxSize().grain().statusBarsPadding()) {
                TabHeader(stringResource(R.string.moku_tab_library)) {
                    MokuIconButton(
                        MokuIcons.Download,
                        stringResource(R.string.moku_downloads),
                        { navigator.push(DownloadQueueScreen) },
                    )
                }
                SearchDoor { navigator.push(SearchScreen()) }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = MokuGutter, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Shelf.entries.forEach { MokuChip(stringResource(it.label()), state.shelf == it, { model.select(it) }) }
                }
                if (state.kinds.isNotEmpty()) {
                    KindChips(state.kind, model::select, Modifier.padding(bottom = 12.dp), state.kinds, R.string.moku_any_kind)
                }
                // On a short screen the button must stay above the bar.
                val emptyTop = if (LocalConfiguration.current.screenHeightDp < 720) 0.dp else 72.dp
                LazyVerticalGrid(
                    GridCells.Adaptive(104.dp),
                    Modifier.fillMaxSize(),
                    grid,
                    contentPadding = PaddingValues(MokuGutter, 6.dp, MokuGutter, 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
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
                                )
                            }
                        }
                    }
                    items(state.shown, key = { it.entry.id }) { item ->
                        LibraryCell(item, Modifier.animateItem()) { navigator.push(MangaScreen(item.entry.id)) }
                    }
                }
            }
        }
    }

    @Composable
    private fun LibraryCell(item: LibraryModel.Item, modifier: Modifier, onClick: () -> Unit) {
        val manga = item.entry.manga
        val total = item.entry.totalChapters
        Column(modifier) {
            Cover(manga.asMangaCover(), manga.title, Modifier.fillMaxWidth(), onClick = onClick)
            Spacer(Modifier.height(8.dp))
            ReadingProgress(if (total > 0) item.entry.readCount.toFloat() / total else 0f)
            Spacer(Modifier.height(7.dp))
            Text(manga.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val progress = if (total > 0) "${item.entry.readCount}/$total" else stringResource(item.status.label())
            if (item.isNew) {
                Tag("${stringResource(R.string.moku_new)} · $progress", color = colors.primary)
            } else {
                Tag(progress)
            }
        }
    }
}

fun Shelf.label() = when (this) {
    Shelf.ALL -> R.string.moku_all
    Shelf.READING -> R.string.moku_reading
    Shelf.PENDING -> R.string.moku_pending
    Shelf.FINISHED -> R.string.moku_finished
    Shelf.DOWNLOADED -> R.string.moku_downloaded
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

/** Looks like a field, opens the search page. */
@Composable
private fun SearchDoor(onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = MokuGutter).fillMaxWidth().height(52.dp).clip(CircleShape)
            .background(colors.surfaceContainerLow).border(moku.line, colors.outlineVariant, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MokuIcons.Search, null, Modifier.size(20.dp), colors.onSurfaceVariant)
        Text(
            stringResource(R.string.moku_search_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
