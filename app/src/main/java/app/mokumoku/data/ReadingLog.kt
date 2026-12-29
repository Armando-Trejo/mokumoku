package app.mokumoku.data

import androidx.compose.runtime.Immutable
import tachiyomi.data.DatabaseHandler
import tachiyomi.domain.manga.interactor.GetManga
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** A chapter that was read to the end, on its epoch day. */
data class ReadChapter(
    val mangaId: Long,
    /** The last time. */
    val day: Long,
    /** How long it took. */
    val millis: Long,
    /** Going back to a chapter does not take it out of the day it was read on. */
    val firstDay: Long = day,
    /** The moment of the last time. */
    val readAt: Long = 0,
) {
    val days get() = listOf(firstDay, day)

    /** Where it counts in [year]: once, and the first time if it was that year. */
    fun dayIn(year: Int) = if (ReadingLog.yearOf(firstDay) == year) firstDay else day
}

/**
 * What was read and when. It comes from the reading history, so what is erased there or read in
 * incognito is not here either.
 */
class ReadingLog(
    private val handler: DatabaseHandler,
    private val getManga: GetManga,
    private val canonical: CanonicalResolver,
    private val same: SameWorks,
    private val firstReads: FirstReads,
) {
    suspend fun chapters(): List<ReadChapter> {
        val zone = ZoneId.systemDefault()
        fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()
        val first = firstReads.all()
        return handler.awaitList {
            historyQueries.getFinishedChapters { mangaId, chapterId, lastRead, millis ->
                val readAt = lastRead?.time ?: 0
                ReadChapter(mangaId, dayOf(readAt), millis, dayOf(minOf(first[chapterId] ?: readAt, readAt)), readAt)
            }
        }
    }

    /** The same, with one id for each work even if it was read from several sources. */
    suspend fun byWork(): List<ReadChapter> {
        val read = chapters()
        val one = same.together(read.map { it.mangaId }.distinct()) { it }.flatMap { ids -> ids.map { it to ids.first() } }.toMap()
        return read.map { it.copy(mangaId = one[it.mangaId] ?: it.mangaId) }
    }

    suspend fun year(year: Int, chapters: List<ReadChapter>, diary: List<DiaryEntry>): YearInManga {
        val read = chapters.filter { chapter -> chapter.days.any { yearOf(it) == year } }
        val top = read.groupingBy { it.mangaId }.eachCount().entries.sortedByDescending { it.value }.take(TOP)
            .mapNotNull { (id, count) ->
                getManga.await(id)?.let { TopWork(it.toWorkRef(canonical.peek(it)), count) }
            }
        return summary(year, read, diary, top)
    }

    companion object {
        const val TOP = 4

        fun yearOf(day: Long) = LocalDate.ofEpochDay(day).year

        fun years(chapters: List<ReadChapter>, diary: List<DiaryEntry>, today: LocalDate = LocalDate.now()): List<Int> =
            (chapters.flatMap { it.days }.map(::yearOf) + diary.map { yearOf(it.day) } + today.year)
                .filter { it <= today.year }.distinct().sortedDescending()

        fun summary(year: Int, read: List<ReadChapter>, diary: List<DiaryEntry>, top: List<TopWork>): YearInManga {
            val entries = diary.filter { yearOf(it.day) == year }
            val days = read.flatMap { it.days }.filter { yearOf(it) == year }
            return YearInManga(
                year = year,
                chapters = read.size,
                works = read.distinctBy { it.mangaId }.size,
                days = days.distinct().size,
                hours = TimeUnit.MILLISECONDS.toHours(read.sumOf { it.millis }).toInt(),
                bestStreak = longestRun(days),
                months = (1..12).map { month -> read.count { LocalDate.ofEpochDay(it.dayIn(year)).monthValue == month } },
                top = top,
                favorite = entries.filter { it.rating > 0 }.maxWithOrNull(compareBy({ it.rating }, { it.day })),
                entries = entries.size,
            )
        }

        fun longestRun(days: Collection<Long>): Int {
            var best = 0
            var run = 0
            var previous = Long.MIN_VALUE
            days.distinct().sorted().forEach { day ->
                run = if (day == previous + 1) run + 1 else 1
                best = maxOf(best, run)
                previous = day
            }
            return best
        }
    }
}

@Immutable
data class TopWork(val work: WorkRef, val chapters: Int)

@Immutable
data class YearInManga(
    val year: Int,
    val chapters: Int,
    val works: Int,
    val days: Int,
    val hours: Int,
    val bestStreak: Int,
    /** Chapters of each month, January first. */
    val months: List<Int>,
    val top: List<TopWork>,
    val favorite: DiaryEntry?,
    val entries: Int,
) {
    val isEmpty get() = chapters == 0 && entries == 0
}

/** What a challenge counts. The number to reach is in [Challenge.goal]. */
enum class Challenge(val goal: Int) {
    CHAPTERS(30),
    DAYS_IN_A_ROW(7),
    NEW_WORKS(3),
    DIARY(4),
    REVIEWS(2),
    ;

    /** They start again each month, and are counted from what is already on the device. */
    fun progress(month: YearMonth, chapters: List<ReadChapter>, diary: List<DiaryEntry>): Int {
        val days = month.atDay(1).toEpochDay()..month.atEndOfMonth().toEpochDay()
        val read = chapters.filter { chapter -> chapter.days.any { it in days } }
        val entries = diary.filter { it.day in days }
        return when (this) {
            CHAPTERS -> read.size
            DAYS_IN_A_ROW -> ReadingLog.longestRun(read.flatMap { it.days }.filter { it in days })
            NEW_WORKS -> {
                val before = chapters.filter { it.firstDay < days.first }.mapTo(HashSet()) { it.mangaId }
                read.map { it.mangaId }.distinct().count { it !in before }
            }
            DIARY -> entries.size
            REVIEWS -> entries.count { it.review.isNotBlank() }
        }.coerceAtMost(goal)
    }
}

/** Seals that are kept forever. */
enum class Achievement(val seal: String, val goal: Int, private val count: (MokuProfile, List<DiaryEntry>, Int) -> Int) {
    FIRST_CHAPTER("一", 1, { profile, _, read -> maxOf(profile.chaptersRead, read) }),
    HUNDRED("百", 100, { profile, _, read -> maxOf(profile.chaptersRead, read) }),
    THOUSAND("千", 1000, { profile, _, read -> maxOf(profile.chaptersRead, read) }),
    WEEK("週", 7, { profile, _, _ -> profile.bestStreak }),
    MONTH("月", 30, { profile, _, _ -> profile.bestStreak }),
    SEASON("季", 100, { profile, _, _ -> profile.bestStreak }),
    FIRST_ENTRY("記", 1, { _, diary, _ -> diary.size }),
    TEN_REVIEWS("評", 10, { _, diary, _ -> diary.count { it.review.isNotBlank() } }),
    FIFTY_ENTRIES("巻", 50, { _, diary, _ -> diary.size }),
    ;

    fun progress(profile: MokuProfile, diary: List<DiaryEntry>, read: Int) = count(profile, diary, read).coerceAtMost(goal)
}
