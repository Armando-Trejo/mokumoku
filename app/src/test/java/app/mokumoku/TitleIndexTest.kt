package app.mokumoku

import app.mokumoku.data.CanonicalResolver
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

    /** What everybody looks for. Berserk was missing once because MangaDex files it under works for adults. */
    @Test
    fun `the short way of writing a title gives the same as the long one`() {
        val signs = Regex("[^\\p{L}\\p{N}]+")
        File("src/main/assets/moku_titles.txt").useLines { lines ->
            lines.drop(1).flatMap { it.split('\t').getOrNull(3).orEmpty().split('|') }.filter { title -> title.all { it < '\u0080' } }.forEach {
                CanonicalResolver.normalize(it) shouldBe it.lowercase().replace(signs, " ").trim()
            }
        }
    }

    @Test
    fun `the famous ones are there`() = runBlocking<Unit> {
        val missing = FAMOUS.split(';').filter { name ->
            val key = TitleMatch.words(name).joinToString("")
            index.search(name).take(3).none { hit ->
                hit.work.titles.any { TitleMatch.words(it).joinToString("").contains(key) }
            }
        }
        println("missing: $missing")
        missing shouldBe emptyList<String>()
    }

    @Test
    fun `works for adults are found by their name and never offered`() = runBlocking<Unit> {
        index.search("berserk").first().work.title shouldBe "Berserk"
        index.search("berserck").any { it.work.title == "Berserk" } shouldBe true
        index.search("vagabond").first().work.isMature shouldBe true
        for (word in listOf("harem", "isekai", "gal", "dungeon")) index.search(word).none { it.work.isMature } shouldBe true
        val spanish = listOf("es", "es-la")
        index.popular(spanish, 5000).none { it.isMature } shouldBe true
        index.having(listOf("Action"), null, "").none { it.isMature } shouldBe true
        val berserk = index.search("berserk").first().work
        index.similar(berserk.mangaDexId, berserk.title, emptyList(), null, spanish, 50).none { it.isMature } shouldBe true
    }

    @Test
    fun `nonsense finds nothing`() = runBlocking<Unit> {
        for (query in listOf("xqzwv", "asdfghjkl", "%%%")) index.search(query).size shouldBe 0
    }

    @Test
    fun `a name translated in other words is still close to what was written`() {
        TitleMatch.score("El principio despues del fin", "El comienzo después del fin") shouldBeGreaterThan .55f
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

private const val FAMOUS = "Berserk;Vagabond;One Piece;Naruto;Bleach;Dragon Ball;Death Note;Fullmetal Alchemist;" +
    "Hunter x Hunter;Attack on Titan;Demon Slayer;Jujutsu Kaisen;Chainsaw Man;Spy x Family;" +
    "Tokyo Ghoul;Tokyo Revengers;Monster;20th Century Boys;Pluto;Vinland Saga;Kingdom;Slam Dunk;" +
    "Haikyuu;Blue Lock;Kuroko no Basket;Oyasumi Punpun;Solanin;Goodbye Eri;Look Back;Fire Punch;" +
    "Dandadan;Kaiju No. 8;Oshi no Ko;Frieren;Gintama;Fairy Tail;Black Clover;Mob Psycho 100;" +
    "One Punch Man;Akira;Blame;Uzumaki;Tomie;Parasyte;Gantz;Claymore;Hellsing;Trigun;Nana;" +
    "Fruits Basket;Ouran High School Host Club;Sailor Moon;Cardcaptor Sakura;Horimiya;Kaguya-sama;" +
    "Komi Can't Communicate;Nisekoi;Toradora;Your Lie in April;A Silent Voice;The Promised Neverland;" +
    "Dr. Stone;Fire Force;Soul Eater;Blue Exorcist;Noragami;Inuyasha;Ranma;Yu Yu Hakusho;JoJo;" +
    "Rurouni Kenshin;Golden Kamuy;Dorohedoro;Goblin Slayer;Mushoku Tensei;Re:Zero;" +
    "Sword Art Online;Overlord;Solo Leveling;Tower of God;Omniscient Reader;" +
    "The Beginning After the End;Noblesse;The Breaker;Initial D;Great Teacher Onizuka;" +
    "Detective Conan;Hajime no Ippo;Eyeshield 21;Assassination Classroom;Seven Deadly Sins;Baki;" +
    "Grand Blue;Gokushufudou;Barakamon;Yotsuba;Mushishi;Natsume;Hell's Paradise;Sakamoto Days;" +
    "Undead Unluck;Mashle;Prison School;Homunculus;Inside Mari"
