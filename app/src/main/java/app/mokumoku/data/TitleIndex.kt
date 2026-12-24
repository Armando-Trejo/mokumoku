package app.mokumoku.data

import android.content.Context
import app.mokumoku.source.WorkFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** One work of the list that travels inside the app. */
class KnownWork(
    val rank: Int,
    val mangaDexId: String,
    /** "shounen", "shoujo", "seinen", "josei" or null. */
    val demographic: String?,
    /** 'j' for Japan, 'k' for Korea, 'z' for China. */
    val origin: Char,
    /**
     * 'e', 's', 'l' (Latin America) and 'j': the languages with chapters to read here. A capital letter means they do
     * not begin at the first one or many are missing.
     */
    val languages: String,
    internal val tags: IntArray,
    val titles: List<String>,
) {
    /** What many sources write instead of the whole name: "Frieren" for "Frieren: Beyond Journey's End". */
    var shorts: List<String> = emptyList()
        internal set

    val names: List<String> get() = titles + shorts

    val title get() = titles.first()

    /** For adults, like Berserk or Vagabond: it is found by its name, but nobody is offered it. */
    val isMature get() = 'm' in languages

    /** [codes] as MangaDex writes them. */
    fun isIn(codes: List<String>) = codes.any { code -> TitleIndex.FLAGS[code]?.let { languages.contains(it, true) } == true }

    /** From the first chapter and without big holes. */
    fun isWhole(codes: List<String>) = codes.any { code -> TitleIndex.FLAGS[code]?.let { it in languages } == true }
}

/**
 * [quality] is how much the title looks like what was typed, 1 for the same. [fame] adds how much it is read, and
 * [score] also what can be read of it.
 */
class TitleHit(val work: KnownWork, val quality: Float, val fame: Float, val score: Float)

/**
 * The most followed works with all their names, inside the app. It finds a work even when its title is badly
 * written, incomplete or in another language, and it finds similar works; both without using data.
 */
class TitleIndex(private val lines: () -> BufferedReader) {

    constructor(context: Context) : this({ context.assets.open("moku_titles.txt").bufferedReader() })

    private class Loaded(
        val works: List<KnownWork>,
        val tagNames: List<String>,
        val tagWeights: FloatArray,
        val vocabulary: List<String>,
        /** For each work, the words of each title as positions of [vocabulary]. */
        val words: List<List<IntArray>>,
        val compact: List<List<String>>,
    ) {
        val byId = works.associateBy { it.mangaDexId }

        /** By any of its names. When two works share one, it is of the most read. */
        val byName by lazy {
            HashMap<String, KnownWork>(compact.sumOf { it.size } * 2).also { names ->
                compact.forEachIndexed { rank, titles -> titles.forEach { if (it.isNotEmpty()) names.putIfAbsent(it, works[rank]) } }
                shorten(names)
            }
        }

        /**
         * Adds to [names] what goes before the colon, when it has a word that no other work has. Not of the least read:
         * there is surely something else called like that, more so when it is a single word.
         */
        private fun shorten(names: HashMap<String, KnownWork>) {
            val uses = IntArray(vocabulary.size)
            val last = IntArray(vocabulary.size) { -1 }
            words.forEachIndexed { rank, titles ->
                for (title in titles) {
                    for (word in title) {
                        if (last[word] != rank) uses[word]++
                        last[word] = rank
                    }
                }
            }
            works.take(WELL_READ).forEach { work ->
                work.shorts = work.titles.filterIndexed { at, title ->
                    val start = TitleMatch.words(head(title) ?: return@filterIndexed false)
                    val key = start.joinToString("")
                    val isItsOwn = words[work.rank][at].take(start.size).any { uses[it] == 1 && vocabulary[it].length > 3 }
                    isItsOwn && key.length > 4 && (start.size > 1 || work.rank < MOST_READ) && names.putIfAbsent(key, work) == null
                }.mapNotNull(::head)
            }
        }

        private fun head(title: String): String? =
            HEAD_ENDS.map(title::indexOf).filter { it > 0 }.minOrNull()?.let { title.take(it).trim() }
    }

    private val mutex = Mutex()

    @Volatile
    private var loaded: Loaded? = null

    private suspend fun data(): Loaded = loaded ?: mutex.withLock {
        loaded ?: withContext(Dispatchers.IO) { read() }.also { loaded = it }
    }

