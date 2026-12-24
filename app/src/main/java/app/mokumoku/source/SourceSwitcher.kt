package app.mokumoku.source

import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.Editions
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.mangaDexId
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
    private val canonical: CanonicalResolver,
    private val getManga: GetManga,
    private val getChapter: GetChapter,
    private val getChapters: GetChaptersByMangaId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateFromRemote: UpdateMangaFromRemote,
    private val migrateManga: MigrateMangaUseCase,
    private val titles: TitleIndex,
    private val finder: EditionFinder,
    private val preferences: MokuPreferences,
) {
    data class Target(val mangaId: Long, val chapterId: Long, val sourceName: String)

    /** Null when no other source has that chapter. */
    suspend fun switch(mangaId: Long, chapterId: Long): Target? {
        val manga = getManga.await(mangaId) ?: return null
        val chapter = getChapter.await(chapterId) ?: return null
        val names = titles.names()
        for (source in candidates(manga)) {
            val found = withTimeoutOrNull(SOURCE_TIMEOUT) { attempt(source, manga, chapter, names) } ?: continue
            val (target, targetChapter) = found
            preferences.carryTraceless(manga, target)
            finder.inherit(manga, target)
            if (manga.favorite) {
                updateFromRemote.addLent(target)
                migrateManga(manga, target, replace = true, presetFlags = FLAGS)
            }
            return Target(target.id, targetChapter.id, source.name)
        }
        return null
    }

    /** The built-in catalogue first, then the reader's own sources that answer best, only in the chosen languages. */
    private suspend fun candidates(manga: Manga): List<Source> {
        val own = finder.places().filter { !it.isLastResort }.map { it.source }
        return (listOfNotNull(sourceManager.get(MangaDexNative.ID)) + own).filter { it.id != manga.source }.take(MAX_SOURCES)
    }

    private suspend fun attempt(source: Source, manga: Manga, chapter: Chapter, names: TitleIndex.Names): Pair<Manga, Chapter>? = try {
        val wantedId = canonical.peek(manga)
        val work = manga.mangaDexId()?.let { names.byId(it) }
            ?: Editions.foldedNames(manga.ogTitle).firstNotNullOfOrNull(names.byName)
        val known = listOf(manga.ogTitle) + work?.names.orEmpty()
        // Each source lists it by one of its names, not always by this one.
        val match = finder.queries(manga.ogTitle, work).firstNotNullOfOrNull { query ->
            source.getSearchManga(1, query, source.getFilterList()).mangas.firstOrNull { result ->
                MokuMemo.from(result.memo).canonicalId == wantedId ||
                    Editions.isSameWork(known, manga.ogAuthor, result.toDomainManga(source.id))
            }
        }
        match?.let {
            val target = networkToLocalManga(it.toDomainManga(source.id))
            updateFromRemote(target, fetchDetails = true, fetchChapters = true).getOrThrow()
            getChapters.await(target.id)
                .firstOrNull { option -> option.chapterNumber == chapter.chapterNumber && !Borrowed.isBorrowed(option.url) }
                // Listing a chapter is not enough: it has to open.
                ?.takeIf { option -> finder.opens(source, option.toSChapter()) }
                ?.let { option -> target to option }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.INFO, e) { "${source.name} does not have it" }
        null
    }

    companion object {
        private const val MAX_SOURCES = 12
        private const val SOURCE_TIMEOUT = 20_000L
        internal val FLAGS = setOf(
            MigrationFlag.CHAPTER,
            MigrationFlag.CATEGORY,
            MigrationFlag.TRACK,
            MigrationFlag.CUSTOM_COVER,
            MigrationFlag.NOTES,
            // The order of the chapters and the way of reading.
            MigrationFlag.EXTRA,
        )
    }
}
