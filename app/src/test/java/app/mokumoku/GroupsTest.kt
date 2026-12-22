package app.mokumoku

import app.mokumoku.data.GroupMember
import app.mokumoku.data.Groups
import app.mokumoku.data.Groups.Companion.moved
import app.mokumoku.data.ReadingGroup
import app.mokumoku.data.WorkRef
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class GroupsTest {
    private val id = "0123456789abcdef0123"

    private fun group(members: Map<String, Double> = emptyMap(), talk: List<String> = emptyList()) = ReadingGroup(
        id = id,
        name = "Club",
        work = WorkRef("work", "Work"),
        ownerUid = "a",
        members = members.mapValues { GroupMember(it.key, it.value) },
        talk = talk.associateWith { 1L },
    )

    @Test
    fun `an invitation is found in its link, in a message or alone`() {
        Groups.codeIn(Groups.link(group())) shouldBe id
        Groups.codeIn("Lee conmigo: mokumoku://group/$id :)") shouldBe id
        Groups.codeIn(id.uppercase()) shouldBe id
        Groups.codeIn("${id}4") shouldBe null
        Groups.codeIn("hola") shouldBe null
    }

    @Test
    fun `progress never goes back`() {
        val group = group(mapOf("a" to 5.0))
        group.moved("a", 3.0) shouldBe group
        group.moved("a", 6.5).members.getValue("a").chapter shouldBe 6.5
        group.moved("b", 1.0).members.getValue("b").chapter shouldBe 1.0
    }

    @Test
    fun `without a list the chapters reach one past the furthest reader`() {
        Groups.knownChapters(group(mapOf("a" to 2.0, "b" to -1.0)), emptyList()) shouldBe listOf(1.0, 2.0, 3.0)
        Groups.knownChapters(group(), emptyList()) shouldBe listOf(1.0)
    }

    @Test
    fun `chapters others reached are added to the ones on this phone`() {
        Groups.knownChapters(group(mapOf("a" to 4.5), listOf("7")), listOf(1.0, 2.0)) shouldBe listOf(1.0, 2.0, 4.5, 7.0)
    }

    @Test
    fun `the last chapter, the next one and those with talk go first`() {
        val chapters = (1..10).map { it.toDouble() }
        Groups.highlighted(group(talk = listOf("8")), chapters, 3.0) shouldBe listOf(3.0, 4.0, 8.0)
        Groups.highlighted(group(), chapters, Groups.NOT_STARTED) shouldBe listOf(1.0)
    }
}
