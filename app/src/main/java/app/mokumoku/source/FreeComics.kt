package app.mokumoku.source

import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.TitleMatch
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.MangaDexUserAgentInterceptor
import eu.kanade.tachiyomi.network.interceptor.rateLimitHost
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import uy.kohesive.injekt.injectLazy

/**
 * Comics whose licence lets anyone share them, read from their author's own site.
 * Only works with a free licence that was checked belong here, always with their credit.
 */
class FreeComics : HttpSource() {

    private val preferences: MokuPreferences by injectLazy()

    override val name = "Cómics libres"
    override val lang = "all"
    override val baseUrl = "https://www.peppercarrot.com"
    override val supportsLatest = false

    override fun headersBuilder(): Headers.Builder =
        Headers.Builder().add("User-Agent", MangaDexUserAgentInterceptor.defaultUserAgent())

    override val client: OkHttpClient by lazy {
        network.client.newBuilder().rateLimitHost(baseUrl.toHttpUrl(), 4).build()
    }

    /** They are part of the app, so they appear even without connection. */
    fun works(): List<SManga> {
        val isSpanish = preferences.languages.firstOrNull()?.code?.startsWith("es") == true
        fun work(path: String, name: String, about: String, licence: String, genres: String, cover: String, year: Int, isOver: Boolean) =
            SManga.create().apply {
                url = path
                title = name
                author = AUTHOR
                artist = AUTHOR
                description = "$about\n\n$licence"
                genre = genres
                status = if (isOver) SManga.COMPLETED else SManga.ONGOING
                thumbnail_url = "$baseUrl/0_sources/$cover"
                memo = MokuMemo(year = year).toJson()
                initialized = true
            }
        return listOf(
            work(
                PEPPER,
                "Pepper & Carrot",
                if (isSpanish) {
                    "Pepper es una joven bruja que vive con su gato Carrot en un mundo lleno de pociones, criaturas y magia."
                } else {
                    "Pepper is a young witch who lives with her cat, Carrot, in a world full of potions, creatures and magic."
                },
                licence("Pepper & Carrot", "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/", isSpanish),
                "Fantasy, Comedy, Comic",
                "0ther/artworks/low-res/2016-02-24_vertical-cover_remake_by-David-Revoy.jpg",
                2014,
                false,
            ),
            work(
                THEATER,
                "MiniFantasyTheater",
                if (isSpanish) {
                    "Historias muy cortas de cuatro viñetas en un mundo de fantasía: hadas, dragones, brujas y gatos."
                } else {
                    "Very short stories of four panels in a fantasy world: fairies, dragons, witches and cats."
                },
                licence("MiniFantasyTheater", "CC BY-SA 4.0", "https://creativecommons.org/licenses/by-sa/4.0/", isSpanish),
                "Fantasy, Comedy, Comic",
                "miniFantasyTheater/low-res/${if (isSpanish) "es" else "en"}_001_miniFantasyTheater.jpg",
                2024,
                false,
            ),
        )
    }

    private fun licence(work: String, name: String, address: String, isSpanish: Boolean) = if (isSpanish) {
        "«$work», de $AUTHOR (peppercarrot.com), con licencia libre $name: $address. " +
            "Se muestra sin cambios. Cada episodio incluye el crédito de quien lo tradujo."
    } else {
        "“$work” by $AUTHOR (peppercarrot.com), under the free licence $name: $address. " +
            "Shown without changes. Each episode credits its translators."
    }

    override suspend fun getPopularManga(page: Int) = MangasPage(works(), false)

    override suspend fun getLatestUpdates(page: Int) = getPopularManga(page)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) = MangasPage(
        works().filter { it.title.contains(query.trim(), ignoreCase = true) || TitleMatch.score(query, it.title) >= TitleMatch.GOOD },
        false,
    )

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        works().firstOrNull { it.url == manga.url } ?: manga,
        when {
            !fetchChapters -> chapters
            manga.url == THEATER -> strips()
            else -> episodes()
        },
    )

    private suspend fun episodes(): List<SChapter> {
        val language = languageOrder().first()
        val found = FreeComicsPages.episodes(read("$baseUrl/$language/webcomics/peppercarrot.html"))
        check(found.isNotEmpty()) { "No episodes" }
        return found.sortedByDescending { it.number }.map { episode ->
            SChapter.create().apply {
                // Without the language: changing it keeps what was read.
                url = "$PEPPER/${episode.folder}"
                name = episode.title
                chapter_number = episode.number.toFloat()
                date_upload = episode.date
                scanlator = "$AUTHOR · CC BY 4.0"
            }
        }
    }

    private suspend fun strips(): List<SChapter> {
        val language = languageOrder().first()
        val last = FreeComicsPages.strips(read("$baseUrl/0_sources$THEATER/low-res/"), languageOrder()).keys.maxOrNull() ?: error("No strips")
        val word = when {
            language == "ja" -> "第"
            language == "en" -> "Strips "
            else -> "Tiras "
        }
        return ((last - 1) / GROUP downTo 0).map { group ->
            SChapter.create().apply {
                url = "$THEATER/$group"
                name = "$word${group * GROUP + 1}–${minOf(last, (group + 1) * GROUP)}"
                chapter_number = group + 1f
                scanlator = "$AUTHOR · CC BY-SA 4.0"
            }
        }
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val part = chapter.url.substringAfterLast('/')
        val folder = if (chapter.url.startsWith(THEATER)) {
            "$baseUrl/0_sources$THEATER/low-res/"
        } else {
            "$baseUrl/0_sources/$part/low-res/"
        }
        val list = read(folder)
        val files = if (chapter.url.startsWith(THEATER)) {
            val first = part.toInt() * GROUP + 1
            FreeComicsPages.strips(list, languageOrder()).filterKeys { it in first until first + GROUP }.toSortedMap().values.toList()
        } else {
            FreeComicsPages.pages(list, languageOrder())
        }
        check(files.isNotEmpty()) { "This chapter has no pages" }
        return files.mapIndexed { index, file -> Page(index, chapter.url, folder + file) }
    }

    override suspend fun getImageUrl(page: Page): String = page.imageUrl ?: throw Exception("Missing page address")

    override fun getMangaUrl(manga: SManga) =
        if (manga.url == THEATER) "$baseUrl/en/webcomics/miniFantasyTheater.html" else "$baseUrl/${languageOrder().first()}/webcomics/peppercarrot.html"

    override fun getChapterUrl(chapter: SChapter) = if (chapter.url.startsWith(THEATER)) {
        "$baseUrl/en/webcomics/miniFantasyTheater.html"
    } else {
        "$baseUrl/${languageOrder().first()}/webcomic/${chapter.url.substringAfterLast('/')}.html"
    }

    private suspend fun read(address: String): String =
        client.newCall(GET(address, headers)).awaitSuccess().use { it.body.string() }

    /** The site has its own codes: "mx" is Spanish from Mexico. */
    private fun languageOrder(): List<String> = (
        preferences.languages.flatMap {
            when (it) {
                MangaLanguage.SPANISH_LATAM -> listOf("mx", "es")
                MangaLanguage.SPANISH_SPAIN -> listOf("es", "mx")
                MangaLanguage.ENGLISH -> listOf("en")
                MangaLanguage.JAPANESE -> listOf("ja")
            }
        } + "en"
        ).distinct()

    companion object {
        const val PEPPER = "/pepper-and-carrot"
        const val THEATER = "/miniFantasyTheater"
        private const val AUTHOR = "David Revoy"
        private const val GROUP = 10

        val ID: Long by lazy { FreeComics().id }
    }
}
