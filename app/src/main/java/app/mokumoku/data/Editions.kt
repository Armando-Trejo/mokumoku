package app.mokumoku.data

import androidx.compose.runtime.Immutable
import app.mokumoku.source.MangaDexChapters
import app.mokumoku.source.MokuMemo
import tachiyomi.domain.manga.model.Manga
import kotlin.math.min

/** What a source has of a work, from the numbers of its chapters. */
@Immutable
data class Coverage(val count: Int, val first: Int, val last: Int, val isWhole: Boolean) {
    /** Chapters that serve to follow the story: without the first ones they are worth half, and those of its end even less. */
    val value get() = count * when {
        first <= 1 -> if (isWhole) 1f else .7f
        first <= last / 10 -> .5f
        else -> .3f
    }

    /** How many chapters are not here, from the first one to the last one that is known. None when it can be followed. */
    val missing get() = if (isWhole || count == 0) 0 else (last - count + if (first == 0) 1 else 0).coerceAtLeast(1)

    companion object {
        val NONE = Coverage(0, 0, 0, false)

        /** The same chapter from two groups counts once. Without numbers, each one counts. */
        fun of(numbers: List<Float>): Coverage {
            if (numbers.isEmpty()) return NONE
            val known = numbers.filter { it >= 0f }
            if (known.size < numbers.size / 2f) return Coverage(numbers.size, 1, numbers.size, true)
            val whole = known.map { it.toInt() }.distinct()
            return Coverage(whole.size, whole.min(), whole.max(), MangaDexChapters.isWhole(known))
        }
    }
}

/** A work as one source lists it. */
@Immutable
data class Edition(
    val manga: Manga,
    val sourceName: String,
    /** Place of its language among those of the reader, or [ENGLISH] when it is only a last resort. */
    val language: Int = 0,
    /** Place in the answer of its source. */
    val position: Int = 0,
    /** The source said it begins late or has few chapters. */
    val isPartial: Boolean = false,
    /** 0 to 1: how often its source answers. */
    val trust: Float = .5f,
    val coverage: Coverage? = null,
) {
    val key get() = "${manga.source}:${manga.url}"
    val isEnglishOnly get() = language == ENGLISH

    /** In a language that the reader did not choose. */
    val isForeign get() = language >= OTHER

    companion object {
        const val ENGLISH = 99

        /** Neither one of the reader's languages nor English. */
        const val OTHER = 98
    }
}

/** The same work in all the sources that have it, the best edition first. */
@Immutable
class FoundWork(
    val key: String,
    val known: KnownWork?,
    val editions: List<Edition>,
    val quality: Float,
    val score: Float,
    /** Its page in the catalogue, when it has no chapters there but does have the good name and cover. */
    private val portrait: Manga? = null,
) {
    val best get() = editions.first()

    /** The catalogue has the cleanest names and covers, even when another source is better to read. */
    val face: Manga get() = editions.firstOrNull { it.manga.mangaDexId() != null }?.manga ?: portrait
        ?: known?.let { best.manga.copy(ogTitle = it.title) } ?: best.manga

    fun withPortrait(portrait: Manga?) = if (portrait == null) this else FoundWork(key, known, editions, quality, score, portrait)
    val sources get() = editions.distinctBy { it.manga.source }.size
}

internal fun Manga.mangaDexId() = MokuMemo.from(memo).mangaDexId

/**
 * Knows when two results of different sources are the same work. No source gives a common id, so the signature is made
 * here: any of the names of the work, its author and, for what is not known, the drawing of its cover.
 */
object Editions {
    private val BRACKETS = Regex("[(\\[{【][^)\\]}】]*[)\\]}】]")
    private val NOISE = setOf(
        "manga", "manhwa", "manhua", "comic", "webtoon", "espanol", "spanish", "castellano", "latino", "esp", "es",
        "sub", "completo", "completa", "complete", "finalizado", "finalizada", "hd", "hq", "oficial", "official", "raw",
        "english", "eng", "en", "ingles", "scan", "online", "serializacion", "remasterizado",
    )

    /** At the end and without brackets only these are surely not the name: "Sword Art Online" is whole. */
    private val NOISE_AT_END = setOf("manga", "manhwa", "manhua", "webtoon", "espanol", "spanish", "castellano", "latino", "completo")
    private val VARIANTS = setOf(
        "color", "colored", "coloured", "colour", "coloreado", "colorized", "colores", "doujinshi", "doujin", "dj",
        "anthology", "antologia", "oneshot", "spinoff", "databook", "guidebook", "artbook", "fanbook", "parody", "parodia",
        "fanmade", "fancomic", "pilot", "piloto", "crossover", "gaiden", "4koma", "yonkoma", "extras", "omake",
    )

