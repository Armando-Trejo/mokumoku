package app.mokumoku

import app.mokumoku.data.NewChapters
import app.mokumoku.data.ReadChapter
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class NewChaptersTest {
    private fun chapters(vararg numbers: Double) = numbers.map { Chapter.create().copy(chapterNumber = it) }

    @Test
    fun `only announces chapters that were not there`() {
        NewChapters.unseen(setOf(1.0, 2.0), chapters(2.0, 3.0, 3.5)).map { it.chapterNumber } shouldBe listOf(3.0, 3.5)
    }

    @Test
    fun `the first list of a work is not news`() {
        NewChapters.unseen(emptySet(), chapters(1.0, 2.0)) shouldBe emptyList()
    }

    @Test
    fun `chapters without a number are always announced`() {
        NewChapters.unseen(setOf(1.0, -1.0), chapters(-1.0)).size shouldBe 1
    }

    @Test
    fun `follows what has been read lately, also with one chapter`() {
        val today = 1000L
        NewChapters.beingRead(
            read(1, 990, 991, 992) + read(2, 999, 1000) + read(3, 800, 801, 802) + read(4, 910, 910, 1000) + read(5, 971) + read(6, 969),
            today,
        ) shouldBe listOf(2L, 4L, 1L, 5L)
    }

    @Test
    fun `with mobile data the last ones always go and the rest take turns`() {
        val works = (1..60).toList()
        NewChapters.forMobile(works.take(30), 0) shouldBe works.take(30)
        val turns = (0L..2L).map { NewChapters.forMobile(works, it) }
        turns.forEach {
            it.take(15) shouldBe works.take(15)
            it.size shouldBe 30
        }
        turns.flatten().toSet() shouldBe works.toSet()
    }

    @Test
    fun `what is new comes after the last one read, not the ones that were skipped`() {
        val started = chapters(1.0, 2.0, 3.0) + chapters(4.0, 5.0).map { it.copy(id = 5, read = true) } + chapters(6.0, 6.5)
        NewChapters.ahead(started) shouldBe 2
        NewChapters.ahead(started.map { it.copy(id = (it.chapterNumber * 10).toLong()) }, finished = 60) shouldBe 1
        NewChapters.ahead(chapters(1.0, 2.0)) shouldBe 2
        NewChapters.ahead(chapters(1.0, 2.0).map { it.copy(read = true) }) shouldBe 0
    }

    private fun read(work: Long, vararg days: Long) = days.map { ReadChapter(work, it, 0) }
}
