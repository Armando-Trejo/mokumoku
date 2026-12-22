package app.mokumoku.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.skeleton
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** One box for everything: your shelf, the catalogue and any other source you added. */
class SearchModel(initial: String) : StateScreenModel<SearchModel.State>(State(initial)) {
    @Immutable
    data class State(
        val query: String = "",
        val isSearching: Boolean = false,
        val mine: List<Manga> = emptyList(),
        val catalogue: List<Manga> = emptyList(),
        val others: List<Pair<String, Manga>> = emptyList(),
        val suggestions: List<Manga> = emptyList(),
        val failed: Boolean = false,
    ) {
        val isEmpty get() = mine.isEmpty() && catalogue.isEmpty() && others.isEmpty()
    }

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private var search: Job? = null

    init {
        if (initial.isNotBlank()) setQuery(initial)
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val works = guarded { opener.save(native().getPopularManga(1).mangas, MangaDexNative.ID) }.orEmpty()
            mutableState.update { it.copy(suggestions = works.take(12)) }
        }
    }

    private suspend fun native(): MangaDexNative {
        sourceManager.isInitialized.first { it }
        return sourceManager.get(MangaDexNative.ID) as MangaDexNative
    }

    fun setQuery(query: String) {
        search?.cancel()
        val wanted = query.trim()
        mutableState.update {
            it.copy(
                query = query,
                isSearching = wanted.length > 1,
                failed = false,
                mine = emptyList(),
                catalogue = emptyList(),
                others = emptyList(),
            )
        }
        if (wanted.length < 2) return
        search = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            delay(350)
            val normal = CanonicalResolver.normalize(wanted)
            val mine = Injekt.get<GetLibraryManga>().await().map { it.manga }
                .filter { normal.isNotEmpty() && CanonicalResolver.normalize(it.title).contains(normal) }
            mutableState.update { it.copy(mine = mine.take(5)) }

            val native = native()
            val found = guarded {
                opener.save(native.getSearchManga(1, wanted, native.getFilterList()).mangas, MangaDexNative.ID)
            }
            val mineIds = mine.map { it.id }.toSet()
            mutableState.update { it.copy(catalogue = found.orEmpty().filter { work -> work.id !in mineIds }) }

            val known = (mine + found.orEmpty()).map { CanonicalResolver.normalize(it.title) }.toMutableSet()
            val languages = Injekt.get<MokuPreferences>().languages
            val permits = Semaphore(4)
            val sources = sourceManager.getVisibleOnlineSources()
                .filter { source -> source.id != MangaDexNative.ID && languages.any { it.matches(source.lang) } }
                .sortedBy { source -> languages.indexOfFirst { it.matches(source.lang) } }
            coroutineScope {
                sources.forEach { source ->
                    launch {
                        permits.withPermit {
                            val results = withTimeoutOrNull(12_000) {
                                guarded {
                                    opener.save(
                                        source.getSearchManga(1, wanted, source.getFilterList()).mangas.take(10),
                                        source.id,
                                    )
                                }
                            }.orEmpty()
                            mutableState.update { state ->
                                val fresh = results.filter {
                                    synchronized(known) { known.add(CanonicalResolver.normalize(it.title)) }
                                }
                                state.copy(others = state.others + fresh.map { source.name to it })
                            }
                        }
                    }
                }
            }
            mutableState.update { it.copy(isSearching = false, failed = found == null) }
        }
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

class SearchScreen(private val initial: String = "") : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = rememberScreenModel { SearchModel(initial) }
        val state by model.state.collectAsState()
        val focus = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        LaunchedEffect(Unit) { if (state.query.isEmpty()) focus.requestFocus() }

        fun open(manga: Manga) {
            focusManager.clearFocus()
            navigator.push(MangaScreen(manga.id, fromSource = true))
        }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.fillMaxSize().grain().statusBarsPadding().imePadding()) {
                Row(
                    Modifier.padding(start = 8.dp, end = MokuGutter, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MokuIconButton(MokuIcons.Back, stringResource(R.string.moku_back), navigator::pop)
                    Spacer(Modifier.width(4.dp))
                    MokuTextField(
                        state.query,
                        model::setQuery,
                        stringResource(R.string.moku_search_hint),
                        Modifier.weight(1f).focusRequester(focus),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        trailing = {
                            if (state.query.isNotEmpty()) {
                                MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_clear), {
                                    model.setQuery("")
                                    focus.requestFocus()
                                })
                            }
                        },
                    )
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (state.query.trim().length < 2) {
                        if (state.suggestions.isNotEmpty()) heading("suggest", R.string.moku_most_read)
                        items(state.suggestions, key = { "s${it.id}" }) { ResultRow(it, null) { open(it) } }
                    } else {
                        if (state.mine.isNotEmpty()) heading("mine", R.string.moku_in_library)
                        items(state.mine, key = { "m${it.id}" }) { ResultRow(it, null) { open(it) } }
                        if (state.catalogue.isNotEmpty()) heading("catalogue", R.string.moku_catalogue)
                        items(state.catalogue, key = { "c${it.id}" }) { ResultRow(it, null) { open(it) } }
                        if (state.others.isNotEmpty()) heading("others", R.string.moku_other_sources)
                        items(state.others, key = { "o${it.second.id}" }) { (name, manga) ->
                            ResultRow(manga, name) { open(manga) }
                        }
                        if (state.isSearching && state.isEmpty) {
                            items(6) {
                                Row(
                                    Modifier.padding(horizontal = MokuGutter, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Box(Modifier.width(58.dp).height(87.dp).skeleton(12.dp))
                                    Box(Modifier.padding(top = 10.dp).fillMaxWidth(.7f).height(18.dp).skeleton(9.dp))
                                }
                            }
                        }
                        if (!state.isSearching && state.isEmpty) {
                            item {
                                if (state.failed) {
                                    EmptyState(
                                        "目",
                                        stringResource(R.string.moku_offline_title),
                                        stringResource(R.string.moku_offline_text),
                                        action = stringResource(R.string.moku_try_again),
                                        onAction = { model.setQuery(state.query) },
                                    )
                                } else {
                                    EmptyState(
                                        "無",
                                        stringResource(R.string.moku_no_results_title),
                                        stringResource(R.string.moku_no_results_text),
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.heading(key: String, title: Int) = item("h$key") {
        Tag(stringResource(title), Modifier.padding(start = MokuGutter, top = 18.dp, bottom = 6.dp))
    }
}

@Composable
fun ResultRow(manga: Manga, source: String?, onClick: () -> Unit) {
    val memo = remember(manga.memo) { MokuMemo.from(manga.memo) }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MokuGutter, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(manga.asMangaCover(), manga.title, Modifier.width(58.dp), 12.dp)
        Column(Modifier.weight(1f)) {
            Text(manga.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            manga.author?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(3.dp))
            val facts = workFacts(memo.demographic, manga.genre?.firstOrNull(), memo.year, memo.rating)
            Tag(listOfNotNull(source, facts.ifEmpty { null }).joinToString("  ·  "))
        }
    }
}
