package app.mokumoku

import app.mokumoku.core.MangaLanguage
import app.mokumoku.data.CoverPrint
import app.mokumoku.data.Coverage
import app.mokumoku.data.Edition
import app.mokumoku.data.Editions
import app.mokumoku.data.FoundWork
import app.mokumoku.data.TitleIndex
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.MokuMemo
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.domain.manga.model.Manga
import java.io.File

class EditionsTest {
    private val index = TitleIndex { File("src/main/assets/moku_titles.txt").bufferedReader() }

    private fun edition(
        title: String,
        source: Long,
        author: String? = null,
        dex: String? = null,
        language: Int = 0,
        coverage: Coverage? = null,
        isPartial: Boolean = false,
    ) = Edition(
        Manga.create().copy(
            source = source,
            url = "/$source/$title",
            ogTitle = title,
            ogAuthor = author,
            memo = MokuMemo(mangaDexId = dex).toJson(),
        ),
        "Source $source",
        language,
        coverage = coverage,
        isPartial = isPartial,
    )

    private fun search(query: String, vararg editions: Edition, prints: Map<String, Long> = emptyMap()): List<FoundWork> =
        runBlocking {
            val names = index.names()
            val hits = index.search(query).associateBy { it.work.mangaDexId }
            Editions.group(query, editions.toList(), names.byName, names.byId, hits, prints)
        }

    private fun List<FoundWork>.titles() = map { it.editions.first().manga.ogTitle }

    @Test
    fun `without answers nothing is said of the other sources`() {
        EditionFinder.Progress(60, 60, 0).isUnheard shouldBe true
        EditionFinder.Progress(60, 60, 40).isUnheard shouldBe false
        EditionFinder.Progress(1, 1, 1).isUnheard shouldBe false
        EditionFinder.Progress(0, 0).isUnheard shouldBe false
    }

    @Test
    fun `says how many chapters are missing`() {
        fun missing(vararg numbers: Int) = Coverage.of(numbers.map { it.toFloat() }).missing
        missing(*(1..40).toList().toIntArray()) shouldBe 0
        missing(*(0..40).toList().toIntArray()) shouldBe 0
        missing(*(12..40).toList().toIntArray()) shouldBe 11
        missing(1, 2, 3, 100) shouldBe 96
        missing(0, 1, 2, 100) shouldBe 97
        missing() shouldBe 0
    }

    @ParameterizedTest
    @CsvSource(
        "Naruto (Manga), Naruto",
        "[Español] Naruto, Naruto",
        "Naruto Manga Español, Naruto",
        "One Piece (Official Colored), One Piece (Official Colored)",
        "Monster, Monster",
        "Manga, Manga",
        "Sword Art Online, Sword Art Online",
    )
    fun `what is not the name is taken out`(title: String, clean: String) {
        Editions.clean(title) shouldBe clean
    }

    @Test
    fun `the same work under any of its names is one result`() {
        val found = search(
            "ataque a los titanes",
            edition("Shingeki no Kyojin", 1),
            edition("Attack on Titan (Manga)", 2, "Isayama Hajime"),
            edition("Ataque a los Titanes", 3, "Hajime Isayama"),
            edition("Shingeki no Kyojin (Attack on Titan)", 4),
        )
        found.size shouldBe 1
        found.first().sources shouldBe 4
    }

    @Test
    fun `the main work goes before its versions, however the sources answer`() {
        search(
            "one piece",
            edition("One Piece (Official Colored)", 1),
            edition("One Piece Doujinshi - Nami", 1),
            edition("One Piece Party", 2),
            edition("One Piece", 3),
        ).titles().first() shouldBe "One Piece"
        search("one piece color", edition("One Piece", 3), edition("One Piece (Official Colored)", 1))
            .titles().first() shouldBe "One Piece (Official Colored)"
    }

    @Test
    fun `what has nothing to do with it stays out`() {
        search(
            "blue lock",
            edition("Blue Lock", 1),
            edition("Solo Leveling", 1),
            edition("La princesa y el dragón", 2),
            edition("Lookism", 2),
        ).titles() shouldContainExactly listOf("Blue Lock")
    }

    @Test
    fun `two works with the same name are told apart by their author`() {
        search("monster", edition("Monster", 1, "Naoki Urasawa"), edition("Monster", 2, "Oda Eiichiro"), edition("Monster", 3, "Urasawa Naoki"))
            .map { it.sources }.sorted() shouldBe listOf(1, 2)
    }

    @Test
    fun `the same cover joins names nobody knows`() {
        val one = edition("El jardinero de la luna llena", 1)
        val two = edition("El jardinero de la luna", 2)
        val print = 0x5A5A_3C3C_0FF0_1234L
        search("el jardinero de la luna", one, two).size shouldBe 2
        search("el jardinero de la luna", one, two, prints = mapOf(one.key to print, two.key to (print xor 3L))).size shouldBe 1
        // The picture a source shows when it has none is not a cover.
        val third = edition("El jardinero de la luna nueva", 1)
        search(
            "el jardinero de la luna",
            one,
            two,
            third,
            prints = mapOf(one.key to print, two.key to print, third.key to print),
        ).size shouldBe 3
    }

