package app.mokumoku.ui

import androidx.compose.runtime.Immutable
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkOpener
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
        val saved: Set<Long> = emptySet(),
    ) {
        /** What was left half read first, then what everyone is reading. */
        val hero: List<HeroItem> = (
            continuing + popular.filter { work -> continuing.none { it.manga.id == work.id } }.map { HeroItem(it) }
            ).take(HERO_SIZE)
        val isEmpty get() = hero.isEmpty() && latest.isEmpty()
        val popularRest get() = popular.filter { work -> hero.none { it.manga.id == work.id } }
    }

    private val sourceManager: SourceManager = Injekt.get()
    private val opener: WorkOpener = Injekt.get()
    private val getManga: GetManga = Injekt.get()
    private val getNextChapters: GetNextChapters = Injekt.get()
    private val updateManga: UpdateManga = Injekt.get()
    private val social: SocialRepository = Injekt.get()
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
                }
        }
        screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            Injekt.get<GetLibraryManga>().subscribe().map { all -> all.map { it.id }.toSet() }.distinctUntilChanged()
                .collectLatest { ids -> mutableState.update { it.copy(saved = ids) } }
        }
        screenModelScope.launch {
            Injekt.get<MokuPreferences>().languagesFlow.distinctUntilChanged().drop(1).collectLatest { refresh() }
        }
        refresh()
    }

    fun refresh() {
        loading?.cancel()
        loading = screenModelScope.launch(Dispatchers.IO + StartGuard.quiet) {
            mutableState.update { it.copy(isLoading = true, isOffline = false) }
            sourceManager.isInitialized.first { it }
            val native = sourceManager.get(MangaDexNative.ID) as MangaDexNative
            coroutineScope {
                val candidates = async { runCatching { native.getPopularManga(1).mangas }.getOrNull() }
                val popular = async { candidates.await()?.let { all -> load { native.filterReadable(all, HERO_SIZE) } } }
                val latest = async { load { native.getLatestUpdates(1).mangas } }
                val rising = async { popular.await()?.let { load { native.filterReadable(native.getRising(), RAIL_SIZE) } } }
                launch { runCatching { social.refreshFeed(isForced = false) } }
                launch { runCatching { social.refreshNotices(5 * SocialRepository.MINUTE) } }
                popular.await()?.let { list -> mutableState.update { it.copy(popular = list, isLoading = false) } }
                latest.await()?.let { list -> mutableState.update { it.copy(latest = list) } }
                candidates.await()?.let { all -> load { native.filterReadable(all, HERO_SIZE + RAIL_SIZE) } }
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { list -> mutableState.update { it.copy(popular = list) } }
                rising.await()?.let { list -> mutableState.update { it.copy(rising = list) } }
                mutableState.update {
                    it.copy(isLoading = false, isOffline = popular.await() == null && latest.await() == null)
                }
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
    }
}