    private fun read(): Loaded = lines().use { reader ->
        val tagNames = reader.readLine().split('|')
        val vocabulary = LinkedHashMap<String, Int>()
        val works = ArrayList<KnownWork>(6000)
        val words = ArrayList<List<IntArray>>(6000)
        val compact = ArrayList<List<String>>(6000)
        val uses = IntArray(tagNames.size)
        val sounds = HashMap<String, String>()
        reader.forEachLine { line ->
            val parts = line.split('\t')
            if (parts.size < 4) return@forEachLine
            val tags = parts[2].split(',').mapNotNull { it.toIntOrNull() }.toIntArray()
            tags.forEach { uses[it]++ }
            val titles = parts[3].split('|')
            works += KnownWork(
                rank = works.size,
                mangaDexId = parts[0],
                demographic = when (parts[1][0]) {
                    'n' -> "shounen"
                    'j' -> "shoujo"
                    's' -> "seinen"
                    'o' -> "josei"
                    else -> null
                },
                origin = parts[1][1],
                languages = parts[1].drop(2),
                tags = tags,
                titles = titles,
            )
            val folded = titles.map { TitleMatch.words(it, sounds) }
            words += folded.map { title -> IntArray(title.size) { vocabulary.getOrPut(title[it]) { vocabulary.size } } }
            compact += folded.map { it.joinToString("") }
        }
        val weights = FloatArray(tagNames.size) { ln(works.size / (uses[it] + 1f)).coerceAtLeast(.1f) }
        Loaded(works, tagNames, weights, vocabulary.keys.toList(), words, compact)
    }

    /**
     * The best matches for what was typed. Among those that match, the most read go first: whoever writes "titan" or
     * "punch" wants the famous one. With [languages], what is complete in them goes before what is not.
     */
    suspend fun search(
        query: String,
        limit: Int = 40,
        atLeast: Float = TitleMatch.GOOD,
        languages: List<String> = emptyList(),
    ): List<TitleHit> {
        val data = data()
        return withContext(Dispatchers.Default) {
            val asked = TitleMatch.words(query)
            if (asked.isEmpty()) return@withContext emptyList()
            // Each word is compared once with every different word there is, not once per title.
            val near = asked.mapIndexed { index, word ->
                val isLast = index == asked.lastIndex
                val scores = FloatArray(data.vocabulary.size) { TitleMatch.word(word, data.vocabulary[it], isLast) }
                // A word on its own that exists is not a mistake for another one that looks like it.
                if (asked.size == 1 && scores.any { it == 1f }) {
                    for (i in scores.indices) if (scores[i] < PREFIX) scores[i] = 0f
                }
                scores
            }
            val weights = FloatArray(asked.size) { TitleMatch.weight(asked[it]) }
            val joined = asked.joinToString("")
            // The less that was typed, the more it depends on how well known the work is.
            val popularity = if (asked.size == 1) POPULARITY_ONE_WORD else POPULARITY
            data.works.mapNotNull { work ->
                var best = 0f
                var shown = 0f
                data.words[work.rank].forEachIndexed { index, title ->
                    val byWords = TitleMatch.byWords(weights, title.size, { TitleMatch.weight(data.vocabulary[title[it]]) }) { q, t ->
                        near[q][title[t]]
                    }
                    val score = max(byWords, TitleMatch.joined(joined, data.compact[work.rank][index]))
                    best = max(best, score)
                    // Somebody who types one word expects to see it in the title, not in another language of it.
                    shown = max(shown, if (index == 0 || score >= EXACT) score else score * .93f)
                }
                if (best < atLeast) return@mapNotNull null
                if (work.isMature && data.compact[work.rank].none { isItsName(joined, it) }) return@mapNotNull null
                val fame = shown + popularity * (1f - ln(work.rank + 1f) / ln(data.works.size + 1f)) + if (best >= EXACT) .1f else 0f
                TitleHit(work, best, fame, if (languages.isEmpty() || work.isWhole(languages)) fame else fame - .12f)
            }.sortedByDescending { it.score }.take(limit)
        }
    }

    /** What was typed is the name or most of its beginning, and not just a word that it has. */
    private fun isItsName(asked: String, title: String) =
        asked.length >= title.length * .6f && TitleMatch.joined(asked, title) >= .8f

    /** Finds works by any of their names, as [Editions.fold] writes them, and by their id. */
    class Names(val byName: (String) -> KnownWork?, val byId: (String) -> KnownWork?)

    suspend fun names(): Names {
        val data = data()
        return withContext(Dispatchers.Default) { Names(data.byName::get, data.byId::get) }
    }

    suspend fun work(mangaDexId: String): KnownWork? = data().byId[mangaDexId]

