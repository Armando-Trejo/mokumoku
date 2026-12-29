package app.mokumoku.ui

import androidx.compose.runtime.Immutable
import app.mokumoku.core.DataUse
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.ChapterNotices
import app.mokumoku.data.Discovery
import app.mokumoku.data.FamousWorks
import app.mokumoku.data.FamousWorks.Shelf
import app.mokumoku.data.NewChapters
import app.mokumoku.data.Rereads
import app.mokumoku.data.SameWorks
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.SourceSetup
import app.mokumoku.data.WorkKinds
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.Category
import app.mokumoku.source.CategoryOrder
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.FreeComics
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import app.mokumoku.source.WorkFormat
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** A work of the shelf of what is being read. */
@Immutable
data class ReadingItem(
    val manga: Manga,
    /** The next chapter, null when there is nothing left to read for now. */
    val chapterId: Long?,
    val chapterNumber: Double?,
    val finished: Int,
    val total: Int,
    val hasNews: Boolean,
    /** Whether none of its chapters is in a language of the reader. */
    val isElsewhere: Boolean = false,
) {
    val progress get() = if (total == 0) 0f else finished.toFloat() / total
}

@Immutable
data class HeroItem(
    val manga: Manga,
    /** What to continue with, when it was already started. */
    val chapterId: Long? = null,
    val chapterNumber: Double? = null,
) {
    val memo = MokuMemo.from(manga.memo)
}

