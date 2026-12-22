package app.mokumoku

import app.mokumoku.core.MangaLanguage
import app.mokumoku.source.MangaDexChapters
import app.mokumoku.source.MangaDexChapters.Known
import app.mokumoku.source.MdChapter
import app.mokumoku.source.MdChapterAttributes
import io.kotest.matchers.collections.shouldBeSortedDescending
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class MangaDexChaptersTest {
    private val languages = listOfNotNull(MangaLanguage.fromCode("es-la"), MangaLanguage.fromCode("en"))
    private var count = 0

    private fun upload(
        chapter: String?,
        volume: String? = null,
        language: String = "en",
        title: String? = null,
        external: String? = null,
        date: String = "2024-01-01T00:00:00+00:00",
    ) = MdChapter(
        id = "id${count++}",
        attributes = MdChapterAttributes(
            volume = volume,
            chapter = chapter,
            title = title,
            translatedLanguage = language,
            externalUrl = external,
            pages = if (external == null) 20 else 0,
            publishAt = date,
        ),
    )

    @Test
    fun `a story is whole when it starts at the beginning and has no big holes`() {
        MangaDexChapters.isWhole(emptyList()) shouldBe true
        MangaDexChapters.isWhole((1..125).map { it.toFloat() }) shouldBe true
        MangaDexChapters.isWhole(listOf(0f, 1f, 1.5f, 2f, 4f)) shouldBe true
        MangaDexChapters.isWhole((297..372).map { it.toFloat() }) shouldBe false
        MangaDexChapters.isWhole(listOf(1f, 2f, 3f, 1201f, 1202f)) shouldBe false
    }

    @Test
    fun `numbers that start again on every volume are all kept, in reading order`() {
        val all = listOf(upload("1", "1"), upload("2", "1"), upload("1", "2"), upload("2", "2"), upload("2.5", "2"))
        val list = MangaDexChapters.pick("m", all, languages, resets = true)
        list.map { it.name }.reversed() shouldContainExactly
            listOf("Vol. 1 · Cap. 1", "Vol. 1 · Cap. 2", "Vol. 2 · Cap. 3", "Vol. 2 · Cap. 4", "Vol. 2 · Cap. 4.5")
        list.map { it.chapter_number }.shouldBeSortedDescending()
    }

    @Test
    fun `a reset work counts the chapters that cannot be read here`() {
        val known = listOf(Known("1", 1f), Known("1", 2f), Known("1", 3f), Known("2", 1f))
        MangaDexChapters.pick("m", listOf(upload("1", "2")), languages, known, resets = true).single().chapter_number shouldBe 4f
    }

    @Test
    fun `one entry per chapter, in the preferred language and from the latest upload`() {
        val all = listOf(
            upload("1", language = "en"),
            upload("1", language = "es-la", title = "antes", date = "2020-01-01T00:00:00+00:00"),
            upload("1", language = "es-la", title = "después"),
            upload("2", language = "en"),
            upload("3", language = "en", external = "https://example.org"),
        )
        MangaDexChapters.pick("m", all, languages).map { it.name } shouldContainExactly listOf("Cap. 2", "Cap. 1 · después")
    }

    @Test
    fun `extras without a number are kept after their volume and never replace a chapter`() {
        val all = listOf(
            upload("1", "1"),
            upload("2", "2"),
            upload(null, "1", title = "Extra A"),
            upload(null, "1", title = "Extra B"),
            upload(null, title = "Prologue"),
        )
        val list = MangaDexChapters.pick("m", all, languages)
        list.map { it.name }.reversed() shouldContainExactly
            listOf("Prologue", "Vol. 1 · Cap. 1", "Vol. 1 · Extra A", "Vol. 1 · Extra B", "Vol. 2 · Cap. 2")
        list.distinctBy { it.chapter_number } shouldHaveSize 5
    }

    @Test
    fun `a missing volume is taken from other uploads or from both neighbours`() {
        val known = listOf(Known("1", 1f), Known(null, 2f), Known("1", 3f), Known(null, 4f), Known("2", 5f), Known(null, 6f))
        MangaDexChapters.volumesByChapter(known) shouldBe mapOf(1f to "1", 2f to "1", 3f to "1", 5f to "2")
    }

    @Test
    fun `the aggregate is read as an object or as a list`() {
        val json = """{"1":{"volume":"1","chapters":[{"chapter":"0"},{"chapter":"1"}]},"none":{"volume":"none","chapters":{"7":{"chapter":"7"},"none":{"chapter":"none"}}}}"""
        MangaDexChapters.known(Json.parseToJsonElement(json)) shouldContainExactly listOf(Known("1", 0f), Known("1", 1f), Known(null, 7f))
        MangaDexChapters.known(Json.parseToJsonElement("[]")) shouldHaveSize 0
    }

    @Test
    fun `a oneshot is chapter one`() {
        MangaDexChapters.pick("m", listOf(upload(null)), languages).single().run {
            chapter_number shouldBe 1f
            name shouldBe "Oneshot"
        }
    }

    @Test
    fun `each volume is announced once although uploads disagree`() {
        val uploads = listOf("34", null, "33", "35", "34", null, "35", null)
        val tidy = listOf("34", "34", "34", "34", "34", "34", "35", null)
        MangaDexChapters.tidyVolumes(uploads) shouldBe tidy
        MangaDexChapters.tidyVolumes(listOf("3", "2", "2", "1")) shouldBe listOf("3", "2", "2", "1")
        MangaDexChapters.tidyVolumes(listOf(null, "2", "1")) shouldBe listOf(null, "2", "1")
        MangaDexChapters.tidyVolumes(listOf(null, null)) shouldBe listOf(null, null)
        MangaDexChapters.tidyVolumes(emptyList()) shouldBe emptyList()
    }
}
