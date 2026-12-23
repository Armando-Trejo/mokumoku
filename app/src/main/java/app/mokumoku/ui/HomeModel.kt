package app.mokumoku.ui

import androidx.compose.runtime.Immutable
import app.mokumoku.core.DataUse
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.Discovery
import app.mokumoku.data.FamousWorks
import app.mokumoku.data.FamousWorks.Shelf
import app.mokumoku.data.NewChapters
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.FreeComics
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Immutable
data class HeroItem(
    val manga: Manga,
    /** What to continue with, when it was already started. */
    val chapterId: Long? = null,
    val chapterNumber: Double? = null,
) {
    val memo = MokuMemo.from(manga.memo)
}

class HomeModel : StateScreenModel<HomeModel.State>(State()) {

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val isOffline: Boolean = false,
        val continuing: List<HeroItem> = emptyList(),
        val popular: List<Manga> = emptyList(),
        val latest: List<Manga> = emptyList(),
        val rising: List<Manga> = emptyList(),
        /** Title of the last read work and what resembles it. */
        val because: Pair<String, List<Manga>>? = null,
        /** What everyone reads, even if MangaDex does not have it. */
        val famous: Map<Shelf, List<Manga>> = emptyMap(),
        /** The reader has sources in their languages, where those can be read. */
        val hasSources: Boolean = false,
        val saved: Set<Long> = emptySet(),
        /** Saved works with chapters that arrived since they were last opened. */
        val arrived: List<Manga> = emptyList(),
        /** Comics with a free licence, always there. */
        val free: List<Manga> = emptyList(),
    ) {
        private val front get() = famous[Shelf.TRENDING].orEmpty().takeIf { hasSources && it.isNotEmpty() } ?: popular

        /** What was left half read first, then what everyone is reading. */
        val hero: List<HeroItem> = (
            continuing + front.filter { work -> continuing.none { it.manga.id == work.id } }.map { HeroItem(it) }
            ).take(HERO_SIZE)
        val isEmpty get() = hero.isEmpty() && latest.isEmpty()
        val trending get() = famous[Shelf.TRENDING].orEmpty().filter(::isNotInHero)

        /** Only what MangaDex has. With the famous ones at hand, it would be one more list and a poorer one. */
        val popularRest get() = if (hasSources && trending.isNotEmpty()) emptyList() else popular.filter(::isNotInHero)

        private fun isNotInHero(work: Manga) = hero.none { it.manga.id == work.id }
    }

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private val getManga: GetManga = Injekt.get()
    private val getNextChapters: GetNextChapters = Injekt.get()
    private val updateManga: UpdateManga = Injekt.get()
    private val social: SocialRepository = Injekt.get()
    private val discovery: Discovery = Injekt.get()
    private val famous: FamousWorks = Injekt.get()
    private val finder: EditionFinder = Injekt.get()
    private val preferences: MokuPreferences = Injekt.get()
    private val data: DataUse = Injekt.get()
    private var loading: Job? = null

    init {
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<GetHistory>().subscribe("", null, null, null)
                .map { history -> history.distinctBy { it.mangaId }.take(8).map { Triple(it.mangaId, it.chapterId, it.readAt) } }
                .distinctUntilChanged()
                .collectLatest { recent ->
                    val items = mutableListOf<HeroItem>()
                    for ((mangaId, chapterId) in recent) {
                        if (items.size == MAX_CONTINUING) break
                        val next = getNextChapters.await(mangaId, chapterId, onlyUnread = true).firstOrNull() ?: continue
                        val manga = getManga.await(mangaId) ?: continue
                        items += HeroItem(manga, next.id, next.chapterNumber)
                    }
                    mutableState.update { it.copy(continuing = items) }
                    val last = recent.firstOrNull()?.let { getManga.await(it.first) } ?: return@collectLatest
                    val similar = runCatching { discovery.similarTo(last, except = state.value.saved) }.getOrNull().orEmpty()
                    if (similar.size >= MIN_SIMILAR) mutableState.update { it.copy(because = last.title to similar) }
                }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<GetLibraryManga>().subscribe().map { all -> all.map { it.id }.toSet() }.distinctUntilChanged()
                .collectLatest { ids -> mutableState.update { it.copy(saved = ids) } }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<NewChapters>().worksFlow.distinctUntilChanged().collectLatest { ids ->
                val works = ids.mapNotNull { getManga.await(it) }.filter { it.favorite }
                mutableState.update { it.copy(arrived = works) }
            }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            sourceManager.isInitialized.first { it }
            val comics = sourceManager.get(FreeComics.ID) as? FreeComics ?: return@launch
            val works = opener.save(comics.works(), FreeComics.ID)
            mutableState.update { it.copy(free = works) }
        }
        screenModelScope.launch {
            preferences.languagesFlow.distinctUntilChanged().drop(1).collectLatest { refresh() }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val (works, isRecent) = famous.remembered()
            val hasSources = finder.hasReadable()
            mutableState.update { it.copy(famous = works, hasSources = hasSources) }
            if (!isRecent) loadFamous()
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            val age = restore()
            if (age > if (data.isWifi) WIFI_AGE else MOBILE_AGE) {
                refresh()
            } else {
                launch { runCatching { social.refreshFeed(isForced = false) } }
                launch { runCatching { social.refreshNotices(5 * SocialRepository.MINUTE) } }
            }
        }
    }

    /** Opens with what was there last time and says how old it is. */
    private suspend fun restore(): Long {
        val parts = preferences.home.get().split('|')
        val at = parts.first().toLongOrNull()?.takeIf { parts.size == 4 } ?: return Long.MAX_VALUE
        suspend fun works(raw: String) = raw.split(',').mapNotNull { it.toLongOrNull() }.mapNotNull { getManga.await(it) }
        val popular = works(parts[1])
        val latest = works(parts[2])
        if (popular.isEmpty() || latest.isEmpty()) return Long.MAX_VALUE
        val rising = works(parts[3])
        mutableState.update { it.copy(popular = popular, latest = latest, rising = rising, isLoading = false) }
        return (System.currentTimeMillis() - at).let { if (it < 0) Long.MAX_VALUE else it }
    }

    private fun remember() {
        val now = state.value
        if (now.popular.isEmpty() || now.latest.isEmpty()) return
        fun ids(works: List<Manga>) = works.joinToString(",") { it.id.toString() }
        preferences.home.set("${System.currentTimeMillis()}|${ids(now.popular)}|${ids(now.latest)}|${ids(now.rising)}")
    }

    private suspend fun loadFamous() {
        val works = try {
            famous.load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not load the famous works" }
            return
        }
        // A shelf that did not come this time keeps what it had.
        mutableState.update { now -> now.copy(famous = now.famous + works.filterValues { it.isNotEmpty() }) }
    }

    fun refresh() {
        if (state.value.famous.isEmpty()) screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) { loadFamous() }
        loading?.cancel()
        loading = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            mutableState.update { it.copy(isLoading = true, isOffline = false) }
            sourceManager.isInitialized.first { it }
            val native = sourceManager.get(MangaDexNative.ID) as MangaDexNative
            coroutineScope {
                val popular = async { load { native.getReadablePopular(HERO_SIZE + RAIL_SIZE) } }
                val latest = async { load { native.filterReadable(native.getLatestUpdates(1).mangas, 2 * RAIL_SIZE, isStrict = true) } }
                val rising = async { popular.await()?.let { load { native.filterReadable(native.getRising(), RAIL_SIZE, isStrict = true) } } }
                launch { runCatching { social.refreshFeed(isForced = false) } }
                launch { runCatching { social.refreshNotices(5 * SocialRepository.MINUTE) } }
                popular.await()?.let { list -> mutableState.update { it.copy(popular = list, isLoading = false) } }
                latest.await()?.let { list -> mutableState.update { it.copy(latest = list) } }
                rising.await()?.let { list -> mutableState.update { it.copy(rising = list) } }
                mutableState.update {
                    it.copy(isLoading = false, isOffline = popular.await() == null && latest.await() == null)
                }
                if (popular.await() != null && latest.await() != null) remember()
            }
        }
    }

    private suspend fun load(block: suspend () -> List<SManga>): List<Manga>? = try {
        opener.save(block(), MangaDexNative.ID)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Could not load the home page" }
        null
    }

    fun toggleSaved(mangaId: Long) {
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            updateManga.awaitUpdateFavorite(mangaId, mangaId !in state.value.saved)
        }
    }

    private companion object {
        const val HERO_SIZE = 5
        const val RAIL_SIZE = 12
        const val MAX_CONTINUING = 3
        const val MIN_SIMILAR = 3
        const val WIFI_AGE = 30 * SocialRepository.MINUTE
        const val MOBILE_AGE = 180 * SocialRepository.MINUTE
    }
}
