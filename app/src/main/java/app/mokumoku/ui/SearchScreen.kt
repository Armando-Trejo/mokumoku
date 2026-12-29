package app.mokumoku.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.CoverPrint
import app.mokumoku.data.Edition
import app.mokumoku.data.Editions
import app.mokumoku.data.FoundWork
import app.mokumoku.data.KnownWork
import app.mokumoku.data.TitleHit
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.TitleMatch
import app.mokumoku.data.WorkOpener
import app.mokumoku.data.mangaDexId
import app.mokumoku.source.Audience
import app.mokumoku.source.Category
import app.mokumoku.source.EditionFinder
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
import app.mokumoku.theme.Spinner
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
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mihon.domain.manga.model.toDomainManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** One box for everything: the shelf, the catalogue and every source of the reader, in one list with each work once. */
class SearchModel(initial: String) : StateScreenModel<SearchModel.State>(State(initial)) {
    @Immutable
    data class State(
        val query: String = "",
        val isSearching: Boolean = false,
        val mine: List<Manga> = emptyList(),
        /** What looks like the query, the closest first, whatever source it is in. */
        val works: List<FoundWork> = emptyList(),
        /** Works of the author with that name. */
        val byAuthor: List<FoundWork> = emptyList(),
        /** What sources with few answers gave and is called something else: often the same work by another name. */
        val others: List<FoundWork> = emptyList(),
        /** Where else what is in the library is, by its id. */
        val alsoIn: Map<Long, List<String>> = emptyMap(),
        /** Sources that did not answer here and can be searched on their own. */
        val silent: List<Place> = emptyList(),
        /** The title that was understood when it was not written like that. */
        val corrected: String? = null,
        /** The work that was surely meant, when no source has it, and what resembles it. */
        val missing: String? = null,
        val instead: List<Manga> = emptyList(),
        /** How many sources were asked and how many there are. */
        val progress: EditionFinder.Progress? = null,
        val suggestions: List<Manga> = emptyList(),
        val failed: Boolean = false,
    ) {
        val isEmpty get() = mine.isEmpty() && works.isEmpty() && byAuthor.isEmpty() && others.isEmpty() &&
            instead.isEmpty()
    }

    data class Place(val id: Long, val name: String, val language: Int = 0)

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private val titles: TitleIndex = Injekt.get()
    private val finder: EditionFinder = Injekt.get()

    /** What the sources were asked, and the work that was surely meant. */
    @Volatile
    private var asked: Pair<List<String>, KnownWork?>? = null
    private val preferences: MokuPreferences = Injekt.get()
    val history = preferences.searches.stateIn(screenModelScope, SharingStarted.Eagerly, emptyList())
    private var search: Job? = null

