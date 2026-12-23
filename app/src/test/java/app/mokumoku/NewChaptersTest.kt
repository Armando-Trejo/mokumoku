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
    fun `follows what has been read for a while and lately`() {
        fun read(work: Long, vararg days: Long) = days.map { ReadChapter(work, it, 0) }
        val today = 1000L
        NewChapters.beingRead(
            read(1, 990, 991, 992) + read(2, 999, 1000) + read(3, 800, 801, 802) + read(4, 910, 910, 1000),
            today,
        ) shouldBe listOf(4L, 1L)
    }
}
