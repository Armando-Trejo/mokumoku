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

/** How new chapters of the saved works are looked for. */
enum class ChapterNotices { OFF, WIFI, ANY }

class NewChapters(preferenceStore: PreferenceStore, private val library: LibraryPreferences) {
    /** Works with chapters that arrived since they were last opened. */
    private val works: Preference<Set<String>> = preferenceStore.getStringSet("moku_new_chapters", emptySet())
    val worksFlow: Flow<Set<Long>> = works.changes().map { all -> all.mapNotNull { it.toLongOrNull() }.toSet() }

    fun add(ids: List<Long>) {
        works.getAndSet { all -> all + ids.map { it.toString() } }
    }

    fun forget(id: Long) {
        if (id.toString() in works.get()) works.getAndSet { it - id.toString() }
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

        /**
         * What deserves a notice. Not the first list of a work that had none yet, nor another
         * version of a chapter that was already there.
         */
        fun unseen(known: Set<Double>, arrived: List<Chapter>): List<Chapter> =
            if (known.isEmpty()) emptyList() else arrived.filter { it.chapterNumber < 0 || it.chapterNumber !in known }
    }
}
