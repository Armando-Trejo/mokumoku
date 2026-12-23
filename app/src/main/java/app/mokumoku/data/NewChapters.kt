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

    /** Works whose new chapters are not wanted. */
    private val muted: Preference<Set<String>> = preferenceStore.getStringSet("moku_muted_works", emptySet())
    val mutedFlow: Flow<Set<Long>> = muted.changes().map { all -> all.mapNotNull { it.toLongOrNull() }.toSet() }

    fun isMuted(id: Long) = id.toString() in muted.get()

    fun setMuted(id: Long, value: Boolean) {
        muted.getAndSet { if (value) it + id.toString() else it - id.toString() }
        if (value) forget(id)
    }

    /** Works being read that were never saved. [saved] are the titles already in the library. */
    suspend fun followed(saved: Set<String>): List<Manga> {
        val titles = saved.mapTo(HashSet()) { it.lowercase() }
        return beingRead(log.chapters(), LocalDate.now().toEpochDay())
            .mapNotNull { getManga.await(it) }
            .filter { !it.favorite && !isMuted(it.id) && titles.add(it.title.lowercase()) }
            .take(MAX_FOLLOWED)
    }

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
        private const val MAX_FOLLOWED = 30
        const val MIN_CHAPTERS = 3
        private const val RECENT_DAYS = 90

        /** Works with a few chapters finished, lately. The last one read goes first. */
        fun beingRead(chapters: List<ReadChapter>, today: Long): List<Long> =
            chapters.groupBy { it.mangaId }
                .mapValues { (_, read) -> read.size to read.maxOf { it.day } }
                .filterValues { (count, last) -> count >= MIN_CHAPTERS && last >= today - RECENT_DAYS }
                .entries.sortedByDescending { it.value.second }.map { it.key }

        /**
         * What deserves a notice. Not the first list of a work that had none yet, nor another
         * version of a chapter that was already there.
         */
        fun unseen(known: Set<Double>, arrived: List<Chapter>): List<Chapter> =
            if (known.isEmpty()) emptyList() else arrived.filter { it.chapterNumber < 0 || it.chapterNumber !in known }
    }
}
