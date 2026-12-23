package app.mokumoku.data

import app.mokumoku.source.MokuMemo
import app.mokumoku.source.WorkFormat
import exh.util.MangaType
import exh.util.mangaType
import tachiyomi.domain.manga.model.Manga

/** Tells mangas from manhwas, manhuas and webtoons, wherever the work comes from. */
class WorkKinds(private val titles: TitleIndex) {

    /** A Korean strip is both a manhwa and a webtoon. Empty for what is none of them, like a western comic. */
    suspend fun of(manga: Manga): Set<WorkFormat> =
        of(manga.ogTitle, MokuMemo.from(manga.memo), manga.genre.orEmpty()) { manga.mangaType() }

    /** [type] is what its source says of it, for what is not in any list. */
    internal suspend fun of(title: String, memo: MokuMemo, genres: List<String>, type: () -> MangaType): Set<WorkFormat> {
        val names = titles.names()
        val work = memo.mangaDexId?.let(names.byId)
            ?: if (memo.mangaDexId == null) Editions.foldedNames(title).firstNotNullOfOrNull(names.byName) else null
        val origin = memo.origin?.let(::ofLanguage) ?: work?.let { ofLanguage(it.origin.toString()) }
        val isStrip = work?.let { titles.isStrip(it.mangaDexId, it.title) } == true ||
            genres.any { tag -> STRIP_WORDS.any { tag.contains(it, ignoreCase = true) } }
        if (origin != null || memo.origin != null) return setOfNotNull(origin, WorkFormat.WEBTOON.takeIf { isStrip })
        val said = when (type()) {
            MangaType.TYPE_MANHWA -> WorkFormat.MANHWA
            MangaType.TYPE_MANHUA -> WorkFormat.MANHUA
            MangaType.TYPE_WEBTOON -> WorkFormat.WEBTOON
            MangaType.TYPE_COMIC -> null
            else -> WorkFormat.MANGA.takeUnless { isStrip }
        }
        return setOfNotNull(said, WorkFormat.WEBTOON.takeIf { isStrip })
    }

    companion object {
        private val STRIP_WORDS = listOf("long strip", "webtoon")

        /** [language] as MangaDex writes it or as the list inside the app shortens it. */
        internal fun ofLanguage(language: String): WorkFormat? = when (language.firstOrNull()) {
            'j' -> WorkFormat.MANGA
            'k' -> WorkFormat.MANHWA
            'z' -> WorkFormat.MANHUA
            else -> null
        }
    }
}
