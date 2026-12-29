package app.mokumoku.source

import android.util.LruCache
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.MokuStore
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** A work in another source, which lends the chapters that its own source lacks. */
@Serializable
data class Lender(
    val source: Long,
    val url: String,
    val title: String,
    val memo: JsonObject = JsonObject(emptyMap()),
    /** The number from which its chapters open: the ones before are only in its list. */
    val from: Float = 0f,
) {
    val key get() = "$source:$url"

    fun toSManga(): SManga = SManga.create().also {
        it.url = url
        it.title = title
        it.memo = memo
    }

    companion object {
        fun of(manga: Manga) = Lender(manga.source, manga.url, manga.ogTitle, manga.memo)
    }
}

/** Who lends to a work, when they were looked for and among which sources. */
@Serializable
data class Loan(val lenders: List<Lender> = emptyList(), val lookedAt: Long = 0, val signature: Int = 0)

/**
 * Completes the chapters of a work with those that other sources have. The work stays where it is, with its progress; the
 * chapters that it lacks are asked to who lends them each time that it is refreshed.
 */
class ChapterLending(
    private val sourceManager: SourceManager,
    private val preferences: MokuPreferences,
    private val store: MokuStore,
) {
    private class Listed(val chapters: List<SChapter>, val at: Long)

    /** Null chapters: the source did not answer. */
    class Answer(val lender: Lender, val chapters: List<SChapter>?)

    /** When each work was last asked for its chapters, since the app was opened. */
    private val asked = LruCache<Long, Long>(500)

    fun wasAsked(manga: Manga): Boolean = System.currentTimeMillis() - (asked.get(manga.id) ?: 0) < FRESH

    fun noteAsked(manga: Manga) {
        asked.put(manga.id, System.currentTimeMillis())
    }

    /** The last lists that were asked for: joining what was just counted takes no other request. */
    private val lists = LruCache<String, Listed>(20)

    private fun key(manga: Manga) = "${manga.source}:${manga.url}"

    fun loan(manga: Manga): Loan? = store.loans.value[key(manga)]

    fun setLoan(manga: Manga, loan: Loan) = store.setLoan(key(manga), loan)

    /** The source that is left goes on lending what the new one lacks: nothing that was read is lost on the way. */
    fun inherit(from: Manga, to: Manga) {
        val left = sourceManager.get(from.source) as? HttpSource ?: return
        if (left.id == FreeComics.ID) return
        val languages = listOfNotNull(tongue(left), sourceManager.get(to.source)?.let(::tongue))
        if (languages.distinct().size > 1) return
        val known = loan(to) ?: Loan()
        val lenders = (listOf(Lender.of(from)) + loan(from)?.lenders.orEmpty() + known.lenders)
            .filter { it.source != to.source }
            .distinctBy { it.key }
        setLoan(to, known.copy(lenders = lenders.take(ChapterMix.MAX_LENDERS + 1)))
    }

    /** Keeps a list that was asked for elsewhere, already prepared by its source. */
    fun keep(work: Manga, chapters: List<SChapter>) {
        if (chapters.isNotEmpty()) lists.put(key(work), Listed(chapters, System.currentTimeMillis()))
    }

    /** The chapters of [work] that were asked for a moment ago, or null. */
    fun counted(work: Manga): List<SChapter>? = kept(key(work))

    private fun kept(key: String) = lists.get(key)?.takeIf { System.currentTimeMillis() - it.at < KEPT }?.chapters

    /** What [lender] has in the languages of the reader, or null when it does not answer. */
    @Suppress("DEPRECATION")
    suspend fun list(lender: Lender): List<SChapter>? {
        kept(lender.key)?.let { return it }
        val source = sourceManager.get(lender.source) as? HttpSource
            // It was removed, unless the sources are still being loaded.
            ?: return emptyList<SChapter>().takeIf { sourceManager.isInitialized.value }
        return try {
            val chapters = withTimeoutOrNull(REQUEST_TIME) {
                val work = lender.toSManga()
                val given = OneAtATime.ask(source.id, work.url) {
                    source.getMangaUpdate(work, emptyList(), fetchDetails = false, fetchChapters = true).chapters
                }
                val kept = if (source.lang == "all") ChapterLanguages.keep(given, preferences.languages).chapters else given
                kept.onEach { source.prepareNewChapter(it, work) }
            }
            // Nothing at all where there was something is a source that is failing.
            chapters?.takeIf { it.isNotEmpty() }?.also { lists.put(lender.key, Listed(it, System.currentTimeMillis())) }
        } catch (e: CancellationException) {
            // The one that a source throws when its own time runs out is one more failure.
            currentCoroutineContext().ensureActive()
            null
            // Throwable: a source that is out of date throws errors, not only exceptions.
        } catch (e: Throwable) {
            logcat(LogPriority.INFO, e) { "${source.name} did not lend" }
            null
        }
    }

    /** The newest chapters that turned out to be only a notice, and when they were looked at. */
    private val notices = LruCache<String, Long>(50)

    private fun isNotice(address: String) = System.currentTimeMillis() - (notices.get(address) ?: 0) < FRESH

    /**
     * Whether [newest], the last one of [items], is a page or two where the one before has many: a notice, or a text that
     * tells what will happen. It is left out until the chapter comes. [pages] are the ones that it has.
     */
    suspend fun isOnlyNotice(source: Source, items: List<ChapterMix.Item<SChapter>>, newest: SChapter, pages: Int): Boolean {
        if (pages !in 1..FEW_PAGES) return false
        val number = items.firstOrNull { it.chapter === newest }?.number ?: return false
        if (items.any { it.number > number }) return false
        val before = items.filter { it.number < number }.maxByOrNull { it.number } ?: return false
        if (pages(source, before.chapter) < pages * MANY_MORE) return false
        notices.put(newest.url, System.currentTimeMillis())
        return true
    }

    private suspend fun pages(source: Source, chapter: SChapter): Int = try {
        withTimeoutOrNull(REQUEST_TIME) { source.getPageList(Borrowed.asGiven(chapter)).size } ?: 0
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        0
    } catch (_: Throwable) {
        0
    }

    /** Looks at what would be the newest chapter of [manga] before it is added: see [isOnlyNotice]. */
    suspend fun lookAtNews(manga: Manga, own: List<SChapter>, borrowed: List<SChapter>, answers: List<Answer>) {
        val last = (own + borrowed).maxOfOrNull { number(manga.ogTitle, it) } ?: return
        coroutineScope {
            answers.forEach { answer ->
                launch(Dispatchers.IO) {
                    val source = sourceManager.get(answer.lender.source) ?: return@launch
                    val items = offer(manga, own, borrowed, answer).items
                    val newest = items.maxByOrNull { it.number }?.takeIf { it.number > last } ?: return@launch
                    isOnlyNotice(source, items, newest.chapter, pages(source, newest.chapter))
                }
            }
        }
    }

    /** Apart from whoever waits: some sources cannot be interrupted. */
    private val asking = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Runs [block] while the lenders of [manga] are asked, and waits a little for the ones that are late. */
    suspend fun <T> alongside(manga: Manga, block: suspend () -> T): Pair<T, List<Answer>> {
        val asked = loan(manga)?.lenders.orEmpty().map { it to asking.async { list(it) } }
        val result = try {
            block()
        } catch (e: Throwable) {
            asked.forEach { (_, answer) -> answer.cancel() }
            throw e
        }
        val limit = System.currentTimeMillis() + LATE
        return result to asked.map { (lender, answer) ->
            val left = (limit - System.currentTimeMillis()).coerceAtLeast(1)
            Answer(lender, withTimeoutOrNull(left) { answer.await() }).also { answer.cancel() }
        }
    }

    /**
     * [own] with the chapters that it lacks, from the [answers] of who lends. What was already [borrowed] stays with who
     * lent it while it can; without answers, everything stays as it was.
     */
    fun join(manga: Manga, own: List<SChapter>, borrowed: List<SChapter>, answers: List<Answer>?): List<SChapter> {
        if (own.isEmpty() || (answers.isNullOrEmpty() && borrowed.isEmpty())) return own
        val base = own.map { ChapterMix.Item(it, number(manga.ogTitle, it)) }
        if (!ChapterMix.canGrow(base.map { it.number }, own.map { it.name })) return own
        val offers = answers.orEmpty().map { offer(manga, own, borrowed, it) }
        // After restoring a copy nobody knows yet who lent them.
        val isKnown = answers != null && loan(manga) != null
        val unknown = if (isKnown) {
            emptyList()
        } else {
            borrowed.groupBy { Borrowed.lender(it.url) }
                .filterKeys { id -> answers.orEmpty().none { it.lender.source == id } && isThere(id) }.values
                .map { rows -> rows.map { ChapterMix.Item(it, number(manga.ogTitle, it)) } }
                .map { ChapterMix.Offer(it, ChapterMix.Offer(it).whole) }
        }
        return ChapterMix.join(base, offers + unknown)
    }

    /** What the one of [answer] can lend to [manga]. When it does not answer, what it already lent. */
    fun offer(manga: Manga, own: List<SChapter>, borrowed: List<SChapter>, answer: Answer): ChapterMix.Offer<SChapter> {
        val there = ChapterMix.Offer(
            borrowed.filter { Borrowed.lender(it.url) == answer.lender.source }.map { ChapterMix.Item(it, number(manga.ogTitle, it)) },
        )
        val items = answer.chapters?.let { items(manga, own, answer.lender, it) } ?: there.items
        return ChapterMix.Offer(items.filter { it.number >= answer.lender.from }, there.whole)
    }

    private fun items(manga: Manga, own: List<SChapter>, lender: Lender, chapters: List<SChapter>): List<ChapterMix.Item<SChapter>> {
        if (ChapterMix.isByVolumes(chapters.map { it.name })) return emptyList()
        val source = sourceManager.get(lender.source) ?: return emptyList()
        val language = sourceManager.get(manga.source)?.let { tongue(it, own) } ?: return emptyList()
        // Never in a language that the reader does not read.
        if (preferences.languages.none { it.code.substringBefore('-') == language }) return emptyList()
        if (tongue(source, chapters) != language && source.lang != "all") return emptyList()
        if (ChapterMix.restarts(chapters.map { number(lender.title, it) }, chapters.map { it.name })) return emptyList()
        return chapters.mapNotNull { given ->
            if (written(source, given)?.let { it.substringBefore('-') != language } == true) return@mapNotNull null
            val number = number(lender.title, given)
            val chapter = SChapter.create().also { it.copyFrom(given) }
            chapter.url = Borrowed.address(lender.source, given.url)
            if (isNotice(chapter.url)) return@mapNotNull null
            // Its name can carry the title that the work has there, with numbers of its own.
            if (number(manga.ogTitle, given) != number) chapter.chapter_number = number
            ChapterMix.Item(chapter, number)
        }
    }

    private fun isThere(source: Long?) = source != null &&
        (sourceManager.get(source) != null || !sourceManager.isInitialized.value)

    /** The language of a source without its country, or null when it has many. */
    private fun tongue(source: Source): String? = source.lang.takeIf { it !in MANY }?.substringBefore('-')

    private fun tongue(source: Source, chapters: List<SChapter>): String = tongue(source)
        ?: chapters.mapNotNull { written(source, it)?.substringBefore('-') }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        ?: preferences.languages.firstOrNull()?.code.orEmpty().substringBefore('-')

    /** The language that a source with many writes next to who translates. */
    private fun written(source: Source, chapter: SChapter): String? = if (source.id == MangaDexNative.ID) {
        val short = chapter.scanlator?.substringBefore(" · ")
        MangaLanguage.entries.firstOrNull { it.short == short }?.code
    } else {
        ChapterLanguages.of(chapter.scanlator)
    }?.substringBefore('-')

    private fun number(title: String, chapter: SChapter): Float =
        ChapterRecognition.parseChapterNumber(title, chapter.name, chapter.chapter_number.toDouble()).toFloat()

    companion object {
        private const val KEPT = 3 * 60_000L
        private const val REQUEST_TIME = 15_000L
        private const val LATE = 8_000L

        /** A notice has no more pages than these, and the chapter before it has many more. */
        private const val FEW_PAGES = 3
        private const val MANY_MORE = 5

        /** What is still coming out is asked again when it is opened after this time. */
        private const val FRESH = 3 * 3_600_000L
        private val MANY = setOf("all", "other", "multi", "")
    }
}
