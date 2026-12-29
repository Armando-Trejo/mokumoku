package app.mokumoku.source

import android.app.Application
import android.util.LruCache
import androidx.compose.runtime.Immutable
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.CoverPrint
import app.mokumoku.data.Coverage
import app.mokumoku.data.Edition
import app.mokumoku.data.Editions
import app.mokumoku.data.KnownWork
import app.mokumoku.data.MokuStore
import app.mokumoku.data.Rereads
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.TitleMatch
import app.mokumoku.data.mangaDexId
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import exh.source.MANGADEX_IDS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.manga.model.toDomainManga
import mihon.domain.migration.usecases.MigrateMangaUseCase
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.interactor.GetCustomMangaInfo
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.interactor.SetCustomMangaInfo
import tachiyomi.domain.manga.model.CustomMangaInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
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
    private val lending: ChapterLending,
    private val rereads: Rereads,
) {
    /** A source and the place of its language, see [Edition.language]. */
    class Place(val source: Source, val language: Int, val trust: Float) {
        /** In English for who does not read it, or with works that are nowhere else. */
        val isLastResort get() = language == Edition.ENGLISH || source.id == FreeComics.ID
    }

    @Immutable
    data class Progress(
        val asked: Int,
        val total: Int,
        val answered: Int = 0,
        /** Sources that have the work and did not say in time how much of it. */
        val uncounted: Int = 0,
    ) {
        /** So few sources answered that nothing can be said of what they have: usually there is no connection. */
        val isUnheard get() = total > 0 && answered * 4 < total
    }

    @Volatile private var lastAnswer = 0L
    private val answers = LruCache<String, List<Edition>>(600)
    private val coverages = LruCache<String, Edition>(300)

    private class Found(val editions: List<Edition>, val isComplete: Boolean, val at: Long = System.currentTimeMillis())

    /** What was found for each work, for a while: its page asks for it more than once. */
    private val lately = LruCache<Long, Found>(20)

    /** What the search learned of a work: what the sources were asked, and how they call it. */
    private class Heard(val queries: List<String>, val titles: List<String>, val isKnown: Boolean)

    private val heard = LruCache<String, Heard>(40)

    /** When each source last left somebody waiting. */
    private val silences = ConcurrentHashMap<Long, Long>()

    private val shelves = ConcurrentHashMap<Long, List<SManga>>()

    /** Works left for a more complete edition in this session, to say it once: the new id and the source left. */
    private val arrivals = LruCache<Long, Arrival>(20)
    private val awaited = LruCache<Long, Unit>(5)

    /** The first chapter of each edition that was counted, to see whether it opens. */
    private val openings = LruCache<String, SChapter>(100)

    /** Every source that may have it, those of the reader's first language and those that answer first. */
    suspend fun places(): List<Place> = withContext(Dispatchers.IO) {
        sourceManager.isInitialized.first { it }
        val covering = windows.sources()
        val languages = preferences.languages
        val record = preferences.sourceRecord()
        sourceManager.getVisibleOnlineSources().filterNot { it.id in covering }.mapNotNull { source ->
            val language = when {
                // The one inside the app already asks for the languages of the reader, and only for those.
                source.id == MangaDexNative.ID || source.id in MANGADEX_IDS -> return@mapNotNull null
                source.id == FreeComics.ID -> languages.size
                source.lang == "all" -> languages.size
                else -> languages.indexOfFirst { it.matches(source.lang) }.takeIf { it >= 0 }
                    ?: return@mapNotNull null
            }
            Place(source, language, record.trust(source.id))
        }.sortedWith(compareBy<Place> { it.trust < DOUBTFUL }.thenBy { it.language }.thenByDescending { it.trust })
    }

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
        /** Whether one that has just been silent is worth another wait. */
        insists: Boolean = true,
        isEnough: (List<Edition>) -> Boolean,
    ): List<Edition> {
        var all = emptyList<Edition>()
        for (query in queries) {
            val key = "${place.source.id}·${place.language}·$query"
            val found = answers.get(key)
                ?: if (!insists && wasSilent(place)) null else shared(key) { request(place, query)?.also { answers.put(key, it) } }
            if (found == null) {
                onSilence()
                return all
            }
            all = (all + found).distinctBy { it.key }
            if (isEnough(found)) break
        }
        return all
    }

    private fun wasSilent(place: Place) = System.currentTimeMillis() - (silences[place.source.id] ?: 0) < CONNECTED

    private suspend fun request(place: Place, query: String): List<Edition>? {
        val source = place.source
        val wait = if (place.trust < DOUBTFUL) 7_000L else 10_000L
        val works = within(wait) { source.getSearchManga(1, query, source.getFilterList()).mangas }
        if (works != null) lastAnswer = System.currentTimeMillis()
        if (works != null) silences -= source.id else silences[source.id] = System.currentTimeMillis()
        // Without connection none of them answers, and it is not their fault.
        if (System.currentTimeMillis() - lastAnswer < CONNECTED) preferences.recordAnswer(source.id, works != null)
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
        val page = within(6_000) { source.getPopularManga(1) } ?: return emptyList()
        if (page.hasNextPage) synchronized(shelves) { preferences.bigSources.set(preferences.bigSources.get() + "${source.id}") }
        return page.mangas.takeIf { !page.hasNextPage }.orEmpty().also { shelves[source.id] = it }
    }

    /** The other names worth asking for: sources in Spanish list a work by its Japanese, English or Spanish name. */
    fun queries(first: String, work: KnownWork?): List<String> {
        val queries = Editions.queries(first, work?.titles.orEmpty(), MAX_QUERIES)
        // Whoever only calls it "Frieren" is not found by any of the long names.
        val short = work?.shorts?.firstOrNull() ?: return queries
        val isAsked = queries.any { CanonicalResolver.normalize(it) == CanonicalResolver.normalize(short) }
        return if (isAsked) queries else queries.take(MAX_QUERIES - 1) + short
    }

    /** The search asked all the sources for [queries] and found that [manga] is called [titles]: opening it starts from there. */
    fun noteHeard(manga: Manga, queries: List<String>, titles: List<String>, isKnown: Boolean) {
        if (queries.isNotEmpty()) heard.put("${manga.source}:${manga.url}", Heard(queries, titles.distinct(), isKnown))
    }

    /**
     * Looks inside [edition] to count its chapters. If it does not answer it comes back as it was. With the [author] of the work, one by somebody else that only has the same name counts as empty:
     * lists of results rarely say who made them.
     */
    suspend fun probe(edition: Edition, author: String? = null): Edition {
        val key = coverageKey(edition)
        coverages.get(key)?.let { return edition.copy(coverage = it.coverage, language = it.language) }
        // The search also asks who made it: that answer is good for the page too.
        val same = if (author == null) underway.keys.firstOrNull { it.startsWith("$key·") } else null
        return shared(same ?: "$key·${author.orEmpty()}") { inside(edition, key, author) }
            .let { edition.copy(coverage = it.coverage, language = it.language) }
    }

    private suspend fun inside(edition: Edition, key: String, author: String?): Edition {
        val source = sourceManager.get(edition.manga.source) ?: return edition
        // The turn lasts until the list is kept: the page that is opened meanwhile waits for it and asks nothing else.
        val answer = within(15_000) {
            OneAtATime.ask(edition.manga.source, edition.manga.url) { count(source, edition, author) }
        }
        // Not remembered: some sources write there the name of who translates.
        if (answer?.second == true) return edition.copy(coverage = Coverage.NONE)
        val counted = answer?.first ?: return edition
        coverages.put(key, counted)
        return counted
    }

    /** The edition with what it has, or true when it is from another author. */
    private suspend fun count(source: Source, edition: Edition, author: String?): Pair<Edition?, Boolean> {
        val work = edition.manga.toSManga()
        val asksAuthor = author != null && edition.manga.ogAuthor.isNullOrBlank()
        val update = source.getMangaUpdate(work, emptyList(), fetchDetails = asksAuthor, fetchChapters = true)
        if (asksAuthor && !Editions.mayBeSameAuthor(author, update.manga.author)) return null to true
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
        lending.keep(edition.manga, chapters)
        chapters.indices.minByOrNull { numbers[it].takeIf { number -> number >= 0 } ?: Float.MAX_VALUE }
            ?.let { openings.put(edition.key, chapters[it]) }
        val language = when {
            kept.isOnlyEnglish || (source is MangaDexNative && source.isOnlyInEnglish(work)) -> Edition.ENGLISH
            chapters.isEmpty() && kept.hasOthers -> Edition.OTHER
            else -> edition.language
        }
        return edition.copy(coverage = Coverage.of(numbers), language = language) to false
    }

    /** What a source has depends on the languages that are read. */
    private fun coverageKey(edition: Edition) = preferences.languages.joinToString(",") { it.code } + "·" + edition.key

    /** Whether [manga] was opened in a source that has nothing in the languages of the reader. */
    fun isInOtherLanguage(manga: Manga): Boolean = isOtherLanguage(sourceManager.get(manga.source)?.lang)

    /** Until the sources are loaded none is known, and every chapter would pass for readable. */
    val isLoaded get() = sourceManager.isInitialized

    suspend fun awaitSources() {
        sourceManager.isInitialized.first { it }
    }

    /** Which chapters of a work may be listed and opened: none in a language that the reader did not choose. */
    fun readable(manga: Manga): (url: String, scanlator: String?) -> Boolean {
        if (isInOtherLanguage(manga)) return { _, _ -> false }
        val languages = preferences.languages
        val own = sourceManager.get(manga.source)?.lang
        return { url, scanlator ->
            // A lent chapter is in the language of the source that lends it.
            val lent = Borrowed.lender(url)?.let { sourceManager.get(it)?.lang }
            !isOtherLanguage(lent) && ((lent ?: own) != "all" || !ChapterLanguages.isForeign(scanlator, languages))
        }
    }

    private fun isOtherLanguage(lang: String?): Boolean =
        !lang.isNullOrEmpty() && lang != "all" && lang != "other" && preferences.languages.none { it.matches(lang) }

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
    suspend fun editions(
        manga: Manga,
        /** How many are counted at first. */
        most: Int = MAX_PROBED,
        onProgress: (Progress) -> Unit = {},
    ): List<Edition> = withContext(Dispatchers.IO) {
        val names = titles.names()
        val dexId = manga.mangaDexId()
        val heard = heard.get("${manga.source}:${manga.url}")
        val called = listOf(manga.ogTitle) + heard?.titles.orEmpty()
        val work = dexId?.let(names.byId) ?: called.firstNotNullOfOrNull { Editions.foldedNames(it).firstNotNullOfOrNull(names.byName) }
        val native = sourceManager.get(MangaDexNative.ID) as? MangaDexNative
        // A translated edition goes by the translated name: without it, it looks like another work.
        val local = (work?.mangaDexId ?: dexId)
            ?.let { id -> quietly { withTimeoutOrNull(NAMES_WAIT) { native?.namesIn(id) } } }
            .orEmpty()
        val wanted = (called + work?.names.orEmpty() + local).distinct()
        // The answers to what the search asked are still at hand.
        val queries = if (heard?.isKnown == true) {
            heard.queries
        } else {
            (heard?.queries.orEmpty() + queries(manga.ogTitle, work)).distinctBy(CanonicalResolver::normalize).take(MAX_QUERIES)
        }
        val localQueries = (local.take(LOCAL_QUERIES) + queries)
            .distinctBy(CanonicalResolver::normalize)
            .take(MAX_QUERIES + 1)
        fun isSame(edition: Edition) = Editions.isSameWork(wanted, manga.ogAuthor, edition.manga)

        val places = places().filter { it.source.id != manga.source && it.source.id != FreeComics.ID }
        val found = mutableListOf<Edition>()
        // What the sources in the reader's languages answered under a name nobody knew.
        val close = mutableListOf<Edition>()
        val asked = AtomicInteger()
        val answered = AtomicInteger()
        val total = places.size
        // When many were silent a moment ago it was the connection, and not them.
        val insists = places.count(::wasSilent) * 5 > total
        // The chapters of each one are counted as soon as it answers, while the others are still being asked.
        val counting = ConcurrentHashMap<String, Deferred<Edition>>()
        val counters = Semaphore(COUNTED_AT_ONCE)
        fun count(edition: Edition) = counting.computeIfAbsent(edition.key) { async { counters.withPermit { probe(edition) } } }
        onProgress(Progress(0, total))
        coroutineScope {
            val permits = Semaphore(AT_ONCE)
            val own = AtomicInteger()
            val waiting = ConcurrentHashMap<Place, Long>()
            val jobs = places.map { place ->
                launch {
                    permits.withPermit {
                        waiting[place] = System.currentTimeMillis()
                        var isSilent = false
                        val asking = if (place.language < preferences.languages.size) localQueries else queries
                        val heardBack = ask(place, asking, onSilence = { isSilent = true }, insists = insists) {
                            it.any(::isSame)
                        }
                        val same = heardBack.filter(::isSame).take(2)
                        if (same.isEmpty() && place.language < preferences.languages.size) {
                            synchronized(close) { close += heardBack.take(CLOSE_PER_SOURCE) }
                        }
                        if (!isSilent) answered.incrementAndGet()
                        synchronized(found) { found += same }
                        if (place.language != Edition.ENGLISH) own.addAndGet(same.onEach(::count).size)
                        waiting -= place
                        onProgress(Progress(asked.incrementAndGet(), total, answered.get()))
                    }
                }
            }
            val builtIn = launch {
                if (manga.source == MangaDexNative.ID) return@launch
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
                }.orEmpty().map { Edition(it.toDomainManga(MangaDexNative.ID), "MangaDex") }.forEach {
                    count(it)
                    synchronized(found) { found += it }
                }
            }
            // With enough to choose from, the slow ones are not waited for.
            val clock = launch {
                var waited = 0
                var quiet = 0
                var before = 0
                while (waited < 20_000) {
                    delay(250)
                    waited += 250
                    val now = asked.get()
                    quiet = if (now == before) quiet + 250 else 0
                    before = now
                    // When nearly all have answered, the ones that are left are most likely down.
                    val areNearlyAll = now >= total * 4 / 5
                    val isOver = waited >= 9_000 || (quiet >= 1_500 && areNearlyAll)
                    if (isOver && own.get() >= 3) break
                    // Few have this work: the others get some more time, but the reader is waiting.
                    if (areNearlyAll && waited >= 12_000 && quiet >= 2_500) break
                }
                jobs.forEach { it.cancel() }
                // Next time they are asked after the others.
                val now = System.currentTimeMillis()
                if (now - lastAnswer < CONNECTED) {
                    waiting.forEach { (place, since) -> if (since < now - LATE) preferences.recordAnswer(place.source.id, isGood = false) }
                }
            }
            jobs.joinAll()
            withTimeoutOrNull(PATIENCE) { builtIn.join() }
            builtIn.cancel()
            clock.cancel()
        }
        val own = found.distinctBy { it.key }.sortedWith(Editions.ORDER).filterNot { it.isEnglishOnly }

        /** Those of [editions] that could be counted in [time], and the others as they were found. */
        suspend fun counted(editions: List<Edition>, time: Long): List<Edition> {
            val counts = editions.map { it to count(it) }
            withTimeoutOrNull(time) { counts.forEach { (_, count) -> count.join() } }
            return counts.map { (edition, count) -> if (count.isCompleted) count.await() else edition }
        }
        fun hasWhole(editions: List<Edition>) = editions.any { it.coverage?.isWhole == true }
        // With a whole one at hand, those that are still being counted are not waited for. Nor forever without it.
        var counted = counted(own.take(most), PATIENCE)
        if (!hasWhole(counted)) counted = counted(own.take(most), PATIENCE * 2)
        if (!hasWhole(counted)) counted = counted + counted(own.drop(most).take(MAX_PROBED), PATIENCE * 2)
        // Nothing under the names known for it: a translated edition still wears the same cover.
        if (counted.none { (it.coverage?.count ?: 0) > 0 }) {
            counted = counted + counted(sameCover(manga, synchronized(close) { close.toList() }), PATIENCE * 2)
        }
        onProgress(Progress(total, total, answered.get(), counted.count { counting[it.key]?.isCompleted == false }))
        counting.values.forEach { it.cancel() }
        val best = Editions.best(counted)
        counted.filter { !it.isForeign && (it.coverage?.count ?: 0) > 0 }
            .sortedWith(compareByDescending<Edition> { it.key == best?.key }.thenBy { it.isEnglishOnly }.thenByDescending { it.coverage?.value })
            // The same source sometimes has the work twice.
            .distinctBy { Triple(it.sourceName, it.language, it.coverage) }
    }

    /** A clearly better edition than [numbers], the chapters that are open now. Null when there is none. */
    private suspend fun sameCover(manga: Manga, candidates: List<Edition>): List<Edition> {
        if (candidates.isEmpty()) return emptyList()
        val context = Injekt.get<Application>()
        val cover = quietly { CoverPrint.of(context, manga) } ?: return emptyList()
        val variant = Editions.variant(manga.ogTitle)
        return coroutineScope {
            candidates.distinctBy { it.key }
                .filter { Editions.variant(it.manga.ogTitle) == variant }
                .take(MAX_BY_COVER)
                .map { edition ->
                    async {
                        val other = quietly { CoverPrint.of(context, edition.manga) }
                        edition.takeIf { other != null && CoverPrint.isSame(cover, other) }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
    }

    suspend fun better(manga: Manga, numbers: List<Float>, onProgress: (Progress) -> Unit): Edition? {
        if (preferences.wasLookedFor(manga.id, signature())) return null
        val isOther = isInOtherLanguage(manga)
        val current = if (isOther || isOnlyInEnglish(manga)) Coverage.NONE else Coverage.of(numbers)
        var isUnheard = false
        val better = search(manga) {
            isUnheard = it.isUnheard
            onProgress(it)
        }.editions
            .filterNot { it.isForeign }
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

    /** The same as [editions], remembered for a while. Of what is still coming out, more are counted: any may have the last chapter. */
    private suspend fun search(manga: Manga, onProgress: (Progress) -> Unit): Found {
        lately.get(manga.id)?.takeIf { System.currentTimeMillis() - it.at < RECENT }?.let { return it }
        var last = Progress(0, 0)
        val editions = editions(manga, if (manga.status in FINISHED) MAX_PROBED else MAX_PROBED * 2) {
            last = it
            onProgress(it)
        }
        return Found(editions, isComplete = last.uncounted == 0).also { if (!last.isUnheard) lately.put(manga.id, it) }
    }

    /** Begins to look for who else has [manga] before its page asks for it, which waits first for its own chapters. */
    fun prepare(manga: Manga) {
        if (manga.status in FINISHED) return
        asking.launch {
            quietly {
                val loan = lending.loan(manga)
                val isRecent = loan?.signature == signature() && System.currentTimeMillis() - loan.lookedAt < DAILY
                if (!isRecent && hasOthers()) search(manga) {}
            }
        }
    }

    /** What is still coming out is asked again when it is opened, without waiting for the reader to do it. */
    suspend fun refresh(manga: Manga) {
        if (manga.status in FINISHED || lending.wasAsked(manga) || sourceManager.get(manga.source) !is HttpSource) return
        // Also when it fails: once is enough.
        lending.noteAsked(manga)
        // The chapters that arrive make the page start again: what was begun here is finished all the same.
        withContext(NonCancellable) { updating(manga).withLock { updateFromRemote(manga, fetchDetails = false, fetchChapters = true) } }
    }

    /** One change at a time in the chapters of each title. */
    private val updates = ConcurrentHashMap<Long, Mutex>()

    private fun updating(manga: Manga): Mutex = updates.getOrPut(manga.id) { Mutex() }

    /** How many chapters were added to a work, and from which sources. */
    @Immutable
    data class Added(val count: Int, val sources: List<String>)

    /** Whether other sources can have more of [manga] and it was not looked at in them a while ago, see [complete]. */
    suspend fun canComplete(manga: Manga, chapters: List<Chapter>): Boolean {
        val source = sourceManager.get(manga.source) as? HttpSource ?: return false
        if (source.id == FreeComics.ID || isInOtherLanguage(manga) || isOnlyInEnglish(manga)) return false
        val own = chapters.filterNot { Borrowed.isBorrowed(it.url) }.sortedBy { it.sourceOrder }
        if (own.isEmpty() || !ChapterMix.canGrow(own.map { it.chapterNumber.toFloat() }, own.map { it.name })) return false
        val isFinished = manga.status in FINISHED
        if (isFinished && ChapterMix.holes(chapters.map { it.chapterNumber.toFloat() }) == 0) return false
        val loan = lending.loan(manga)
        return loan?.signature != signature() || System.currentTimeMillis() - loan.lookedAt >= if (isFinished) NOW_AND_THEN else DAILY
    }

    /**
     * Adds to [manga] the chapters that it lacks and other sources have, the newest ones first. Its source and what was
     * read stay as they are. Null when there was nothing to look for.
     */
    suspend fun complete(manga: Manga, chapters: List<Chapter>, onProgress: (Progress) -> Unit = {}): Added? = withContext(Dispatchers.IO) {
        if (!canComplete(manga, chapters)) return@withContext null
        val (borrowed, own) = chapters.partition { Borrowed.isBorrowed(it.url) }.let { (lent, own) -> lent.map(Chapter::toSChapter) to own.sortedBy { it.sourceOrder } }
        val numbers = own.map { it.chapterNumber.toFloat() }
        val loan = lending.loan(manga)
        val signature = signature()
        val now = System.currentTimeMillis()

        var isUnheard = false
        val searched = search(manga) {
            isUnheard = it.isUnheard
            onProgress(it)
        }
        val found = searched.editions.filterNot { it.isForeign || it.isEnglishOnly || coverages.get(coverageKey(it))?.coverage == Coverage.NONE }
        // From where each one opened the last time; now it is looked at again, in case it has them back.
        val current = loan?.lenders.orEmpty().associate { it.copy(from = 0f) to it.from }
        val listed = own.map(Chapter::toSChapter)
        val offers = coroutineScope {
            (current.keys + found.map { Lender.of(it.manga) }).filter { it.source != manga.source }.distinctBy { it.key }.map { lender ->
                async { lender to lending.offer(manga, listed, borrowed, ChapterLending.Answer(lender, quietly { lending.list(lender) })) }
            }.awaitAll()
        }.filter { it.second.items.isNotEmpty() }.toMap()
        val lenders = lenders(numbers, offers, current)
        if (lenders.isEmpty() && borrowed.isEmpty() && isUnheard) return@withContext Added(0, emptyList())
        val have = numbers.toMutableList()
        lenders.forEach { lender ->
            val items = offers[lender.copy(from = 0f)]?.items.orEmpty().filter { it.number >= lender.from }
            ChapterMix.missing(have, items).mapTo(have) { it.number }
        }
        // What nobody answered to is asked again next time, and what still has holes, in a few hours.
        val lookedAt = if (isUnheard) {
            0
        } else if (Coverage.of(have).isWhole && searched.isComplete) {
            now
        } else {
            now - DAILY + SOON
        }
        lending.setLoan(manga, Loan(lenders, lookedAt, signature))
        if (lenders.isEmpty() && borrowed.isEmpty()) return@withContext Added(0, emptyList())
        val added = updating(manga).withLock { updateFromRemote.addLent(manga) }.mapNotNull { Borrowed.lender(it.url) }
        Added(added.size, added.distinct().mapNotNull { sourceManager.get(it)?.name })
    }

    /**
     * Who of [offers] lends what is not among [numbers]. Only who can really show the chapters that it would lend, and only
     * from the one on from which it can: some sites keep the whole list and lost the pages of the oldest ones.
     */
    private suspend fun lenders(
        numbers: List<Float>,
        offers: Map<Lender, ChapterMix.Offer<SChapter>>,
        current: Map<Lender, Float>,
    ): List<Lender> {
        val left = offers.toMutableMap()
        val seen = HashMap<Lender, Float>()
        val since = HashMap<Lender, Float>()
        fun choose(among: Map<Lender, ChapterMix.Offer<SChapter>>) =
            ChapterMix.lenders(numbers, among.map { (lender, offer) -> lender to offer.items.map { it.number } }, current.keys)
        for (turn in 1..MAX_OPENED) {
            val have = numbers.toMutableList()
            val unseen = choose(left).map { lender ->
                lender to ChapterMix.missing(have, left.getValue(lender).items).sortedBy { it.number }.onEach { have += it.number }
            }.filter { (lender, lent) -> lent.isNotEmpty() && lent.first().number < (seen[lender] ?: Float.MAX_VALUE) }
            if (unseen.isEmpty()) break
            coroutineScope {
                unseen.map { (lender, lent) -> async { Triple(lender, lent, look(lender, left.getValue(lender).items, lent, lender in seen)) } }.awaitAll()
            }.forEach { (lender, lent, look) ->
                val offer = left.remove(lender)
                if (look == null || offer == null) return@forEach
                val first = lent[look.first].number
                if (look.first > 0) since[lender] = first
                if (look.hasNewest) seen[lender] = first
                left[lender] = ChapterMix.Offer(
                    offer.items.filter { it.number >= (since[lender] ?: 0f) && (look.hasNewest || it.chapter !== lent.last().chapter) },
                    offer.lent,
                )
            }
        }
        val chosen = choose(left.filterKeys { it in seen })
        // One of the current that has what nobody else does is not left for a bad moment.
        fun from(lender: Lender) = since[lender] ?: if (lender in seen) 0f else current[lender] ?: 0f
        val have = numbers.toMutableList()
        fun lends(lender: Lender) = ChapterMix.missing(have, offers[lender]?.items.orEmpty().filter { it.number >= from(lender) })
            .onEach { have += it.number }.isNotEmpty()
        chosen.forEach(::lends)
        return (chosen + current.keys.filter { it !in chosen && lends(it) }).map { it.copy(from = from(it)) }
    }

    /** What opening some chapters says: from which one on they open, and whether the newest one is more than a notice. */
    private class Look(val first: Int, val hasNewest: Boolean)

    /** Opens some of the chapters that [lender] would lend, out of its [items]. Null when none of them can be seen. */
    private suspend fun look(
        lender: Lender,
        items: List<ChapterMix.Item<SChapter>>,
        lent: List<ChapterMix.Item<SChapter>>,
        knowsNewest: Boolean,
    ): Look? = coroutineScope {
        val source = sourceManager.get(lender.source) ?: return@coroutineScope null
        val newest = async { if (knowsNewest) 1 else pages(source, Borrowed.asGiven(lent.last().chapter)) }
        val looked = AtomicInteger()
        val first = ChapterMix.opensFrom(lent.size) { asked ->
            // When not even the newest one opens, a second round would only take longer to say so.
            if (looked.getAndIncrement() > 0 && newest.await() == 0) return@opensFrom asked.map { false }
            asked.map { index -> async { opensAtLast(source, Borrowed.asGiven(lent[index].chapter)) } }.awaitAll()
        }
        val pages = newest.await()
        when {
            pages == 0 && first == lent.lastIndex -> null
            pages == 0 -> Look(first, hasNewest = false)
            knowsNewest -> Look(first, hasNewest = true)
            else -> Look(first, hasNewest = !lending.isOnlyNotice(source, items, lent.last().chapter, pages))
        }
    }

    /** As [opens], with another try when the source answers soon that it cannot: it may be only a bad moment. */
    private suspend fun opensAtLast(source: Source, chapter: SChapter): Boolean {
        val start = System.currentTimeMillis()
        return opens(source, chapter) || (System.currentTimeMillis() - start < PATIENCE && opens(source, chapter))
    }

    /** The source that is left goes on lending what the new one lacks. */
    suspend fun inherit(from: Manga, to: Manga) {
        lending.inherit(from, to)
        rereads.carry(from.id, to.id)
        lately.get(from.id)?.let { found ->
            lately.put(to.id, Found(found.editions.filter { it.manga.source != to.source }, found.isComplete, found.at))
        }
    }

    /** Whether the first page of [chapter] can really be seen, and not only listed. */
    suspend fun opens(source: Source, chapter: SChapter): Boolean = pages(source, chapter) > 0

    /** How many pages [chapter] has, or none when the first one cannot be seen. */
    private suspend fun pages(source: Source, chapter: SChapter): Int = withContext(Dispatchers.IO) {
        quietly {
            withTimeoutOrNull(12_000) {
                val pages = source.getPageList(chapter)
                val page = pages.firstOrNull() ?: return@withTimeoutOrNull 0
                if (source !is HttpSource) return@withTimeoutOrNull pages.size
                if (page.imageUrl.isNullOrEmpty()) page.imageUrl = source.getImageUrl(page)
                if (source.getImage(page).use { it.isSuccessful }) pages.size else 0
            }
        } ?: 0
    }

    /** For the rest of the session it is as if it had no chapters: there are other sources to read it in. */
    fun markUnreadable(manga: Manga) {
        val edition = Edition(manga, "")
        coverages.put(coverageKey(edition), edition.copy(coverage = Coverage.NONE))
    }

    /** Whoever adds a source or changes the languages deserves another look. */
    private suspend fun signature() =
        RULES + places().size * 31 + preferences.languages.joinToString { it.code }.hashCode()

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
    suspend fun move(manga: Manga, edition: Edition, keepsProgress: Boolean, isOwnIdea: Boolean = false, forLanguage: Boolean = false): Long {
        val id = MokuMemo.from(manga.memo).canonicalId ?: store.canonical.value["${manga.source}:${manga.url}"]
        val target = save(edition, id)
        preferences.carryTraceless(manga, target)
        inherit(manga, target)
        if (manga.favorite || keepsProgress) {
            updateFromRemote(target, fetchDetails = true, fetchChapters = true).getOrThrow()
            migrateManga(manga, target, replace = true, presetFlags = SourceSwitcher.FLAGS)
        }
        // Only said when nobody asked for it.
        if (isOwnIdea) {
            val from = if (manga.source == MangaDexNative.ID) "MangaDex" else sourceManager.get(manga.source)?.name.orEmpty()
            arrivals.put(target.id, Arrival(from, forLanguage))
        }
        preferences.rememberLookedFor(target.id, signature())
        return target.id
    }

    /** The source that was left to open this one, said only once. */
    fun arrival(mangaId: Long): Arrival? = arrivals.remove(mangaId)

    /** Where the reader was taken from, and whether that place had nothing in their language. */
    data class Arrival(val from: String, val forLanguage: Boolean)

    /** The reader already asked to read, and was waiting for this one. */
    fun readOnArrival(mangaId: Long) {
        awaited.put(mangaId, Unit)
    }

    fun wasAwaited(mangaId: Long): Boolean = awaited.remove(mangaId) != null

    /** Who asks the sources. Some cannot be interrupted, and whoever was waiting for them has to be able to go. */
    private val asking = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Underway(val answer: Deferred<Any?>) {
        val waiting = AtomicInteger()

        @Volatile
        var isDropped = false
    }

    /** What is being asked right now. */
    private val underway = ConcurrentHashMap<String, Underway>()

    /**
     * The answer to [block], asked only once for each [key]. For a moment it goes on without whoever asked for it: the
     * page of a work takes up what its search left half done.
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> shared(key: String, block: suspend () -> T): T {
        val asked = underway.computeIfAbsent(key) { Underway(asking.async(start = CoroutineStart.LAZY) { block() }) }
        asked.waiting.incrementAndGet()
        asked.answer.invokeOnCompletion { underway.remove(key, asked) }
        return try {
            asked.answer.await() as T
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (!asked.isDropped) throw e
            // It was dropped just as somebody else came for it.
            block()
        } finally {
            if (asked.waiting.decrementAndGet() == 0 && !asked.answer.isCompleted) {
                asking.launch {
                    delay(HELD)
                    if (asked.waiting.get() == 0) {
                        asked.isDropped = true
                        asked.answer.cancel()
                    }
                }
            }
        }
    }

    /** The answer to [block], or null when it fails or takes longer than [time]. */
    private suspend fun <T> within(time: Long, block: suspend () -> T): T? = quietly {
        val answer = asking.async { block() }
        try {
            withTimeoutOrNull(time) { answer.await() }
        } finally {
            answer.cancel()
        }
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        // The one that a source throws when its own time runs out is one more failure.
        currentCoroutineContext().ensureActive()
        null
    } catch (e: Throwable) {
        // Extensions are other people's code: whatever breaks in one stays in it.
        currentCoroutineContext().ensureActive()
        logcat(LogPriority.INFO, e) { "A source did not answer" }
        null
    }

    companion object {
        const val AT_ONCE = 20
        private const val COUNTED_AT_ONCE = 8
        private const val LATE = 4_000L
        private const val PATIENCE = 3_000L
        private const val MAX_PER_SOURCE = 40
        private const val MAX_QUERIES = 3
        private const val LOCAL_QUERIES = 2
        private const val NAMES_WAIT = 5_000L
        private const val CLOSE_PER_SOURCE = 2
        private const val MAX_BY_COVER = 16

        /** Changes when what counts as an edition does, so that titles already looked for are looked for again. */
        private const val RULES = 1_000_003
        private const val MAX_PROBED = 6
        private const val MAX_OPENED = 6
        private const val FEW = 15
        private const val RECENT = 10 * 60_000L
        private const val CONNECTED = 60_000L

        /** For how long a request goes on when nobody waits for it: what it takes to open a page from the search. */
        private const val HELD = 4_000L
        private const val SOON = 3 * 3_600_000L
        private const val DAILY = 20 * 3_600_000L
        private const val NOW_AND_THEN = 15 * 24 * 3_600_000L

        /** Nothing else will come out: finished, or left by its author. */
        private val FINISHED = setOf(SManga.COMPLETED, SManga.PUBLISHING_FINISHED, SManga.CANCELLED).map { it.toLong() }
        private const val DOUBTFUL = .2f
    }
}
