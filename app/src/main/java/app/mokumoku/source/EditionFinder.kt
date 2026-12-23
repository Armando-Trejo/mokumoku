package app.mokumoku.source

import android.util.LruCache
import androidx.compose.runtime.Immutable
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.Coverage
import app.mokumoku.data.Edition
import app.mokumoku.data.Editions
import app.mokumoku.data.KnownWork
import app.mokumoku.data.MokuStore
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.TitleMatch
import app.mokumoku.data.mangaDexId
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import exh.source.MANGADEX_IDS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.manga.model.toDomainManga
import mihon.domain.migration.usecases.MigrateMangaUseCase
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.interactor.GetCustomMangaInfo
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.interactor.SetCustomMangaInfo
import tachiyomi.domain.manga.model.CustomMangaInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Asks the sources of the reader for the same work and finds out which one has it whole. */
class EditionFinder(
    private val sourceManager: SourceManager,
    private val preferences: MokuPreferences,
    private val titles: TitleIndex,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateFromRemote: UpdateMangaFromRemote,
    private val migrateManga: MigrateMangaUseCase,
    private val store: MokuStore,
    private val getCustomInfo: GetCustomMangaInfo,
    private val setCustomInfo: SetCustomMangaInfo,
    private val windows: SourceWindows,
) {
    /** A source and the place of its language, see [Edition.language]. */
    class Place(val source: Source, val language: Int, val trust: Float) {
        /** In English for who does not read it, or with works that are nowhere else. */
        val isLastResort get() = language == Edition.ENGLISH || source.id == FreeComics.ID
    }

    @Immutable
    data class Progress(val asked: Int, val total: Int, val answered: Int = 0) {
        /** So few sources answered that nothing can be said of what they have: usually there is no connection. */
        val isUnheard get() = total > 0 && answered * 4 < total
    }

    @Volatile private var lastAnswer = 0L
    private val answers = LruCache<String, List<Edition>>(600)
    private val coverages = LruCache<String, Edition>(300)

    private val shelves = ConcurrentHashMap<Long, List<SManga>>()

    /** Works left for a more complete edition in this session, to say it once: the new id and the source left. */
    private val arrivals = LruCache<Long, String>(20)
    private val awaited = LruCache<Long, Unit>(5)

    /** The first chapter of each edition that was counted, to see whether it opens. */
    private val openings = LruCache<String, SChapter>(100)

    /** Every source that may have it, those of the reader's first language and those that answer first. */
    suspend fun places(): List<Place> = places(withForeign = false)

    /** [withForeign]: also the extensions added on purpose in a language that is not among the reader's. */
    suspend fun places(withForeign: Boolean): List<Place> = withContext(Dispatchers.IO) {
        sourceManager.isInitialized.first { it }
        val covering = windows.sources()
        val languages = preferences.languages
        val record = preferences.sourceRecord()
        val foreign = if (withForeign) windows.foreign(::isRead) else emptySet()
        sourceManager.getVisibleOnlineSources().filterNot { it.id in covering }.mapNotNull { source ->
            val language = when {
                // The one inside the app already asks for the languages of the reader, and only for those.
                source.id == MangaDexNative.ID || source.id in MANGADEX_IDS -> return@mapNotNull null
                source.id == FreeComics.ID -> languages.size
                source.lang == "all" -> languages.size
                else -> languages.indexOfFirst { it.matches(source.lang) }.takeIf { it >= 0 }
                    ?: Edition.ENGLISH.takeIf { MangaLanguage.ENGLISH.matches(source.lang) }
                    ?: Edition.OTHER.takeIf { source.id in foreign }
                    ?: return@mapNotNull null
            }
            Place(source, language, record.trust(source.id))
        }.sortedWith(compareBy<Place> { it.trust < DOUBTFUL }.thenBy { it.language }.thenByDescending { it.trust })
    }

    private fun isRead(language: String) = language == "all" || MangaLanguage.ENGLISH.matches(language) ||
        preferences.languages.any { it.matches(language) }

    /** The sources that are not asked with the others because they would open a window by themselves. */
    suspend fun leftOut(): List<Source> {
        val covering = windows.sources()
        val languages = preferences.languages
        return sourceManager.getVisibleOnlineSources().filter { source ->
            source.id in covering && source.id !in MANGADEX_IDS &&
                (source.lang == "all" || languages.any { it.matches(source.lang) })
        }
    }

    /** What a source answers to the first of [queries] that satisfies [isEnough]. [onSilence] when it does not answer. */
    suspend fun ask(
        place: Place,
        queries: List<String>,
        onSilence: () -> Unit = {},
        isEnough: (List<Edition>) -> Boolean,
    ): List<Edition> {
        var all = emptyList<Edition>()
        for (query in queries) {
            val key = "${place.source.id}·${place.language}·$query"
            val found = answers.get(key) ?: request(place, query)?.also { answers.put(key, it) }
            if (found == null) {
                onSilence()
                return all
            }
            all = (all + found).distinctBy { it.key }
            if (isEnough(found)) break
        }
        return all
    }

    private suspend fun request(place: Place, query: String): List<Edition>? {
        val source = place.source
        val wait = if (place.trust < DOUBTFUL) 7_000L else 10_000L
        val works = quietly { withTimeoutOrNull(wait) { source.getSearchManga(1, query, source.getFilterList()).mangas } }
        if (works != null) lastAnswer = System.currentTimeMillis()
        // Without connection none of them answers, and it is not their fault.
        if (System.currentTimeMillis() - lastAnswer < 60_000) preferences.recordAnswer(source.id, works != null)
        val answer = works?.ifEmpty { shelf(source).filter { Editions.score(query, it.title) >= TitleMatch.GOOD } }
        val name = if (place.language == Edition.OTHER) "${source.name} (${source.lang.uppercase()})" else source.name
        return answer?.take(MAX_PER_SOURCE)?.mapIndexed { index, work ->
            Edition(work.toDomainManga(source.id), name, place.language, index, trust = place.trust)
        }
    }

    /** All that a small source has. Those of a single work or a single author often cannot search. */
    private suspend fun shelf(source: Source): List<SManga> {
        shelves[source.id]?.let { return it }
        if ("${source.id}" in preferences.bigSources.get()) return emptyList()
        val page = quietly { withTimeoutOrNull(6_000) { source.getPopularManga(1) } } ?: return emptyList()
        if (page.hasNextPage) synchronized(shelves) { preferences.bigSources.set(preferences.bigSources.get() + "${source.id}") }
        return page.mangas.takeIf { !page.hasNextPage }.orEmpty().also { shelves[source.id] = it }
    }

    /** The other names worth asking for: sources in Spanish list a work by its Japanese, English or Spanish name. */
    fun queries(first: String, work: KnownWork?): List<String> {
        val chosen = mutableListOf(Editions.clean(first))
        for (name in work?.titles.orEmpty()) {
            if (chosen.size == MAX_QUERIES) break
            // In letters every source can look for, and not another spelling of one already chosen.
            if (name.any { it.isLetter() && it > 'ɏ' } || name.length !in 3..70) continue
            if (Editions.variant(name).isNotEmpty()) continue
            if (chosen.none { TitleMatch.score(it, name) > .7f || TitleMatch.score(name, it) > .7f }) chosen += name
        }
        return chosen.distinctBy(CanonicalResolver::normalize)
    }

    /** Looks inside [editions] to count their chapters. Those that do not answer come back as they were. */
    private suspend fun probe(editions: List<Edition>): List<Edition> = coroutineScope {
        editions.map { edition -> async(Dispatchers.IO) { probe(edition) } }.awaitAll()
    }

    /**
     * The same for one. With the [author] of the work, one by somebody else that only has the same name counts as empty:
     * lists of results rarely say who made them.
     */
    suspend fun probe(edition: Edition, author: String? = null): Edition {
        val key = coverageKey(edition)
        coverages.get(key)?.let { return edition.copy(coverage = it.coverage, language = it.language) }
        val source = sourceManager.get(edition.manga.source) ?: return edition
        val answer = quietly {
            withTimeoutOrNull(15_000) {
                val work = edition.manga.toSManga()
                val asksAuthor = author != null && edition.manga.ogAuthor.isNullOrBlank()
                val update = source.getMangaUpdate(work, emptyList(), fetchDetails = asksAuthor, fetchChapters = true)
                if (asksAuthor && !Editions.mayBeSameAuthor(author, update.manga.author)) return@withTimeoutOrNull null to true
                val kept = if (source.lang == "all") {
                    ChapterLanguages.keep(update.chapters, preferences.languages)
                } else {
                    ChapterLanguages.Kept(update.chapters)
                }
                val chapters = kept.chapters
                val numbers = chapters.map { chapter ->
                    (source as? HttpSource)?.prepareNewChapter(chapter, work)
                    ChapterRecognition.parseChapterNumber(work.title, chapter.name, chapter.chapter_number.toDouble()).toFloat()
                }
                chapters.indices.minByOrNull { numbers[it].takeIf { number -> number >= 0 } ?: Float.MAX_VALUE }
                    ?.let { openings.put(edition.key, chapters[it]) }
                val language = when {
                    kept.isOnlyEnglish || (source is MangaDexNative && source.isOnlyInEnglish(work)) -> Edition.ENGLISH
                    chapters.isEmpty() && kept.hasOthers -> Edition.OTHER
                    else -> edition.language
                }
                edition.copy(coverage = Coverage.of(numbers), language = language) to false
            }
        }
        // Not remembered: some sources write there the name of who translates.
        if (answer?.second == true) return edition.copy(coverage = Coverage.NONE)
        val counted = answer?.first ?: return edition
        coverages.put(key, counted)
        return counted
    }

    /** What a source has depends on the languages that are read. */
    private fun coverageKey(edition: Edition) = preferences.languages.joinToString(",") { it.code } + "·" + edition.key

    /** Whether [manga] was opened in a source that has nothing in the languages of the reader. */
    fun isInOtherLanguage(manga: Manga): Boolean {
        val lang = sourceManager.get(manga.source)?.lang ?: return false
        return lang.isNotEmpty() && lang != "all" && lang != "other" && preferences.languages.none { it.matches(lang) }
    }

    /** Whether what is open leaves the story without its beginning, with holes or in another language. */
    fun isPoor(manga: Manga, numbers: List<Float>): Boolean {
        val coverage = Coverage.of(numbers)
        return !coverage.isWhole || coverage.count < FEW || isOnlyInEnglish(manga) || isInOtherLanguage(manga)
    }

    private fun isOnlyInEnglish(manga: Manga): Boolean {
        val native = sourceManager.get(manga.source) as? MangaDexNative ?: return false
        return native.isOnlyInEnglish(manga.toSManga())
    }

    /** All the editions of [manga] in the other sources, with their chapters counted, the best first. */
    suspend fun editions(manga: Manga, onProgress: (Progress) -> Unit = {}): List<Edition> = withContext(Dispatchers.IO) {
        val names = titles.names()
        val dexId = manga.mangaDexId()
        val work = dexId?.let(names.byId) ?: Editions.foldedNames(manga.ogTitle).firstNotNullOfOrNull(names.byName)
        val wanted = (listOf(manga.ogTitle) + work?.titles.orEmpty()).distinct()
        val queries = queries(manga.ogTitle, work)
        fun isSame(edition: Edition) = Editions.isSameWork(wanted, manga.ogAuthor, edition.manga)

        val places = places().filter { it.source.id != manga.source && it.source.id != FreeComics.ID }
        val found = mutableListOf<Edition>()
        val asked = AtomicInteger()
        val answered = AtomicInteger()
        val total = places.size
        onProgress(Progress(0, total))
        coroutineScope {
            val permits = Semaphore(AT_ONCE)
            val own = AtomicInteger()
            val jobs = places.map { place ->
                launch {
                    permits.withPermit {
                        var isSilent = false
                        val same = ask(place, queries, onSilence = { isSilent = true }) { it.any(::isSame) }.filter(::isSame).take(2)
                        if (!isSilent) answered.incrementAndGet()
                        synchronized(found) { found += same }
                        if (place.language != Edition.ENGLISH) own.addAndGet(same.size)
                        onProgress(Progress(asked.incrementAndGet(), total, answered.get()))
                    }
                }
            }
            if (manga.source != MangaDexNative.ID) {
                val native = sourceManager.get(MangaDexNative.ID) as? MangaDexNative
                // Not every work is in the list that comes with the app.
                val id = MokuMemo.from(manga.memo).canonicalId ?: store.canonical.value["${manga.source}:${manga.url}"]
                quietly {
                    withTimeoutOrNull(10_000) {
                        if (work != null) return@withTimeoutOrNull native?.getByIds(listOf(work.mangaDexId))
                        val alike = native?.findByTitle(manga.ogTitle).orEmpty().map { it.first }
                        val same = alike.filter { id != null && MokuMemo.from(it.memo).canonicalId == id }
                            .ifEmpty { alike.filter { isSame(Edition(it.toDomainManga(MangaDexNative.ID), "MangaDex")) } }
                        same.take(1)
                    }
                }.orEmpty().forEach {
                    synchronized(found) { found += Edition(it.toDomainManga(MangaDexNative.ID), "MangaDex") }
                }
            }
            // With enough to choose from, the slow ones are not waited for.
            val clock = launch {
                var waited = 0
                while (waited < 30_000 && (waited < 9_000 || own.get() < 3)) {
                    delay(500)
                    waited += 500
                }
                jobs.forEach { it.cancel() }
            }
            jobs.joinAll()
            clock.cancel()
        }
        onProgress(Progress(total, total, answered.get()))
        val (own, english) = found.distinctBy { it.key }.sortedWith(Editions.ORDER).partition { !it.isEnglishOnly }
        val counted = probe(own.take(MAX_PROBED)).toMutableList()
        if (counted.none { it.coverage?.isWhole == true }) counted += probe(own.drop(MAX_PROBED).take(MAX_PROBED))
        if (counted.none { (it.coverage?.count ?: 0) > 0 }) counted += probe(english.take(3))
        val best = Editions.best(counted)
        counted.filter { (it.coverage?.count ?: 0) > 0 }
            .sortedWith(compareByDescending<Edition> { it.key == best?.key }.thenBy { it.isEnglishOnly }.thenByDescending { it.coverage?.value })
            // The same source sometimes has the work twice.
            .distinctBy { Triple(it.sourceName, it.language, it.coverage) }
    }

    /** A clearly better edition than [numbers], the chapters that are open now. Null when there is none. */
    suspend fun better(manga: Manga, numbers: List<Float>, onProgress: (Progress) -> Unit): Edition? {
        if (preferences.wasLookedFor(manga.id, signature())) return null
        val isOther = isInOtherLanguage(manga)
        val current = if (isOther || isOnlyInEnglish(manga)) Coverage.NONE else Coverage.of(numbers)
        var isUnheard = false
        val better = editions(manga) {
            isUnheard = it.isUnheard
            onProgress(it)
        }
            .filterNot { isOther && it.isForeign }
            .filter { Editions.isMuchBetter(if (it.isEnglishOnly) Coverage.of(numbers) else current, it.coverage ?: Coverage.NONE) }
        // Some sites keep the list of chapters and lost the pages.
        val best = better.take(MAX_OPENED).firstOrNull { edition ->
            val source = sourceManager.get(edition.manga.source)
            val chapter = openings.get(edition.key)
            (source == null || chapter == null || opens(source, chapter)).also { if (!it) markUnreadable(edition.manga) }
        }
        if (best == null && better.isEmpty() && !isUnheard) preferences.rememberLookedFor(manga.id, signature())
        return best
    }

    /** Whether the first page of [chapter] can really be seen, and not only listed. */
    suspend fun opens(source: Source, chapter: SChapter): Boolean = withContext(Dispatchers.IO) {
        quietly {
            withTimeoutOrNull(12_000) {
                val page = source.getPageList(chapter).firstOrNull() ?: return@withTimeoutOrNull false
                if (source !is HttpSource) return@withTimeoutOrNull true
                if (page.imageUrl.isNullOrEmpty()) page.imageUrl = source.getImageUrl(page)
                source.getImage(page).use { it.isSuccessful }
            }
        } == true
    }

    /** For the rest of the session it is as if it had no chapters: there are other sources to read it in. */
    fun markUnreadable(manga: Manga) {
        val edition = Edition(manga, "")
        coverages.put(coverageKey(edition), edition.copy(coverage = Coverage.NONE))
    }

    /** Whoever adds a source or changes the languages deserves another look. */
    private suspend fun signature() = places().size * 31 + preferences.languages.joinToString { it.code }.hashCode()

    /** Whether the reader added sources in their languages: with them, almost any work can be read. */
    suspend fun hasReadable() = places().any { !it.isLastResort }

    suspend fun hasOthers() = places().any { it.source.id != FreeComics.ID }

    /** The work as a row of this phone, ready to open. With [canonicalId], its diary and reviews are those of the work. */
    suspend fun save(edition: Edition, canonicalId: String? = null): Manga {
        if (canonicalId != null && edition.manga.mangaDexId() == null) {
            store.rememberCanonical("${edition.manga.source}:${edition.manga.url}", canonicalId)
        }
        val saved = networkToLocalManga(edition.manga)
        if (saved.source == MangaDexNative.ID) return saved
        // Each site calls it its own way: here it keeps the name it is known by, unless the reader gave it another.
        val names = titles.names()
        val name = (canonicalId?.let(names.byId) ?: Editions.foldedNames(saved.ogTitle).firstNotNullOfOrNull(names.byName))?.title
        if (name != null && name != saved.ogTitle && getCustomInfo.get(saved.id) == null) {
            setCustomInfo.set(CustomMangaInfo(saved.id, name))
        }
        return saved
    }

    /** Opens [edition] in place of [manga]. What was saved or read goes with it. */
    suspend fun move(manga: Manga, edition: Edition, keepsProgress: Boolean, isOwnIdea: Boolean = false): Long {
        val id = MokuMemo.from(manga.memo).canonicalId ?: store.canonical.value["${manga.source}:${manga.url}"]
        val target = save(edition, id)
        preferences.carryTraceless(manga, target)
        if (manga.favorite || keepsProgress) {
            updateFromRemote(target, fetchDetails = true, fetchChapters = true).getOrThrow()
            migrateManga(manga, target, replace = true, presetFlags = SourceSwitcher.FLAGS)
        }
        // Only said when nobody asked for it.
        if (isOwnIdea) {
            arrivals.put(target.id, if (manga.source == MangaDexNative.ID) "MangaDex" else sourceManager.get(manga.source)?.name.orEmpty())
        }
        preferences.rememberLookedFor(target.id, signature())
        return target.id
    }

    /** The source that was left to open this one, said only once. */
    fun arrival(mangaId: Long): String? = arrivals.remove(mangaId)

    /** The reader already asked to read, and was waiting for this one. */
    fun readOnArrival(mangaId: Long) {
        awaited.put(mangaId, Unit)
    }

    fun wasAwaited(mangaId: Long): Boolean = awaited.remove(mangaId) != null

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // Extensions are other people's code: whatever breaks in one stays in it.
        logcat(LogPriority.INFO, e) { "A source did not answer" }
        null
    }

    companion object {
        const val AT_ONCE = 20
        private const val MAX_PER_SOURCE = 40
        private const val MAX_QUERIES = 3
        private const val MAX_PROBED = 6
        private const val MAX_OPENED = 4
        private const val FEW = 15
        private const val DOUBTFUL = .2f
    }
}
