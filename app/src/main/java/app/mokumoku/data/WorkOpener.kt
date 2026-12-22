package app.mokumoku.data

import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import eu.kanade.tachiyomi.source.model.SManga
import mihon.domain.manga.model.toDomainManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** From a reference in a diary, a list or a friend's profile to a work this device can open. */
class WorkOpener(
    private val sourceManager: SourceManager,
    private val getManga: GetManga,
    private val networkToLocalManga: NetworkToLocalManga,
) {
    private val native get() = sourceManager.get(MangaDexNative.ID) as? MangaDexNative

    suspend fun open(work: WorkRef): Long? {
        if (work.url.isNotEmpty()) {
            getManga.await(work.url, work.source)?.let { return it.id }
            if (sourceManager.get(work.source) != null) {
                val manga = Manga.create().copy(
                    source = work.source,
                    url = work.url,
                    ogTitle = work.title,
                    ogThumbnailUrl = work.coverUrl,
                )
                return networkToLocalManga(manga).id
            }
        }
        val options = native?.findByTitle(work.title).orEmpty().map { it.first }
        val match = options.firstOrNull { MokuMemo.from(it.memo).canonicalId == work.canonicalId }
            ?: options.firstOrNull { CanonicalResolver.normalize(it.title) == CanonicalResolver.normalize(work.title) }
        return match?.let { networkToLocalManga(it.toDomainManga(MangaDexNative.ID)).id }
    }

    suspend fun save(works: List<SManga>, source: Long): List<Manga> =
        networkToLocalManga(works.distinctBy { it.url }.map { it.toDomainManga(source) })
}
