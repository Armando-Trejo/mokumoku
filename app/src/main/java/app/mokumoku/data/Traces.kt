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
    private val same: SameWorks,
    private val rereads: Rereads,
    private val firstReads: FirstReads,
) {
    /** A work that was read: the last chapter, and its copies in every source. */
    data class Work(val last: HistoryWithRelations, val ids: List<Long>)

    /** One for each work, the last one read first. */
    val works: Flow<List<Work>> = getHistory.subscribe("", null, null, null)
        .map { history -> history.distinctBy { it.mangaId } }
        .distinctUntilChanged()
        .map { read -> same.together(read) { it.mangaId }.map { copies -> Work(copies.first(), copies.map { it.mangaId }) } }

    /** Those that are read without leaving any. */
    val traceless: Flow<List<Manga>> = preferences.traceless.changes()
        .map { keys -> same.together(copies(keys)) { it.id }.map { it.first() }.sortedBy { it.title } }

    private suspend fun copies(keys: Set<String>): List<Manga> = keys.mapNotNull { key ->
        val source = key.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
        getByUrl.await(key.substringAfter(':'), source)
    }

    suspend fun forget(mangaId: Long) {
        val copies = same.of(mangaId)
        val finished = log.chapters().count { it.mangaId in copies }
        removeHistory.awaitManga(copies.toList())
        rereads.forget(copies)
        firstReads.forget(copies)
        if (finished > 0) social.forgetChapters(finished)
        val erased = copies.mapNotNull { getManga.await(it) }
        social.unshare { work -> erased.any { work.isCopyOf(it) } }
    }

    suspend fun forgetAll() {
        if (!removeHistory.awaitAll()) return
        rereads.forgetAll()
        firstReads.forgetAll()
        social.forgetChapters(null)
        social.unshare { true }
    }

    /** From now on, and also what it had left until today. */
    suspend fun setTraceless(mangaId: Long, isTraceless: Boolean) {
        val hidden = copies(preferences.traceless.get()).map { it.id }
        val copies = same.of(mangaId) + same.together(listOf(mangaId) + (hidden - mangaId)) { it }.first()
        copies.mapNotNull { getManga.await(it) }.forEach { preferences.setTraceless(it, isTraceless) }
        if (isTraceless) forget(mangaId)
    }
}
