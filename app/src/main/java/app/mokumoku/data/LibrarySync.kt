package app.mokumoku.data

import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import eu.kanade.domain.manga.interactor.UpdateManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** Keeps the private copy of the library in the account, and brings it back on a new device. */
class LibrarySync(
    private val cloud: Cloud,
    private val store: MokuStore,
    private val preferences: MokuPreferences,
    private val canonical: CanonicalResolver,
    private val sourceManager: SourceManager,
    private val getLibraryManga: GetLibraryManga,
    private val getChapters: GetChaptersByMangaId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateManga: UpdateManga,
    private val updateChapter: UpdateChapter,
    private val updateFromRemote: UpdateMangaFromRemote,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun start() {
        if (!cloud.isAvailable) return
        scope.launch {
            cloud.user.map { it?.uid }.distinctUntilChanged().collectLatest { uid ->
                if (uid == null) return@collectLatest
                sourceManager.isInitialized.first { it }
                // The account's data replaces another person's before anything is uploaded.
                store.profile.first { it.ownerUid == uid }
                val restored = guarded("restore") { restore(uid) }
                if (restored == null) return@collectLatest
                // One write per chapter read would use up the daily allowance everybody shares: whatever changes
                // meanwhile goes together, and what is left when the app closes goes on the next start.
                getLibraryManga.subscribe().debounce(20_000).conflate().collect {
                    if (preferences.deletingAccount.get() != uid) guarded("push") { push(uid, it) }
                    delay(PUSH_INTERVAL)
                }
            }
        }
    }

    private suspend fun push(uid: String, library: List<LibraryManga>) {
        val previous = store.pushedLibrary.value
        val current = mutableMapOf<String, String>()
        for (item in library) {
            val id = canonical.peek(item.manga)
            val signature = "${item.readCount}/${item.totalChapters}/${item.manga.source}/${item.manga.url}"
            current[id] = signature
            if (previous[id] == signature) continue
            val lastRead = getChapters.await(item.manga.id).filter { it.read }.maxOfOrNull { it.chapterNumber }
            cloud.write(
                "library/$uid/entries/$id",
                mapOf(
                    "title" to item.manga.ogTitle,
                    "coverUrl" to publicCover(item.manga.thumbnailUrl),
                    "status" to item.status().name,
                    "chapter" to lastRead,
                    "readCount" to item.readCount,
                    "totalChapters" to item.totalChapters,
                    "source" to item.manga.source.toString(),
                    "url" to item.manga.url,
                    "updatedAt" to System.currentTimeMillis(),
                ),
            )
        }
        (previous.keys - current.keys).forEach { cloud.delete("library/$uid/entries/$it") }
        store.setPushedLibrary(current)
    }

    private suspend fun restore(uid: String) {
        // Once per device and account: afterwards the device is the one that decides.
        if (store.pushedLibrary.value.isNotEmpty()) return
        val known = getLibraryManga.await().map { canonical.peek(it.manga) }.toSet()
        for (entry in cloud.query("library/$uid/entries")) {
            if (entry.id in known) continue
            val source = entry.getString("source")?.toLongOrNull() ?: continue
            if (sourceManager.get(source) == null) continue
            guarded("restore ${entry.id}") {
                val manga = networkToLocalManga(
                    Manga.create().copy(
                        source = source,
                        url = entry.getString("url") ?: return@guarded,
                        ogTitle = entry.getString("title").orEmpty(),
                        ogThumbnailUrl = entry.getString("coverUrl"),
                    ),
                )
                updateManga.awaitUpdateFavorite(manga.id, true)
                updateFromRemote(manga, fetchDetails = true, fetchChapters = true).getOrThrow()
                val upTo = entry.getDouble("chapter") ?: return@guarded
                updateChapter.awaitAll(
                    getChapters.await(manga.id).filter { it.chapterNumber in 0.0..upTo }
                        .map { ChapterUpdate(id = it.id, read = true) },
                )
            }
        }
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit): Unit? = try {
        block()
    } catch (e: CancellationException) {
        if (e is kotlinx.coroutines.TimeoutCancellationException) null else throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Library: $what" }
        null
    }

    private companion object {
        const val PUSH_INTERVAL = 10 * 60_000L
    }
}

enum class ReadingStatus { READING, PENDING, FINISHED }

fun LibraryManga.status(): ReadingStatus = when {
    totalChapters > 0 && readCount >= totalChapters -> ReadingStatus.FINISHED
    hasStarted || lastRead > 0 -> ReadingStatus.READING
    else -> ReadingStatus.PENDING
}
