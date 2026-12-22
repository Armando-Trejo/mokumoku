package app.mokumoku.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.TitleMatch
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.Audience
import app.mokumoku.source.Category
import app.mokumoku.source.FreeComics
import app.mokumoku.source.GenreTags
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MangaDexNative.Reach
import app.mokumoku.source.MokuMemo
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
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
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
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
        /** Those of the catalogue that do not begin at the first chapter or have holes. */
        val partial: Set<Long> = emptySet(),
        /** They can be read whole, but only in English. */
        val english: List<Manga> = emptyList(),
        /** The work that was surely meant is one of [english]. */
        val isEnglishFirst: Boolean = false,
        /** Works of the author with that name. */
        val byAuthor: List<Manga> = emptyList(),
        /** The title that was understood when it was not written like that. */
        val corrected: String? = null,
        /** The work that was surely meant, when it has no chapters to read here, and what resembles it. */
        val missing: String? = null,
        val instead: List<Manga> = emptyList(),
        val others: List<Pair<String, Manga>> = emptyList(),
        val suggestions: List<Manga> = emptyList(),
        val failed: Boolean = false,
    ) {
        val isEmpty
            get() = mine.isEmpty() && catalogue.isEmpty() && english.isEmpty() && byAuthor.isEmpty() && instead.isEmpty() &&
                others.isEmpty()
    }

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private val titles: TitleIndex = Injekt.get()
    private val preferences: MokuPreferences = Injekt.get()
    val history = preferences.searches.stateIn(screenModelScope, SharingStarted.Eagerly, emptyList())
    private var search: Job? = null

    init {
        if (initial.isNotBlank()) setQuery(initial)
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val works = guarded { opener.save(native().getReadablePopular(12), MangaDexNative.ID) }.orEmpty()
            mutableState.update { it.copy(suggestions = works) }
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
            State(query, isSearching = wanted.length > 1, suggestions = it.suggestions)
        }
        if (wanted.length < 2) return
        search = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            delay(300)
            val languages = preferences.languages
            val library = Injekt.get<GetLibraryManga>().await().map { it.manga }
            val normal = CanonicalResolver.normalize(wanted)
            val mine = library.map { it to TitleMatch.score(wanted, it.title) }
                .filter { (work, score) ->
                    score >= TitleMatch.GOOD ||
                        (normal.length > 1 && CanonicalResolver.normalize(work.title).contains(normal))
                }
                .sortedByDescending { it.second }.map { it.first }
            mutableState.update { it.copy(mine = mine.take(5)) }

            // The list inside the app understands what was meant; the catalogue only knows exact words.
            val codes = languages.map { it.code }
            val native = native()
            val hits = guarded { titles.search(wanted, languages = codes) }.orEmpty()
            val best = hits.maxByOrNull { it.fame }
            val isWritten = best == null || best.work.titles.any { CanonicalResolver.normalize(it).contains(normal) }
            val meant = if (isWritten) wanted else best.work.title
            mutableState.update { it.copy(corrected = meant.takeIf { !isWritten }) }

            // Works lose and win chapters: the one that was surely meant is asked again before saying it has none.
            val sure = best?.takeIf { !it.work.isIn(codes) && it.quality > SURE }?.work
            val isBack = sure != null &&
                guarded { native.reach(listOf(sure.mangaDexId), isStrict = true) }?.get(sure.mangaDexId)
                    .let { it != null && it != Reach.NOTHING }
            val readable = hits.map { it.work }.filter { it.isIn(codes) || (isBack && it === sure) }.take(MAX_RESULTS)
            val isEnglishExtra = MangaLanguage.ENGLISH !in languages
            val english = if (!isEnglishExtra) {
                emptyList()
            } else {
                hits.map { it.work }.filter { it !in readable && it.isWhole(listOf(MangaLanguage.ENGLISH.code)) }.take(4)
            }

            val isMissing = sure != null && !isBack && sure !in english && mine.none { it.dexId == sure.mangaDexId }
            mutableState.update {
                it.copy(missing = sure?.title.takeIf { isMissing }, isEnglishFirst = sure != null && !isBack && sure in english)
            }

            val mineIds = mine.map { it.id }.toSet()
            fun List<Manga>.fresh() = filter { it.id !in mineIds }
            val byList = async {
                guarded { opener.save(native.getByIds(readable.map { it.mangaDexId }), MangaDexNative.ID) }
            }
            // What the list does not know: newer or less read works.
            val byName = async { guarded { fromCatalogue(native, wanted, meant, hits.isEmpty()) } }
            val byAuthor = async {
                if (normal.length < 4 || normal.any(Char::isDigit)) {
                    emptyList()
                } else {
                    guarded { opener.save(readable(native, native.getByAuthor(wanted)), MangaDexNative.ID) }.orEmpty()
                }
            }
            val partial = mutableSetOf<Long>()
            byList.await()?.let { found ->
                val reach = guarded { native.reach(readable.map { it.mangaDexId }) }.orEmpty()
                val works = found.filter { reach[it.dexId] != Reach.NOTHING }
                works.filter { reach[it.dexId] == Reach.LATE }.mapTo(partial) { it.id }
                mutableState.update { it.copy(catalogue = works.fresh(), partial = partial.toSet()) }
            }
            val named = byName.await()
            val listed = state.value.catalogue
            val found = if (named == null && byList.await() == null) {
                null
            } else {
                val extra = named.orEmpty()
                guarded { native.reach(extra.map { it.dexId }) }.orEmpty().let { reach ->
                    extra.filter { reach[it.dexId] == Reach.LATE }.mapTo(partial) { it.id }
                }
                // Somebody who writes a whole title that is not in the list wants that one.
                val (exact, rest) = extra.partition { (best?.quality ?: 0f) < SURE && TitleMatch.score(wanted, it.title) > SURE }
                (exact + listed + rest).distinctBy { it.id }
            }
            mutableState.update { it.copy(catalogue = found.orEmpty().fresh(), partial = partial.toSet()) }
            byAuthor.await().let { works ->
                mutableState.update { state ->
                    state.copy(byAuthor = works.fresh().filter { work -> state.catalogue.none { it.id == work.id } })
                }
            }
            if (english.isNotEmpty()) {
                val works = guarded { opener.save(native.getByIds(english.map { it.mangaDexId }), MangaDexNative.ID) }
                mutableState.update { state ->
                    state.copy(english = works.orEmpty().fresh().filter { work -> state.catalogue.none { it.id == work.id } })
                }
            }
            if (sure != null && isMissing) {
                val alike = titles.similar(sure.mangaDexId, sure.title, emptyList(), null, codes, 8)
                val works = guarded { opener.save(native.getByIds(alike.map { it.mangaDexId }), MangaDexNative.ID) }
                mutableState.update { it.copy(instead = works.orEmpty().fresh()) }
            }

            val known = (mine + found.orEmpty()).map { CanonicalResolver.normalize(it.title) }.toMutableSet()
            val permits = Semaphore(4)
            val sources = sourceManager.getVisibleOnlineSources()
                .filter { source -> source.id != MangaDexNative.ID && (source.id == FreeComics.ID || languages.any { it.matches(source.lang) }) }
                .sortedBy { source -> languages.indexOfFirst { it.matches(source.lang) } }
            coroutineScope {
                sources.forEach { source ->
                    launch {
                        permits.withPermit {
                            val results = withTimeoutOrNull(12_000) {
                                guarded {
                                    opener.save(
                                        source.getSearchManga(1, meant, source.getFilterList()).mangas.take(10),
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

    /** Only finds what is written as it is, so what was understood is asked instead. */
    private suspend fun fromCatalogue(native: MangaDexNative, wanted: String, meant: String, isUnknown: Boolean): List<Manga> {
        val found = native.getSearchManga(1, meant, native.getFilterList()).mangas.take(MAX_RESULTS).ifEmpty {
            // One bad word is enough for the catalogue to find nothing: the longest one usually is right.
            val longest = wanted.split(' ').maxBy { it.length }
            if (!isUnknown || longest.length < 4 || longest == wanted) return emptyList()
            native.getSearchManga(1, longest, native.getFilterList()).mangas.filter { TitleMatch.score(wanted, it.title) > .45f }
        }
        return opener.save(readable(native, found), MangaDexNative.ID)
    }

    /** Leaves out what has no chapters; what could not be asked stays out too. */
    private suspend fun readable(native: MangaDexNative, works: List<SManga>): List<SManga> {
        val reach = native.reach(works.map { it.url.substringAfterLast('/') })
        return works.filter { work -> reach[work.url.substringAfterLast('/')].let { it != null && it != Reach.NOTHING } }
    }

    private val Manga.dexId get() = url.substringAfterLast('/')

    fun remember() = preferences.rememberSearch(state.value.query)
    fun forget(query: String) = preferences.forgetSearch(query)
    fun forgetAll() = preferences.forgetSearches()

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MAX_RESULTS = 20

        /** From here up, it is the work that was meant. */
        const val SURE = .9f
    }
}

class SearchScreen(private val initial: String = "") : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = rememberScreenModel { SearchModel(initial) }
        val state by model.state.collectAsState()
        val history by model.history.collectAsState()
        val focus = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        LaunchedEffect(Unit) { if (state.query.isEmpty()) focus.requestFocus() }

        fun open(manga: Manga) {
            focusManager.clearFocus()
            model.remember()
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
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                model.remember()
                            },
                        ),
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
                val list = rememberLazyListState()
                // What was just searched is added on top, and another search is another list.
                LaunchedEffect(state.query, history.firstOrNull()) { list.scrollToItem(0) }
                fun LazyListScope.english() {
                    if (state.english.isNotEmpty()) heading("english", R.string.moku_only_english)
                    items(state.english, key = { "e${it.id}" }) { ResultRow(it, null) { open(it) } }
                }
                LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (state.query.trim().length < 2) {
                        if (history.isNotEmpty()) {
                            item("hhistory") {
                                HistoryHeading(model::forgetAll, Modifier.animateItem())
                            }
                            items(history, key = { "q$it" }) { query ->
                                HistoryRow(
                                    query,
                                    onClick = {
                                        focusManager.clearFocus()
                                        model.setQuery(query)
                                        model.remember()
                                    },
                                    onForget = { model.forget(query) },
                                    Modifier.animateItem(),
                                )
                            }
                        }
                        item("explore") {
                            MokuRow(
                                stringResource(R.string.moku_explore),
                                icon = MokuIcons.ListIcon,
                                summary = stringResource(R.string.moku_explore_summary),
                                onClick = {
                                    focusManager.clearFocus()
                                    navigator.push(ExploreScreen())
                                },
                            )
                        }
                        if (state.suggestions.isNotEmpty()) heading("suggest", R.string.moku_most_read)
                        items(state.suggestions, key = { "s${it.id}" }) { ResultRow(it, null) { open(it) } }
                    } else {
                        item("categories") {
                            CategoryShortcuts(state.query) { category ->
                                focusManager.clearFocus()
                                model.remember()
                                navigator.push(CategoryScreen(category))
                            }
                        }
                        state.corrected?.takeIf { !state.isEmpty }?.let { title ->
                            item("corrected") {
                                Text(
                                    stringResource(R.string.moku_results_for, title),
                                    Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                        state.missing?.let { title ->
                            item("missing") {
                                Text(
                                    stringResource(R.string.moku_missing_work, title),
                                    Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        if (state.mine.isNotEmpty()) heading("mine", R.string.moku_in_library)
                        items(state.mine, key = { "m${it.id}" }) { ResultRow(it, null) { open(it) } }
                        if (state.isEnglishFirst) english()
                        if (state.catalogue.isNotEmpty()) heading("catalogue", R.string.moku_catalogue)
                        items(state.catalogue, key = { "c${it.id}" }) {
                            ResultRow(it, if (it.id in state.partial) stringResource(R.string.moku_incomplete) else null) { open(it) }
                        }
                        if (state.byAuthor.isNotEmpty()) heading("author", R.string.moku_by_author)
                        items(state.byAuthor, key = { "a${it.id}" }) { ResultRow(it, null) { open(it) } }
                        if (!state.isEnglishFirst) english()
                        if (state.instead.isNotEmpty()) heading("instead", R.string.moku_read_instead)
                        items(state.instead, key = { "i${it.id}" }) { ResultRow(it, null) { open(it) } }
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

    private fun LazyListScope.heading(key: String, title: Int) = item("h$key") {
        Tag(stringResource(title), Modifier.padding(start = MokuGutter, top = 18.dp, bottom = 6.dp))
    }
}

@Composable
private fun HistoryHeading(onForgetAll: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(start = MokuGutter, end = 10.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tag(stringResource(R.string.moku_recent_searches), Modifier.weight(1f))
        Box(
            Modifier.heightIn(min = 44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onForgetAll)
                .padding(horizontal = 14.dp),
            Alignment.Center,
        ) {
            Text(stringResource(R.string.moku_clear_all), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun HistoryRow(query: String, onClick: () -> Unit, onForget: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(start = MokuGutter, end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MokuIcons.Clock, null, Modifier.size(20.dp), colors.onSurfaceVariant)
        Text(
            query,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_forget_search, query), onForget)
    }
}

/** "romance", "manhwa" or "shonen" are not titles: they lead to that category. */
@Composable
private fun CategoryShortcuts(query: String, onOpen: (Category) -> Unit) {
    val formats = WorkFormat.entries.map { stringResource(it.label) to Category(format = it) }
    val audiences = Audience.entries.map { stringResource(it.label) to Category(demographic = it.key) }
    val found = remember(query) {
        val genres = GenreTags.all.flatMap { genre ->
            listOf(genreLabel(genre.name), genre.name).distinct().map { it to Category(genres = listOf(genre.name)) }
        }
        (formats + audiences + genres)
            .map { (label, category) -> Triple(TitleMatch.score(query, label), label, category) }
            .filter { it.first >= .88f }.sortedByDescending { it.first }.distinctBy { it.third }.take(3)
    }
    if (found.isEmpty()) return
    FlowRow(
        Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        found.forEach { (_, label, category) ->
            MokuChip(stringResource(R.string.moku_see_category, label), false, { onOpen(category) }, icon = MokuIcons.ListIcon)
        }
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
