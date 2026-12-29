package app.mokumoku

import app.mokumoku.core.MangaLanguage
import app.mokumoku.source.ChapterLanguages
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ChapterLanguagesTest {
    private val spanish = listOf(MangaLanguage.SPANISH_LATAM, MangaLanguage.SPANISH_SPAIN)

    @Test
    fun `with nothing in the chosen languages the page lists no chapters`() {
        val onlyEnglish = listOf(chapter(1f, "[en] B"))

        val kept = ChapterLanguages.keep(onlyEnglish, spanish)
        kept.isOnlyEnglish shouldBe true
        kept.listed.shouldBeEmpty()

        ChapterLanguages.keep(onlyEnglish, spanish + MangaLanguage.ENGLISH).listed shouldHaveSize 1
    }

    @Test
    fun `english joins a work that was asked for or read in english`() {
        val both = spanish + MangaLanguage.ENGLISH

        ChapterLanguages.forWork(spanish, isAsked = false, taken = emptyList()) shouldBe spanish
        ChapterLanguages.forWork(spanish, isAsked = false, taken = listOf("ES-LA · A", null)) shouldBe spanish
        ChapterLanguages.forWork(spanish, isAsked = true, taken = emptyList()) shouldBe both
        ChapterLanguages.forWork(spanish, isAsked = false, taken = listOf("EN · B")) shouldBe both
        ChapterLanguages.forWork(both, isAsked = true, taken = emptyList()) shouldBe both
    }

    @Test
    fun `the english of mangadex, written without brackets, is told apart`() {
        ChapterLanguages.of("EN · GT Scans") shouldBe "en"
        ChapterLanguages.of("EN") shouldBe "en"
        ChapterLanguages.of("ENIGMA Scans") shouldBe null
        ChapterLanguages.of("ES-LA · Obras Perdidas") shouldBe null

        val english = ChapterLanguages.keep(listOf(chapter(1f, "EN · GT Scans"), chapter(2f, "EN")), spanish)
        english.isOnlyEnglish shouldBe true
        english.listed shouldBe emptyList()
    }

    private fun chapter(number: Float, by: String?) = SChapter.create().apply {
        url = "/$number/$by"
        name = "Ch. $number"
        chapter_number = number
        scanlator = by
    }

    @Test
    fun `a work that is almost whole in Polish shows only its chapters in Spanish`() {
        val polish = (1..177).map { chapter(it.toFloat(), "[pl] Grupa") }
        val own = (1..4).map { chapter(it.toFloat(), "[es-la] Grupo") }
        val kept = ChapterLanguages.keep(polish + own + chapter(0f, "[fr] Groupe"), spanish)
        kept.chapters shouldContainExactly own
        kept.isOnlyEnglish shouldBe false
        kept.hasOthers shouldBe true
    }

    @Test
    fun `the preferred language wins, and the other fills what is missing`() {
        val list = listOf(chapter(2f, "[en] A"), chapter(1f, "[en] A"), chapter(1f, "[es-la] B"), chapter(1f, "[es-419] C"))
        ChapterLanguages.keep(list, spanish + MangaLanguage.ENGLISH).chapters.map { it.scanlator } shouldContainExactly
            listOf("[en] A", "[es-la] B", "[es-419] C")
    }

    @Test
    fun `English is only the last resort`() {
        val kept = ChapterLanguages.keep(listOf(chapter(1f, "[en] A"), chapter(1f, "[pl] B")), spanish)
        kept.isOnlyEnglish shouldBe true
        kept.chapters shouldHaveSize 1
        ChapterLanguages.keep(listOf(chapter(1f, "[pl] B")), spanish).chapters.shouldBeEmpty()
    }

    @Test
    fun `lists without languages are not touched`() {
        val list = listOf(chapter(1f, null), chapter(2f, "[abc] group"), chapter(3f, "[One] group"))
        ChapterLanguages.keep(list, spanish).chapters shouldBe list
        ChapterLanguages.isForeign("[pl]", spanish) shouldBe true
        ChapterLanguages.isForeign("[es-la] x", spanish) shouldBe false
        ChapterLanguages.isForeign("Group", spanish) shouldBe false
    }
}
