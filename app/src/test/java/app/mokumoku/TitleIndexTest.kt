package app.mokumoku

import app.mokumoku.data.TitleIndex
import app.mokumoku.data.TitleMatch
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

class TitleIndexTest {

    @ParameterizedTest
    @CsvSource(
        "onepice, One Piece",
        "one peace, One Piece",
        "solo levelin, Solo Leveling",
        "ataque titanes, Attack on Titan",
        "atake a los titanes, Attack on Titan",
        "shingeki no kiojin, Attack on Titan",
        "guardianes de la noche, Demon Slayer",
        "kimetsu no yaiva, Demon Slayer",
        "jujutso kaisen, Jujutsu Kaisen",
        "jujutsu, Jujutsu Kaisen",
        "chainsawman, Chainsaw Man",
        "chain saw, Chainsaw Man",
        "tokio gul, Tokyo Ghoul",
        "blue lok, Blue Lock",
        "kaiju 8, Kaiju No. 8",
        "my hero academia, My Hero Academia",
        "boku no hero, My Hero Academia",
        "one punch, One-Punch",
        "spy family, Spy",
        "vinland, Vinland Saga",
        "torre de dios, Tower of God",
        "naruto, Naruto",
        "frieren, Frieren",
        "horimya, Horimiya",
    )
    fun `finds the work although the title is badly written`(query: String, expected: String) = runBlocking<Unit> {
        val hits = index.search(query)
        val names = hits.take(3).map { it.work.titles }
        println("$query -> " + hits.take(5).joinToString { "${it.work.title} %.2f".format(it.score) })
        names.any { titles -> titles.any { it.contains(expected, ignoreCase = true) } } shouldBe true
    }

    @Test
    fun `nonsense finds nothing`() = runBlocking<Unit> {
        for (query in listOf("xqzwv", "asdfghjkl", "%%%")) index.search(query).size shouldBe 0
    }

    @Test
    fun `the shelf forgives accents and mistakes but not other works`() {
        TitleMatch.score("pokemon", "Pokémon Adventures") shouldBeGreaterThan TitleMatch.GOOD
        TitleMatch.score("berzerk", "Berserk") shouldBeGreaterThan TitleMatch.GOOD
        TitleMatch.score("nausika", "Nausicaä of the Valley of the Wind") shouldBeGreaterThan TitleMatch.GOOD
        TitleMatch.score("bleach", "Black Clover") shouldBeLessThan .5f
        TitleMatch.score("naruto", "Boruto") shouldBeLessThan TitleMatch.GOOD
    }

    @Test
    fun `similar works share genres and leave out the same work`() = runBlocking<Unit> {
        val solo = index.search("solo leveling").first().work
        val similar = index.similar(solo.mangaDexId, solo.title, emptyList(), null, listOf("es-la", "es"), 12)
        println(similar.joinToString { it.title })
        similar.size shouldBe 12
        similar.none { it.title.contains("Solo Leveling") } shouldBe true
        similar.all { 'l' in it.languages || 's' in it.languages } shouldBe true

        val byGenres = index.similar(null, "Unknown", listOf("Cooking", "Slice of Life"), "seinen", listOf("en"), 12)
        println(byGenres.joinToString { it.title })
        byGenres.size shouldBe 12
    }

    /** Simple words have to give works that are known and can be read, before any rare one. */
    @ParameterizedTest
    @ValueSource(strings = ["one", "blue", "hunter", "solo", "king", "love", "dragon", "princess", "school"])
    fun `simple words give popular works first`(query: String) = runBlocking<Unit> {
        val spanish = listOf("es-la", "es")
        val hits = index.search(query, languages = spanish)
        println("$query -> " + hits.take(6).joinToString { "${it.work.title} #${it.work.rank} ${it.work.languages}" })
        val first = hits.filter { it.work.isIn(spanish) }.take(5)
        first.size shouldBe 5
        first.minOf { it.work.rank } shouldBeLessThan 600
        first.first().work.rank shouldBeLessThan 1500
    }

    /** The famous one is understood even when it cannot be read, so that the app can say it and offer others. */
    @ParameterizedTest
    @CsvSource("titan, Attack on Titan", "tower, Tower of God", "solo, Solo Leveling", "piece, One Piece")
    fun `one word is enough to understand which work it is`(query: String, title: String) = runBlocking<Unit> {
        index.search(query, languages = listOf("es-la", "es")).maxBy { it.fame }.work.title shouldBe title
    }

    @Test
    fun `works without chapters are found but not offered`() = runBlocking<Unit> {
        val spanish = listOf("es-la", "es")
        val solo = index.search("solo leveling").first().work
        solo.isIn(spanish) shouldBe false
        index.similar(null, "Unknown", listOf("Action", "Long Strip"), null, spanish, 24).all { it.isWhole(spanish) } shouldBe true
        val popular = index.popular(spanish, 24)
        println(popular.joinToString { it.title })
        popular.size shouldBe 24
        popular.all { it.isWhole(spanish) } shouldBe true
    }

    private companion object {
        val index = TitleIndex { File("src/main/assets/moku_titles.txt").bufferedReader() }
    }
}
