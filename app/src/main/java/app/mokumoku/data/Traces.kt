package app.mokumoku.data

import app.mokumoku.core.MokuPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.RemoveHistory
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.domain.manga.model.Manga

/**
 * What reading leaves behind: the history, and with it the recent works, the year and the number of chapters.
 * The library, the chapters marked as read and the diary are something else and are never touched here.
 */
class Traces(
    private val getHistory: GetHistory,
    private val removeHistory: RemoveHistory,
    private val getManga: GetManga,
    private val getByUrl: GetMangaByUrlAndSourceId,
    private val preferences: MokuPreferences,
    private val social: SocialRepository,
    private val log: ReadingLog,
) {
    /** One line for each work, the last one read first. */
    val works: Flow<List<HistoryWithRelations>> = getHistory.subscribe("", null, null, null)
        .map { history -> history.distinctBy { it.mangaId } }
        .distinctUntilChanged()

    /** Those that are read without leaving any. */
    val traceless: Flow<List<Manga>> = preferences.traceless.changes().map { keys ->
        keys.mapNotNull { key ->
            val source = key.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            getByUrl.await(key.substringAfter(':'), source)
        }.sortedBy { it.title }
    }

    suspend fun forget(mangaId: Long) {
        val finished = log.chapters().count { it.mangaId == mangaId }
        removeHistory.awaitManga(listOf(mangaId))
        if (finished > 0) social.forgetChapters(finished)
    }

    suspend fun forgetAll() {
        if (removeHistory.awaitAll()) social.forgetChapters(null)
    }

    /** From now on, and also what it had left until today. */
    suspend fun setTraceless(mangaId: Long, isTraceless: Boolean) {
        val manga = getManga.await(mangaId) ?: return
        preferences.setTraceless(manga, isTraceless)
        if (isTraceless) forget(mangaId)
    }
}