    /** Whether it is read as one long page, null for a work that is not in the list. */
    suspend fun isStrip(mangaDexId: String?, title: String): Boolean? {
        val names = names()
        val work = mangaDexId?.let(names.byId) ?: Editions.foldedNames(title).firstNotNullOfOrNull(names.byName) ?: return null
        val strip = data().tagNames.indexOf("Long Strip")
        return strip in work.tags
    }

    /** The most read ones that are complete in [languages], of one [kind] or of all. */
    suspend fun popular(languages: List<String>, limit: Int, kind: WorkFormat? = null): List<KnownWork> {
        val works = if (kind == null) data().works else having(listOfNotNull(kind.tagName), null, kind.originSigns)
        return works.asSequence().filter { !it.isMature && it.isWhole(languages) }.take(limit).toList()
    }

    /** All the works of the list with every one of [tags], the most read first, whether they can be read or not. */
    suspend fun having(tags: List<String>, demographic: String?, origins: String): List<KnownWork> {
        val data = data()
        val wanted = tags.map { tag -> data.tagNames.indexOfFirst { it.equals(tag, ignoreCase = true) } }
        return data.works.filter { work ->
            !work.isMature && wanted.all { it in work.tags } && (demographic == null || work.demographic == demographic) &&
                (origins.isEmpty() || work.origin in origins)
        }
    }

    /**
     * Works that share the most telling genres with another one: sharing "cooking" says more than sharing "action".
     * [genres] are the names the catalogue gives, for works that are not in the list.
     */
    suspend fun similar(
        mangaDexId: String?,
        title: String,
        genres: List<String>,
        demographic: String?,
        languages: List<String>,
        limit: Int = 24,
    ): List<KnownWork> {
        val data = data()
        return withContext(Dispatchers.Default) {
            // Opened in another source, only its name says which work it is.
            val known = mangaDexId?.let(data.byId::get) ?: Editions.foldedNames(title).firstNotNullOfOrNull(data.byName::get)
            val names = data.tagNames.map { it.lowercase() }
            val tags = known?.tags?.toSet()
                ?: genres.map { names.indexOf(it.trim().lowercase()) }.filter { it >= 0 }.toSet()
            if (tags.isEmpty()) return@withContext emptyList()
            val audience = known?.demographic ?: demographic
            val isStrip = names.indexOf("long strip") in tags
            val family = TitleMatch.words(known?.title ?: title).joinToString("")
            data.works.asSequence()
                .filter { !it.isMature && it.mangaDexId != mangaDexId && it !== known && (languages.isEmpty() || it.isWhole(languages)) }
                // Coloured editions and spin-offs are the same work, not a discovery.
                .filter { work ->
                    family.length < 4 || data.compact[work.rank].none { it.contains(family) || (it.length > 5 && family.contains(it)) }
                }
                .map { work ->
                    var shared = 0f
                    var all = 0f
                    tags.forEach { all += data.tagWeights[it] }
                    work.tags.forEach { if (it in tags) shared += data.tagWeights[it] else all += data.tagWeights[it] }
                    var score = shared / all
                    if (audience != null && work.demographic == audience) score += .1f
                    if ((names.indexOf("long strip") in work.tags) == isStrip) score += if (isStrip) .2f else .06f
                    score += .16f * (1f - work.rank / data.works.size.toFloat())
                    work to score
                }
                .sortedByDescending { it.second }.map { it.first }.take(limit).toList()
        }
    }

    internal companion object {
        /** How many of the works, which come in order, are known enough to be called by their short name. */
        private const val WELL_READ = 3000
        private const val MOST_READ = 550
        private val HEAD_ENDS = listOf(": ", " - ", " – ", " — ", " ~")

        private const val POPULARITY = .3f
        private const val POPULARITY_ONE_WORD = .6f
        private const val PREFIX = .9f
        private const val EXACT = .99f
        val FLAGS = mapOf("en" to 'e', "es" to 's', "es-la" to 'l', "ja" to 'j')
    }
}

/** How much two titles look alike to a person who writes by ear. */
object TitleMatch {
    /** From here up it is almost surely what was meant. */
    const val GOOD = .72f

    private val FILLERS = setOf(
        "a", "an", "the", "of", "to", "in", "on", "and", "no", "ni", "o", "wa", "ga",
        "el", "la", "los", "las", "de", "del", "di", "en", "y", "i", "un", "una",
    )
    private val DOUBLED = Regex("(.)\\1+")

    /** Words written as they sound: "Tokyo Ghoul" and "tokio gul" give the same. */
    fun words(title: String): List<String> = words(title, null)

