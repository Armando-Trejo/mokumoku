package app.mokumoku.data

import android.util.LruCache
import app.mokumoku.core.MokuPreferences
import app.mokumoku.source.MokuMemo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga

/**
 * A work that is read from several sources is still one: it is listed once, and goes on where it was left.
 * On the phone each source has its own copy of it, with its own chapters.
 */
class SameWorks(
    private val getManga: GetManga,
    private val getHistory: GetHistory,
    private val getChapters: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
    private val canonical: CanonicalResolver,
    private val titles: TitleIndex,
    private val preferences: MokuPreferences,
) {
    /** What tells a work from the others: its numbers in the catalogues, its names and its author. */
    class Mark(val ids: Set<String>, val names: Set<String>, val author: String?)

    private class Copy(val manga: Manga, val names: Set<String>)

    private val copies = LruCache<Long, Copy>(1000)

    /** [items] put together by work, in the order in which each one appears first. */
    suspend fun <T> together(items: List<T>, id: (T) -> Long): List<List<T>> = withContext(Dispatchers.IO) {
        if (items.size < 2) items.map(::listOf) else group(items.map { it to mark(id(it)) })
    }

    /** The copies of a work that left something in the history, and [mangaId] itself. */
    suspend fun of(mangaId: Long): Set<Long> {
        val read = getHistory.subscribe("", null, null, null).first().map { it.mangaId }.distinct()
        return together(listOf(mangaId) + (read - mangaId)) { it }.first().toSet()
    }

    /**
     * What was read of this work in another source since the last time that it was read in this one is read here too.
     * Returns whether there was any.
     */
    suspend fun follow(manga: Manga): Boolean = withContext(Dispatchers.IO) {
        val others = of(manga.id) - manga.id
        if (others.isEmpty()) return@withContext false
        val here = getChapters.await(manga.id)
        if (here.isEmpty()) return@withContext false
        val there = others.flatMap { id ->
            val times = getHistory.await(id).associate { it.chapterId to (it.readAt?.time ?: 0) }
            getChapters.await(id).filter { it.read }.map { it.chapterNumber to (times[it.id] ?: 0) }
        }
        val readAt = getHistory.await(manga.id).maxOfOrNull { it.readAt?.time ?: 0 } ?: 0
        val updates = readThere(here, there, readAt, preferences.followedAt(manga.id)).map { ChapterUpdate(id = it.id, read = true) }
        if (updates.isNotEmpty()) updateChapter.awaitAll(updates)
        preferences.rememberFollowed(manga.id)
        updates.isNotEmpty()
    }

    private suspend fun mark(id: Long): Mark {
        val copy = copies.get(id) ?: getManga.await(id)?.let { manga ->
            Copy(manga, names(manga)).also { copies.put(id, it) }
        } ?: return Mark(emptySet(), setOf("#$id"), null)
        val memo = MokuMemo.from(copy.manga.memo)
        val ids = setOfNotNull(memo.anilistId?.let { "al-$it" }, memo.mangaDexId?.let { "md-$it" }, canonical.peek(copy.manga))
        return Mark(ids.filterTo(HashSet()) { !it.startsWith("t-") }, copy.names, copy.manga.ogAuthor)
    }

    /** A work in colour or by fans is another one, even with the same name. */
    private suspend fun names(manga: Manga): Set<String> {
        val variant = Editions.variant(manga.ogTitle).sorted().joinToString("+", postfix = ":")
        val names = Editions.foldedNames(manga.ogTitle).filter { it.isNotEmpty() }
        val known = names.firstNotNullOfOrNull(titles.names().byName)?.let { "=" + it.mangaDexId }
        return (names + listOfNotNull(known)).mapTo(HashSet()) { variant + it }
    }

    companion object {
        /**
         * Those of [here] that were read [there], where each number has its time. It is only what was read since it was last
         * looked at, or what has arrived here after that: a chapter that the reader marks as unread stays so.
         */
        fun readThere(here: List<Chapter>, there: List<Pair<Double, Long>>, readAt: Long, followedAt: Long): List<Chapter> {
            val isNew = readAt == 0L && followedAt == 0L && here.none { it.read }
            val since = if (followedAt > 0) followedAt else readAt
            val times = there.filter { it.first >= 0 }.groupBy({ it.first }, { it.second }).mapValues { (_, times) -> times.max() }
            return here.filter { chapter ->
                val time = times[chapter.chapterNumber]
                !chapter.read && time != null &&
                    (isNew || time > since || (followedAt > 0 && chapter.dateFetch > followedAt))
            }
        }

        fun <T> group(items: List<Pair<T, Mark>>): List<List<T>> {
            class Group {
                val items = mutableListOf<T>()
                val marks = mutableListOf<Mark>()
                fun takes(mark: Mark) = marks.none { areApart(it, mark) } && marks.any { isSame(it, mark) }
            }

            val groups = mutableListOf<Group>()
            val byKey = HashMap<String, MutableSet<Group>>()
            items.forEach { (item, mark) ->
                val keys = mark.ids + mark.names
                val group = keys.asSequence().flatMap { byKey[it].orEmpty() }.firstOrNull { it.takes(mark) }
                    ?: Group().also(groups::add)
                group.items += item
                group.marks += mark
                keys.forEach { byKey.getOrPut(it) { LinkedHashSet() } += group }
            }
            return groups.map { it.items }
        }

        private fun isSame(one: Mark, other: Mark) = one.ids.any { it in other.ids } ||
            (one.names.any { it in other.names } && Editions.mayBeSameAuthor(one.author, other.author))

        /** Two works with the same name have different numbers in the same catalogue. */
        private fun areApart(one: Mark, other: Mark) = one.ids.none { it in other.ids } &&
            one.ids.any { id -> other.ids.any { it.substringBefore('-') == id.substringBefore('-') } }
    }
}