    /** These are also words of normal titles: they only count at the end or between brackets. */
    private val VARIANTS_AT_END = setOf("novel", "novela", "ln", "wn", "fan", "special", "especial", "extra", "ai")
    private val PAIRS = listOf("one shot", "spin off", "full color", "a color", "fan made", "fan comic", "light novel")
    private val UNKNOWN_AUTHORS = setOf("unknown", "desconocido", "updating", "actualizando", "na", "autor", "author")

    /** Without "(Manga)", "[Español]" and other things that are not the name. */
    fun clean(title: String): String {
        val bare = BRACKETS.replace(title) { match ->
            val words = CanonicalResolver.normalize(match.value).split(' ').filter(String::isNotEmpty)
            if (words.all { it in NOISE }) " " else match.value
        }
        val written = bare.trim().split(Regex("\\s+"))
        // "Sousou no Frieren ES" says in which language it is.
        val words = if (written.size > 1 && written.last() == "ES") written.dropLast(1) else written
        val end = words.indexOfLast { CanonicalResolver.normalize(it).let { word -> word.isNotEmpty() && word !in NOISE_AT_END } }
        return (if (end < 0) words else words.take(end + 1)).joinToString(" ").trim(' ', '-', '–', '|', ':').ifEmpty { title }
    }

    /** How much [title] looks like [query], whether or not they say "manga" or the like at the end. */
    fun score(query: String, title: String): Float {
        val bare = clean(title)
        return maxOf(TitleMatch.score(query, bare), TitleMatch.score(clean(query).ifBlank { query }, bare))
    }

    private val GLUED = Regex("(?<=[\\p{Ll}])(?=[\\p{Lu}])|(?<=[\\p{Lu}])(?=[\\p{Lu}][\\p{Ll}])")

    /** "SpyXFamily" and "SPY×FAMILY" with their words apart, as almost all the sources write them. */
    fun spaced(title: String): String {
        val name = title.replace("×", " x ").replace(Regex("\\s+"), " ").trim()
        return if (' ' in name) name else name.replace(GLUED, " ")
    }

    /** What to ask the sources for: [first], and those of its other [names] that are not one more spelling of it. */
    fun queries(first: String, names: List<String>, most: Int): List<String> {
        // What a site adds in brackets is not found in any other: "One Piece (Todos los capítulos)".
        val outside = BRACKETS.replace(first, " ").trim()
        val bare = clean(if (variant(first).isEmpty() && outside.count(Char::isLetter) > 2) outside else first)
        val apart = spaced(bare)
        // "ReLIFE" is a name of its own; with three pieces or more, somebody took the spaces out.
        val chosen = if (apart.count { it == ' ' } > 1) mutableListOf(apart, bare) else mutableListOf(bare, apart)
        for (name in names) {
            // In letters every source can look for.
            if (name.any { it.isLetter() && it > 'ɏ' } || name.length !in 3..70) continue
            if (variant(name).isNotEmpty()) continue
            if (chosen.none { TitleMatch.score(it, name) > .7f || TitleMatch.score(name, it) > .7f }) chosen += spaced(name)
        }
        return chosen.distinctBy(CanonicalResolver::normalize).take(most)
    }

    /** Written so that the ways of spelling the same name give the same. */
    fun fold(title: String): String = TitleMatch.words(spaced(clean(title))).joinToString("")

    /** Every name written in one title: "Shingeki no Kyojin (Attack on Titan)" or "Name / Other name" have two. */
    fun foldedNames(title: String): List<String> {
        val whole = fold(title)
        val asIs = TitleMatch.words(title).joinToString("")
        if (variant(title).isNotEmpty() || PART.containsMatchIn(CanonicalResolver.normalize(title))) return listOf(whole, asIs).distinct()
        val inside = BRACKETS.findAll(title).map { it.value.drop(1).dropLast(1) }
        val outside = BRACKETS.replace(title, " ")
        val pieces = (sequenceOf(outside) + inside).flatMap { it.split(" / ", "|", "~") }
        return (listOf(whole, asIs) + pieces.map(::fold).filter { it.length > 3 }).distinct()
    }

    private val PART = Regex("\\b(season|temporada|part|parte|vol|volumen|volume|arc|arco|side|story|historia)\\b|\\b\\d+\\s*$")