    @Test
    fun `the whole series wins over the last chapters`() {
        val late = edition("Naruto", 1, coverage = Coverage.of((650..700).map { it.toFloat() }))
        val whole = edition("Naruto", 2, language = 1, coverage = Coverage.of((1..700).map { it.toFloat() }))
        val english = edition("Naruto", 3, language = Edition.ENGLISH, coverage = Coverage.of((1..710).map { it.toFloat() }))
        Editions.best(listOf(late, whole, english))?.manga?.source shouldBe 2
        Editions.best(listOf(english, late))?.manga?.source shouldBe 1
        Editions.best(listOf(english, edition("Naruto", 4, coverage = Coverage.NONE)))?.manga?.source shouldBe 3
    }

    @Test
    fun `the beginning is worth more than twice as many chapters of the end`() {
        val beginning = edition("One Piece", 1, language = 1, coverage = Coverage.of((1..108).map { it.toFloat() }))
        val end = edition("One Piece", 2, coverage = Coverage.of((954..1202).map { it.toFloat() }))
        Editions.best(listOf(end, beginning))?.manga?.source shouldBe 1
    }

    @Test
    fun `nearly the same chapters is decided by the language of the reader`() {
        val spain = edition("Naruto", 1, language = 1, coverage = Coverage.of((1..700).map { it.toFloat() }))
        val latin = edition("Naruto", 2, language = 0, coverage = Coverage.of((1..680).map { it.toFloat() }))
        Editions.best(listOf(spain, latin))?.manga?.source shouldBe 2
    }

    @Test
    fun `it is only worth moving for many more chapters`() {
        fun chapters(range: IntRange) = Coverage.of(range.map { it.toFloat() })
        Editions.isMuchBetter(Coverage.NONE, chapters(1..2)) shouldBe true
        Editions.isMuchBetter(chapters(1..100), chapters(1..104)) shouldBe false
        Editions.isMuchBetter(chapters(90..100), chapters(1..100)) shouldBe true
        Editions.isMuchBetter(chapters(1..3), chapters(1..80)) shouldBe true
    }

    @Test
    fun `a version is not the work`() {
        fun same(title: String, author: String? = null) =
            Editions.isSameWork(listOf("One Piece"), "Oda Eiichiro", edition(title, 1, author).manga)
        same("One Piece (Español)") shouldBe true
        same("One Piece", "Eiichiro Oda") shouldBe true
        same("One Piece", "Naoki Urasawa") shouldBe false
        same("One Piece (Color)") shouldBe false
        same("One Piece Party") shouldBe false
    }

    @Test
    fun `the signature of a cover survives its compression`() {
        val drawing = IntArray(72) { (it * 73 + it * it * 11) % 256 }
        val print = CoverPrint.of(drawing)
        print shouldNotBe null
        CoverPrint.isSame(print!!, CoverPrint.of(IntArray(72) { drawing[it] + (it % 3) - 1 })!!) shouldBe true
        CoverPrint.of(IntArray(72) { 200 + it % 5 }) shouldBe null
    }

    @Test
    fun `a row on the screen only moves for something clearly better`() {
        fun row(key: String, score: Float) = FoundWork(key, null, emptyList(), 1f, score)
        fun settled(vararg now: FoundWork) =
            Editions.settle(listOf(row("a", 1f), row("b", .9f), row("c", .8f)), now.toList()).map { it.key }
        settled(row("b", .95f), row("a", .92f), row("c", .8f)) shouldBe listOf("a", "b", "c")
        settled(row("c", 1.2f), row("a", 1f), row("b", .9f)) shouldBe listOf("c", "a", "b")
        settled(row("a", 1f), row("d", .95f), row("b", .9f)) shouldBe listOf("a", "d", "b")
        Editions.settle(emptyList(), listOf(row("x", 1f))).map { it.key } shouldBe listOf("x")
        Editions.settle(listOf(row("a", 1f)), emptyList()) shouldBe emptyList()
    }

    @Test
    fun `what a source adds to the title does not hide it`() {
        (Editions.score("One Piece - Manga", "One Piece - Manga") > .95f) shouldBe true
        (Editions.score("One Piece Manga", "One Piece") > .95f) shouldBe true
        (Editions.score("manga", "Mangaka") > 0f) shouldBe true
        search("One Piece - Manga", edition("One Piece - Manga", 1)).size shouldBe 1
    }

    @Test
    fun `a title nobody knows is found by its first words`() {
        search("Tú y", edition("Tú y yo somos polos opuestos", 1)).size shouldBe 1
        search("La novia", edition("La novia del ogro.", 1)).size shouldBe 1
        search("Tatakai shika", edition("Tatakai shika Shiranai Onna Kishi wo Amayakashi Tsuzuketa", 1)).size shouldBe 1
    }

    @Test
    fun `another language goes after the ones that are read`() {
        val other = edition("Naruto", 1, language = Edition.OTHER, coverage = Coverage.of((1..700).map { it.toFloat() }))
        val own = edition("Naruto", 2, coverage = Coverage.of((1..300).map { it.toFloat() }))
        Editions.best(listOf(other, own)) shouldBe own
        other.isEnglishOnly shouldBe false
    }

    @ParameterizedTest
    @CsvSource("es, true, true", "es-419, true, false", "es-MX, true, false", "es-AR, true, false", "es-ES, false, true", "pt-BR, false, false", "en, false, false")
    fun `every kind of Spanish is understood`(code: String, isLatin: Boolean, isSpain: Boolean) {
        MangaLanguage.SPANISH_LATAM.matches(code) shouldBe isLatin
        MangaLanguage.SPANISH_SPAIN.matches(code) shouldBe isSpain
    }
}
