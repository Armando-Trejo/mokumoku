package app.mokumoku.source

import app.mokumoku.core.MangaLanguage
import app.mokumoku.data.chapterLabel
import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.OffsetDateTime

/** Turns every upload of a work into one ordered list, without losing any chapter on the way. */
internal object MangaDexChapters {
    const val MANGA_KEY = "mokumoku.manga"

    /** A chapter that exists in some language, with the volume it belongs to when somebody noted it. */
    data class Known(val volume: String?, val chapter: Float)

    private class Entry(val data: MdChapter, val volume: String?, val number: Float)

    /**
     * One entry per chapter: the preferred language wins, then the most recent upload.
     * [resets] is for works that start again at chapter 1 on every volume: those are numbered in a row.
     */
    fun pick(
        mangaId: String,
        all: List<MdChapter>,
        languages: List<MangaLanguage>,
        known: List<Known> = emptyList(),
        resets: Boolean = false,
    ): List<SChapter> {
        val order = languages.withIndex().associate { (index, value) -> value.code to index }
        fun rank(chapter: MdChapter) = order[chapter.attributes.translatedLanguage] ?: Int.MAX_VALUE
        val best = compareBy<MdChapter>(::rank).thenByDescending { it.attributes.publishAt.orEmpty() }

        val readable = all.filter { it.attributes.externalUrl == null && it.attributes.pages > 0 }
        val (numbered, loose) = readable.partition { it.number != null }
        val chosen = numbered.groupBy { (if (resets) it.volume else null) to it.number }.map { (_, options) -> options.minWith(best) }
        val everything = known + numbered.map { Known(it.volume, it.number!!) }
        val entries = if (resets) {
            val running = runningNumbers(everything)
            chosen.map { Entry(it, it.volume, running.getValue(Known(it.volume, it.number!!))) }
        } else {
            val volumes = volumesByChapter(everything)
            chosen.map { Entry(it, it.volume ?: volumes[it.number], it.number!!) }
        }

        // Extras have no number: each one is kept, in the reader's best language only.
        val language = loose.minOfOrNull(::rank)
        val extras = loose.filter { rank(it) == language }
            .groupBy { it.volume to it.attributes.title.orEmpty().trim().lowercase() }
            .map { (_, options) -> options.minWith(best) }
            .sortedBy { it.attributes.publishAt.orEmpty() }
        val list = (entries + placeExtras(extras, entries)).sortedByDescending { it.number }
        return list.map { it.toSChapter(mangaId) }
    }

    private fun placeExtras(extras: List<MdChapter>, entries: List<Entry>): List<Entry> {
        val used = entries.mapTo(mutableSetOf()) { it.number }
        val last = entries.maxOfOrNull { it.number }
        return extras.mapIndexed { index, extra ->
            val isPrologue = PROLOGUE.containsMatchIn(extra.attributes.title.orEmpty())
            var number = when {
                last == null -> index + 1f
                isPrologue -> 0f
                else -> entries.filter { it.volume != null && it.volume == extra.volume }.maxOfOrNull { it.number } ?: last
            }
            var step = 0
            val base = number
            // Right after the chapter it follows: 12.01, 12.02…
            while (number in used) number = base + ++step / 100f
            used += number
            Entry(extra, extra.volume, number)
        }
    }

    /** Most uploads leave the volume empty; it is taken from the others, or from the chapters around it. */
    fun volumesByChapter(known: List<Known>): Map<Float, String> {
        val noted = known.filter { it.volume != null }.groupBy { it.chapter }
            .mapValues { (_, options) -> options.groupingBy { it.volume!! }.eachCount().maxBy { it.value }.key }
        val result = noted.toMutableMap()
        val numbers = known.map { it.chapter }.distinct().sorted()
        val before = arrayOfNulls<String>(numbers.size)
        var current: String? = null
        numbers.forEachIndexed { index, number ->
            current = noted[number] ?: current
            before[index] = current
        }
        current = null
        for (index in numbers.indices.reversed()) {
            current = noted[numbers[index]] ?: current
            val volume = current
            if (volume != null && volume == before[index]) result.putIfAbsent(numbers[index], volume)
        }
        return result
    }

    /**
     * The volume under which each chapter of a list is shown. Uploads often carry a wrong one (34, 33, 35, 34):
     * those that break the order follow the chapter before them, so every volume appears only once.
     */
    fun tidyVolumes(volumes: List<String?>): List<String?> {
        val forward = inOrder(volumes)
        val backward = inOrder(volumes.asReversed())
        return if (backward.first > forward.first) backward.second.asReversed() else forward.second
    }

