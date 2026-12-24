package app.mokumoku.source

import eu.kanade.tachiyomi.source.model.SChapter
import kotlin.math.floor

/**
 * The address of a chapter that another source lends to a work. It says who lends it, so its pages are asked there;
 * for everything else (progress, downloads, copies) it is one more chapter of the work.
 */
object Borrowed {
    private const val SCHEME = "mokumoku://"

    fun isBorrowed(url: String) = url.startsWith(SCHEME)

    fun address(source: Long, url: String) = "$SCHEME$source/$url"

    /** Who lends it, or null when it belongs to the source of the work. */
    fun lender(url: String): Long? = if (isBorrowed(url)) url.removePrefix(SCHEME).substringBefore('/').toLongOrNull() else null

    fun original(url: String): String = if (isBorrowed(url)) url.removePrefix(SCHEME).substringAfter('/') else url

    /** The chapter as its own source knows it. */
    fun asGiven(chapter: SChapter): SChapter {
        if (!isBorrowed(chapter.url)) return chapter
        return SChapter.create().also {
            it.copyFrom(chapter)
            it.url = original(chapter.url)
        }
    }
}

/** Makes one list out of what several sources have of the same work. */
object ChapterMix {
    class Item<T>(val chapter: T, val number: Float)

    /**
     * What [other] has and is not among [own]. A chapter in parts (10.1, 10.2) is the same as the whole one, and a number
     * far from all the rest is not a chapter: some names carry a year or a date.
     */
    fun <T> missing(own: List<Float>, other: List<Item<T>>): List<Item<T>> {
        val known = own.filter { it >= 0 }.mapTo(HashSet()) { floor(it).toInt() }
        val last = known.maxOrNull() ?: 0
        val numbers = other.map { it.number }.filter { it >= 1 }.distinct().sorted()
        val near = numbers.filterIndexedTo(HashSet()) { index, number ->
            number <= last + CLOSE ||
                (index > 0 && number - numbers[index - 1] <= CLOSE) ||
                (index < numbers.lastIndex && numbers[index + 1] - number <= CLOSE)
        }
        return other.filter { it.number in near && floor(it.number).toInt() !in known }.distinctBy { it.number }
    }

    /** What a source has, and the whole numbers that it is already lending. */
    class Offer<T>(val items: List<Item<T>>, val lent: Set<Int> = emptySet()) {
        val whole: Set<Int> get() = items.mapTo(HashSet()) { floor(it.number).toInt() }
    }

    /**
     * [own] with what it lacks and the [offers] have. Who already lends a chapter goes on lending it; the rest comes from
     * the first one that has it.
     */
    fun <T> join(own: List<Item<T>>, offers: List<Offer<T>>): List<T> {
        val have = own.mapTo(ArrayList()) { it.number }
        val lent = ArrayList<Item<T>>()
        fun take(items: List<Item<T>>) {
            val missing = missing(have, items)
            lent += missing
            missing.mapTo(have) { it.number }
        }
        offers.forEach { offer -> take(offer.items.filter { floor(it.number).toInt() in offer.lent }) }
        offers.forEach { take(it.items) }
        return weave(own, lent)
    }

    /** Whether the numbers of a list say which chapters it lacks. */
    fun canGrow(numbers: List<Float>, names: List<String>): Boolean =
        numbers.count { it >= 0 } * 2 >= numbers.size && !isByVolumes(names) && !restarts(numbers, names)

    /**
     * The first one, of [count] chapters from the oldest to the newest, from which all of them open. Some sites keep the
     * whole list and lost the pages of the oldest ones: looking at a few finds out where. [opens] answers for several.
     */
    suspend fun opensFrom(count: Int, opens: suspend (List<Int>) -> List<Boolean>): Int {
        var shut = -1
        var open = count - 1
        var asked = listOf(0, open / 2).filter { it < open }.distinct()
        while (asked.isNotEmpty()) {
            val answers = asked.zip(opens(asked))
            answers.lastOrNull { !it.second }?.let { shut = it.first }
            answers.firstOrNull { it.second && it.first > shut }?.let { open = it.first }
            if (shut < 0) return 0
            val between = open - shut - 1
            asked = if (between < CLOSE) emptyList() else (1..AT_ONCE).map { shut + it * (between + 1) / (AT_ONCE + 1) }.filter { it > shut }.distinct()
        }
        return open
    }

    /** How many chapters are not there from the first one to the last one. */
    fun holes(numbers: List<Float>): Int {
        val known = numbers.filter { it >= 1 }.mapTo(HashSet()) { floor(it).toInt() }
        return (known.maxOrNull() ?: 0) - known.size
    }