class HomeModel : StateScreenModel<HomeModel.State>(
    Injekt.get<MokuPreferences>().let { State(kind = it.kind, isReadingLoading = it.isReading.get()) },
) {

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val isOffline: Boolean = false,
        /** What was read lately, the last one first. */
        val reading: List<ReadingItem> = emptyList(),
        /** There will be something in [reading], once it is known. */
        val isReadingLoading: Boolean = false,
        val popular: List<Manga> = emptyList(),
        val latest: List<Manga> = emptyList(),
        val rising: List<Manga> = emptyList(),
        /** Title of the last read work and what resembles it. */
        val because: Pair<String, List<Manga>>? = null,
        /** What everyone reads, even if MangaDex does not have it. */
        val famous: Map<Shelf, List<Manga>> = emptyMap(),
        val isFamousLoading: Boolean = true,
        /** The reader has sources in their languages, where those can be read. */
        val hasSources: Boolean = false,
        /** No source has been added yet: there is more to read than what is shown. */
        val isSetupPending: Boolean = false,
        /** The phone does not let the new chapters be announced. */
        val areNoticesBlocked: Boolean = false,
        val saved: Set<Long> = emptySet(),
        /** Saved works with chapters that arrived since they were last opened. */
        val arrived: List<Manga> = emptyList(),
        /** The last chapter of each one of them. */
        val arrivedChapters: Map<Long, Chapter> = emptyMap(),
        /** Comics with a free licence, always there. */
        val free: List<Manga> = emptyList(),
        /** The only kind of works to show, null for all. The lists above already come like that, except those of the reader. */
        val kind: WorkFormat? = null,
        /** What the works of the reader are, once there is a [kind] to compare them with. */
        val kinds: Map<Long, Set<WorkFormat>> = emptyMap(),
    ) {
        private fun isWanted(work: Manga) = kind == null || kind in kinds[work.id].orEmpty()

        /** The lists that do not depend on [kind]. */
        internal val personal get() = reading.map { it.manga } + arrived + because?.second.orEmpty() + free

        // Worked out once for each state: the page reads them many times while it moves.
        private val front = famous[Shelf.TRENDING].orEmpty().takeIf { hasSources && it.isNotEmpty() } ?: popular
        val readingShown = reading.filter { isWanted(it.manga) }
        private val started = readingShown.filter { it.chapterId != null }.take(1)
            .map { HeroItem(it.manga, it.chapterId, it.chapterNumber) }

        /** The last thing left half read, then what everyone is reading. */
        val hero: List<HeroItem> =
            (started + front.filter { work -> started.none { it.manga.id == work.id } }.map { HeroItem(it) }).take(HERO_SIZE)
        val isEmpty = hero.isEmpty() && latest.isEmpty()
        val trending = famous[Shelf.TRENDING].orEmpty().filter(::isNotInHero)

        /** Only what MangaDex has. With the famous ones at hand, it would be one more list and a poorer one. */
        val popularRest = if (hasSources && trending.isNotEmpty()) emptyList() else popular.filter(::isNotInHero)
        val arrivedShown = arrived.filter(::isWanted)
        val freeShown = free.filter(::isWanted)
        val becauseShown = because?.let { (title, works) -> title to works.filter(::isWanted) }
            ?.takeIf { it.second.size >= MIN_SIMILAR }

        private fun isNotInHero(work: Manga) = hero.none { it.manga.id == work.id }
    }

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private val getManga: GetManga = Injekt.get()
    private val getNextChapters: GetNextChapters = Injekt.get()
    private val getChapters: GetChaptersByMangaId = Injekt.get()
    private val newChapters: NewChapters = Injekt.get()
    private val same: SameWorks = Injekt.get()
    private val updateManga: UpdateManga = Injekt.get()
    private val social: SocialRepository = Injekt.get()
    private val discovery: Discovery = Injekt.get()
    private val famous: FamousWorks = Injekt.get()
    private val finder: EditionFinder = Injekt.get()
    private val preferences: MokuPreferences = Injekt.get()
    private val data: DataUse = Injekt.get()
    private val kindOf: WorkKinds = Injekt.get()
    private val setup: SourceSetup = Injekt.get()
    private val rereads: Rereads = Injekt.get()
    private var opening: Job? = null
    private var loading: Job? = null

    init {
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<GetHistory>().subscribe("", null, null, null)
                .map { history -> history.distinctBy { it.mangaId }.take(MAX_READING * 3).map { Triple(it.mangaId, it.chapterId, it.readAt) } }
                .distinctUntilChanged()
                // The same work may have been read from several sources.
                .map { read -> same.together(read) { it.first }.take(MAX_READING) }
                .combine(newChapters.worksFlow.distinctUntilChanged()) { recent, news -> recent to news }
                .combine(rereads.places) { (recent, news), places -> Triple(recent, news, places) }
                // What can be offered depends on the languages of the reader and on the sources being loaded.
                .combine(combine(preferences.languagesFlow, sourceManager.isInitialized) { a, b -> a to b }) { read, _ ->
                    read
                }
                .collectLatest { (recent, news, places) ->
                    val items = recent.mapNotNull { copies ->
                        val (mangaId, chapterId) = copies.first()
                        val chapters = copies.flatMap { getChapters.await(it.first) }
                        // The same chapter may be there in several versions.
                        val numbers = chapters.groupBy(::number)
                        // Only what can be opened is offered. What was read in another language still counts.
                        val readable = copies.mapNotNull { getManga.await(it.first) }
                            .associate { it.id to finder.readable(it) }
                        val canOpen = { chapter: Chapter ->
                            readable[chapter.mangaId]?.invoke(chapter.url, chapter.scanlator) != false
                        }
                        val readUpTo = chapters.filter { it.read }.maxOfOrNull { it.chapterNumber } ?: 0.0
                        val next = getNextChapters.await(mangaId, chapterId, onlyUnread = true)
                            .firstOrNull { canOpen(it) && numbers[number(it)].orEmpty().none { copy -> copy.read } }
                            // The last source may be behind the one that was read before.
                            ?: chapters.filter { canOpen(it) && it.mangaId != mangaId && it.chapterNumber > readUpTo }
                                .minByOrNull { it.chapterNumber }
                        val hasNews = next != null && copies.any { it.first in news }
                        // What was open last goes first, even when it was read before. Something new goes before that.
                        val place = copies.firstNotNullOfOrNull { places[it.first]?.takeIf { place -> place.isLast && !hasNews } }
                        val again = Rereads.chapterOf(place, chapters.filter(canOpen), next?.chapterNumber)
                        val upNext = again ?: next
                        val manga = getManga.await(upNext?.mangaId ?: mangaId) ?: return@mapNotNull null
                        ReadingItem(
                            manga,
                            upNext?.id,
                            upNext?.chapterNumber,
                            if (again != null) {
                                numbers.keys.count { it >= 0 && it < again.chapterNumber }
                            } else {
                                numbers.values.count { all -> all.any { it.read } }
                            },
                            numbers.size,
                            hasNews,
                            isElsewhere = chapters.isNotEmpty() && chapters.none(canOpen),
                        )
                    }
                    mutableState.update { it.copy(reading = items, isReadingLoading = false) }
                    preferences.isReading.set(items.isNotEmpty())
                    val last = recent.firstOrNull()?.let { getManga.await(it.first().first) }
                    // It names the last work: once that one leaves the history, nothing here may still say it.
                    if (state.value.because?.first != last?.title) mutableState.update { it.copy(because = null) }
                    if (last == null) return@collectLatest
                    val similar = runCatching { discovery.similarTo(last, except = state.value.saved) }.getOrNull().orEmpty()
                    if (similar.size >= MIN_SIMILAR) mutableState.update { it.copy(because = last.title to similar) }
                }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<GetLibraryManga>().subscribe().map { all -> all.map { it.id }.toSet() }.distinctUntilChanged()
                .collectLatest { ids -> mutableState.update { it.copy(saved = ids) } }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            combine(newChapters.worksFlow, Injekt.get<GetLibraryManga>().subscribe()) { ids, saved ->
                // How many go along, to notice one more in the same work.
                val unread = saved.associate { it.id to it.unreadCount }
                ids.filter { unread[it] != 0L }.associateWith { unread[it] }
            }.distinctUntilChanged().collectLatest { unread ->
                val works = same.together(unread.keys.toList()) { it }.mapNotNull { getManga.await(it.first()) }
                val chapters = works.mapNotNull { work ->
                    getChapters.await(work.id).filter { !it.read }.maxByOrNull { it.chapterNumber }?.let { work.id to it }
                }.toMap()
                // What came out today goes first.
                val inOrder = works.filter { it.id in chapters }.sortedByDescending { chapters.getValue(it.id).arrivedAt }
                mutableState.update { it.copy(arrived = inOrder, arrivedChapters = chapters) }
            }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            sourceManager.isInitialized.first { it }
            val comics = sourceManager.get(FreeComics.ID) as? FreeComics ?: return@launch
            val works = opener.save(comics.works(), FreeComics.ID)
            mutableState.update { it.copy(free = works) }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            setup.isPending.distinctUntilChanged().collectLatest { isPending -> mutableState.update { it.copy(isSetupPending = isPending) } }
        }
        screenModelScope.launch {
            preferences.languagesFlow.distinctUntilChanged().drop(1).collectLatest { refresh() }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            state.map { if (it.kind == null) emptyList() else it.personal }.distinctUntilChanged().collectLatest { works ->
                val found = works.filter { it.id !in state.value.kinds }.associate { it.id to kindOf.of(it) }
                if (found.isNotEmpty()) mutableState.update { it.copy(kinds = it.kinds + found) }
            }
        }
        open()
    }

    /** Leaves the page with one kind of works, or with everything. */
    fun show(kind: WorkFormat?) {
        if (kind == state.value.kind) return
        loading?.cancel()
        preferences.kind = kind
        mutableState.update {
            it.copy(
                kind = kind,
                isLoading = true,
                isFamousLoading = true,
                isOffline = false,
                popular = emptyList(),
                latest = emptyList(),
                rising = emptyList(),
                famous = emptyMap(),
            )
        }
        open()
    }

    /** Changes the page only if it still shows [kind]: an answer may arrive after the reader moved on. */
    private fun update(kind: WorkFormat?, change: (State) -> State) =
        mutableState.update { if (it.kind == kind) change(it) else it }

    private fun open() {
        opening?.cancel()
        val kind = state.value.kind
        opening = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val shelves = async { famous.remembered(kind) }
            val age = restore(kind)
            val (works, isRecent) = shelves.await()
            update(kind) { it.copy(famous = works, hasSources = preferences.hadSources.get(), isFamousLoading = !isRecent) }
            isDrawn = true
            // Loading the extensions takes a while when there are many: the page does not wait for them.
            launch {
                val hasSources = finder.hasReadable()
                preferences.hadSources.set(hasSources)
                update(kind) { it.copy(hasSources = hasSources) }
            }
            if (!isRecent) launch { loadFamous(kind) }
            if (age > if (data.isWifi) WIFI_AGE else MOBILE_AGE) {
                loadCatalogue()
            } else {
                launch { runCatching { social.refreshFeed(isForced = false) } }
                launch { runCatching { social.refreshNotices(5 * SocialRepository.MINUTE) } }
            }
        }
    }

    /** Opens with what was there last time and says how old it is. */
    private suspend fun restore(kind: WorkFormat?): Long {
        val parts = preferences.home(kind).get().split('|')
        val at = parts.first().toLongOrNull()?.takeIf { parts.size == 4 } ?: return Long.MAX_VALUE
        suspend fun works(raw: String) = raw.split(',').mapNotNull { it.toLongOrNull() }.mapNotNull { getManga.await(it) }
        val popular = works(parts[1])
        val latest = works(parts[2])
        if (popular.isEmpty() || latest.isEmpty()) return Long.MAX_VALUE
        val rising = works(parts[3])
        update(kind) { it.copy(popular = popular, latest = latest, rising = rising, isLoading = false) }
        return (System.currentTimeMillis() - at).let { if (it < 0) Long.MAX_VALUE else it }
    }

    private fun remember(kind: WorkFormat?) {
        val now = state.value
        if (now.kind != kind || now.popular.isEmpty() || now.latest.isEmpty()) return
        fun ids(works: List<Manga>) = works.joinToString(",") { it.id.toString() }
        preferences.home(kind).set("${System.currentTimeMillis()}|${ids(now.popular)}|${ids(now.latest)}|${ids(now.rising)}")
    }

    private suspend fun loadFamous(kind: WorkFormat?) {
        // A shelf that did not come this time keeps what it had.
        fun show(works: Map<Shelf, List<Manga>>) =
            update(kind) { now -> now.copy(famous = now.famous + works.filterValues { it.isNotEmpty() }) }
        try {
            // What was there stays still until everything has come.
            show(famous.load(kind) { first -> if (state.value.famous.values.all { it.isEmpty() }) show(first) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not load the famous works" }
        }
        update(kind) { it.copy(isFamousLoading = false) }
    }

    fun refresh() {
        val kind = state.value.kind
        if (state.value.famous.isEmpty()) screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) { loadFamous(kind) }
        loadCatalogue()
    }

    private fun loadCatalogue() {
        val kind = state.value.kind
        loading?.cancel()
        loading = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            update(kind) { it.copy(isLoading = true, isOffline = false) }
            sourceManager.isInitialized.first { it }
            val native = sourceManager.get(MangaDexNative.ID) as MangaDexNative
            coroutineScope {
                val popular = async { load { native.getReadablePopular(HERO_SIZE + RAIL_SIZE, kind) } }
                val latest = async { load { native.filterReadable(native.latest(kind), 2 * RAIL_SIZE, isStrict = true) } }
                val rising = async { popular.await()?.let { load { native.filterReadable(native.getRising(kind), RAIL_SIZE, isStrict = true) } } }
                launch { runCatching { social.refreshFeed(isForced = false) } }
                launch { runCatching { social.refreshNotices(5 * SocialRepository.MINUTE) } }
                popular.await()?.let { list -> update(kind) { it.copy(popular = list, isLoading = false) } }
                latest.await()?.let { list -> update(kind) { it.copy(latest = list) } }
                rising.await()?.let { list -> update(kind) { it.copy(rising = list) } }
                val isOffline = popular.await() == null && latest.await() == null
                update(kind) {
                    it.copy(isLoading = false, isOffline = isOffline)
                }
                if (popular.await() != null && latest.await() != null) remember(kind)
            }
        }
    }

    /** The chapters of MangaDex can not be asked by kind; its works, by the date of their last chapter, can. */
    private suspend fun MangaDexNative.latest(kind: WorkFormat?) =
        if (kind == null) getLatestUpdates(1).mangas else getCategory(1, Category(format = kind), CategoryOrder.LATEST).mangas

    private suspend fun load(block: suspend () -> List<SManga>): List<Manga>? = try {
        opener.save(block(), MangaDexNative.ID)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Could not load the home page" }
        null
    }

    /** Whether it is time to ask for the permission to announce chapters. It is only asked once from here. */
    fun shouldAskNotices(): Boolean {
        val isReading = state.value.reading.any { it.finished > 0 }
        if (!isReading || newChapters.notices == ChapterNotices.OFF || preferences.askedNotices.get()) return false
        preferences.askedNotices.set(true)
        askedNow = true
        return true
    }

    /** Who has just answered the question of the system is not reminded of it until the app opens again. */
    private var askedNow = false

    fun checkNotices(areBlocked: Boolean) {
        val isPending = areBlocked && !askedNow && newChapters.notices != ChapterNotices.OFF && !preferences.hidNoticeReminder.get()
        mutableState.update { it.copy(areNoticesBlocked = isPending) }
    }

    fun hideNoticeReminder() {
        preferences.hidNoticeReminder.set(true)
        mutableState.update { it.copy(areNoticesBlocked = false) }
    }

    fun remindSetupLater() = setup.remindLater()

    fun toggleSaved(mangaId: Long) {
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            updateManga.awaitUpdateFavorite(mangaId, mangaId !in state.value.saved)
        }
    }

    /** What tells a chapter apart: its number and, for the extras that have none, itself. */
    private fun number(chapter: Chapter): Double = chapter.chapterNumber.takeIf { it >= 0 } ?: (-1.0 - chapter.id)

    companion object {
        /** The page already has what was there last time, or knows that there was nothing. */
        @Volatile
        var isDrawn = false
            private set

        private const val HERO_SIZE = 5
        private const val RAIL_SIZE = 12
        private const val MAX_READING = 12
        private const val MIN_SIMILAR = 3
        const val WIFI_AGE = 30 * SocialRepository.MINUTE
        const val MOBILE_AGE = 180 * SocialRepository.MINUTE
    }
}

/** When it came out, or when it reached the phone for the sources that do not say. */
val Chapter.arrivedAt get() = dateUpload.takeIf { it > 0 } ?: dateFetch
