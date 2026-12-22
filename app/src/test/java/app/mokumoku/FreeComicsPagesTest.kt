package app.mokumoku

import app.mokumoku.source.FreeComicsPages
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FreeComicsPagesTest {
    @Test
    fun `episodes come with their number title and date`() {
        val html = """<figcaption><a href="https://www.peppercarrot.com/es/webcomic/ep02_Rainbow-potions.html">Episodio 2: Las pociones arco iris</a><br><span class="caption-smaller">Publicado en 2014-07-25.</span></figcaption>
            <figcaption><a href="https://www.peppercarrot.com/es/webcomic/ep01_Potion-of-Flight.html">Episodio 1: Poción de vuelo</a><br><span class="caption-smaller">Publicado en 2014-05-10.</span></figcaption>"""
        val found = FreeComicsPages.episodes(html)
        found.map { it.number } shouldBe listOf(2, 1)
        found.last().folder shouldBe "ep01_Potion-of-Flight"
        found.last().title shouldBe "Episodio 1: Poción de vuelo"
        found.last().date shouldBe 1399680000000L
    }

    @Test
    fun `a chapter is read whole in the first language that has it`() {
        val list = listOf("es_x_E39P01.jpg", "es_x_E39P00.jpg", "en_x_E39P00.jpg", "es_x_E39.jpg")
            .joinToString("") { """<a href="$it">""" }
        FreeComicsPages.pages(list, listOf("mx", "es", "en")) shouldBe listOf("es_x_E39P00.jpg", "es_x_E39P01.jpg")
        FreeComicsPages.pages(list, listOf("ja")) shouldBe emptyList()
    }

    @Test
    fun `the blank strip that closes an episode is not a page`() {
        val list = """
            <a href="es_x_E01P00.jpg">es_x..&gt;</a> 2023-10-06 21:24   41K
            <a href="es_x_E01P01.jpg">es_x..&gt;</a> 2023-10-06 21:24  1.3M
            <a href="es_x_E01P02.jpg">es_x..&gt;</a> 2020-11-04 23:48  1.2K
        """.trimIndent()
        FreeComicsPages.pages(list, listOf("es")) shouldBe listOf("es_x_E01P00.jpg", "es_x_E01P01.jpg")
    }

    @Test
    fun `a strip without translation comes in the next language`() {
        val list = listOf("en_001", "es_001", "en_002").joinToString("") { """<a href="${it}_miniFantasyTheater.jpg">""" }
        FreeComicsPages.strips(list, listOf("mx", "es", "en")) shouldBe mapOf(
            1 to "es_001_miniFantasyTheater.jpg",
            2 to "en_002_miniFantasyTheater.jpg",
        )
    }
}
