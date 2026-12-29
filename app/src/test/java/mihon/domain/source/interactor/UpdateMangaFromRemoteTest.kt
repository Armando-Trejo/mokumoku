package mihon.domain.source.interactor

import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.MokuStore
import app.mokumoku.source.ChapterLending
import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.model.History
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import java.util.Date

class UpdateMangaFromRemoteTest {

    // A manga whose user has set a custom cover URL: `thumbnailUrl` returns it, `ogThumbnailUrl` is the source's
    private val manga: Manga = spyk(
        Manga.create().copy(id = 1L, source = 2L, url = "/manga/1", ogTitle = "Title", ogThumbnailUrl = SOURCE_URL),
    ).also { every { it.thumbnailUrl } returns CUSTOM_URL }

    private val mangaUpdate = slot<MangaUpdate>()
    private val mangaRepository = mockk<MangaRepository> {
        coEvery { update(capture(mangaUpdate)) } returns true
        coEvery { getMangaById(any()) } returns manga
    }
    private val chapterRepository = mockk<ChapterRepository> {
        coEvery { getChapterByMangaId(any(), any()) } returns emptyList()
    }
    private val syncChaptersWithSource = mockk<SyncChaptersWithSource> {
        coEvery { await(any(), any(), any(), any(), any()) } returns emptyList()
    }
    private val coverCache = mockk<CoverCache>(relaxed = true)
    private val historyRepository = mockk<HistoryRepository> {
        coEvery { getHistoryByMangaId(any()) } returns emptyList()
    }

    // MOKU: nobody lends anything, what the source lists is what stays
    private val lending = mockk<ChapterLending>(relaxed = true) {
        coEvery { alongside(any(), any<suspend () -> SMangaUpdate>()) } coAnswers {
            secondArg<suspend () -> SMangaUpdate>()() to emptyList()
        }
        every { join(any(), any(), any(), any()) } answers { secondArg() }
        every { counted(any()) } returns null
    }

    private val mokuStore = mockk<MokuStore>(relaxed = true)

    private val updateMangaFromRemote = UpdateMangaFromRemote(
        sourceManager = mockk(),
        chapterRepository = chapterRepository,
        mangaRepository = mangaRepository,
        syncChaptersWithSource = syncChaptersWithSource,
        coverCache = coverCache,
        libraryPreferences = mockk(relaxed = true),
        downloadManager = mockk<DownloadManager>(relaxed = true),
        mokuPreferences = mockk<MokuPreferences> { every { languages } returns listOf(MangaLanguage.SPANISH_LATAM) },
        historyRepository = historyRepository,
        lending = lending,
        mokuStore = mokuStore,
    )

    @Test
    fun `toSManga passes the source cover URL, not the custom one`() {
        manga.toSManga().thumbnail_url shouldBe SOURCE_URL
    }

