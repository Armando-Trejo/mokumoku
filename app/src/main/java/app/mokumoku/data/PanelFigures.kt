package app.mokumoku.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What one account sent about its use. [days] goes from the epoch day to the chapters finished on it. */
@Immutable
data class PersonUse(
    val uid: String,
    val joinedAt: Long,
    val joinedDay: Long,
    val version: String,
    val days: Map<Long, Int>,
    val lastDay: Long,
)

@Immutable
data class ReadTitle(val id: String, val title: String, val coverUrl: String?, val readers: Int)

@Immutable
data class Newcomer(val uid: String, val name: String, val joinedDay: Long, val lastDay: Long)

/** A figure of a day, or of the week that starts on it. */
@Immutable
data class DayFigure(val day: Long, val value: Int)

/** A figure of a version of the app. */
@Immutable
data class VersionFigure(val version: String, val value: Int)

/** Null is what could not be loaded. */
@Immutable
data class PanelFigures(
    val loadedAt: Long,
    val today: Long,
    val accounts: Int? = null,
    val pendingReports: Int? = null,
    val suspended: Int? = null,
    val posts: Int? = null,
    val comments: Int? = null,
    val reviews: Int? = null,
    val lists: Int? = null,
    val groups: Int? = null,
    /** Only of the accounts that already have a version that sends it. */
    val use: List<PersonUse>? = null,
    val titles: List<ReadTitle>? = null,
    val downloads: List<VersionFigure>? = null,
    /** In the last week. Null until there is a figure of a week ago to compare with. */
    val newDownloads: Int? = null,
    val newcomers: List<Newcomer> = emptyList(),
)

@Immutable
data class PanelState(val figures: PanelFigures? = null, val isLoading: Boolean = false, val hasFailed: Boolean = false)

/** The sums of the panel. */
object PanelMath {
    private const val CHART_DAYS = 30

    /** What the installers for a single kind of processor have in their name. */
    private val PROCESSORS = listOf("arm64", "armeabi", "x86")
    private const val WEEKS = 8
    private const val FEWEST_WEEKS = 4

    /** How many accounts opened the app on any of these days. */
    fun active(use: List<PersonUse>, days: LongRange): Int = use.count { person -> person.days.keys.any { it in days } }

    fun peoplePerDay(use: List<PersonUse>, today: Long): List<DayFigure> =
        lastDays(today).map { day -> DayFigure(day, use.count { day in it.days }) }

    fun chaptersPerDay(use: List<PersonUse>, today: Long): List<DayFigure> =
        lastDays(today).map { day -> DayFigure(day, use.sumOf { it.days[day] ?: 0 }) }

    private fun lastDays(today: Long) = today - CHART_DAYS + 1..today

    /** The Monday of the week. */
    fun weekOf(day: Long): Long = day - Math.floorMod(day + 3, 7L)

    /** From the first account, between four and eight weeks. */
    fun newPerWeek(joined: List<Long>, today: Long): List<DayFigure> {
        val current = weekOf(today)
        val first = weekOf(joined.minOrNull() ?: today).coerceIn(current - 7L * (WEEKS - 1), current - 7L * (FEWEST_WEEKS - 1))
        val perWeek = joined.groupingBy { weekOf(it) }.eachCount()
        return (first..current step 7).map { DayFigure(it, perWeek[it] ?: 0) }
    }

    /** The newest first. */
    fun versions(use: List<PersonUse>): List<VersionFigure> = use.filter { it.version.isNotBlank() }
        .groupingBy { it.version }.eachCount()
        .map { (version, people) -> VersionFigure(version, people) }
        .sortedWith { one, other -> compareVersions(other.version, one.version) }

    /** 1.10.0 goes after 1.9.0. */
    fun compareVersions(one: String, other: String): Int {
        val first = numbers(one)
        val second = numbers(other)
        for (index in 0 until maxOf(first.size, second.size)) {
            val difference = (first.getOrNull(index) ?: 0).compareTo(second.getOrNull(index) ?: 0)
            if (difference != 0) return difference
        }
        return 0
    }

    private fun numbers(version: String) = version.split('.', '-').map { it.toIntOrNull() ?: 0 }

    /**
     * The published versions with the times that each one was downloaded from the page, the newest first. Updating from
     * the app does not count: it takes the installer of the phone's processor, and the page gives the one for all.
     */
    fun releasesIn(json: String): List<VersionFigure> = Json.parseToJsonElement(json).jsonArray.map { it.jsonObject }
        .filter { it["draft"]?.jsonPrimitive?.booleanOrNull != true }
        .mapNotNull { release ->
            val version = release.text("tag_name")?.removePrefix("v")?.ifBlank { null } ?: return@mapNotNull null
            val installers = release["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
                .filter { it.text("name").orEmpty().endsWith(".apk") }
                .associate { it.text("name").orEmpty() to (it["download_count"]?.jsonPrimitive?.intOrNull ?: 0) }
            // Every installer of every version was downloaded at least once, even those that no phone uses: not a person.
            val automatic = if (installers.size > 1) installers.values.min() else 0
            val fromPage = installers.filterKeys { name -> PROCESSORS.none { it in name } }.values.sum()
            VersionFigure(version, (fromPage - automatic).coerceAtLeast(0))
        }
        .sortedWith { one, other -> compareVersions(other.version, one.version) }

    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    /** The totals seen each day the panel was opened, "day:total,day:total", with today's and without the old ones. */
    fun remember(saved: String, today: Long, total: Int): String =
        (totals(saved).filterKeys { it in today - CHART_DAYS until today } + (today to total)).toSortedMap()
            .entries.joinToString(",") { "${it.key}:${it.value}" }

    /** Against the total of about a week ago, from six to eight days. */
    fun sinceLastWeek(saved: String, today: Long, total: Int): Int? = totals(saved)
        .filterKeys { today - it in 6L..8L }
        .minByOrNull { Math.abs(today - it.key - 7) }
        ?.let { (total - it.value).coerceAtLeast(0) }

    private fun totals(saved: String): Map<Long, Int> = saved.split(',').mapNotNull { entry ->
        val day = entry.substringBefore(':').toLongOrNull()
        val total = entry.substringAfter(':', "").toIntOrNull()
        if (day != null && total != null) day to total else null
    }.toMap()

    /** The top of an axis that is easy to read and whose half is a whole number: 2, 4, 6, 8, 10, 20, 40… */
    fun niceTop(highest: Int): Int = generateSequence(1L) { it * 10 }
        .firstNotNullOf { unit -> listOf(2L, 4L, 6L, 8L, 10L).map { it * unit }.firstOrNull { it >= highest } }
        .toInt()
}
