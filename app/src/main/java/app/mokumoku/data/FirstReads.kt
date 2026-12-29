package app.mokumoku.data

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.getAndSet

/** When each chapter was read for the first time: the history only keeps the last one. */
class FirstReads(private val saved: Preference<Set<String>>) {
    private data class Read(val mangaId: Long, val chapterId: Long, val millis: Long)

    /** The moment of each chapter that was read more than once. */
    fun all(): Map<Long, Long> = saved.get().mapNotNull(::parse).associate { it.chapterId to it.millis }

    /** The first one stays: what comes later is a reread. */
    fun keep(mangaId: Long, chapterId: Long, millis: Long) {
        if (millis <= 0 || chapterId in all()) return
        saved.getAndSet { it + "$mangaId:$chapterId:$millis" }
    }

    fun forget(mangaIds: Collection<Long>) {
        saved.getAndSet { all -> all.filterNot { parse(it)?.mangaId in mangaIds }.toSet() }
    }

    fun forgetAll() = saved.delete()

    private fun parse(line: String): Read? {
        val (manga, chapter, millis) = line.split(':').map { it.toLongOrNull() ?: return null }.takeIf { it.size == 3 } ?: return null
        return Read(manga, chapter, millis)
    }
}
