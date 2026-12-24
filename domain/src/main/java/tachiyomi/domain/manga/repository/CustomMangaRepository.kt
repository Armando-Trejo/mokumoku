package tachiyomi.domain.manga.repository

import tachiyomi.domain.manga.model.CustomMangaInfo

interface CustomMangaRepository {

    fun get(mangaId: Long): CustomMangaInfo?

    fun set(mangaInfo: CustomMangaInfo)

    // MOKU -->
    /** Forgets what was written about the works that are not among [mangaIds]: their numbers can go to others. */
    fun keepOnly(mangaIds: Set<Long>)
    // MOKU <--
}