    /** The words that make it another version of a work: in colour, by fans, a single chapter… */
    fun variant(title: String): Set<String> {
        val normal = CanonicalResolver.normalize(title)
        val words = normal.split(' ')
        val inside = BRACKETS.findAll(title).flatMap { CanonicalResolver.normalize(it.value).split(' ') }.toSet()
        return buildSet {
            words.drop(1).filterTo(this) { it in VARIANTS }
            (inside + words.drop(1).takeLast(1)).filterTo(this) { it in VARIANTS_AT_END || it in VARIANTS }
            PAIRS.filterTo(this) { " $normal ".contains(" $it ") && normal != it }
        }
    }

    /** False only when both are known and share no name: each source writes them in its own order. */
    fun mayBeSameAuthor(one: String?, other: String?): Boolean {
        val a = names(one)
        val b = names(other)
        return a.isEmpty() || b.isEmpty() || a.any { name -> b.any { it == name || TitleMatch.word(name, it, false) > .8f } }
    }

    private fun names(author: String?): Set<String> = TitleMatch.words(author.orEmpty())
        .filterTo(mutableSetOf()) { it.length > 2 && it !in UNKNOWN_AUTHORS_FOLDED }

    private val UNKNOWN_AUTHORS_FOLDED = UNKNOWN_AUTHORS.flatMap(TitleMatch::words).toSet()

    /** Whether [edition] is the work that has these [names], and not a version or a relative of it. */
    fun isSameWork(names: List<String>, author: String?, edition: Manga): Boolean {
        val title = edition.ogTitle
        if (!mayBeSameAuthor(author, edition.ogAuthor)) return false
        if (variant(title) != variant(names.first())) return false
        val folded = fold(title)
        val wanted = names.map(::fold).toSet()
        if (foldedNames(title).any { it in wanted }) return true
        val digits = title.filter(Char::isDigit)
        return folded.length > 6 && names.any { name ->
            name.filter(Char::isDigit) == digits && TitleMatch.joined(folded, fold(name)).let { score ->
                // The beginning of a longer title is another work.
                score > .93f && kotlin.math.abs(fold(name).length - folded.length) <= 2
            }
        }
    }

    private class Group(val key: String, val known: KnownWork?) {
        val editions = mutableListOf<Edition>()
        val author get() = editions.firstNotNullOfOrNull { edition -> edition.manga.ogAuthor?.takeIf { names(it).isNotEmpty() } }
    }

    /**
     * One entry per work, those that look most like [query] first. What does not look like it is left out: many sources
     * answer with anything rather than with nothing. [prints] are the signatures of the covers already looked at.
     */
    fun group(
        query: String,
        editions: Collection<Edition>,
        known: (String) -> KnownWork?,
        byId: (String) -> KnownWork?,
        hits: Map<String, TitleHit> = emptyMap(),
        prints: Map<String, Long> = emptyMap(),
        atLeast: Float = TitleMatch.GOOD,
    ): List<FoundWork> {
        val groups = LinkedHashMap<String, Group>()
        // Those with a certain id open the groups, and the rest join them.
        for (edition in editions.sortedBy { if (it.manga.mangaDexId() != null) 0 else 1 }) {
            val folded = fold(edition.manga.ogTitle)
            if (folded.isEmpty()) continue
            val id = edition.manga.mangaDexId()
            val work = if (id != null) byId(id) else foldedNames(edition.manga.ogTitle).firstNotNullOfOrNull(known)
            var key = work?.let { "md-${it.mangaDexId}" } ?: "t-$folded"
            if (id != null && work == null && groups[key]?.editions.orEmpty().any { it.manga.mangaDexId() != null }) key = "md-$id"
            // Two works with the same name: the author tells them apart.
            var turn = 0
            var place = key
            while (groups[place]?.let { !mayBeSameAuthor(it.author, edition.manga.ogAuthor) } == true) place = "$key-${++turn}"
            groups.getOrPut(place) { Group(place, work.takeIf { turn == 0 }) }.editions.let { list ->
                if (list.none { it.key == edition.key }) list += edition
            }
        }
        val wantedVariant = variant(query) + CanonicalResolver.normalize(query).split(' ')
        return joinByCover(groups.values.toList(), prints).mapNotNull { group ->
            val hit = group.known?.let { hits[it.mangaDexId] }
            val titles = group.known?.names.orEmpty() + group.editions.map { clean(it.manga.ogTitle) }
            val quality = maxOf(hit?.quality ?: 0f, titles.maxOf { score(query, it) })
            if (quality < atLeast) return@mapNotNull null
            val inOrder = group.editions.sortedWith(ORDER)
            val top = best(inOrder) ?: inOrder.first()
            val ordered = listOf(top) + inOrder.filter { it.key != top.key }
            var score = maxOf(hit?.fame ?: 0f, quality + if (quality >= .99f) .1f else 0f)
            // In many sources: it is known, even if it is not in the list.
            score += min(ordered.distinctBy { it.manga.source }.size - 1, 6) * .02f
            if (variant(group.editions.first().manga.ogTitle).any { it !in wantedVariant }) score -= .35f
            if (ordered.all { it.isForeign }) score -= .06f
            FoundWork(group.key, group.known, ordered, quality, score)
        }.sortedByDescending { it.score }
    }

