package app.mokumoku

import app.mokumoku.source.Borrowed
import app.mokumoku.source.ChapterMix
import app.mokumoku.source.ChapterMix.Item
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChapterMixTest {
    private fun numbers(range: IntRange) = range.map { it.toFloat() }
    private fun items(vararg numbers: Number) = numbers.map { Item("$it", it.toFloat()) }
    private fun items(range: IntRange) = items(*range.toList().toTypedArray())
    private fun missing(own: List<Float>, other: List<Item<String>>) = ChapterMix.missing(own, other).map { it.chapter }

    @Test
    fun `an address says who lends and what is there`() {
        val url = Borrowed.address(2499283573021220255, "https://site.org/a/b?c=1")
        Borrowed.isBorrowed(url) shouldBe true
        Borrowed.lender(url) shouldBe 2499283573021220255
        Borrowed.original(url) shouldBe "https://site.org/a/b?c=1"
        Borrowed.original(Borrowed.address(-7, "/ch/1")) shouldBe "/ch/1"
        Borrowed.lender(Borrowed.address(-7, "/ch/1")) shouldBe -7
        Borrowed.isBorrowed("/ch/1") shouldBe false
        Borrowed.lender("/ch/1") shouldBe null
        Borrowed.original("/ch/1") shouldBe "/ch/1"
    }

    @Test
    fun `a source gets its chapter as it gave it`() {
        val lent = SChapter("Ch. 5", Borrowed.address(3, "/ch/5"), 7L, 5f, "Group")
        val given = Borrowed.asGiven(lent)
        given.url shouldBe "/ch/5"
        given.name shouldBe "Ch. 5"
        given.scanlator shouldBe "Group"
        lent.url shouldBe Borrowed.address(3, "/ch/5")
    }

    @Test
    fun `the newest ones and the holes are missing`() {
        missing(numbers(1..180), items(181..185)) shouldContainExactly listOf("181", "182", "183", "184", "185")
        missing(numbers(1..10) + numbers(13..20), items(1..20)) shouldContainExactly listOf("11", "12")
        missing(numbers(1..20), items(1..20)) shouldBe emptyList()
        missing(emptyList(), items(1..3)) shouldContainExactly listOf("1", "2", "3")
    }

    @Test
    fun `a chapter in parts is the same as the whole one`() {
        missing(numbers(1..9) + listOf(10.1f, 10.2f), items(10, 11)) shouldContainExactly listOf("11")
        missing(numbers(1..10), items(10.5, 11.1, 11.2)) shouldContainExactly listOf("11.1", "11.2")
    }

    @Test
    fun `a year or an unknown number is not a chapter`() {
        missing(numbers(1..180), items(181, 182, 2024, -1, 0)) shouldContainExactly listOf("181", "182")
        // Far from what is open, but followed by others: the ones in between are what is missing.
        missing(numbers(1..180), items(200..204)) shouldContainExactly listOf("200", "201", "202", "203", "204")
    }

    @Test
    fun `each version of the same number comes once`() {
        ChapterMix.missing(numbers(1..2), listOf(Item("a", 3f), Item("b", 3f))).map { it.chapter } shouldContainExactly listOf("a")
    }

    @Test
    fun `lent chapters go in their place`() {
        ChapterMix.weave(items(5, 4, 2, 1), items(3, 7, 6)) shouldContainExactly listOf("7", "6", "5", "4", "3", "2", "1")
        ChapterMix.weave(items(1, 2, 4, 5), items(3, 7, 6)) shouldContainExactly listOf("1", "2", "3", "4", "5", "6", "7")
        ChapterMix.weave(items(9, 8), items(1, 2)) shouldContainExactly listOf("9", "8", "2", "1")
        ChapterMix.weave(items(8, 9), items(1, 2)) shouldContainExactly listOf("1", "2", "8", "9")
        ChapterMix.weave(items(3), items(4, 2)) shouldContainExactly listOf("4", "3", "2")
        ChapterMix.weave(items(3, 2), emptyList()) shouldContainExactly listOf("3", "2")
    }

    @Test
    fun `lent chapters keep to their place in untidy lists`() {
        // An announcement without a number on top and an extra out of place.
        ChapterMix.weave(items(-1, 2.5, 5, 4, 3, 2, 1), items(6, 7)) shouldContainExactly
            listOf("-1", "2.5", "7", "6", "5", "4", "3", "2", "1")
        // The same chapter by two groups.
        ChapterMix.weave(listOf(Item("5a", 5f), Item("5b", 5f), Item("4a", 4f), Item("4b", 4f)), items(6)) shouldContainExactly
            listOf("6", "5a", "5b", "4a", "4b")
        ChapterMix.weave(listOf(Item("4a", 4f), Item("4b", 4f), Item("5a", 5f), Item("5b", 5f)), items(6)) shouldContainExactly
            listOf("4a", "4b", "5a", "5b", "6")
    }

    @Test
    fun `a lent chapter stays with who lent it`() {
        fun offer(name: String, range: IntRange, lent: IntRange? = null) =
            ChapterMix.Offer(range.map { Item("$name$it", it.toFloat()) }, lent?.toSet().orEmpty())
        ChapterMix.join(items(3, 2, 1), listOf(offer("a", 4..6), offer("b", 1..5))) shouldContainExactly
            listOf("a6", "a5", "a4", "3", "2", "1")
        ChapterMix.join(items(3, 2, 1), listOf(offer("a", 4..6), offer("b", 1..5, 4..5))) shouldContainExactly
            listOf("a6", "b5", "b4", "3", "2", "1")
        // Its own source caught up.
        ChapterMix.join(items(5, 4, 3), listOf(offer("a", 4..6, 4..6))) shouldContainExactly listOf("a6", "5", "4", "3")
        ChapterMix.join(items(2, 1), emptyList()) shouldContainExactly listOf("2", "1")
    }

    @Test
    fun `a new part of a lent chapter comes with the others`() {
        val offer = ChapterMix.Offer(items(4.1, 4.2), setOf(4))
        ChapterMix.join(items(3, 2), listOf(offer)) shouldContainExactly listOf("4.2", "4.1", "3", "2")
    }

    @Test
    fun `a list without numbers does not grow`() {
        ChapterMix.canGrow(listOf(-1f, -1f, 3f), listOf("Prologue", "Finale", "Ch. 3")) shouldBe false
        ChapterMix.canGrow(numbers(1..3), listOf("Tomo 1", "Tomo 2", "Tomo 3")) shouldBe false
        ChapterMix.canGrow(numbers(1..3), listOf("Ch. 1", "Ch. 2", "Ch. 3")) shouldBe true
    }

    @Test
    fun `the one that reaches the newest chapter goes first`() {
        val own = numbers(1..180)
        ChapterMix.lenders(own, listOf("few" to numbers(183..187), "most" to numbers(1..184))) shouldContainExactly listOf("few", "most")
        ChapterMix.lenders(own, listOf("few" to numbers(183..187), "all" to numbers(1..187))) shouldContainExactly listOf("all")
        ChapterMix.lenders(own, listOf("old" to numbers(1..170), "same" to numbers(1..180))) shouldBe emptyList()
        ChapterMix.lenders(own, emptyList<Pair<String, List<Float>>>()) shouldBe emptyList()
    }

    @Test
    fun `asks no more sources than needed`() {
        val others = (1..6).map { "s$it" to numbers((it * 10)..(it * 10 + 4)) }
        ChapterMix.lenders(numbers(1..5), others).size shouldBe ChapterMix.MAX_LENDERS
    }

    @Test
    fun `who already lends stays while it is as good`() {
        val own = numbers(1..180)
        val others = listOf("new" to numbers(1..185), "old" to numbers(181..185))
        ChapterMix.lenders(own, others) shouldContainExactly listOf("new")
        ChapterMix.lenders(own, others, setOf("old")) shouldContainExactly listOf("old")
        // It fell behind: the other only adds what is new.
        ChapterMix.lenders(own, listOf("new" to numbers(1..186), "old" to numbers(181..185)), setOf("old")) shouldContainExactly
            listOf("old", "new")
        ChapterMix.lenders(own, listOf("new" to numbers(1..186), "old" to numbers(1..180)), setOf("old")) shouldContainExactly listOf("new")
    }

    @Test
    fun `volumes are told apart from chapters`() {
        ChapterMix.isByVolumes(listOf("Tomo 1", "Tomo 2", "Extra")) shouldBe true
        ChapterMix.isByVolumes(listOf("Vol. 1", "Volumen 02")) shouldBe true
        ChapterMix.isByVolumes(listOf("Vol. 1 Ch. 3", "Vol. 1 Cap. 4")) shouldBe false
        ChapterMix.isByVolumes(listOf("Tomo 1 Capítulo 3", "Capítulo 4")) shouldBe false
        ChapterMix.isByVolumes(emptyList()) shouldBe false
    }

    @Test
    fun `a count that begins again with each season is told apart`() {
        val seasons = numbers(1..78) + numbers(1..337) + numbers(1..230)
        ChapterMix.restarts(seasons) shouldBe true
        ChapterMix.restarts(seasons.reversed()) shouldBe true
        ChapterMix.restarts(numbers(1..12) + numbers(1..90)) shouldBe true
        ChapterMix.canGrow(seasons, seasons.map { "Ch. $it" }) shouldBe false
        // The same chapter by two groups, a few extras at the end, and holes filled later.
        ChapterMix.restarts((1..200).flatMap { listOf(it.toFloat(), it.toFloat()) }) shouldBe false
        ChapterMix.restarts(numbers(1..200) + listOf(1f, 2f, 0.5f)) shouldBe false
        ChapterMix.restarts(numbers(1..50) + numbers(80..200) + numbers(51..79)) shouldBe false
        ChapterMix.restarts(emptyList()) shouldBe false
    }

    @Test
    fun `the extras have a count of their own`() {
        val numbers = numbers(1..100) + numbers(1..8)
        val names = (1..100).map { "Capítulo $it" } + (1..8).map { "Extra $it" }
        ChapterMix.restarts(numbers) shouldBe true
        ChapterMix.restarts(numbers, names) shouldBe false
        ChapterMix.canGrow(numbers, names) shouldBe true
    }

    @Test
    fun `the holes are the whole numbers that are not there`() {
        ChapterMix.holes(emptyList()) shouldBe 0
        ChapterMix.holes(listOf(0f, 1f, 2f, 2.5f, 3f)) shouldBe 0
        ChapterMix.holes(listOf(1f, 2.1f, 2.2f, 5f, 6f)) shouldBe 2
        ChapterMix.holes(listOf(4f)) shouldBe 3
    }

    private class Site(val opens: (Int) -> Boolean) {
        val looked = mutableListOf<Int>()

        fun from(count: Int): Int = runBlocking { ChapterMix.opensFrom(count) { asked -> asked.onEach { looked += it }.map(opens) } }
    }

    @Test
    fun `a site that opens everything is seen with two chapters`() {
        val site = Site { true }
        assertEquals(0, site.from(1_000))
        assertEquals(2, site.looked.size)
    }

    @Test
    fun `finds from which chapter on a site still has the pages`() {
        for (gone in listOf(1, 7, 333, 866, 1_080, 1_092)) {
            val site = Site { it >= gone }
            val first = site.from(1_094)
            assertTrue(first in gone..gone + 3, "$gone: $first")
            assertTrue(site.looked.size <= 20, "$gone: ${site.looked.size}")
        }
    }

    @Test
    fun `when only the newest chapter opens it is the only one`() {
        assertEquals(1_093, Site { false }.from(1_094))
        assertEquals(1, Site { false }.from(2))
    }

    @Test
    fun `one chapter needs no other look`() {
        val site = Site { false }
        assertEquals(0, site.from(1))
        assertEquals(0, site.looked.size)
    }

    @Test
    fun `what comes before a chapter that does not open is not counted on`() {
        val first = Site { it != 500 }.from(1_001)
        assertTrue(first in 501..504, "$first")
    }
}