    /** [known] keeps how each word sounds: in thousands of titles almost all are repeated. */
    internal fun words(title: String, known: MutableMap<String, String>?): List<String> {
        val words = CanonicalResolver.normalize(title.replace("'", "").replace("’", "").replace('×', ' '))
            .split(' ').filter { it.isNotEmpty() }
        // The "x" of "Spy x Family" is a sign and not a word: others write "SPY×FAMILY" or leave it out.
        return words.filterIndexed { at, word -> word != "x" || at == 0 || at == words.lastIndex }
            .map { word -> known?.getOrPut(word) { fold(word) } ?: fold(word) }
    }

    private fun fold(word: String): String {
        if (word.any(Char::isDigit) || word.any { it > 'z' }) return word
        return word
            .replace("ph", "f").replace("gh", "g").replace("sh", "s").replace("ck", "k").replace("qu", "k")
            .replace("ce", "se").replace("ci", "si").replace("ch", "x").replace('c', 'k')
            .replace("ou", "u").replace("oo", "u").replace("uu", "u")
            .replace('z', 's').replace('y', 'i').replace('v', 'b').replace("h", "")
            .replace(DOUBLED, "$1").ifEmpty { word }
    }

    internal fun weight(word: String): Float = if (word in FILLERS) .4f else 1f + min(word.length, 9) * .22f

    /** 0 to 1 between two words. [isPrefix]: the word may still be half typed. */
    internal fun word(asked: String, title: String, isPrefix: Boolean): Float {
        if (asked == title) return 1f
        if (asked.any(Char::isDigit) || title.any(Char::isDigit)) return 0f
        if (title.startsWith(asked) && asked.length >= 2) {
            return if (isPrefix) .93f else .78f
        }
        val longest = max(asked.length, title.length)
        val allowed = when {
            longest <= 3 -> 0
            longest <= 5 -> 1
            longest <= 8 -> 2
            else -> 3
        }
        if (allowed == 0 || kotlin.math.abs(asked.length - title.length) > allowed) return 0f
        val distance = distance(asked, title)
        return if (distance > allowed) 0f else 1f - distance * 1.05f / longest
    }

    /** Every word that was typed has to appear; the words of the title that nobody typed count much less. */
    internal inline fun byWords(
        weights: FloatArray,
        titleSize: Int,
        titleWeight: (Int) -> Float,
        near: (Int, Int) -> Float,
    ): Float {
        if (titleSize == 0) return 0f
        var found = 0f
        var total = 0f
        var used = 0L
        for (q in weights.indices) {
            var best = 0f
            var at = -1
            for (t in 0 until min(titleSize, 63)) {
                val value = near(q, t)
                if (value > best && used and (1L shl t) == 0L) {
                    best = value
                    at = t
                }
            }
            if (at >= 0) used = used or (1L shl at)
            found += best * weights[q]
            total += weights[q]
        }
        var covered = 0f
        var length = 0f
        for (t in 0 until titleSize) {
            val value = titleWeight(t)
            length += value
            if (t < 63 && used and (1L shl t) != 0L) covered += value
        }
        return found / total * (.86f + .14f * covered / length)
    }

    /** For titles written with the spaces in another place: "onepiece", "chainsawman". */
    internal fun joined(asked: String, title: String): Float {
        if (asked.length < 4 || title.length < 4) return if (asked == title) 1f else 0f
        if (asked == title) return 1f
        if (title.startsWith(asked)) return .88f + .1f * asked.length / title.length
        val longest = max(asked.length, title.length)
        val allowed = longest / 4
        if (kotlin.math.abs(asked.length - title.length) > allowed) return 0f
        val distance = distance(asked, title)
        return if (distance > allowed) 0f else 1f - distance * 1.1f / longest
    }

    /** The same measure for one title, for the shelf and for what other catalogues answer. */
    fun score(query: String, title: String): Float {
        val asked = words(query)
        val words = words(title)
        if (asked.isEmpty() || words.isEmpty()) return 0f
        val weights = FloatArray(asked.size) { weight(asked[it]) }
        return max(
            byWords(weights, words.size, { weight(words[it]) }) { q, t -> word(asked[q], words[t], q == asked.lastIndex) },
            joined(asked.joinToString(""), words.joinToString("")),
        )
    }

    /** Edits between two words; two swapped letters count as one. */
    private fun distance(a: String, b: String): Int {
        var before = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) value = min(value, before[j - 2] + 1)
                current[j] = value
            }
            val free = before
            before = previous
            previous = current
            current = free
        }
        return previous[b.length]
    }
}