    /** The same cover under two names is the same work, unless one is in colour or the authors differ. */
    private fun joinByCover(groups: List<Group>, prints: Map<String, Long>): List<Group> {
        if (prints.isEmpty()) return groups
        val seen = groups.flatMap { group -> group.editions.mapNotNull { e -> prints[e.key]?.let { it to e.manga.source } } }
        // A source that repeats a cover is showing its "no image".
        val blanks = seen.groupBy { it }.filterValues { it.size > 1 }.keys.map { it.first }.toSet()
        val result = mutableListOf<Group>()
        for (group in groups) {
            val own = group.editions.mapNotNull { prints[it.key] }.filter { it !in blanks }
            val twin = result.firstOrNull { other ->
                (group.known == null || other.known == null) && mayBeSameAuthor(group.author, other.author) &&
                    variant(group.editions.first().manga.ogTitle) == variant(other.editions.first().manga.ogTitle) &&
                    other.editions.any { e -> prints[e.key]?.let { it !in blanks && own.any { mine -> CoverPrint.isSame(mine, it) } } == true }
            }
            if (twin == null) {
                result += group
            } else {
                twin.editions += group.editions
            }
        }
        return result
    }

    /** Before looking inside: the reader's language, what is known to be whole, and the sources that answer. */
    val ORDER: Comparator<Edition> = Comparator<Edition> { a, b -> a.isForeign.compareTo(b.isForeign) }
        .thenBy { it.isPartial }.thenBy { it.manga.mangaDexId() == null }.thenBy { it.language }
        .thenByDescending { it.trust }.thenBy { it.position }

    /** A row that is already on the screen gives up its place only to one that is clearly better: a finger may be on its way. */
    fun settle(before: List<FoundWork>, now: List<FoundWork>): List<FoundWork> {
        val places = before.withIndex().associate { (index, work) -> work.key to index }
        val list = now.filter { it.key in places }.sortedBy { places.getValue(it.key) }.toMutableList()
        for (at in 1..list.lastIndex) {
            var place = at
            while (place > 0 && list[place].score > list[place - 1].score + CLEARLY) {
                list.add(place - 1, list.removeAt(place))
                place--
            }
        }
        now.filterNot { it.key in places }.forEach { work ->
            val place = list.indexOfFirst { it.score < work.score }
            list.add(if (place < 0) list.size else place, work)
        }
        return list
    }

    private const val CLEARLY = .08f

    /**
     * The one to read, once their chapters are known: the most complete, and among those that are nearly as complete one
     * that is up to date, the first for [ORDER].
     */
    fun best(editions: List<Edition>): Edition? {
        val readable = editions.filter { it.coverage == null || it.coverage.count > 0 }
        val own = readable.filterNot { it.isForeign }.ifEmpty { readable }
        val most = own.maxOfOrNull { it.coverage?.value ?: 0f } ?: return null
        if (most == 0f) return own.minWithOrNull(ORDER)
        val complete = own.filter { (it.coverage?.value ?: 0f) >= most * .85f }
        val newest = complete.groupBy { it.language }.mapValues { (_, all) -> newest(all.mapNotNull { it.coverage }) }
        return complete.minWithOrNull(
            compareBy<Edition> { it.coverage?.isWhole != true }
                .thenBy { it.language }
                .thenBy { (it.coverage?.last ?: 0) < newest.getValue(it.language) - 1 }
                .then(compareBy(ORDER) { it.copy(isPartial = false) }),
        )
    }

    /**
     * The last chapter there is. Where nothing is missing the last number is right, however far ahead of the others it is;
     * otherwise, one that nobody else comes near to is a mistake of its source.
     */
    private fun newest(all: List<Coverage>): Int {
        all.filter { it.isWhole }.maxOfOrNull { it.last }?.let { return it }
        val sorted = all.map { it.last }.sortedDescending()
        return sorted.zipWithNext().firstOrNull { (one, other) -> one - other <= 10 }?.first ?: sorted.lastOrNull() ?: 0
    }

    /** Whether it is worth leaving what is open for [other]: more than a couple of new chapters. */
    fun isMuchBetter(current: Coverage, other: Coverage): Boolean =
        other.count > 0 && (current.count == 0 || other.value >= current.value * 1.3f + 3)
}
