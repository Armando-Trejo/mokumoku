package app.mokumoku

import app.mokumoku.data.SameWorks
import app.mokumoku.data.SameWorks.Mark
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class SameWorksTest {
    private fun mark(vararg names: String, ids: Set<String> = emptySet(), author: String? = null) = Mark(ids, names.toSet(), author)

    private fun group(vararg marks: Mark) = SameWorks.group(marks.mapIndexed { index, mark -> index to mark })

    @Test
    fun `the same work from two sources is one, where the last one was`() {
        group(mark("berserk"), mark("naruto"), mark("berserk")) shouldBe listOf(listOf(0, 2), listOf(1))
    }

    @Test
    fun `the same number in a catalogue is enough, whatever its name`() {
        group(mark("shingekinokyojin", ids = setOf("al-1")), mark("ataquealostitanes", ids = setOf("al-1", "md-9"))) shouldBe
            listOf(listOf(0, 1))
    }

    @Test
    fun `two works with the same name stay apart`() {
        group(mark("alive", ids = setOf("al-1")), mark("alive", ids = setOf("al-2"))) shouldBe listOf(listOf(0), listOf(1))
        group(mark("alive", author = "Naoki Urasawa"), mark("alive", author = "Tite Kubo")) shouldBe
            listOf(listOf(0), listOf(1))
    }

    @Test
    fun `one without a number does not join two that are different`() {
        group(mark("alive", ids = setOf("al-1")), mark("alive"), mark("alive", ids = setOf("al-2"))) shouldBe
            listOf(listOf(0, 1), listOf(2))
    }

    @Test
    fun `numbers of different catalogues do not tell them apart`() {
        group(mark("berserk", ids = setOf("al-1")), mark("berserk", ids = setOf("md-9"))) shouldBe listOf(listOf(0, 1))
    }

    @Test
    fun `one that is opened for the first time takes all that was read elsewhere`() {
        val here = (1..4).map { chapter(it, fetched = 10) }
        SameWorks.readThere(here, listOf(1.0 to 0L, 2.0 to 5L, -1.0 to 9L), 0, 0).map { it.id } shouldBe listOf(1L, 2L)
    }

    @Test
    fun `later it takes only what is new, and what was marked as unread stays so`() {
        val here = listOf(chapter(1, fetched = 10), chapter(2, fetched = 10), chapter(3, fetched = 10), chapter(4, fetched = 60))
        val there = listOf(1.0 to 5L, 2.0 to 40L, 3.0 to 70L, 4.0 to 6L)
        // Looked at in 50: the second was marked as unread after that, the third was read later and the fourth is new here.
        SameWorks.readThere(here, there, readAt = 45, followedAt = 50).map { it.id } shouldBe listOf(3L, 4L)
        // Never looked at, but read here in 45.
        SameWorks.readThere(here, there, readAt = 45, followedAt = 0).map { it.id } shouldBe listOf(3L)
    }

    private fun chapter(number: Int, fetched: Long) =
        Chapter.create().copy(id = number.toLong(), chapterNumber = number.toDouble(), dateFetch = fetched)
}
