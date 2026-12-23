package app.mokumoku

import app.mokumoku.data.OwnChapters
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.model.History
import java.util.Date

class OwnChaptersTest {

    @Test
    fun `a chapter without a trace is not kept`() {
        val plan = OwnChapters.plan(listOf(chapter(1, 1.0)), emptyList(), emptyMap())

        plan.kept.shouldBeEmpty()
        plan.moves.shouldBeEmpty()
    }

    @Test
    fun `what was opened, left halfway, read or marked stays when nothing took its place`() {
        val opened = chapter(1, 1.0)
        val halfway = chapter(2, 2.0).copy(lastPageRead = 7)
        val read = chapter(3, 3.0).copy(read = true)
        val marked = chapter(4, 4.0).copy(bookmark = true)

        val plan = OwnChapters.plan(listOf(opened, halfway, read, marked, chapter(5, 5.0)), listOf(chapter(9, 9.0)), history(1L to 50L))

        plan.kept.map { it.id } shouldBe listOf(1L, 2L, 3L, 4L)
        plan.moves.shouldBeEmpty()
    }

    @Test
    fun `the page and the date go to the chapter that took its place`() {
        val old = chapter(1, 12.0).copy(lastPageRead = 7, scanlator = "[en] A")
        val listed = listOf(chapter(-1, 12.0, "/otro").copy(scanlator = "[es-la] B"), chapter(-1, 13.0, "/trece"))

        val plan = OwnChapters.plan(listOf(old), listed, history(1L to 50L))

        plan.kept.shouldBeEmpty()
        plan.moves.single().run {
            to.url shouldBe "/otro"
            read shouldBe false
            lastPageRead shouldBe 7L
            readAt shouldBe Date(50)
            readDuration shouldBe 10L
        }
    }

    @Test
    fun `the same group goes first`() {
        val old = chapter(1, 12.0).copy(read = true, scanlator = "B")
        val listed = listOf(chapter(2, 12.0).copy(scanlator = "A"), chapter(3, 12.0).copy(scanlator = "B"))

        OwnChapters.plan(listOf(old), listed, emptyMap()).moves.single().to.id shouldBe 3L
    }

    @Test
    fun `two that end in the same one leave the furthest page and the latest date`() {
        val missing = listOf(chapter(1, 12.0).copy(lastPageRead = 7), chapter(2, 12.0).copy(lastPageRead = 3))

        val plan = OwnChapters.plan(missing, listOf(chapter(3, 12.0)), history(1L to 50L, 2L to 80L))

        plan.moves.single().run {
            lastPageRead shouldBe 7L
            readAt shouldBe Date(80)
            readDuration shouldBe 20L
        }
    }

    @Test
    fun `history that was erased is not brought back`() {
        val erased = history(1L to 0L, 2L to 0L)

        OwnChapters.plan(listOf(chapter(1, 1.0)), emptyList(), erased).kept.shouldBeEmpty()
        val plan = OwnChapters.plan(listOf(chapter(2, 2.0).copy(read = true)), listOf(chapter(3, 2.0)), erased)
        plan.moves.single().readAt shouldBe null
    }

    @Test
    fun `without a number nothing takes its place`() {
        val special = chapter(1, -1.0).copy(lastPageRead = 2)

        OwnChapters.plan(listOf(special), listOf(chapter(2, -1.0)), emptyMap()).kept shouldBe listOf(special)
    }

    private fun chapter(id: Long, number: Double, url: String = "/$id") =
        Chapter.create().copy(id = id, chapterNumber = number, url = url)

    private fun history(vararg dates: Pair<Long, Long>) =
        dates.associate { (chapter, date) -> chapter to History(chapter, chapter, Date(date), 10) }
}
