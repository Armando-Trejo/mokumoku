package app.mokumoku.data

import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.model.History
import java.util.Date

/**
 * A source can stop listing a chapter: it changed its address, a group took it down, or the reader chose other
 * languages. Deleting it takes its history with it, and a title that was only being read disappears from the app.
 * So what the reader left on a chapter moves to the one that took its place or, without one, the chapter stays.
 */
object OwnChapters {

    /** What the reader left on the chapter with [from] as its id, on its way to [to]. */
    data class Move(
        val from: Long,
        val to: Chapter,
        val read: Boolean,
        val bookmark: Boolean,
        val lastPageRead: Long,
        val readAt: Date?,
        val readDuration: Long,
    )

    data class Plan(val kept: List<Chapter>, val moves: List<Move>)

    fun isOwn(chapter: Chapter, history: History?): Boolean =
        chapter.read || chapter.bookmark || chapter.lastPageRead > 0 || history.wasRead()

    /**
     * @param missing the saved chapters that the source no longer lists.
     * @param listed the ones it does, saved or about to be, with their numbers recognized.
     * @param history of the title, by chapter.
     */
    fun plan(missing: List<Chapter>, listed: List<Chapter>, history: Map<Long, History>): Plan {
        val byNumber = listed.filter { it.isRecognizedNumber }.groupBy { it.chapterNumber }
        val kept = mutableListOf<Chapter>()
        val moves = mutableListOf<Move>()

        missing.forEach { chapter ->
            val trace = history[chapter.id]
            if (!isOwn(chapter, trace)) return@forEach

            val same = if (chapter.isRecognizedNumber) byNumber[chapter.chapterNumber].orEmpty() else emptyList()
            val heir = same.firstOrNull { it.scanlator == chapter.scanlator } ?: same.firstOrNull()
            if (heir == null) {
                kept += chapter
                return@forEach
            }
            moves += Move(
                from = chapter.id,
                to = heir,
                read = chapter.read || heir.read,
                bookmark = chapter.bookmark || heir.bookmark,
                lastPageRead = maxOf(chapter.lastPageRead, heir.lastPageRead),
                // Erased history keeps its row with a date of zero: it is not brought back.
                readAt = trace?.takeIf { it.wasRead() }?.readAt,
                readDuration = trace?.readDuration ?: 0L,
            )
        }

        // Several chapters can end in the same one (two groups that left): it gets the furthest and the latest.
        val merged = moves.groupBy { it.to.url }.values.map { group ->
            group.reduce { a, b ->
                a.copy(
                    read = a.read || b.read,
                    bookmark = a.bookmark || b.bookmark,
                    lastPageRead = maxOf(a.lastPageRead, b.lastPageRead),
                    readAt = listOfNotNull(a.readAt, b.readAt).maxOrNull(),
                    readDuration = a.readDuration + b.readDuration,
                )
            }
        }
        return Plan(kept, merged)
    }

    private fun History?.wasRead() = (this?.readAt?.time ?: 0L) > 0L
}
