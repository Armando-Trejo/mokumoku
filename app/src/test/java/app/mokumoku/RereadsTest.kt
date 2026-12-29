package app.mokumoku

import app.mokumoku.data.Rereads
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.chapter.model.Chapter

class RereadsTest {
    private val rereads = Rereads(InMemoryPreferenceStore.InMemoryPreference("", null, emptySet()))

    private fun chapters(total: Int, read: Int) = (1..total).map {
        Chapter.create().copy(id = it.toLong(), mangaId = WORK, chapterNumber = it.toDouble(), read = it <= read)
    }

    private fun place(chapter: Int) = Rereads.Place(WORK, chapter.toLong(), "$chapter")

    @Test
    fun `a finished work goes on where it is being read again`() {
        Rereads.chapterOf(place(3), chapters(10, 10), null)?.id shouldBe 3L
        Rereads.chapterOf(place(10), chapters(10, 10), null)?.id shouldBe 10L
    }

    @Test
    fun `a work left halfway can be started over`() {
        Rereads.chapterOf(place(1), chapters(10, 6), 7.0)?.id shouldBe 1L
        Rereads.chapterOf(place(4), chapters(10, 6), 7.0)?.id shouldBe 4L
    }

    @Test
    fun `opening the last ones again is only looking back`() {
        Rereads.chapterOf(place(6), chapters(10, 6), 7.0) shouldBe null
        Rereads.chapterOf(place(5), chapters(10, 6), 7.0) shouldBe null
    }

    @Test
    fun `marked as unread, there is nothing to go back to`() {
        Rereads.chapterOf(place(3), chapters(10, 0), 1.0) shouldBe null
        Rereads.chapterOf(null, chapters(10, 10), null) shouldBe null
    }

    @Test
    fun `it is the same chapter in another source`() {
        val others = chapters(10, 10).map { it.copy(id = it.id + 500, chapterNumber = if (it.id == 3L) 3.1000001 else it.chapterNumber) }
        Rereads.chapterOf(Rereads.Place(WORK, 3, "3.1"), others, null)?.id shouldBe 503L
        rereads.opened(WORK, 3, 3.1, 12)
        rereads.carry(WORK, 9)
        rereads.pageOf(9, 503, 3.1000001) shouldBe 12
    }

    @Test
    fun `the page is kept until the chapter ends`() {
        rereads.opened(WORK, 3, 3.0, 12)
        rereads.pageOf(WORK, 3, 3.0) shouldBe 12
        rereads.pageOf(WORK, 4, 4.0) shouldBe null
        rereads.advanced(WORK, 4, 4.0)
        rereads.pageOf(WORK, 3, 3.0) shouldBe null
        rereads.pageOf(WORK, 4, 4.0) shouldBe 0
    }

    @Test
    fun `a look back is dropped when something new is opened, and a reading waits`() {
        rereads.opened(WORK, 3, 3.0, 12)
        rereads.pause(WORK)
        rereads.of(WORK) shouldBe null

        rereads.opened(WORK, 3, 3.0, 12)
        rereads.advanced(WORK, 4, 4.0)
        rereads.pause(WORK)
        rereads.of(WORK) shouldBe Rereads.Place(WORK, 4, "4", finished = 1, isLast = false)
        rereads.opened(WORK, 4, 4.0, 2)
        rereads.of(WORK)?.isLast shouldBe true
    }

    @Test
    fun `each work has its own and can be forgotten`() {
        rereads.opened(WORK, 3, 3.0, 12)
        rereads.opened(8, 40, 1.0, 5)
        rereads.forget(listOf(WORK))
        rereads.of(WORK) shouldBe null
        rereads.of(8)?.page shouldBe 5
        rereads.forgetAll()
        rereads.of(8) shouldBe null
    }

    private companion object {
        const val WORK = 7L
    }
}