    @Test
    fun `update without details keeps the source cover URL and the cover cache`() = runBlocking<Unit> {
        // Like a source that skips the details request: it hands back the SManga it was given
        val source = mockk<Source> {
            every { lang } returns "es"
            coEvery { getMangaUpdate(any(), any(), false, true) } answers { SMangaUpdate(firstArg(), secondArg()) }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        mangaUpdate.captured.thumbnailUrl shouldBe SOURCE_URL
        mangaUpdate.captured.coverLastModified shouldBe null
        verify(exactly = 0) { coverCache.deleteFromCache(any(), any()) }
    }

    @Test
    fun `update with details stores the new source cover URL`() = runBlocking<Unit> {
        val source = mockk<Source> {
            every { lang } returns "es"
            coEvery { getMangaUpdate(any(), any(), true, true) } answers {
                val details = SManga.create().apply {
                    url = manga.url
                    title = "Title"
                    thumbnail_url = NEW_SOURCE_URL
                }
                SMangaUpdate(details, secondArg())
            }
        }

        updateMangaFromRemote(source, manga, fetchDetails = true, fetchChapters = true).isSuccess shouldBe true

        mangaUpdate.captured.thumbnailUrl shouldBe NEW_SOURCE_URL
    }

    @Test
    fun `an Error from the extension is returned as the failure instead of thrown`() = runBlocking<Unit> {
        // Like an extension calling TODO(). Callers such as adding a title to the library from browse only read the
        // result, so a thrown Error crashed the app.
        val error = NotImplementedError("manga details")
        val source = mockk<Source> {
            every { lang } returns "es"
            coEvery { getMangaUpdate(any(), any(), any(), any()) } throws error
        }

        updateMangaFromRemote(source, manga, fetchDetails = true, fetchChapters = true).exceptionOrNull() shouldBe error
    }

    private fun chapter(address: String, by: String) = SChapter.create().apply {
        url = address
        name = address
        chapter_number = address.filter(Char::isDigit).toFloat()
        scanlator = by
    }

    private val counted = listOf(chapter("/es1", "A"), chapter("/es2", "A"))

    @Test
    fun `what the search has just counted is shown, and only the details are asked`() = runBlocking<Unit> {
        every { lending.counted(any()) } returns counted
        val source = mockk<Source> {
            every { lang } returns "es"
            coEvery { getMangaUpdate(any(), any(), true, false) } answers { SMangaUpdate(firstArg(), secondArg()) }
        }

        updateMangaFromRemote(source, manga, fetchDetails = true, fetchChapters = true).isSuccess shouldBe true

        coVerify(exactly = 1) { syncChaptersWithSource.await(counted, any(), any(), any(), any()) }
        coVerify(exactly = 1) { source.getMangaUpdate(any(), any(), true, false) }
    }

    @Test
    fun `refreshing by hand asks the source again`() = runBlocking<Unit> {
        every { lending.counted(any()) } returns counted
        val source = mockk<Source> {
            every { lang } returns "es"
            coEvery { getMangaUpdate(any(), any(), true, true) } answers { SMangaUpdate(firstArg(), listOf(chapter("/es3", "A"))) }
        }

        updateMangaFromRemote(source, manga, fetchDetails = true, fetchChapters = true, manualFetch = true).isSuccess shouldBe true

        coVerify(exactly = 1) {
            syncChaptersWithSource.await(match { list -> list.map { it.url } == listOf("/es3") }, any(), any(), any(), any())
        }
    }

    @Test
    fun `a source of many languages only brings the chosen ones, and what was already read stays`() = runBlocking<Unit> {
        val read = Chapter.create().copy(id = 7, url = "/pl1", scanlator = "[pl] A", read = true)
        coEvery { chapterRepository.getChapterByMangaId(any(), any()) } returns listOf(read)
        val source = mockk<Source> {
            every { lang } returns "all"
            coEvery { getMangaUpdate(any(), any(), any(), any()) } answers {
                SMangaUpdate(firstArg(), listOf(chapter("/pl1", "[pl] A"), chapter("/pl2", "[pl] A"), chapter("/es2", "[es-la] B")))
            }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        coVerify {
            syncChaptersWithSource.await(match { list -> list.map { it.url } == listOf("/pl1", "/es2") }, any(), any(), any(), any())
        }
    }

    @Test
    fun `with nothing in the chosen languages, the unread chapters of others go away`() = runBlocking<Unit> {
        val old = Chapter.create().copy(id = 8, url = "/pl1", scanlator = "[pl] A")
        coEvery { chapterRepository.getChapterByMangaId(any(), any()) } returns listOf(old)
        coEvery { chapterRepository.removeChaptersWithIds(any()) } returns Unit
        val source = mockk<Source> {
            every { lang } returns "all"
            coEvery { getMangaUpdate(any(), any(), any(), any()) } answers { SMangaUpdate(firstArg(), listOf(chapter("/pl1", "[pl] A"))) }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        coVerify { chapterRepository.removeChaptersWithIds(listOf(8L)) }
        coVerify(exactly = 0) { syncChaptersWithSource.await(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `with nothing in the chosen languages, what was being read stays`() = runBlocking<Unit> {
        val unread = Chapter.create().copy(id = 8, url = "/pl1", scanlator = "[pl] A")
        val halfway = Chapter.create().copy(id = 9, url = "/pl2", scanlator = "[pl] A", lastPageRead = 4)
        val opened = Chapter.create().copy(id = 10, url = "/pl3", scanlator = "[pl] A")
        coEvery { chapterRepository.getChapterByMangaId(any(), any()) } returns listOf(unread, halfway, opened)
        coEvery { chapterRepository.removeChaptersWithIds(any()) } returns Unit
        coEvery { historyRepository.getHistoryByMangaId(any()) } returns listOf(History(1, 10, Date(5), 0))
        coEvery { syncChaptersWithSource.await(any(), any(), any(), any(), any()) } returns emptyList()
        val source = mockk<Source> {
            every { lang } returns "all"
            coEvery { getMangaUpdate(any(), any(), any(), any()) } answers {
                SMangaUpdate(firstArg(), listOf("/pl1", "/pl2", "/pl3").map { chapter(it, "[pl] A") })
            }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        coVerify {
            syncChaptersWithSource.await(match { list -> list.map { it.url } == listOf("/pl2", "/pl3") }, any(), any(), any(), any())
        }
    }

    @Test
    fun `what is only in english is not listed unless the reader asked for it on that work`() = runBlocking<Unit> {
        val old = Chapter.create().copy(id = 8, url = "/en1", scanlator = "EN · A")
        coEvery { chapterRepository.getChapterByMangaId(any(), any()) } returns listOf(old)
        coEvery { chapterRepository.removeChaptersWithIds(any()) } returns Unit
        coEvery { syncChaptersWithSource.await(any(), any(), any(), any(), any()) } returns emptyList()
        val source = mockk<Source> {
            every { lang } returns "all"
            coEvery { getMangaUpdate(any(), any(), any(), any()) } answers {
                SMangaUpdate(firstArg(), listOf(chapter("/en1", "EN · A"), chapter("/en2", "EN · A")))
            }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        coVerify { chapterRepository.removeChaptersWithIds(listOf(8L)) }
        coVerify(exactly = 0) { syncChaptersWithSource.await(any(), any(), any(), any(), any()) }
        // The manga is a spy: asking it for its id in there would be taken as part of the check.
        verify { mokuStore.noteEnglish(1L, true) }

        every { mokuStore.isReadInEnglish(any()) } returns true
        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        coVerify {
            syncChaptersWithSource.await(match { list -> list.size == 2 }, any(), any(), any(), any())
        }
    }

    private companion object {
        const val SOURCE_URL = "https://source.example/cover.jpg"
        const val NEW_SOURCE_URL = "https://source.example/cover-v2.jpg"
        const val CUSTOM_URL = "https://custom.example/my-cover.jpg"
    }
}
