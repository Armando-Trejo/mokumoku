package app.mokumoku.source

import app.mokumoku.core.MangaLanguage
import eu.kanade.tachiyomi.source.model.SChapter

/**
 * Sources of many languages at once mix all their chapters in one list, each with its language written before the name
 * of who translated it: "[pl] Some group". Only those that the reader reads are kept.
 */
object ChapterLanguages {
    /**
     * [hasOthers]: there were chapters, but in languages that the reader did not choose. With [isOnlyEnglish] the
     * [chapters] are the English ones: they tell that the work exists, not that the reader asked to read it so.
     */
    class Kept(val chapters: List<SChapter>, val isOnlyEnglish: Boolean = false, val hasOthers: Boolean = false) {
        /** What the page of a work lists: nothing in the chosen languages leaves it empty, and the page says so. */
        val listed: List<SChapter> get() = if (isOnlyEnglish) emptyList() else chapters
    }

    private val TAG = Regex("^\\[([a-z]{2,3}(?:-[a-zA-Z0-9]{2,4})?)]")

    /** MangaDex writes it in front of who translated, without brackets: "EN · GT Scans". */
    private val WRITTEN_ENGLISH = Regex("^EN(?= · |$)")

    fun of(scanlator: String?): String? {
        val text = scanlator?.trimStart() ?: return null
        return TAG.find(text)?.groupValues?.get(1)
            ?: MangaLanguage.ENGLISH.code.takeIf { WRITTEN_ENGLISH.containsMatchIn(text) }
    }

    /**
     * The languages with which a work is listed. English joins the chosen ones when the reader asked for it on that
     * work, or has read some of it in English: what was taken in English goes on in English.
     * [taken] has the groups of the chapters that the reader read or started.
     */
    fun forWork(languages: List<MangaLanguage>, isAsked: Boolean, taken: List<String?>): List<MangaLanguage> {
        val english = MangaLanguage.ENGLISH
        val isTaken = isAsked || taken.any { of(it) == english.code }
        return if (isTaken && english !in languages) languages + english else languages
    }

    fun isForeign(scanlator: String?, languages: List<MangaLanguage>): Boolean =
        of(scanlator)?.let { tag -> languages.none { it.matches(tag) } } == true

    fun keep(chapters: List<SChapter>, languages: List<MangaLanguage>): Kept {
        val tags = chapters.map { of(it.scanlator) }
        // A group may be called "[abc]": a list that has its languages written has them in every chapter.
        if (tags.isEmpty() || tags.any { it == null }) return Kept(chapters)
        fun place(tag: String?) = languages.indexOfFirst { it.matches(tag!!) }
        val own = chapters.zip(tags).filter { (_, tag) -> place(tag) >= 0 }
        if (own.isNotEmpty()) {
            // The same chapter in two languages is read once, in the one that is preferred.
            val best = own.filter { it.first.chapter_number >= 0f }.groupBy { it.first.chapter_number }
                .mapValues { (_, same) -> same.minOf { place(it.second) } }
            val kept = own.filter { (chapter, tag) -> best[chapter.chapter_number]?.let { it == place(tag) } ?: true }
            return Kept(kept.map { it.first }, hasOthers = own.size < chapters.size)
        }
        // Better in English, and saying so, than nothing to read.
        val english = chapters.zip(tags).filter { MangaLanguage.ENGLISH.matches(it.second!!) }.map { it.first }
        return Kept(english, isOnlyEnglish = english.isNotEmpty(), hasOthers = true)
    }
}
