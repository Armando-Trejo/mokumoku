package app.mokumoku

import app.mokumoku.data.TitleIndex
import app.mokumoku.data.WorkKinds
import app.mokumoku.source.MokuMemo
import app.mokumoku.source.WorkFormat
import app.mokumoku.source.WorkFormat.MANGA
import app.mokumoku.source.WorkFormat.MANHUA
import app.mokumoku.source.WorkFormat.MANHWA
import app.mokumoku.source.WorkFormat.WEBTOON
import exh.util.MangaType
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.io.File

class WorkKindsTest {

    private fun kinds(
        title: String,
        memo: MokuMemo = MokuMemo(),
        genres: List<String> = emptyList(),
        type: MangaType = MangaType.TYPE_MANGA,
    ) = runBlocking { WorkKinds(index).of(title, memo, genres) { type } }

    @Test
    fun `a work of any source is known by its name`() {
        kinds("One Piece") shouldBe setOf(MANGA)
        kinds("Solo Leveling") shouldBe setOf(MANHWA, WEBTOON)
        kinds("Tower of God") shouldBe setOf(MANHWA, WEBTOON)
    }

    @Test
    fun `what MangaDex says goes before the name`() {
        kinds("One Piece", MokuMemo(mangaDexId = "other", origin = "zh-hk")) shouldBe setOf(MANHUA)
        kinds("Nothing like it", MokuMemo(mangaDexId = "x", origin = "ja"), listOf("Long Strip")) shouldBe setOf(MANGA, WEBTOON)
    }

    @Test
    fun `a western comic is none of them`() {
        kinds("Whatever", MokuMemo(mangaDexId = "x", origin = "en")) shouldBe emptySet()
    }

    @Test
    fun `what no list knows is what its source says`() {
        kinds("Something unheard of", type = MangaType.TYPE_MANHUA) shouldBe setOf(MANHUA)
        kinds("Something unheard of", genres = listOf("Webtoon", "Drama"), type = MangaType.TYPE_WEBTOON) shouldBe setOf(WEBTOON)
        kinds("Something unheard of") shouldBe setOf(MANGA)
        kinds("Something unheard of", type = MangaType.TYPE_COMIC) shouldBe emptySet()
    }

    @Test
    fun `the origin survives the trip through the memo`() {
        MokuMemo.from(MokuMemo(origin = "ko").toJson()).origin shouldBe "ko"
        MokuMemo.from(MokuMemo().toJson()).origin shouldBe null
    }

    @Test
    fun `there is something to show of each kind`() = runBlocking<Unit> {
        for (kind in WorkFormat.KINDS) {
            val works = index.popular(listOf("es", "es-la", "en"), 30, kind)
            works.shouldNotBeEmpty()
            if (kind != WEBTOON) works.all { WorkKinds.ofLanguage(it.origin.toString()) == kind } shouldBe true
        }
    }

    private companion object {
        val index = TitleIndex { File("src/main/assets/moku_titles.txt").bufferedReader() }
    }
}
