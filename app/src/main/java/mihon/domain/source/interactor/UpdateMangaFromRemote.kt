package mihon.domain.source.interactor

import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.MokuStore
import app.mokumoku.data.OwnChapters
import app.mokumoku.source.Borrowed
import app.mokumoku.source.ChapterLanguages
import app.mokumoku.source.ChapterLending
import app.mokumoku.source.OneAtATime
import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.model.hasCustomCover
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.all.EHentai
import eu.kanade.tachiyomi.source.online.all.MergedSource
import logcat.LogPriority
import mihon.domain.source.models.RemoteMangaUpdate
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import java.time.Instant

class UpdateMangaFromRemote(
    private val sourceManager: SourceManager,
    private val chapterRepository: ChapterRepository,
    private val mangaRepository: MangaRepository,
    private val syncChaptersWithSource: SyncChaptersWithSource,
    private val coverCache: CoverCache,
    private val libraryPreferences: LibraryPreferences,
    private val downloadManager: DownloadManager,
    // MOKU
    private val mokuPreferences: MokuPreferences,
    private val mokuStore: MokuStore,
    private val historyRepository: HistoryRepository,
    private val lending: ChapterLending,
) {
    // MOKU -->
    /** Adds to [manga] what its lenders have, without asking its own source again. Returns the chapters that were added. */
    suspend fun addLent(manga: Manga): List<Chapter> = withIOContext {
        val source = sourceManager.get(manga.source) ?: return@withIOContext emptyList()
        val (borrowed, own) = chapterRepository.getChapterByMangaId(manga.id).sortedBy { it.sourceOrder }
            .partition { Borrowed.isBorrowed(it.url) }
        if (own.isEmpty()) return@withIOContext emptyList()
        val (_, answers) = lending.alongside(manga) {}
        val joined = lending.join(manga, own.map(Chapter::toSChapter), borrowed.map(Chapter::toSChapter), answers)
        syncChaptersWithSource.await(rawSourceChapters = joined, manga = manga, source = source)
    }
    // MOKU <--

    /**
     * @param manualFetch Default: `false`. If `true`, it will update cover's last modified date & fetchInterval.
     * It will also mean `downloadChapters = true` if source is [MergedSource].
     *
     * If neither [fetchDetails] nor [fetchChapters] is `true`, it will only update cover's last modified date & fetchInterval,
     * and also perform renaming downloaded folders.
     *
     * KMK -->
     * If [fetchChapters] is `false` and the manga has no chapters, chapters aren't synced: nothing is thrown, no new
     * chapters are returned, and the fetchInterval isn't updated even with [manualFetch].
     * KMK <--
     */
    suspend operator fun invoke(
        manga: Manga,
        fetchDetails: Boolean = false,
        fetchChapters: Boolean = false,
        manualFetch: Boolean = false,
        fetchWindow: Pair<Long, Long> = Pair(0, 0),
        // SY -->
        throttleFunc: suspend () -> Unit = {},
        // SY <--
    ): Result<RemoteMangaUpdate> {
        val source = sourceManager.getOrStub(manga.source)
        return invoke(
            source = source,
            manga = manga,
            fetchDetails = fetchDetails,
            fetchChapters = fetchChapters,
            manualFetch = manualFetch,
            // KMK -->
            fetchWindow = fetchWindow,
            // KMK <--
            // SY -->
            throttleFunc = throttleFunc,
            // SY <--
        )
    }

    /**
     * @param source Manually specify a source instead of getting it from `manga.source`.
     *
     * @param manualFetch Default: `false`. If `true`, it will update cover's last modified date & fetchInterval.
     * It will also mean `downloadChapters = true` if source is [MergedSource].
     *
     * If neither [fetchDetails] nor [fetchChapters] is `true`, it will only update cover's last modified date & fetchInterval,
     * and also perform renaming downloaded folders.
     *
     * KMK -->
     * If [fetchChapters] is `false` and the manga has no chapters, chapters aren't synced: nothing is thrown, no new
     * chapters are returned, and the fetchInterval isn't updated even with [manualFetch].
     * KMK <--
     */
    suspend operator fun invoke(
        source: Source,
        manga: Manga,
        fetchDetails: Boolean = false,
        fetchChapters: Boolean = false,
        manualFetch: Boolean = false,
        fetchWindow: Pair<Long, Long> = Pair(0, 0),
        // SY -->
        throttleFunc: suspend () -> Unit = {},
        // SY <--
    ): Result<RemoteMangaUpdate> {
        return try {
            // MOKU --> a source knows nothing of what others lend, and those are asked at the same time
            val (borrowed, chapters) = chapterRepository.getChapterByMangaId(manga.id)
                .sortedBy { it.sourceOrder }
                .partition { Borrowed.isBorrowed(it.url) }
            val lastNumber = (chapters + borrowed).maxOfOrNull { it.chapterNumber }
            // What is opened from the search was counted there a moment ago, or is being counted: its chapters are shown
            // at once, and only the details are left to ask.
            val counted = if (fetchChapters && !manualFetch && chapters.isEmpty()) {
                OneAtATime.ask(manga.source, manga.url) { lending.counted(manga) }
            } else {
                null
            }
            val ready = counted?.let {
                withIOContext {
                    syncChaptersWithSource.await(
                        rawSourceChapters = lending.join(manga, it, borrowed.map(Chapter::toSChapter), null),
                        manga = manga,
                        source = source,
                        manualFetch = false,
                        fetchWindow = fetchWindow,
                    )
                }
            }
            if (ready != null && !fetchDetails) {
                lending.noteAsked(manga)
                return Result.success(RemoteMangaUpdate(mangaRepository.getMangaById(manga.id), ready))
            }
            val asksChapters = fetchChapters && ready == null
            val request: suspend () -> SMangaUpdate = {
                // MOKU <--
                // SY -->
                if (source is EHentai) {
                    source.getMangaUpdate(
                        manga = manga.toSManga(),
                        chapters = chapters.map(Chapter::toSChapter),
                        fetchDetails = fetchDetails,
                        fetchChapters = asksChapters,
                        throttleFunc = throttleFunc,
                    )
                } else {
                    // SY <--
                    source.getMangaUpdate(
                        manga = manga.toSManga(),
                        chapters = chapters.map(Chapter::toSChapter),
                        fetchDetails = fetchDetails,
                        fetchChapters = asksChapters,
                    )
                }
            }
            // MOKU -->
            val (update, answers) = withIOContext {
                // The search may be counting the chapters of this same title, and many sources refuse a second request.
                val inTurn: suspend () -> SMangaUpdate = { OneAtATime.ask(manga.source, manga.url, request) }
                if (asksChapters) lending.alongside(manga, inTurn) else inTurn() to null
            }
            if (fetchChapters) lending.noteAsked(manga)
            // MOKU <--
            // KMK -->
            val updateResult = withIOContext {
                // KMK <--
                awaitUpdateFromSource(manga, update.manga, manualFetch)
                // SY -->
                val newChapters = if (ready != null) {
                    ready
                } else if (source is MergedSource) {
                    source.fetchChaptersAndSync(manga, downloadChapters = manualFetch)
                    // KMK -->
                } else if (!fetchChapters && update.chapters.isEmpty()) {
                    // Chapters weren't fetched, so these are the manga's DB chapters, not the source's: none means
                    // the manga hasn't fetched any yet, not that the source has none. Syncing them would only throw
                    // NoChaptersException after the details above were saved.
                    emptyList()
                    // KMK <--
                } else {
                    // SY <--
                    // MOKU --> a source of many languages only brings those that the reader chose
                    val taken = chapters.filter { it.read || it.bookmark || it.lastPageRead > 0 }.map { it.scanlator }
                    val languages =
                        ChapterLanguages.forWork(mokuPreferences.languages, mokuStore.isReadInEnglish(manga.id), taken)
                    val kept = if (source.lang == "all" && fetchChapters) {
                        ChapterLanguages.keep(update.chapters, languages)
                    } else {
                        ChapterLanguages.Kept(update.chapters)
                    }
                    if (source.lang == "all" && fetchChapters) mokuStore.noteEnglish(manga.id, kept.isOnlyEnglish)
                    val history = if (kept.hasOthers) {
                        historyRepository.getHistoryByMangaId(manga.id).associateBy { it.chapterId }
                    } else {
                        emptyMap()
                    }
                    // What was opened, read or marked stays, in any language: it belongs to the reader.
                    val own = chapters.filter { OwnChapters.isOwn(it, history[it.id]) }.map { it.url }.toSet()
                    val chosen = kept.listed.toSet()
                    val wanted = if (kept.hasOthers) {
                        update.chapters.filter { it in chosen || it.url in own }
                    } else {
                        kept.chapters
                    }
                    if (wanted.isEmpty() && kept.hasOthers) {
                        val leftovers = chapters.filter {
                            ChapterLanguages.isForeign(it.scanlator, languages) && it.url !in own
                        }
                        chapterRepository.removeChaptersWithIds(leftovers.map { it.id })
                        return@withIOContext RemoteMangaUpdate(mangaRepository.getMangaById(manga.id), emptyList())
                    }
                    if (answers != null) lending.lookAtNews(manga, wanted, borrowed.map(Chapter::toSChapter), answers)
                    syncChaptersWithSource.await(
                        rawSourceChapters = lending.join(manga, wanted, borrowed.map(Chapter::toSChapter), answers),
                        manga = manga,
                        source = source,
                        manualFetch = manualFetch,
                        fetchWindow = fetchWindow,
                    )
                        // A hole that is filled is not a new chapter.
                        .filterNot { Borrowed.isBorrowed(it.url) && lastNumber != null && it.chapterNumber <= lastNumber }
                    // MOKU <--
                }
                val updatedManga = mangaRepository.getMangaById(manga.id)
                // KMK -->
                RemoteMangaUpdate(manga = updatedManga, newChapters = newChapters)
            }
            Result.success(updateResult)
            // Throwable, not Exception: an Error from the extension (TODO(), a class missing from the app) would escape
            // the Result and crash the callers that only read it, such as adding a title to the library from browse
        } catch (e: Throwable) {
            // KMK <--
            logcat(LogPriority.ERROR, e)
            Result.failure(e)
        }
    }

    private suspend fun awaitUpdateFromSource(
        localManga: Manga,
        remoteManga: SManga,
        manualFetch: Boolean,
    ): Boolean {
        val remoteTitle = try {
            remoteManga.title
        } catch (_: UninitializedPropertyAccessException) {
            ""
        }

        // if the manga isn't a favorite (or 'update titles' preference is enabled), set its title from source and update in db
        val title =
            if (remoteTitle.isNotEmpty() && (!localManga.favorite || libraryPreferences.updateMangaTitles.get())) {
                remoteTitle
            } else {
                null
            }

        val coverLastModified = when {
            // Never refresh covers if the url is empty to avoid "losing" existing covers
            remoteManga.thumbnail_url.isNullOrEmpty() -> null
            // KMK -->
            // Compare source URL with source URL: `thumbnailUrl` would be the user's custom cover URL
            // when one is set, so the cover cache would be wiped on every update.
            !manualFetch && localManga.ogThumbnailUrl == remoteManga.thumbnail_url -> null
            // KMK <--
            localManga.isLocal() -> Instant.now().toEpochMilli()
            localManga.hasCustomCover(coverCache) -> {
                coverCache.deleteFromCache(localManga, false)
                null
            }
            else -> {
                coverCache.deleteFromCache(localManga, false)
                Instant.now().toEpochMilli()
            }
        }

        val thumbnailUrl = remoteManga.thumbnail_url?.takeIf { it.isNotEmpty() }

        val success = mangaRepository.update(
            MangaUpdate(
                id = localManga.id,
                title = title,
                coverLastModified = coverLastModified,
                author = remoteManga.author,
                artist = remoteManga.artist,
                description = remoteManga.description,
                genre = remoteManga.getGenres(),
                thumbnailUrl = thumbnailUrl,
                status = remoteManga.status.toLong(),
                updateStrategy = remoteManga.update_strategy,
                initialized = true,
                memo = remoteManga.memo,
            ),
        )
        if (success && title != null) {
            downloadManager.renameManga(localManga, title)
        }
        return success
    }
}
