package app.mokumoku.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.domain.chapter.model.Chapter

/**
 * Where a work that was already read is being read again. Its chapters go on being read,
 * so nothing else in the app knows where that second reading was left.
 */
class Rereads(private val saved: Preference<Set<String>>) {

    data class Place(
        val mangaId: Long,
        val chapterId: Long,
        /** As it is written, which is how the same chapter is known in another source. */
        val label: String,
        val page: Int = 0,
        /** The chapters finished since it began. None: somebody only had a look. */
        val finished: Int = 0,
        /** Not any more once something unread of the same work was opened. */
        val isLast: Boolean = true,
    ) {
        internal fun write() = listOf(mangaId, chapterId, label, page, finished, isLast).joinToString("|")
    }

    /** By work, without the page: it only changes from one chapter to the next. */
    val places: Flow<Map<Long, Place>> = saved.changes()
        .map { all -> all.mapNotNull(::read).associate { it.mangaId to it.copy(page = 0) } }
        .distinctUntilChanged()

    fun of(mangaId: Long): Place? = saved.get().firstNotNullOfOrNull { text -> read(text)?.takeIf { it.mangaId == mangaId } }

    fun changes(mangaId: Long): Flow<Place?> = saved.changes().map { of(mangaId) }.distinctUntilChanged()

    /** The page where that chapter was left, null when it is not the one that was being read again. */
    fun pageOf(mangaId: Long, chapterId: Long, number: Double): Int? =
        of(mangaId)?.takeIf { it.chapterId == chapterId || it.isSame(number) }?.page

    /** A chapter that was already read is open on [page]. */
    fun opened(mangaId: Long, chapterId: Long, number: Double, page: Int) =
        put(Place(mangaId, chapterId, chapterLabel(number), page, of(mangaId)?.finished ?: 0))

    /** One of them was finished, and the reading goes on in [chapterId]. */
    fun advanced(mangaId: Long, chapterId: Long, number: Double) =
        put(Place(mangaId, chapterId, chapterLabel(number), finished = (of(mangaId)?.finished ?: 0) + 1))

    /** Something unread was opened: the other reading waits, unless it was only a look back. */
    fun pause(mangaId: Long) {
        val place = of(mangaId) ?: return
        if (place.finished == 0) {
            forget(listOf(mangaId))
        } else if (place.isLast) {
            put(place.copy(isLast = false))
        }
    }

    /** The work is opened from another source from now on. */
    fun carry(from: Long, to: Long) {
        if (from != to) of(from)?.let { put(it.copy(mangaId = to)) }
    }

    fun forget(mangaIds: Collection<Long>) {
        if (mangaIds.any { of(it) != null }) saved.getAndSet { all -> all.filterNot { read(it)?.mangaId in mangaIds }.toSet() }
    }

    fun forgetAll() = saved.delete()

    private fun put(place: Place) {
        if (of(place.mangaId) == place) return
        saved.getAndSet { all -> all.filterNot { read(it)?.mangaId == place.mangaId }.toSet() + place.write() }
    }

    companion object {
        /** Closer than this to what comes next, opening one again is only looking back. */
        const val APART = 3

        private fun Place.isSame(number: Double) = number >= 0 && label == chapterLabel(number)

        private fun read(text: String): Place? {
            val parts = text.split('|')
            if (parts.size != 6) return null
            return Place(
                mangaId = parts[0].toLongOrNull() ?: return null,
                chapterId = parts[1].toLongOrNull() ?: return null,
                label = parts[2],
                page = parts[3].toIntOrNull() ?: 0,
                finished = parts[4].toIntOrNull() ?: 0,
                isLast = parts[5].toBoolean(),
            )
        }

        /** The chapter of [chapters] where the work is being read again. [next] is the number of the one unread that follows. */
        fun chapterOf(place: Place?, chapters: List<Chapter>, next: Double?): Chapter? {
            if (place == null) return null
            val chapter = chapters.find { it.id == place.chapterId } ?: chapters.find { place.isSame(it.chapterNumber) }
            if (chapter == null || !chapter.read) return null
            if (next == null || chapter.chapterNumber > next) return chapter
            val between = chapters.filter { it.read && it.chapterNumber >= chapter.chapterNumber && it.chapterNumber < next }
            return chapter.takeIf { between.distinctBy { it.chapterNumber }.size >= APART }
        }
    }
}
