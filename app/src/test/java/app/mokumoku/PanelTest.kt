package app.mokumoku

import app.mokumoku.data.DayFigure
import app.mokumoku.data.PanelMath
import app.mokumoku.data.PersonUse
import app.mokumoku.data.ReadChapter
import app.mokumoku.data.UseStats
import app.mokumoku.data.VersionFigure
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PanelTest {
    /** A Monday. */
    private val today = LocalDate.of(2026, 12, 28).toEpochDay()

    private fun person(days: Map<Long, Int>, version: String = "1.15.0") =
        PersonUse("uid", joinedAt = 1, joinedDay = today, version = version, days = days, lastDay = today)

    @Test
    fun `sends the days of the last month, also those without a finished chapter`() {
        val read = listOf(
            ReadChapter(1, today, 0),
            ReadChapter(1, today, 1),
            ReadChapter(2, today - 2, 0),
            ReadChapter(2, today - 40, 0),
        )
        UseStats.days(read, opened = setOf(today - 1, today - 50), today = today) shouldBe
            mapOf("${today - 2}" to 1, "${today - 1}" to 0, "$today" to 2)
        UseStats.days(emptyList(), emptySet(), today) shouldBe mapOf("$today" to 0)
    }

    @Test
    fun `the days of another account are left out`() {
        UseStats.openedDays("ana|5,6", "ana") shouldBe setOf(5L, 6L)
        UseStats.openedDays("ana|5,6", "luis") shouldBe emptySet<Long>()
        UseStats.openedDays("", "ana") shouldBe emptySet<Long>()
    }

    @Test
    fun `adds up people and chapters per day`() {
        val use = listOf(person(mapOf(today to 2, today - 1 to 0)), person(mapOf(today to 3)))
        val people = PanelMath.peoplePerDay(use, today)
        people.size shouldBe 30
        people.first().day shouldBe today - 29
        people.takeLast(2) shouldBe listOf(DayFigure(today - 1, 1), DayFigure(today, 2))
        PanelMath.chaptersPerDay(use, today).takeLast(2) shouldBe listOf(DayFigure(today - 1, 0), DayFigure(today, 5))
        PanelMath.active(use, today - 6..today) shouldBe 2
        PanelMath.active(use, today - 1..today - 1) shouldBe 1
    }

    @Test
    fun `groups the new accounts in weeks that start on Monday`() {
        PanelMath.weekOf(today) shouldBe today
        PanelMath.weekOf(today - 1) shouldBe today - 7
        PanelMath.newPerWeek(listOf(today, today - 1, today - 7), today) shouldBe
            listOf(DayFigure(today - 21, 0), DayFigure(today - 14, 0), DayFigure(today - 7, 2), DayFigure(today, 1))
        PanelMath.newPerWeek(listOf(today - 300), today).map { it.value } shouldBe List(8) { 0 }
    }

    @Test
    fun `puts the newest version first`() {
        val use = listOf("1.9.0", "1.15.0", "1.10.0", "1.15.0", "").map { person(emptyMap(), it) }
        PanelMath.versions(use) shouldBe
            listOf(VersionFigure("1.15.0", 2), VersionFigure("1.10.0", 1), VersionFigure("1.9.0", 1))
    }

    @Test
    fun `adds up the installers of each published version`() {
        val json = """
            [
              {"tag_name": "v1.9.0", "draft": false, "assets": [{"name": "a.apk", "download_count": 4}]},
              {"tag_name": "v1.14.0", "draft": false, "assets": [
                {"name": "MokuMoku-1.14.0-arm64-v8a.apk", "download_count": 9},
                {"name": "MokuMoku-1.14.0-x86.apk", "download_count": 1},
                {"name": "MokuMoku-1.14.0.apk", "download_count": 3},
                {"name": "notes.txt", "download_count": 50}
              ]},
              {"tag_name": "v1.15.0", "draft": true, "assets": []}
            ]
        """
        PanelMath.releasesIn(json) shouldBe listOf(VersionFigure("1.14.0", 2), VersionFigure("1.9.0", 4))
    }

    @Test
    fun `compares the downloads with those of about a week ago`() {
        PanelMath.remember("", 100, 50) shouldBe "100:50"
        PanelMath.remember("60:1,95:40,100:49", 100, 50) shouldBe "95:40,100:50"
        PanelMath.sinceLastWeek("93:30,94:35,99:49", 100, 50) shouldBe 20
        PanelMath.sinceLastWeek("94:35", 100, 50) shouldBe 15
        PanelMath.sinceLastWeek("99:49", 100, 50) shouldBe null
    }

    @Test
    fun `the axis ends in an easy number`() {
        listOf(0, 1, 3, 5, 9, 11, 101).map { PanelMath.niceTop(it) } shouldBe listOf(2, 2, 4, 6, 10, 20, 200)
    }
}
