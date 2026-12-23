package app.mokumoku.source

import app.mokumoku.data.Editions
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.WorkOpener
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import java.util.concurrent.ConcurrentHashMap

/**
 * The webtoons that the sources of the reader have in their language. MangaDex has few in Spanish, and a source does
 * not say which of its works are strips: they are told apart by its filters, their genres and the list inside the app.
 */
class SourceShelf(
    private val finder: EditionFinder,
    private val titles: TitleIndex,
    private val opener: WorkOpener,
    private val extensions: ExtensionManager,
) {
    private val seen = HashSet<String>()
    private val finished = HashSet<Long>()

    /** Those that already showed that what they answer are strips. */
    private val trusted: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** Asks every source for its page [page]. Each answer arrives on its own. Returns whether there may be more. */
    suspend fun page(page: Int, format: WorkFormat, onFound: suspend (List<Manga>) -> Unit): Boolean {
        val places = finder.places().filter { !it.isLastResort && it.source.id !in finished }.take(MAX_SOURCES)
        val gate = Semaphore(AT_ONCE)
        val turn = Mutex()
        val coverless = ArrayList<Pair<Long, List<SManga>>>()
        coroutineScope {
            places.forEach { place ->
                launch {
                    val found = gate.withPermit { ask(place.source, page, format) }
                    turn.withLock {
                        if (found == null || !found.second) finished += place.source.id
                        val fresh = found?.first.orEmpty().filter { seen.add(it.key) }.map { it.work }
                        val (dressed, bare) = fresh.partition { !it.thumbnail_url.isNullOrBlank() }
                        if (dressed.isNotEmpty()) onFound(opener.save(dressed, place.source.id))
                        if (bare.isNotEmpty()) coverless += place.source.id to bare
                    }
                }
            }
        }
        coverless.forEach { (source, works) -> onFound(opener.save(works, source)) }
        return places.any { it.source.id !in finished }
    }

    private class Found(val work: SManga, val key: String)

    private suspend fun ask(source: Source, page: Int, format: WorkFormat): Pair<List<Found>, Boolean>? = try {
        withTimeoutOrNull(PATIENCE) {
            val filters = StripFilters.choose(source.getFilterList(), format)
            val answer = if (filters != null) source.getSearchManga(page, "", filters) else source.getPopularManga(page)
            withoutLogos(answer.mangas)
            choose(source, answer.mangas, filters != null, format) to answer.hasNextPage
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // Extensions are other people's code: whatever breaks in one stays in it.
        logcat(LogPriority.INFO, e) { "A source has no shelf" }
        null
    }

    private suspend fun choose(source: Source, works: List<SManga>, isFiltered: Boolean, format: WorkFormat): List<Found> {
        val names = titles.names()
        val strips = titles.having(listOfNotNull(format.tagName), null, format.origins.joinToString("") { it.take(1) })
            .mapTo(HashSet()) { it.mangaDexId }
        val known = works.associateWith { work -> Editions.foldedNames(work.title).firstNotNullOfOrNull(names.byName) }
        val right = known.values.count { it != null && it.mangaDexId in strips }
        val wrong = known.values.count { it != null && it.mangaDexId !in strips }
        val isAdult = extensions.installedExtensionsFlow.value.any { it.isNsfw && it.sources.any { own -> own.id == source.id } }
        // A source that ignored the filter shows it: what is known of its answer is something else, or nothing.
        val isProven = right >= wrong * 2 && right >= if (isFiltered) 1 else MIN_KNOWN
        if (isProven) trusted += source.id
        val isTrusted = !isAdult && source.id in trusted && right >= wrong
        return works.mapNotNull { work ->
            val match = known[work]
            val isWanted = when {
                match != null -> !match.isMature && match.mangaDexId in strips
                isAdult -> false
                else -> isTrusted || StripFilters.isNamed(work.genre.orEmpty(), format)
            }
            if (isWanted) Found(work, match?.mangaDexId ?: Editions.fold(work.title)) else null
        }
    }

    private companion object {
        const val MAX_SOURCES = 30
        const val AT_ONCE = 8
        const val MIN_KNOWN = 4
        const val PATIENCE = 12_000L
    }
}

/** Some sources answer with their own logo until the real cover loads: one image for many works is no cover. */
internal fun withoutLogos(works: List<SManga>) {
    val logos = works.groupingBy { it.thumbnail_url }.eachCount().filterValues { it >= SHARED_BY }.keys
    works.forEach { if (it.thumbnail_url in logos) it.thumbnail_url = null }
}

private const val SHARED_BY = 3

/** Finds, among the filters of a source, the one that leaves only the strips. */
object StripFilters {
    private fun words(format: WorkFormat) = when (format) {
        WorkFormat.MANHUA -> listOf("manhua")
        WorkFormat.MANHWA -> listOf("manhwa")
        else -> listOf("webtoon", "manhwa", "long strip", "tira vertical")
    }

    fun isNamed(text: String, format: WorkFormat) = words(format).any { text.contains(it, ignoreCase = true) }

    /** [filters] with the right one on, or null when the source has none. */
    fun choose(filters: FilterList, format: WorkFormat): FilterList? {
        for (word in words(format)) {
            for (filter in filters) if (turnOn(filter, word)) return filters
        }
        return null
    }

    private fun turnOn(filter: Filter<*>, word: String): Boolean = when (filter) {
        is Filter.Select<*> -> {
            val index = filter.values.indexOfFirst { it.toString().contains(word, ignoreCase = true) }
            if (index >= 0) filter.state = index
            index >= 0
        }
        is Filter.Group<*> -> filter.state.any { it is Filter<*> && turnOn(it, word) }
        is Filter.CheckBox -> filter.name.contains(word, ignoreCase = true).also { if (it) filter.state = true }
        is Filter.TriState -> filter.name.contains(word, ignoreCase = true).also { if (it) filter.state = Filter.TriState.STATE_INCLUDE }
        else -> false
    }
}
