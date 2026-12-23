package app.mokumoku

import app.mokumoku.data.TitleIndex
import app.mokumoku.source.StripFilters
import app.mokumoku.source.WorkFormat
import app.mokumoku.source.withoutLogos
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.io.File

class StripFiltersTest {
    private class Type : Filter.Select<String>("Tipo", arrayOf("Todos", "Manga", "Manhwa", "Manhua"))
    private class Tag(name: String) : Filter.TriState(name)
    private class Tags : Filter.Group<Tag>("Géneros", listOf(Tag("Acción"), Tag("Webtoon")))
    private class Order : Filter.Sort("Orden", arrayOf("Popular"))

    @Test
    fun `turns on the type of the source`() {
        val type = Type()
        StripFilters.choose(FilterList(Order(), type), WorkFormat.WEBTOON) shouldNotBe null
        type.values[type.state] shouldBe "Manhwa"
        StripFilters.choose(FilterList(type), WorkFormat.MANHUA) shouldNotBe null
        type.values[type.state] shouldBe "Manhua"
    }

    @Test
    fun `turns on a genre inside a group`() {
        val tags = Tags()
        StripFilters.choose(FilterList(Type(), tags), WorkFormat.WEBTOON) shouldNotBe null
        tags.state.map { it.state } shouldBe listOf(Filter.TriState.STATE_IGNORE, Filter.TriState.STATE_INCLUDE)
    }

    @Test
    fun `a source without that filter says so`() {
        StripFilters.choose(FilterList(Order()), WorkFormat.WEBTOON) shouldBe null
    }

    @Test
    fun `knows which works are strips`() = runBlocking {
        val titles = TitleIndex { File("src/main/assets/moku_titles.txt").bufferedReader() }
        titles.isStrip(null, "Solo Leveling") shouldBe true
        titles.isStrip(null, "Tower of God") shouldBe true
        titles.isStrip(null, "One Piece") shouldBe false
        titles.isStrip(null, "Una obra que nadie conoce 123") shouldBe null
    }

    @Test
    fun `a webtoon opened in another source leads to webtoons`() = runBlocking {
        val titles = TitleIndex { File("src/main/assets/moku_titles.txt").bufferedReader() }
        val works = titles.similar(null, "Solo Leveling", listOf("Acción"), null, emptyList(), 12)
        works.size shouldBe 12
        (works.count { titles.isStrip(it.mangaDexId, it.title) == true } >= 9) shouldBe true
    }

    @Test
    fun `the logo of a source is not a cover`() {
        val works = List(5) { n ->
            SManga.create().apply {
                url = "/$n"
                title = "$n"
                thumbnail_url = if (n < 3) "logo" else "cover$n"
            }
        }
        withoutLogos(works)
        works.map { it.thumbnail_url } shouldBe listOf(null, null, null, "cover3", "cover4")
    }
}
