package app.mokumoku

import app.mokumoku.data.NewChapters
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
}
