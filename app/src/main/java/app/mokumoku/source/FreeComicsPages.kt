package app.mokumoku.source

import java.time.LocalDate
import java.time.ZoneOffset

/** Reads the lists of files and episodes that peppercarrot.com publishes. */
object FreeComicsPages {
    data class Episode(val folder: String, val number: Int, val title: String, val date: Long)

    private val EPISODE = Regex("""webcomic/(ep(\d+)_[^"/]+)\.html">([^<]+)</a>\s*<br\s*/?>\s*<span[^>]*>[^<]*?(\d{4}-\d\d-\d\d)""")
    private val PAGE = Regex("""href="(([a-z]{2})_[^"/]*E\d+P(\d+)\.(?:jpg|png|gif))"""")

    /** The size of a file under 10 KB, which closes its line: a blank strip that only spaces out their website. */
    private val TINY = Regex("""\s(?:\d(?:\.\d)?K|\d+)\s*$""")
    private val STRIP = Regex("""href="(([a-z]{2})_(\d+)_miniFantasyTheater\.(?:jpg|png|gif))"""")

    fun episodes(html: String): List<Episode> = EPISODE.findAll(html).map {
        val (folder, number, title, date) = it.destructured
        Episode(
            folder,
            number.toInt(),
            title.replace("&amp;", "&").replace("&#39;", "'").replace("&#039;", "'").replace("&quot;", "\"").trim(),
            LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        )
    }.distinctBy { it.folder }.toList()

    /** All the pages in the first language that has them: languages are never mixed inside a chapter. */
    fun pages(list: String, languages: List<String>): List<String> {
        val all = list.lineSequence().filterNot(TINY::containsMatchIn)
            .flatMap(PAGE::findAll).map { it.destructured }.toList()
        return languages.firstNotNullOfOrNull { language ->
            all.filter { (_, code) -> code == language }.sortedBy { (_, _, page) -> page.toInt() }
                .map { (file) -> file }.distinct().ifEmpty { null }
        }.orEmpty()
    }

    /** Each strip is a story of its own, so one that is not translated yet comes in the next language. */
    fun strips(list: String, languages: List<String>): Map<Int, String> =
        STRIP.findAll(list).map { it.destructured }.filter { (_, code) -> code in languages }
            .groupBy { (_, _, number) -> number.toInt() }
            .mapValues { (_, options) -> options.minBy { (_, code) -> languages.indexOf(code) }.component1() }
}