    init {
        if (initial.isNotBlank()) setQuery(initial)
        screenModelScope.launch(StartGuard.quiet) {
            // Another language is another answer.
            preferences.languagesFlow.distinctUntilChanged().drop(1).collect { setQuery(state.value.query) }
        }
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
            delay(350)
            Search(wanted).run()
        }
    }

    /** Everything that is known while one query is being answered. */
    private inner class Search(private val wanted: String) {
        private val languages = preferences.languages
        private val codes = languages.map { it.code }
        private val normal = CanonicalResolver.normalize(wanted)
        private val pool = LinkedHashMap<String, Edition>()
        private val authored = LinkedHashMap<String, Edition>()
        private val loose = LinkedHashMap<String, Edition>()
        private val silent = ConcurrentHashMap<Long, Place>()
        private val prints = ConcurrentHashMap<String, Long>()
        private val portraits = ConcurrentHashMap<String, Manga>()
        private val changes = Channel<Unit>(Channel.CONFLATED)
        private lateinit var names: TitleIndex.Names
        private lateinit var hits: Map<String, TitleHit>
        private val trusted = ConcurrentHashMap.newKeySet<String>()

        /** The title that was asked in place of what was written, and its work. */
        private var guess: TitleHit? = null
        private var mine = emptyList<Manga>()

        suspend fun run() = coroutineScope {
            names = titles.names()
            val library = Injekt.get<GetLibraryManga>().await().map { it.manga }
            mine = library.map { it to score(it) }
                .filter { (work, score) ->
                    score >= TitleMatch.GOOD ||
                        (normal.length > 1 && CanonicalResolver.normalize(work.title).contains(normal))
                }
                .sortedByDescending { it.second }.map { it.first }
            mutableState.update { it.copy(mine = mine.take(5)) }

            // The list inside the app understands what was meant; the sources only know exact words.
            val found = lookUp()
            hits = found.associateBy { it.work.mangaDexId }
            trusted.clear()
            val best = found.maxByOrNull { it.fame }
            val isWritten = best == null || best.work.titles.any { CanonicalResolver.normalize(it).contains(normal) }
            val meant = if (isWritten) wanted else best.work.title
            guess = best.takeIf { !isWritten }
            mutableState.update { it.copy(corrected = guess?.work?.title) }
            val sure = best?.work?.takeIf { best.quality > SURE }
            val local = sure?.let { work ->
                withTimeoutOrNull(NAMES_WAIT) { guarded { native().namesIn(work.mangaDexId) } }
            }.orEmpty()
            if (sure != null && local.isNotEmpty()) {
                val known = names
                val translated = local.flatMap(Editions::foldedNames).toSet()
                names = TitleIndex.Names(
                    byName = { name -> known.byName(name) ?: sure.takeIf { name in translated } },
                    byId = known.byId,
                )
            }

            val painter = launch {
                for (change in changes) {
                    show()
                    // One change at a time can be followed; twenty per second cannot.
                    delay(350)
                }
            }
            var hasAnswer = false
            val catalogue = launch { if (askCatalogue(found, meant, sure)) hasAnswer = true }
            val asWritten = listOf(Editions.clean(wanted).ifBlank { wanted })
            val counting = launch {
                delay(4_000)
                countChapters()
            }
            val places = finder.places()
            val queries = (local.take(LOCAL_QUERIES) + finder.queries(meant, sure))
                .distinctBy(CanonicalResolver::normalize)
            this@SearchModel.asked = queries to sure
            val asked = AtomicInteger()
            val permits = Semaphore(EditionFinder.AT_ONCE)
            places.map { place ->
                launch {
                    permits.withPermit {
                        val onSilence = {
                            if (place.language < Edition.OTHER) {
                                silent[place.source.id] = Place(place.source.id, place.source.name, place.language)
                            }
                        }
                        // What was understood is a guess: a source may have exactly what was written.
                        if (guess != null || normal !in queries.map(CanonicalResolver::normalize)) {
                            val exact = finder.ask(place, asWritten, onSilence) { true }
                            if (exact.isNotEmpty()) hasAnswer = true
                            add(exact, isWhole = true)
                        }
                        val answer = finder.ask(place, queries, onSilence) { editions ->
                            editions.any { if (sure != null) workOf(it) === sure else looksLikeIt(it) }
                        }
                        if (answer.isNotEmpty()) hasAnswer = true
                        add(answer, isWhole = guess == null)
                        mutableState.update { it.copy(progress = EditionFinder.Progress(asked.incrementAndGet(), places.size)) }
                    }
                }
            }.joinAll()
            catalogue.join()
            compareCovers()
            counting.cancelAndJoin()
            countChapters()
            painter.cancelAndJoin()
            show()
            // Only now it is true that nobody has it.
            val isMissing = sure != null && mine.none { workOf(it) === sure } &&
                state.value.works.none { it.known === sure } && !isAsWritten()
            if (isMissing) {
                val alike = titles.similar(sure.mangaDexId, sure.title, emptyList(), null, codes, 8)
                val works = guarded { opener.save(native().getByIds(alike.map { it.mangaDexId }), MangaDexNative.ID) }
                mutableState.update { it.copy(missing = sure.title, instead = works.orEmpty()) }
            }
            finder.leftOut().forEach { silent[it.id] = Place(it.id, it.name) }
            val quiet = silent.values.sortedBy { it.language }.distinctBy { it.name }.sortedBy { it.name.lowercase() }
            mutableState.update { it.copy(isSearching = false, failed = !hasAnswer, silent = if (hasAnswer) quiet else emptyList()) }
        }

        private fun workOf(edition: Edition) = workOf(edition.manga)

        private fun workOf(manga: Manga) = manga.mangaDexId()?.let(names.byId)
            ?: Editions.foldedNames(manga.ogTitle).firstNotNullOfOrNull(names.byName)

        private fun score(manga: Manga): Float =
            maxOf(Editions.score(wanted, manga.title), manga.mangaDexId()?.let { names.byId(it) }?.titles?.maxOf { TitleMatch.score(wanted, it) } ?: 0f)

        /** Somebody has a work called as it was written, so there was nothing to correct. */
        private fun isAsWritten(): Boolean {
            val guessed = guess?.work ?: return false
            return synchronized(pool) { pool.values.toList() }
                .any { workOf(it) !== guessed && Editions.score(wanted, it.manga.title) >= SURE }
        }

        private fun looksLikeIt(edition: Edition): Boolean {
            val work = workOf(edition)
            val id = edition.manga.mangaDexId()
            return (work != null && work.mangaDexId in hits) || (id != null && id in trusted) ||
                score(edition.manga) >= TitleMatch.GOOD ||
                work?.titles.orEmpty().any { TitleMatch.score(wanted, it) >= TitleMatch.GOOD }
        }

        /**
         * Sources answer with many other things: only what looks like it, or is by that author, comes in. One that
         * answers with a few works to what was written ([isWhole]) usually knows them by another name: they go apart.
         */
        private fun add(editions: List<Edition>, isWhole: Boolean = false) {
            val (alike, rest) = editions.partition(::looksLikeIt)
            val byAuthor = if (normal.length < 4 || normal.any(Char::isDigit)) {
                emptyList()
            } else {
                rest.filter { edition -> edition.manga.ogAuthor?.let { TitleMatch.score(wanted, it) >= SURE } == true }
            }
            synchronized(pool) {
                alike.forEach { pool[it.key] = it }
                byAuthor.forEach { authored[it.key] = it }
                if (isWhole && normal.length > 2 && editions.size <= FEW) (rest - byAuthor.toSet()).filterNot { it.isForeign }.forEach { loose[it.key] = it }
            }
            changes.trySend(Unit)
        }

        private fun show() {
            val (alike, byAuthor) = synchronized(pool) { pool.values.toList() to authored.values.toList() }
            val isAsWritten = isAsWritten()
            // What is called just like that goes before the fame of what was guessed.
            val sureHits = if (isAsWritten) hits.filterValues { it.quality >= SURE } else hits
            val (own, found) = Editions.group(wanted, alike, names.byName, names.byId, sureHits, prints).partition(::isMine)
            val (elsewhere, works) = found.partition(::isInOthers)
            val alsoIn = mine.associate { saved ->
                saved.id to own.filter { isSame(it, saved) }.flatMap { it.editions }
                    .filter { it.manga.source != saved.source && !it.isForeign }.map { it.sourceName }.distinct()
            }
            val keys = works.map { it.key }.toSet()
            val others = Editions.group(wanted, byAuthor, names.byName, names.byId, atLeast = 0f)
                .filter { work -> work.key !in keys && elsewhere.none { it.key == work.key } && !isMine(work) && !isInOthers(work) }
            val extra = Editions.group(wanted, synchronized(pool) { loose.values.toList() }, names.byName, names.byId, atLeast = 0f)
                .filter { work -> work.key !in keys && (others + elsewhere).none { it.key == work.key } && !isMine(work) }
            val shown = works.take(MAX_RESULTS).map { work -> work.withPortrait(work.known?.let { portraits[it.mangaDexId] }) }
            mutableState.update {
                it.copy(
                    works = Editions.settle(it.works, shown),
                    byAuthor = others.take(12),
                    others = extra.take(12),
                    alsoIn = alsoIn,
                    corrected = it.corrected.takeIf { !isAsWritten },
                )
            }
        }

        /** Sources of many languages only say which ones a work has when they are looked into. */
        private fun isInOthers(work: FoundWork) = work.editions.all { it.isForeign }

        private fun isMine(work: FoundWork) = mine.any { isSame(work, it) }

        private fun isSame(work: FoundWork, saved: Manga) =
            work.editions.any { it.manga.source == saved.source && it.manga.url == saved.url } ||
                (work.known != null && work.known === workOf(saved)) ||
                Editions.isSameWork(listOf(work.best.manga.ogTitle), work.best.manga.ogAuthor, saved)

        private fun rememberPortrait(work: SManga) {
            portraits[work.url.substringAfterLast('/')] = work.toDomainManga(MangaDexNative.ID)
        }

        /** False when the catalogue did not answer. */
        private suspend fun askCatalogue(found: List<TitleHit>, meant: String, sure: KnownWork?): Boolean = coroutineScope {
            val native = native()
            // Works lose and win chapters: the one that was surely meant is always asked again.
            val (listed, others) = found.map { it.work }
                .partition { it.isIn(codes) || it === sure }
            val byList = async { guarded { native.getByIds(listed.take(MAX_LISTED).map { it.mangaDexId }) } }
            // Without chapters there, their name and cover still serve for what other sources have.
            launch {
                guarded { native.getByIds(others.take(MAX_LISTED).map { it.mangaDexId }) }.orEmpty().forEach(::rememberPortrait)
                changes.trySend(Unit)
            }
            // What the list does not know: newer or less read works.
            val byName = async { guarded { fromCatalogue(native, meant, found.isEmpty()) }?.also { trust(native, it) } }
            val asWritten = async {
                if (guess == null) {
                    null
                } else {
                    guarded { native.getSearchManga(1, wanted, native.getFilterList()).mangas.take(MAX_LISTED) }
                        // The guess may be another work: MangaDex knows this one by the name that was written.
                        ?.also { trust(native, it) }
                }
            }
            val byAuthor = async {
                if (normal.length < 4 || normal.any(Char::isDigit)) null else guarded { native.getByAuthor(wanted) }
            }
            suspend fun bring(works: List<SManga>?) {
                if (works.isNullOrEmpty()) return
                works.forEach(::rememberPortrait)
                val ids = works.map { it.url.substringAfterLast('/') }
                val reach = guarded { native.reach(ids, isStrict = false) }.orEmpty()
                add(
                    works.mapIndexedNotNull { index, work ->
                        val id = ids[index]
                        val language = when (reach[id]) {
                            Reach.NOTHING -> return@mapIndexedNotNull null
                            null -> if (names.byId(id)?.isIn(codes) == true) 0 else return@mapIndexedNotNull null
                            else -> 0
                        }
                        Edition(
                            work.toDomainManga(MangaDexNative.ID),
                            "MangaDex",
                            language,
                            index,
                            isPartial = reach[id] == Reach.LATE || reach[id] == Reach.SHORT,
                            trust = 1f,
                        )
                    },
                )
            }
            listOf(byList, byName, asWritten, byAuthor).map { answer -> launch { bring(answer.await()) } }.joinAll()
            byList.await() != null || byName.await() != null
        }

        /** What the list inside the app knows of [wanted], also when it is a translated name that only MangaDex has. */
        private suspend fun lookUp(): List<TitleHit> {
            val found = guarded { titles.search(wanted, languages = codes) }.orEmpty()
            if (found.any { it.quality > SURE }) return found
            val original = guarded { withTimeoutOrNull(NAMES_WAIT) { originalName() } } ?: return found
            return guarded { titles.search(original, languages = codes) }.orEmpty().ifEmpty { found }
        }

        /** The name by which the list inside the app knows the work that [wanted] translates. */
        private suspend fun originalName(): String? {
            val native = native()
            // The catalogue search leaves out what it has not in the reader's language; this one does not.
            return native.findByTitle(wanted).take(TRUSTED).firstNotNullOfOrNull { (work, _) ->
                val id = work.url.substringAfterLast('/')
                val listed = names.byId(id) ?: return@firstNotNullOfOrNull null
                listed.title.takeIf { native.namesIn(id).any(::isClose) }
            }
        }

        /** MangaDex also searches by translated names: what it answers first is meant, even if written another way. */
        private suspend fun trust(native: MangaDexNative, answers: List<SManga>) = coroutineScope {
            answers.take(TRUSTED).forEach { work ->
                launch {
                    val id = work.url.substringAfterLast('/')
                    val known = listOf(work.title) + names.byId(id)?.titles.orEmpty()
                    // The list inside the app seldom has the names in the reader's language.
                    val isMeant = known.any(::isClose) || guarded { native.namesIn(id) }.orEmpty().any(::isClose)
                    if (isMeant) trusted += id
                }
            }
        }

        private fun isClose(name: String) = TitleMatch.score(wanted, name) >= CLOSE

        /** Only finds what is written as it is, so what was understood is asked instead. */
        private suspend fun fromCatalogue(native: MangaDexNative, meant: String, isUnknown: Boolean): List<SManga> =
            native.getSearchManga(1, meant, native.getFilterList()).mangas.take(MAX_LISTED).ifEmpty {
                // One bad word is enough for the catalogue to find nothing: the longest one usually is right.
                val longest = wanted.split(' ').maxBy { it.length }
                if (!isUnknown || longest.length < 4 || longest == wanted) return emptyList()
                native.getSearchManga(1, longest, native.getFilterList()).mangas
            }

        /** The first results say how much of the story each edition has, and open the one that has most. */
        private suspend fun countChapters() {
            show()
            val first = state.value.works.take(PROBED_WORKS)
            coroutineScope {
                first.forEach { work ->
                    val own = work.editions.filterNot { it.isForeign }.ifEmpty { work.editions }
                    val author = work.known?.let { portraits[it.mangaDexId] }?.ogAuthor
                    // Each one counts as soon as it answers, without waiting for the slowest.
                    own.distinctBy { it.manga.source }.take(PROBED_EDITIONS).forEach { edition ->
                        launch {
                            val counted = finder.probe(edition, author)
                            synchronized(pool) { if (counted.key in pool) pool[counted.key] = counted }
                            changes.trySend(Unit)
                        }
                    }
                }
            }
        }

        /** Two names that nobody knows are the same work: their covers say it. */
        private suspend fun compareCovers() {
            show()
            val works = state.value.works.take(COMPARED)
            if (works.count { it.known == null } == 0 || works.size < 2) return
            val context = Injekt.get<Application>()
            val permits = Semaphore(6)
            coroutineScope {
                works.forEach { work ->
                    launch {
                        permits.withPermit {
                            val edition = work.editions.firstOrNull { it.manga.mangaDexId() != null } ?: work.best
                            guarded { CoverPrint.of(context, edition.manga) }?.let { prints[edition.key] = it }
                        }
                    }
                }
            }
        }
    }

    /** Leaves [work] ready in this phone and says where it is. */
    fun open(work: FoundWork, onReady: (Long) -> Unit) {
        screenModelScope.launch(StartGuard.quiet) {
            val canonicalId = MokuMemo.from(work.face.memo).canonicalId
            asked?.let { (queries, sure) ->
                val titles = work.editions.map { it.manga.ogTitle } + work.known?.names.orEmpty()
                finder.noteHeard(work.best.manga, queries, titles, isKnown = sure != null && sure == work.known)
            }
            val manga = withContext(Dispatchers.IO) { finder.save(work.best, canonicalId) }
            onReady(manga.id)
            finder.prepare(manga)
        }
    }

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
        const val MAX_RESULTS = 40
        const val MAX_LISTED = 24
        const val PROBED_WORKS = 3
        const val PROBED_EDITIONS = 5
        const val COMPARED = 16
        const val LOCAL_QUERIES = 2
        const val NAMES_WAIT = 3_000L

        /** How many answers of MangaDex to a title are believed, and how alike the name has to be. */
        const val TRUSTED = 3
        const val CLOSE = .55f

        /** With more answers than these, a source is answering with anything. */
        const val FEW = 5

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

        fun open(work: FoundWork) {
            focusManager.clearFocus()
            model.remember()
            model.open(work) { navigator.push(MangaScreen(it, fromSource = true)) }
        }

        val showOptions = rememberWorkMenu { navigator.push(MangaScreen(it, fromSource = true)) }
        fun options(manga: Manga) {
            focusManager.clearFocus()
            showOptions(manga.id, manga.title)
        }

        fun options(work: FoundWork) {
            focusManager.clearFocus()
            model.open(work) { showOptions(it, work.face.title) }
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
                    Spacer(Modifier.width(8.dp))
                    LanguageButton(size = 50.dp)
                }
                val list = rememberLazyListState()
                // What was just searched is added on top.
                LaunchedEffect(history.firstOrNull()) { list.scrollToItem(0) }
                var hasMoved by remember(state.query) { mutableStateOf(false) }
                LaunchedEffect(state.query) { snapshotFlow { list.isScrollInProgress }.collect { if (it) hasMoved = true } }
                // The best ones may arrive last, above the others: the list stays at the top until the reader moves it.
                SideEffect { if (!hasMoved) list.requestScrollToItem(0) }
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
                        items(state.suggestions, key = { "s${it.id}" }) { ResultRow(it, null, onMore = { options(it) }) { open(it) } }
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
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                        // Without a connection no source has answered.
                        state.missing?.takeUnless { state.failed }?.let { title ->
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
                        items(state.mine, key = { "m${it.id}" }) { saved ->
                            val places = state.alsoIn[saved.id].orEmpty()
                            val notes = when (places.size) {
                                0 -> null
                                1 -> stringResource(R.string.moku_also_in, places.first())
                                else -> stringResource(R.string.moku_also_in_sources, places.size)
                            }
                            ResultRow(saved, notes, onMore = { options(saved) }) { open(saved) }
                        }
                        if (state.works.isNotEmpty() && state.mine.isNotEmpty()) heading("works", R.string.moku_results)
                        items(state.works, key = { "w${it.key}" }) { work ->
                            FoundRow(work, Modifier.animateItem(), { options(work) }) { open(work) }
                        }
                        if (state.byAuthor.isNotEmpty()) heading("author", R.string.moku_by_author)
                        items(state.byAuthor, key = { "a${it.key}" }) { work -> FoundRow(work, onMore = { options(work) }) { open(work) } }
                        if (state.others.isNotEmpty()) heading("others", R.string.moku_other_answers)
                        items(state.others, key = { "o${it.key}" }) { work -> FoundRow(work, onMore = { options(work) }) { open(work) } }
                        if (state.instead.isNotEmpty()) heading("instead", R.string.moku_read_instead)
                        items(state.instead, key = { "i${it.id}" }) { ResultRow(it, null, onMore = { options(it) }) { open(it) } }
                        state.progress?.takeIf { state.isSearching && it.asked < it.total }?.let { progress ->
                            item("progress") { AskingSources(progress) }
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
                                        stringResource(R.string.moku_no_results_title, state.query.trim()),
                                        stringResource(R.string.moku_no_results_text),
                                        action = stringResource(R.string.moku_expand),
                                        onAction = { navigator.push(SourcesScreen(startsNow = true, title = state.query.trim())) },
                                    )
                                }
                            }
                        }
                    }
                    if (state.silent.isNotEmpty() && !state.isSearching) {
                        item("silent") {
                            SilentSources(state.silent) {
                                focusManager.clearFocus()
                                model.remember()
                                navigator.push(BrowseSourceScreen(it.id, state.query.trim()))
                            }
                        }
                    }
                    if (state.query.isNotBlank() && !state.isSearching && !state.isEmpty) item("nothere") { MissingWorkHint(state.query.trim()) }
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
fun ResultRow(manga: Manga, notes: String?, modifier: Modifier = Modifier, onMore: () -> Unit, onClick: () -> Unit) {
    val memo = remember(manga.memo) { MokuMemo.from(manga.memo) }
    Row(
        modifier.fillMaxWidth().combinedClickable(role = Role.Button, onLongClick = onMore, onClick = onClick)
            .padding(start = MokuGutter, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(manga.asMangaCover(), manga.title, Modifier.width(58.dp), 12.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 4.dp)) {
            // "(Full Color)" comes at the end, and cut off it would look like the same work twice.
            val lines = if (Editions.variant(manga.title).isEmpty()) 2 else 3
            Text(manga.title, style = MaterialTheme.typography.titleMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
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
            if (facts.isNotEmpty()) Tag(facts)
            if (notes != null) {
                Text(
                    notes,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MokuIconButton(MokuIcons.More, stringResource(R.string.moku_options_of, manga.title), onMore, ink = colors.onSurfaceVariant)
    }
}

/** A work once, saying in how many sources it is and how much of the story there is. */
@Composable
private fun FoundRow(work: FoundWork, modifier: Modifier = Modifier, onMore: () -> Unit, onClick: () -> Unit) {
    val coverage = work.best.coverage
    val notes = listOfNotNull(
        "+18".takeIf { work.known?.isMature == true },
        when {
            work.best.isEnglishOnly -> stringResource(R.string.moku_only_english)
            coverage != null && coverage.count > 1 -> stringResource(R.string.moku_chapters_range, coverage.first, coverage.last)
            else -> null
        },
        stringResource(R.string.moku_incomplete).takeIf {
            if (coverage != null) coverage.count > 0 && !coverage.isWhole else work.best.isPartial
        },
        if (work.sources > 1) stringResource(R.string.moku_in_sources, work.sources) else work.best.sourceName,
    )
    ResultRow(work.face, notes.joinToString("  ·  "), modifier, onMore, onClick)
}

/** Some sources need their own page, or were too slow: one touch looks inside them. */
@Composable
private fun SilentSources(places: List<SearchModel.Place>, onOpen: (SearchModel.Place) -> Unit) {
    Column(Modifier.padding(horizontal = MokuGutter).padding(top = 22.dp), Arrangement.spacedBy(10.dp)) {
        Tag(stringResource(R.string.moku_silent_sources))
        Text(
            stringResource(R.string.moku_silent_sources_text),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            places.forEach { MokuChip(it.name, false, { onOpen(it) }) }
        }
    }
}

/** The list can already be used; this says that more may come. */
@Composable
private fun AskingSources(progress: EditionFinder.Progress) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spinner(modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.moku_asking_sources, progress.asked, progress.total),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}
