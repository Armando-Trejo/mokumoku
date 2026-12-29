package app.mokumoku

import app.mokumoku.data.chapterLabel
import app.mokumoku.data.toRead
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ToReadTest {
    private fun chapter(id: Long, number: Double, read: Boolean = false) =
        Chapter.create().copy(id = id, chapterNumber = number, read = read)

    @Test
    fun `one version of a chapter is enough to have read it`() {
        val chapters = listOf(chapter(1, 1.0, read = true), chapter(2, 1.0), chapter(3, 2.0), chapter(4, 2.0))
        chapters.toRead().map { it.id } shouldBe listOf(3L, 4L)
    }

    @Test
    fun `chapters without a number are not taken for the same one`() {
        val chapters = listOf(chapter(1, -1.0, read = true), chapter(2, -1.0), chapter(3, -1.0))
        chapters.toRead().map { it.id } shouldBe listOf(2L, 3L)
    }

    @Test
    fun `a number kept with noise reads as it was written`() {
        chapterLabel(10.1f.toDouble()) shouldBe chapterLabel(10.1)
        chapterLabel(10.5) shouldBe "10.5"
    }
}
