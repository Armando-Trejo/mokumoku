package app.mokumoku.source

import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.CanonicalResolver
import com.aallam.similarity.NormalizedLevenshtein
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.manga.model.toDomainManga
import mihon.domain.migration.models.MigrationFlag
import mihon.domain.migration.usecases.MigrateMangaUseCase
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** Moves a work to another source, on the same chapter, in one tap. */
class SourceSwitcher(
    private val sourceManager: SourceManager,
    private val preferences: MokuPreferences,
    private val canonical: CanonicalResolver,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val getChapters: GetChaptersByMangaId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateFromRemote: UpdateMangaFromRemote,
    private val migrateManga: MigrateMangaUseCase,
) {
    data class Target(val mangaId: Long, val chapterId: Long, val sourceName: String)

    private val similarity = NormalizedLevenshtein()

    /** Null when no other source has that chapter. */
    suspend fun switch(mangaId: Long, chapterId: Long): Target? {
        val manga = getManga.await(mangaId) ?: return null
        val chapter = getChapter.await(chapterId) ?: return null
        for (source in candidates(manga)) {
            val found = withTimeoutOrNull(SOURCE_TIMEOUT) { attempt(source, manga, chapter) } ?: continue
            val (target, targetChapter) = found
            if (manga.favorite) {
                migrateManga(manga, target, replace = true, presetFlags = FLAGS)
            }
            return Target(target.id, targetChapter.id, source.name)
        }
        return null
    }

    /** The built-in catalogue first, then the reader's own sources, only in the chosen languages. */
    private fun candidates(manga: Manga): List<Source> {
        val languages = preferences.languages
        fun priority(source: Source): Int {
            if (source.id == MangaDexNative.ID) return -1
            // Only has its own works, which are nowhere else.
            if (source.id == FreeComics.ID) return Int.MAX_VALUE
            return languages.indexOfFirst { it.matches(source.lang) }.let { if (it < 0) Int.MAX_VALUE else it }
        }
        return sourceManager.getVisibleOnlineSources()
            .filter { it.id != manga.source && priority(it) != Int.MAX_VALUE }
            .sortedBy(::priority)
            .take(MAX_SOURCES)
    }

    private suspend fun attempt(source: Source, manga: Manga, chapter: Chapter): Pair<Manga, Chapter>? = try {
        val wantedId = canonical.peek(manga)
        val wanted = CanonicalResolver.normalize(manga.ogTitle)
        val match = source.getSearchManga(1, manga.ogTitle, source.getFilterList()).mangas
            .map { result ->
                val sameWork = MokuMemo.from(result.memo).canonicalId == wantedId
                result to if (sameWork) 1.0 else similarity.similarity(wanted, CanonicalResolver.normalize(result.title))
            }
            .filter { it.second >= MIN_SIMILARITY }
            .maxByOrNull { it.second }
            ?.first
        match?.let {
            val target = networkToLocalManga(it.toDomainManga(source.id))
            updateFromRemote(target, fetchDetails = true, fetchChapters = true).getOrThrow()
            getChapters.await(target.id).firstOrNull { option -> option.chapterNumber == chapter.chapterNumber }
                // Listing a chapter is not enough: it has to open.
                ?.takeIf { option -> source.getPageList(option.toSChapter()).isNotEmpty() }
                ?.let { option -> target to option }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.INFO, e) { "${source.name} does not have it" }
        null
    }

    private companion object {
        const val MIN_SIMILARITY = 0.85
        const val MAX_SOURCES = 8
        const val SOURCE_TIMEOUT = 20_000L
        val FLAGS = setOf(
            MigrationFlag.CHAPTER,
            MigrationFlag.CATEGORY,
            MigrationFlag.TRACK,
            MigrationFlag.CUSTOM_COVER,
            MigrationFlag.NOTES,
        )
    }
}
