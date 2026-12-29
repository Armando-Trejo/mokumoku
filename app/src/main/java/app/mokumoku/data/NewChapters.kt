package app.mokumoku.data

import android.content.Context
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.library.service.LibraryPreferences.Companion.DEVICE_ONLY_ON_WIFI
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import java.time.LocalDate

/** How new chapters are looked for. */
enum class ChapterNotices { OFF, WIFI, ANY }

class NewChapters(
    preferenceStore: PreferenceStore,
    private val library: LibraryPreferences,
    private val log: ReadingLog,
    private val getManga: GetManga,
) {
    /** Works with chapters that arrived since they were last opened. */
    private val works: Preference<Set<String>> = preferenceStore.getStringSet("moku_new_chapters", emptySet())
    val worksFlow: Flow<Set<Long>> = works.changes().map { all -> all.mapNotNull { it.toLongOrNull() }.toSet() }

    fun add(ids: List<Long>) {
        works.getAndSet { all -> all + ids.map { it.toString() } }
    }

    fun forget(id: Long) {
        if (id.toString() in works.get()) works.getAndSet { it - id.toString() }
    }

    /** What is new stays marked until it is read. Someone far behind only needs to see it once. */
    fun seen(id: Long, chapters: List<Chapter>, finished: Long? = null) {
        if (ahead(chapters, finished) !in 1..ALMOST_UP_TO_DATE) forget(id)
    }

    /** Works whose new chapters are not wanted. */
    private val muted: Preference<Set<String>> = preferenceStore.getStringSet("moku_muted_works", emptySet())
    val mutedFlow: Flow<Set<Long>> = muted.changes().map { all -> all.mapNotNull { it.toLongOrNull() }.toSet() }

    fun isMuted(id: Long) = id.toString() in muted.get()

    fun setMuted(id: Long, value: Boolean) {
        muted.getAndSet { if (value) it + id.toString() else it - id.toString() }
        if (value) forget(id)
    }

    /** Works being read that were never saved, and when they were read last. [saved] are the titles already in the library. */
    suspend fun followed(saved: Set<String>): List<Pair<Manga, Long>> {
        val titles = saved.mapTo(HashSet()) { it.lowercase() }
        val chapters = log.chapters()
        val lastRead = chapters.groupingBy { it.mangaId }.fold(0L) { last, chapter -> maxOf(last, chapter.readAt) }
        return beingRead(chapters, LocalDate.now().toEpochDay())
            .mapNotNull { getManga.await(it) }
            .filter { !it.favorite && !isMuted(it.id) && titles.add(it.title.lowercase()) }
            .take(MAX_FOLLOWED)
            .map { it to (lastRead[it.id] ?: 0) }
    }

    /** When a search reached its end. One that the system cut halfway does not count. */
    val checkedAt: Preference<Long> = preferenceStore.getLong("moku_chapters_checked_at", 0)

    /** Many phones do not let anything work while the app is closed: then it is looked for on opening it. */
    val isLate: Boolean
        get() = notices != ChapterNotices.OFF && System.currentTimeMillis() - checkedAt.get() > LATE

    /** The search was programmed with the rules of another version. */
    private val programmed: Preference<Int> = preferenceStore.getInt("moku_chapters_programmed", 0)

    fun shouldProgram(): Boolean = (programmed.get() < PROGRAM).also { if (it) programmed.set(PROGRAM) }

    val notices: ChapterNotices
        get() = when {
            library.autoUpdateInterval.get() == 0 -> ChapterNotices.OFF
            DEVICE_ONLY_ON_WIFI in library.autoUpdateDeviceRestrictions.get() -> ChapterNotices.WIFI
            else -> ChapterNotices.ANY
        }

    fun setNotices(context: Context, value: ChapterNotices) {
        library.autoUpdateInterval.set(if (value == ChapterNotices.OFF) 0 else HOURS)
        if (value != ChapterNotices.OFF) {
            library.autoUpdateDeviceRestrictions.getAndSet {
                if (value == ChapterNotices.WIFI) it + DEVICE_ONLY_ON_WIFI else it - DEVICE_ONLY_ON_WIFI
            }
        }
        LibraryUpdateJob.setupTask(context)
    }

    companion object {
        private const val HOURS = 12
        private const val LATE = 6 * 3_600_000L

        /** Goes up when what is asked to the system changes, see [LibraryUpdateJob.setupTask]. */
        private const val PROGRAM = 1
        private const val MAX_FOLLOWED = 30
        private const val A_FEW = 3
        private const val ALMOST_UP_TO_DATE = 5
        private const val RECENT_DAYS = 90
        private const val TRIED_DAYS = 30
        private const val MOBILE_FIRST = 15
        private const val MOBILE_TURN = 15

        /**
         * Works with some chapter finished lately. Who follows a work up to date may only have opened its last chapter here,
         * so one is enough for a while. The last one read goes first.
         */
        fun beingRead(chapters: List<ReadChapter>, today: Long): List<Long> =
            chapters.groupBy { it.mangaId }
                .mapValues { (_, read) -> read.size to read.maxOf { it.day } }
                .filterValues { (count, last) -> last >= today - if (count >= A_FEW) RECENT_DAYS else TRIED_DAYS }
                .entries.sortedByDescending { it.value.second }.map { it.key }

        /** What is looked at with mobile data: the first [works], and some of the rest that change with each [turn]. */
        fun <T> forMobile(works: List<T>, turn: Long): List<T> {
            val rest = works.drop(MOBILE_FIRST)
            if (rest.size <= MOBILE_TURN) return works
            val start = (turn * MOBILE_TURN % rest.size).toInt()
            return works.take(MOBILE_FIRST) + (rest + rest).subList(start, start + MOBILE_TURN)
        }

        /** How much there is to read after the last chapter read. The old ones that were skipped do not count. */
        fun ahead(chapters: List<Chapter>, finished: Long? = null): Int {
            val (read, unread) = chapters.partition { it.read || it.id == finished }
            val last = read.maxOfOrNull { it.chapterNumber } ?: return unread.size
            return unread.map { it.chapterNumber }.filter { it > last }.distinct().size
        }

        /**
         * What deserves a notice. Not the first list of a work that had none yet, nor another
         * version of a chapter that was already there.
         */
        fun unseen(known: Set<Double>, arrived: List<Chapter>): List<Chapter> =
            if (known.isEmpty()) emptyList() else arrived.filter { it.chapterNumber < 0 || it.chapterNumber !in known }
    }
}