    /**
     * Whether the count begins again with each season, given the [numbers] in the order of the source: then the same
     * number is more than one chapter, and says nothing about the lists that never begin again. The extras have a count
     * of their own, and are told apart by their [names].
     */
    fun restarts(numbers: List<Float>, names: List<String> = emptyList()): Boolean {
        val known = numbers.filterIndexed { index, number -> number >= 0 && names.getOrNull(index)?.let(EXTRA::containsMatchIn) != true }
        val steps = known.zipWithNext { a, b -> b.compareTo(a) }
        val oldestFirst = if (steps.count { it > 0 } >= steps.count { it < 0 }) known else known.asReversed()
        val seen = HashSet<Int>()
        var highest = 0f
        val again = oldestFirst.count { number ->
            val isBehind = number < highest - CLOSE
            highest = maxOf(highest, number)
            !seen.add(floor(number).toInt()) && isBehind
        }
        return again >= FEW && again * 25 >= known.size
    }

    /** The list with the lent ones in their place, in the order in which the source gives its own. */
    fun <T> weave(own: List<Item<T>>, lent: List<Item<T>>): List<T> {
        if (lent.isEmpty()) return own.map { it.chapter }
        val known = own.map { it.number }.filter { it >= 0 }
        val steps = known.zipWithNext { a, b -> b.compareTo(a) }
        if (steps.count { it > 0 } > steps.count { it < 0 }) return weaveNewestFirst(own.asReversed(), lent).asReversed()
        return weaveNewestFirst(own, lent)
    }

    private fun <T> weaveNewestFirst(own: List<Item<T>>, lent: List<Item<T>>): List<T> {
        val places = own.indices.filter { own[it].number >= 0 }
        val before = HashMap<Int, MutableList<T>>()
        for (item in lent.sortedByDescending { it.number }) {
            val lower = places.filter { own[it].number < item.number }.maxByOrNull { own[it].number }
            val upper = places.lastOrNull { own[it].number > item.number }
            before.getOrPut(lower ?: upper?.plus(1) ?: own.size) { mutableListOf() } += item.chapter
        }
        return buildList {
            for (index in 0..own.size) {
                before[index]?.let(::addAll)
                own.getOrNull(index)?.let { add(it.chapter) }
            }
        }
    }

    /**
     * Who to ask for what [own] lacks: first the one that reaches the newest chapter, then whoever fills the most of what
     * is still missing. Those of [current] stay while they do as well as any other, so that chapters do not change of
     * source each time.
     */
    fun <K> lenders(own: List<Float>, others: List<Pair<K, List<Float>>>, current: Set<K> = emptySet()): List<K> {
        val fresh = pick(own, others, emptyList())
        val kept = pick(own, others, pick(own, others.filter { it.first in current }, emptyList()))
        return if (covers(own, others, kept) >= covers(own, others, fresh)) kept else fresh
    }

    private fun <K> pick(own: List<Float>, others: List<Pair<K, List<Float>>>, first: List<K>): List<K> {
        val chosen = first.toMutableList()
        while (chosen.size < MAX_LENDERS) {
            val have = have(own, others, chosen)
            val next = others.filter { it.first !in chosen }
                .map { it.first to added(have, it.second) }
                .filter { it.second.isNotEmpty() }
                .maxWithOrNull(compareBy({ it.second.max() }, { it.second.size })) ?: break
            chosen += next.first
        }
        return chosen
    }

    private fun added(have: List<Float>, numbers: List<Float>) = missing(have, numbers.map { Item(Unit, it) }).map { it.number }

    private fun <K> have(own: List<Float>, others: List<Pair<K, List<Float>>>, chosen: List<K>): List<Float> =
        chosen.fold(own) { have, key -> have + added(have, others.first { it.first == key }.second) }

    private fun <K> covers(own: List<Float>, others: List<Pair<K, List<Float>>>, chosen: List<K>): Int =
        have(own, others, chosen).filter { it >= 1 }.mapTo(HashSet()) { floor(it).toInt() }.size

    /** The numbers of a list of volumes are not those of its chapters: the two do not mix. */
    fun isByVolumes(names: List<String>): Boolean = names.isNotEmpty() && names.count { VOLUME.containsMatchIn(it) } * 2 > names.size

    private val VOLUME = Regex("""^\s*(?:tomo|volumen|volume|vol)\b\.?\s*\d+(?!.*(?:cap|ch|ep|#))""", RegexOption.IGNORE_CASE)

    private val EXTRA = Regex(
        """\b(?:extras?|especial(?:es)?|specials?|bonus|omakes?|side ?stor(?:y|ies)|gaiden|ep[ií]log(?:o|ue)|spin-?off)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** How far from the others a number can be and still follow them. */
    private const val CLOSE = 3
    private const val FEW = 5

    /** How many chapters are opened at the same time to see from which one on they can be read. */
    private const val AT_ONCE = 4

    /** Each one is one more request every time that the work is refreshed. */
    const val MAX_LENDERS = 3
}
