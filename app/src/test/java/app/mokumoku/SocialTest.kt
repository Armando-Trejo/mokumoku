package app.mokumoku

import app.mokumoku.data.ChapterComment
import app.mokumoku.data.SocialRepository
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SocialTest {
    private fun comment(id: String, at: Long, replyTo: String? = null) =
        ChapterComment(id = id, canonicalId = "work", chapter = "1", text = id, createdAt = at, replyTo = replyTo)

    @Test
    fun `replies stay under the comment they answer`() {
        val all = listOf(comment("old", 1), comment("new", 5), comment("b", 9, "old"), comment("a", 7, "old"))
        SocialRepository.threads(all).map { it.id } shouldBe listOf("new", "old", "a", "b")
    }

    @Test
    fun `replies survive the comment they answered`() {
        SocialRepository.threads(listOf(comment("a", 3, "gone"), comment("b", 4))).map { it.id } shouldBe listOf("b", "a")
    }

    @Test
    fun `people are found without accents or capitals`() {
        SocialRepository.searchKey(" Ángela Núñez ") shouldBe "angela nunez"
        SocialRepository.searchKey("目目") shouldBe "目目"
    }
}
