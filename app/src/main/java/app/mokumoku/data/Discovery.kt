package app.mokumoku.data

import android.util.LruCache
import app.mokumoku.core.MokuPreferences
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import kotlinx.coroutines.flow.first
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** Similar works, chosen inside the phone and fetched with a single request. */
class Discovery(
    private val titles: TitleIndex,
    private val preferences: MokuPreferences,
    private val opener: WorkOpener,
    private val sources: SourceManager,
) {
    private val known = LruCache<String, List<Manga>>(40)

    suspend fun similarTo(manga: Manga, limit: Int = 12, except: Set<Long> = emptySet()): List<Manga> {
        val languages = preferences.languages.map { it.code }
        val key = "${manga.id}·$languages·$limit"
        val works = known.get(key) ?: find(manga, languages, limit).also { if (it.isNotEmpty()) known.put(key, it) }
        return works.filter { it.id != manga.id && it.id !in except }
    }

    private suspend fun find(manga: Manga, languages: List<String>, limit: Int): List<Manga> {
        val memo = MokuMemo.from(manga.memo)
        val ids = titles.similar(
            memo.mangaDexId,
            manga.title,
            manga.genre.orEmpty(),
            memo.demographic?.lowercase(),
            languages,
            // Some may have lost their chapters since the list was made.
            limit + 6,
        ).map { it.mangaDexId }
        if (ids.isEmpty()) return emptyList()
        sources.isInitialized.first { it }
        val native = sources.get(MangaDexNative.ID) as MangaDexNative
        return opener.save(native.filterReadable(native.getByIds(ids), limit), MangaDexNative.ID)
    }
}
