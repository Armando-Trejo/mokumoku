package app.mokumoku.source

import app.mokumoku.core.MangaLanguage
import eu.kanade.tachiyomi.source.model.SChapter

/**
 * Sources of many languages at once mix all their chapters in one list, each with its language written before the name
 * of who translated it: "[pl] Some group". Only those that the reader reads are kept.
 */
object ChapterLanguages {
    /** [hasOthers]: there were chapters, but in languages that the reader did not choose. */
    class Kept(val chapters: List<SChapter>, val isOnlyEnglish: Boolean = false, val hasOthers: Boolean = false)

    private val TAG = Regex("^\\[([a-z]{2,3}(?:-[a-zA-Z0-9]{2,4})?)]")

    fun of(scanlator: String?): String? = scanlator?.let { TAG.find(it.trimStart()) }?.groupValues?.get(1)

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
