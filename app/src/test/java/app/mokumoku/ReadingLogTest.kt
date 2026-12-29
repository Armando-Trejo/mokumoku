package app.mokumoku

import app.mokumoku.data.Achievement
import app.mokumoku.data.Challenge
import app.mokumoku.data.DiaryEntry
import app.mokumoku.data.MokuProfile
import app.mokumoku.data.MokuStore
import app.mokumoku.data.ReadChapter
import app.mokumoku.data.ReadingLog
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.data.currentStreak
import app.mokumoku.data.daysRead
import app.mokumoku.data.runUntil
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class ReadingLogTest {
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    private fun read(manga: Long, date: String, minutes: Long = 10) = ReadChapter(manga, day(date), minutes * 60_000)
    private fun entry(date: String, rating: Double = 0.0, review: String = "") =
        DiaryEntry(work = WorkRef(date, date), day = day(date), rating = rating, review = review)

    @Test
    fun `the longest run counts each day once and crosses months`() {
        ReadingLog.longestRun(emptyList()) shouldBe 0
        ReadingLog.longestRun(listOf("2026-02-01", "2026-01-31", "2026-01-31", "2026-01-30", "2026-02-05").map(::day)) shouldBe 3
    }

    @Test
    fun `a year adds up what was read in it`() {
        val read = listOf(read(1, "2026-01-01", 40), read(1, "2026-01-02", 40), read(2, "2026-12-31", 40))
        val diary = listOf(entry("2025-12-31", 5.0), entry("2026-03-01", 4.0), entry("2026-04-01", 4.5))
        val year = ReadingLog.summary(2026, read, diary, emptyList())
        year.chapters shouldBe 3
        year.works shouldBe 2
        year.days shouldBe 3
        year.hours shouldBe 2
        year.bestStreak shouldBe 2
        year.months.first() shouldBe 2
        year.months.last() shouldBe 1
        year.favorite?.rating shouldBe 4.5
        year.entries shouldBe 2
    }

    @Test
    fun `this year is always there and future ones never`() {
        val today = LocalDate.parse("2026-12-22")
        ReadingLog.years(listOf(read(1, "2024-05-05")), listOf(entry("2027-01-01")), today) shouldBe listOf(2026, 2024)
    }

    @Test
    fun `challenges only count their month and stop at the goal`() {
        val month = YearMonth.of(2026, 12)
        val chapters = listOf(read(1, "2026-11-30"), read(1, "2026-12-01"), read(2, "2026-12-02")) + List(40) { read(3, "2026-12-03") }
        Challenge.CHAPTERS.progress(month, chapters, emptyList()) shouldBe 30
        Challenge.DAYS_IN_A_ROW.progress(month, chapters, emptyList()) shouldBe 3
        Challenge.NEW_WORKS.progress(month, chapters, emptyList()) shouldBe 2
        val diary = listOf(entry("2026-12-05", review = "Bien"), entry("2026-12-06"), entry("2026-11-06", review = "Antes"))
        Challenge.DIARY.progress(month, chapters, diary) shouldBe 2
        Challenge.REVIEWS.progress(month, chapters, diary) shouldBe 1
    }

    @Test
    fun `going back to a chapter does not take it out of its month`() {
        val again = ReadChapter(1, day("2026-12-29"), 60_000, firstDay = day("2026-11-10"))
        val year = ReadingLog.summary(2026, listOf(again), emptyList(), emptyList())
        year.chapters shouldBe 1
        year.days shouldBe 2
        year.months[10] shouldBe 1
        year.months[11] shouldBe 0
        val today = LocalDate.parse("2026-12-30")
        ReadingLog.years(listOf(again.copy(firstDay = day("2025-03-01"))), emptyList(), today) shouldBe listOf(2026, 2025)
        // Reading again counts as reading, but the work is not new.
        Challenge.CHAPTERS.progress(YearMonth.of(2026, 11), listOf(again), emptyList()) shouldBe 1
        Challenge.CHAPTERS.progress(YearMonth.of(2026, 12), listOf(again), emptyList()) shouldBe 1
        Challenge.NEW_WORKS.progress(YearMonth.of(2026, 12), listOf(again), emptyList()) shouldBe 0
    }

    @Test
    fun `seals keep what the history has forgotten`() {
        val profile = MokuProfile(chaptersRead = 120, bestStreak = 8)
        Achievement.HUNDRED.progress(profile, emptyList(), 3) shouldBe 100
        Achievement.WEEK.progress(profile, emptyList(), 3) shouldBe 7
        Achievement.MONTH.progress(profile, emptyList(), 3) shouldBe 8
        Achievement.FIRST_ENTRY.progress(profile, emptyList(), 3) shouldBe 0
    }

    @Test
    fun `a restored history brings its streak back`() {
        val restored = listOf(100L, 99L, 98L, 90L, 89L).map { ReadChapter(1, it, 0) }
        val caughtUp = MokuStore.caughtUp(MokuProfile(), restored, 101)
        caughtUp.streak shouldBe 3
        caughtUp.lastReadDay shouldBe 100
        caughtUp.chaptersRead shouldBe 5
        // Nothing that was already counted is lost.
        val own = MokuProfile(streak = 40, bestStreak = 60, lastReadDay = 101, chaptersRead = 900)
        MokuStore.caughtUp(own, restored, 101) shouldBe own
    }

    @Test
    fun `the number of the streak agrees with its days`() {
        // The day before the streak is only in the history: it counts too.
        val history = listOf(ReadChapter(1, 98, 0))
        val caughtUp = MokuStore.caughtUp(MokuProfile(streak = 3, bestStreak = 3, lastReadDay = 101), history, 101)
        caughtUp.streak shouldBe 4
        caughtUp.bestStreak shouldBe 4
        caughtUp.daysRead(history).runUntil(101) shouldBe caughtUp.currentStreak(101)
        // Until the day is over there is still time to keep it, and then it is gone.
        caughtUp.daysRead(history).runUntil(102) shouldBe 4
        caughtUp.daysRead(history).runUntil(103) shouldBe 0
        // Going back to a chapter keeps the day it was first read on.
        val again = listOf(ReadChapter(1, 101, 0, firstDay = 100))
        MokuStore.caughtUp(MokuProfile(), again, 101).streak shouldBe 2
    }

    @Test
    fun `chapters taken out of the history stay out after joining with the account`() {
        fun merged(local: Int, remote: Int?, first: Boolean = false, remoteWins: Boolean = false, lowered: Boolean = false) =
            SocialRepository.mergedCount(local, remote, first, remoteWins, lowered)
        merged(80, 100, lowered = true) shouldBe 80
        merged(0, 100, remoteWins = true, lowered = true) shouldBe 0
        // The other device learns it from the account.
        merged(100, 80, remoteWins = true) shouldBe 80
        // Nothing was erased: the larger one.
        merged(80, 100) shouldBe 100
        merged(50, 10, first = true, remoteWins = true) shouldBe 50
        merged(7, null, lowered = true) shouldBe 7
    }
}