    private fun inOrder(volumes: List<String?>): Pair<Int, List<String?>> {
        val numbers = volumes.map { it?.toFloatOrNull() }
        val times = numbers.filterNotNull().groupingBy { it }.eachCount()
        // The run that never goes back and keeps the most uploads; volumes named more often weigh more.
        val previous = IntArray(volumes.size) { -1 }
        val best = sortedMapOf<Float, Pair<Int, Int>>()
        numbers.forEachIndexed { index, number ->
            if (number == null) return@forEachIndexed
            val before = best.headMap(Math.nextUp(number)).values.maxByOrNull { it.first }
            previous[index] = before?.second ?: -1
            best[number] = (before?.first ?: 0) + times.getValue(number) to index
        }
        val end = best.values.maxByOrNull { it.first }
        val kept = generateSequence(end?.second) { previous[it].takeIf { at -> at >= 0 } }.toSet()
        val last = kept.maxOrNull() ?: return 0 to volumes
        var current = volumes[kept.min()]
        val tidy = volumes.mapIndexed { index, volume ->
            if (index in kept) current = volume
            if (index > last && volume == null) null else current
        }
        return end!!.first to tidy
    }

    /** Whether a story can be followed: it begins at the first chapter and there are no big holes. No numbers: one-shots. */
    fun isWhole(numbers: List<Float>): Boolean {
        val whole = numbers.map { it.toInt() }.distinct()
        if (whole.isEmpty()) return true
        return whole.min() <= 1 && whole.size >= (whole.max() - whole.min() + 1) * .75f
    }

    /** Volume 2, chapter 1 comes after the last one of volume 1. Halves stay halves. */
    fun runningNumbers(known: List<Known>): Map<Known, Float> {
        var count = 0
        return known.distinct()
            .sortedWith(compareBy<Known> { it.volume?.toFloatOrNull() ?: Float.MAX_VALUE }.thenBy { it.chapter })
            .associateWith { item ->
                val fraction = item.chapter % 1f
                if (fraction == 0f) (++count).toFloat() else count + fraction
            }
    }

    /** MangaDex sends lists instead of objects when the keys are 0, 1, 2… or when there is nothing. */
    fun known(aggregate: JsonElement?): List<Known> = aggregate.children().flatMap { volume ->
        val name = volume.text("volume")?.takeIf { it != "none" && it.isNotBlank() }
        volume["chapters"].children().mapNotNull { chapter ->
            chapter.text("chapter")?.toFloatOrNull()?.let { Known(name, it) }
        }
    }

    private fun JsonElement?.children(): List<JsonObject> = when (this) {
        is JsonObject -> values.toList()
        is JsonArray -> this
        else -> emptyList()
    }.filterIsInstance<JsonObject>()

    private fun JsonObject.text(key: String) = get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    private val MdChapter.number get() = attributes.chapter?.toFloatOrNull()
    private val MdChapter.volume get() = attributes.volume?.takeIf(String::isNotBlank)

    private fun Entry.toSChapter(mangaId: String): SChapter {
        val attributes = data.attributes
        val group = data.relationships.filter { it.type == "scanlation_group" }.mapNotNull { it.text("name") }
            .joinToString(" & ")
        val language = MangaLanguage.fromCode(attributes.translatedLanguage)?.short ?: attributes.translatedLanguage.uppercase()
        val chapter = SChapter.create()
        chapter.url = "/chapter/${data.id}"
        chapter.name = listOfNotNull(
            volume?.let { "Vol. $it" },
            attributes.chapter?.takeIf(String::isNotBlank)?.let { "Cap. ${chapterLabel(number.toDouble())}" },
            attributes.title?.takeIf(String::isNotBlank),
        ).joinToString(" · ").ifEmpty { "Oneshot" }
        chapter.chapter_number = number
        chapter.scanlator = listOf(language, group).filter(String::isNotBlank).joinToString(" · ")
        chapter.date_upload = attributes.publishAt
            ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() } ?: 0L
        chapter.memo = buildJsonObject {
            put(MANGA_KEY, mangaId)
            attributes.chapter?.let { put(NUMBER_KEY, it) }
            attributes.volume?.let { put(VOLUME_KEY, it) }
        }
        return chapter
    }

    const val NUMBER_KEY = "mokumoku.chapter"
    const val VOLUME_KEY = "mokumoku.volume"
    private val PROLOGUE = Regex("prolog|prólog", RegexOption.IGNORE_CASE)
}
