package app.mokumoku.source

import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.MangaDexUserAgentInterceptor
import eu.kanade.tachiyomi.network.interceptor.rateLimitHost
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import uy.kohesive.injekt.injectLazy
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * MangaDex, built into the app: catalogue, search, covers and reading with nothing to install.
 * Everything follows the languages chosen by the reader, in their order of preference.
 */
class MangaDexNative : HttpSource() {

    private val preferences: MokuPreferences by injectLazy()
    private val json: Json by injectLazy()

    override val name = NAME
    override val lang = "all"
    override val baseUrl = "https://mangadex.org"
    override val supportsLatest = true

    /** MangaDex asks apps to say who they are; anything that looks like a browser gets a web page back. */
    override fun headersBuilder(): Headers.Builder =
        Headers.Builder().add("User-Agent", MangaDexUserAgentInterceptor.defaultUserAgent())

    override val client: OkHttpClient by lazy {
        network.client.newBuilder().rateLimitHost(API.toHttpUrl(), 4).build()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val nodes = ConcurrentHashMap<String, Node>()
    private val readable = ConcurrentHashMap<String, Char>()

    @Volatile
    private var readableStamp = ""

    private class Node(val base: String, val since: Long = System.currentTimeMillis()) {
        val isFresh get() = System.currentTimeMillis() - since < NODE_LIFETIME
    }

    // region Catalogue

    override suspend fun getPopularManga(page: Int) = list(page) { addQueryParameter("order[followedCount]", "desc") }

    /** Follows the newest chapters rather than the newest works, so everything listed can be read here. */
    override suspend fun getLatestUpdates(page: Int): MangasPage {
        val url = apiUrl("chapter") {
            addQueryParameter("limit", LATEST_SIZE.toString())
            addQueryParameter("offset", ((page - 1) * LATEST_SIZE).toString())
            addQueryParameter("order[readableAt]", "desc")
            onlyReadable()
        }
        val chapters = get<MdList<MdChapter>>(url)
        val ids = chapters.data.mapNotNull { it.relationships.firstOrNull { link -> link.type == "manga" }?.id }.distinct()
        if (ids.isEmpty()) return MangasPage(emptyList(), false)
        val works = coroutineScope {
            val ratings = async { ratings(ids) }
            val details = get<MdList<MdManga>>(
                apiUrl("manga") {
                    addQueryParameter("limit", ids.size.toString())
                    ids.forEach { addQueryParameter("ids[]", it) }
                    RATINGS.forEach { addQueryParameter("contentRating[]", it) }
                    addIncludes()
                },
            ).data
            details.associate { it.id to it.toSManga(ratings.await()[it.id]) }
        }
        return MangasPage(ids.mapNotNull(works::get), chapters.offset + chapters.limit < minOf(chapters.total, MAX_FEED))
    }

    /**
     * Many famous works are only listed here, or begin at chapter 114. Keeps the ones that can be read from
     * the start and, unless [allowShort], have enough to get into them.
     */
    suspend fun filterReadable(works: List<SManga>, want: Int, allowShort: Boolean = false): List<SManga> = coroutineScope {
        val languages = preferences.languages.joinToString(",") { it.code }
        val stamp = "2;${LocalDate.now(ZoneOffset.UTC)};$languages"
        val known = if (readableStamp == stamp) {
            readable
        } else {
            val saved = preferences.readable.get()
            readable.clear()
            if (saved.substringBeforeLast(';', "") == stamp) {
                saved.substringAfterLast(';').split(',').filter { it.length > 1 }.forEach { readable[it.drop(1)] = it[0] }
            }
            readableStamp = stamp
            readable
        }
        val result = mutableListOf<SManga>()
        for (group in works.chunked(6)) {
            val checks = group.map { work ->
                val id = work.url.substringAfterLast('/')
                async { known[id] ?: checkStart(id)?.also { known[id] = it } }
            }.awaitAll()
            result += group.filterIndexed { index, _ -> checks[index] == COMPLETE || (allowShort && checks[index] == SHORT) }
            if (result.size >= want) break
        }
        preferences.readable.set("$stamp;" + known.entries.joinToString(",") { it.value + it.key })
        result.take(want)
    }

    private suspend fun checkStart(mangaId: String): Char? = optional {
        val url = apiUrl("manga", mangaId, "feed") {
            addQueryParameter("limit", "12")
            addQueryParameter("order[chapter]", "asc")
            onlyReadable()
        }
        val feed = get<MdList<MdChapter>>(url)
        val isOneshot = feed.total > 0 && feed.data.all { it.attributes.chapter == null }
        when {
            !isOneshot && feed.data.none { (it.attributes.chapter?.toFloatOrNull() ?: 2f) <= 1f } -> NO_START
            feed.total >= MIN_READABLE -> COMPLETE
            else -> SHORT
        }
    }

    /** Where the publisher offers a work that is not complete here; [chapter] is null for a search on its site. */
    class OfficialStart(val chapter: String?, val site: String, val url: String)

    suspend fun officialStart(mangaId: String, title: String, isWebtoon: Boolean): OfficialStart? =
        linkedStart(mangaId) ?: webtoonSearch(title).takeIf { isWebtoon }

    private fun webtoonSearch(title: String): OfficialStart {
        val language = if (preferences.languages.first().code.startsWith("es")) "es" else "en"
        val url = "https://www.webtoons.com/$language/search".toHttpUrl().newBuilder()
            .addQueryParameter("keyword", title).build()
        return OfficialStart(null, "WEBTOON", url.toString())
    }

    private suspend fun linkedStart(mangaId: String): OfficialStart? = optional {
        val url = apiUrl("manga", mangaId, "feed") {
            addQueryParameter("limit", "40")
            addQueryParameter("order[chapter]", "asc")
            addQueryParameter("includeExternalUrl", "1")
            preferences.languages.forEach { addQueryParameter("translatedLanguage[]", it.code) }
            RATINGS.forEach { addQueryParameter("contentRating[]", it) }
        }
        val order = preferences.languages.map { it.code }
        get<MdList<MdChapter>>(url).data.map { it.attributes }
            .filter { it.externalUrl?.startsWith("https://") == true && (it.chapter?.toFloatOrNull() ?: 9f) <= 1f }
            .minByOrNull { order.indexOf(it.translatedLanguage) }
            ?.let { OfficialStart(it.chapter!!, siteName(it.externalUrl!!), it.externalUrl) }
    }

    private fun siteName(url: String): String {
        val host = url.toHttpUrl().host.removePrefix("www.")
        return when {
            host.startsWith("mangaplus") -> "MANGA Plus"
            host.endsWith("webtoons.com") -> "WEBTOON"
            host.endsWith("namicomi.com") -> "NamiComi"
            else -> host
        }
    }

    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun HttpUrl.Builder.onlyReadable() {
        addQueryParameter("includeExternalUrl", "0")
        addQueryParameter("includeEmptyPages", "0")
        preferences.languages.forEach { addQueryParameter("translatedLanguage[]", it.code) }
        RATINGS.forEach { addQueryParameter("contentRating[]", it) }
    }

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val text = query.trim()
        if (text.isEmpty()) return getPopularManga(page)
        UUID_PATTERN.find(text)?.let { match ->
            return MangasPage(runCatching { listOf(fetchManga(match.value)) }.getOrDefault(emptyList()), false)
        }
        return list(page) {
            addQueryParameter("title", text)
            addQueryParameter("order[relevance]", "desc")
        }
    }

    /** New works that are already being followed by many people. */
    suspend fun getRising(): List<SManga> {
        val since = LocalDateTime.now(ZoneOffset.UTC).minusDays(120).withNano(0)
        return list(1) {
            addQueryParameter("createdAtSince", since.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
            addQueryParameter("order[followedCount]", "desc")
        }.mangas
    }

    /** Works that match a title in any language, for finding the shared id of a work. */
    suspend fun findByTitle(title: String): List<Pair<SManga, List<String>>> {
        val url = apiUrl("manga") {
            addQueryParameter("title", title)
            addQueryParameter("limit", "10")
            addIncludes()
            RATINGS.forEach { addQueryParameter("contentRating[]", it) }
        }
        return get<MdList<MdManga>>(url).data.map { it.toSManga() to it.allTitles() }
    }

    private suspend fun list(page: Int, block: HttpUrl.Builder.() -> Unit): MangasPage {
        val url = apiUrl("manga") {
            addQueryParameter("limit", PAGE_SIZE.toString())
            addQueryParameter("offset", ((page - 1) * PAGE_SIZE).toString())
            addQueryParameter("hasAvailableChapters", "true")
            preferences.languages.forEach { addQueryParameter("availableTranslatedLanguage[]", it.code) }
            RATINGS.forEach { addQueryParameter("contentRating[]", it) }
            addIncludes()
            block()
        }
        val result = get<MdList<MdManga>>(url)
        val ratings = ratings(result.data.map { it.id })
        return MangasPage(
            mangas = result.data.map { it.toSManga(ratings[it.id]) },
            hasNextPage = result.offset + result.limit < result.total,
        )
    }

    private suspend fun ratings(ids: List<String>): Map<String, Double> {
        if (ids.isEmpty()) return emptyMap()
        return try {
            val url = apiUrl("statistics", "manga") { ids.forEach { addQueryParameter("manga[]", it) } }
            get<MdStatistics>(url).statistics.mapNotNull { (id, value) ->
                (value.rating?.bayesian ?: value.rating?.average)?.let { id to it / 2 }
            }.toMap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    // endregion

    // region Work and chapters

    private suspend fun fetchManga(id: String): SManga = coroutineScope {
        val rating = async { ratings(listOf(id))[id] }
        val url = apiUrl("manga", id) { addIncludes() }
        get<MdOne<MdManga>>(url).data.toSManga(rating.await()).apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = coroutineScope {
        val id = manga.url.substringAfterLast('/')
        val details = if (fetchDetails) async { fetchManga(id) } else null
        val list = if (fetchChapters) async { fetchChapters(id) } else null
        SMangaUpdate(details?.await() ?: manga, list?.await() ?: chapters)
    }

    private suspend fun fetchChapters(mangaId: String): List<SChapter> = coroutineScope {
        // Both only improve the order, so the list never depends on them.
        val known = async {
            optional { MangaDexChapters.known(get<MdAggregate>(apiUrl("manga", mangaId, "aggregate") {}).volumes) }.orEmpty()
        }
        val resets = async {
            optional { get<MdOne<MdManga>>(apiUrl("manga", mangaId) {}).data.attributes.chapterNumbersResetOnNewVolume } == true
        }
        val languages = preferences.languages
        val all = mutableListOf<MdChapter>()
        var offset = 0
        do {
            val url = apiUrl("manga", mangaId, "feed") {
                addQueryParameter("limit", FEED_SIZE.toString())
                addQueryParameter("offset", offset.toString())
                addQueryParameter("order[chapter]", "desc")
                addQueryParameter("includes[]", "scanlation_group")
                languages.forEach { addQueryParameter("translatedLanguage[]", it.code) }
                (RATINGS + "erotica").forEach { addQueryParameter("contentRating[]", it) }
            }
            val page = get<MdList<MdChapter>>(url)
            all += page.data
            offset += FEED_SIZE
        } while (offset < page.total && offset < MAX_FEED)
        MangaDexChapters.pick(mangaId, all, languages, known.await(), resets.await())
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val original = chapter.url.substringAfterLast('/')
        val (id, home) = try {
            original to requestNode(original).also { check(it.chapter.data.isNotEmpty()) { "This chapter has no pages" } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // This upload is gone: read another one of the same chapter before showing any error.
            findAlternative(chapter, original) ?: throw e
        }
        return home.chapter.data.mapIndexed { index, file ->
            // The address is the stable one, so the page cache keeps working; imageRequest picks the server.
            Page(index, "/chapter/$id", "$UPLOADS/data/${home.chapter.hash}/$file")
        }
    }

    private suspend fun findAlternative(chapter: SChapter, failedId: String): Pair<String, MdAtHome>? {
        fun memo(key: String) = runCatching { chapter.memo[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
        val mangaId = memo(MangaDexChapters.MANGA_KEY) ?: return null
        val number = memo(MangaDexChapters.NUMBER_KEY) ?: return null
        val volume = memo(MangaDexChapters.VOLUME_KEY)
        val languages = preferences.languages
        val url = apiUrl("chapter") {
            addQueryParameter("manga", mangaId)
            addQueryParameter("chapter", number)
            languages.forEach { addQueryParameter("translatedLanguage[]", it.code) }
        }
        val order = languages.map { it.code }
        return get<MdList<MdChapter>>(url).data
            .filter { it.id != failedId && it.attributes.externalUrl == null && it.attributes.pages > 0 }
            // The same number in another volume can be another chapter.
            .filter { volume == null || it.attributes.volume == null || it.attributes.volume == volume }
            .sortedBy { order.indexOf(it.attributes.translatedLanguage) }
            .firstNotNullOfOrNull { option ->
                try {
                    (option.id to requestNode(option.id)).takeIf { it.second.chapter.data.isNotEmpty() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
    }

    // endregion

    // region Images

    private suspend fun requestNode(chapterId: String): MdAtHome {
        val home = get<MdAtHome>(apiUrl("at-home", "server", chapterId) {})
        nodes[chapterId] = Node(home.baseUrl)
        return home
    }

    override suspend fun getImageUrl(page: Page): String = page.imageUrl ?: throw Exception("Missing page address")

    override suspend fun getImage(page: Page): Response {
        val chapterId = page.url.substringAfterLast('/')
        if (nodes[chapterId]?.isFresh != true) {
            try {
                requestNode(chapterId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                nodes.remove(chapterId)
            }
        }
        val start = System.currentTimeMillis()
        val node = nodes[chapterId]
        return try {
            super.getImage(page).also { report(it, node, page, start) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (node == null) throw e
            report(null, node, page, start)
            // That server failed: go straight to the main one.
            nodes.remove(chapterId)
            super.getImage(page)
        }
    }

    override fun imageRequest(page: Page): Request {
        val address = page.imageUrl!!
        val base = nodes[page.url.substringAfterLast('/')]?.base ?: UPLOADS
        return GET(address.replaceFirst(UPLOADS, base), headers)
    }

    /** MangaDex asks readers to report how its volunteer servers behave. Only the address and timing are sent. */
    private fun report(response: Response?, node: Node?, page: Page, start: Long) {
        if (node == null || node.base.contains("mangadex.org")) return
        val body = buildJsonObject {
            put("url", page.imageUrl!!.replaceFirst(UPLOADS, node.base))
            put("success", response != null)
            put("bytes", response?.body?.contentLength()?.coerceAtLeast(0) ?: 0)
            put("duration", System.currentTimeMillis() - start)
            put("cached", response?.header("X-Cache")?.startsWith("HIT") == true)
        }.toString()
        scope.launch {
            runCatching {
                val request = POST(REPORT, headers, body.toRequestBody("application/json".toMediaType()))
                client.newCall(request).awaitSuccess().close()
            }
        }
    }

    // endregion

    override fun getMangaUrl(manga: SManga) = "$baseUrl/title/${manga.url.substringAfterLast('/')}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/chapter/${chapter.url.substringAfterLast('/')}"

    private fun MdManga.allTitles(): List<String> =
        (listOf(attributes.title) + attributes.altTitles).mapNotNull { it.firstValue() }

    private fun MdManga.toSManga(rating: Double? = null): SManga {
        val source = this
        val readerLanguages = preferences.languages.map(MangaLanguage::code)
        val descriptionOrder = (readerLanguages.flatMap { if (it.startsWith("es")) listOf(it, "es-la", "es") else listOf(it) } + "en")
            .distinct().toTypedArray()
        val memoData = MokuMemo(
            anilistId = attributes.links.localized("al")?.takeIf { value -> value.all(Char::isDigit) },
            mangaDexId = id,
            year = attributes.year,
            demographic = attributes.publicationDemographic,
            rating = rating,
        )
        return SManga.create().apply {
            url = "/title/${source.id}"
            // Most people know a work by its English title; those who read in Japanese first keep the original one.
            title = attributes.title.localized("en")
                ?: attributes.altTitles.takeIf { readerLanguages.firstOrNull() != MangaLanguage.JAPANESE.code }
                    ?.firstNotNullOfOrNull { it.localized("en") }
                ?: attributes.title.localized("ja-ro", "ko-ro", "zh-ro", "es-la", "es")
                ?: attributes.title.firstValue()
                ?: attributes.altTitles.firstNotNullOfOrNull { it.firstValue() }
                ?: "—"
            author = relationships.filter { it.type == "author" }.mapNotNull { it.text("name") }.distinct().joinToString()
            artist = relationships.filter { it.type == "artist" }.mapNotNull { it.text("name") }.distinct().joinToString()
            description = attributes.description.localized(*descriptionOrder)
                ?.substringBefore("\n---")
                ?.replace(MARKDOWN_LINK, "$1")
                ?.replace("**", "")
                ?.trim()
                .orEmpty()
            // "Long Strip" is a format, but the reader needs it to open webtoons as a continuous strip.
            genre = attributes.tags.mapNotNull { tag ->
                val name = tag.attributes.name.localized("en") ?: return@mapNotNull null
                val order = when (tag.attributes.group) {
                    "genre" -> 0
                    "theme" -> 1
                    else -> if (name.equals(LONG_STRIP, ignoreCase = true)) 2 else return@mapNotNull null
                }
                order to name
            }.sortedBy { it.first }.joinToString { it.second }
            status = when (attributes.status) {
                "ongoing" -> SManga.ONGOING
                "completed" -> SManga.COMPLETED
                "hiatus" -> SManga.ON_HIATUS
                "cancelled" -> SManga.CANCELLED
                else -> SManga.UNKNOWN
            }
            thumbnail_url = relationships.firstOrNull { it.type == "cover_art" }?.text("fileName")
                ?.let { "$UPLOADS/covers/${source.id}/$it.512.jpg" }
            memo = memoData.toJson()
        }
    }

    private fun HttpUrl.Builder.addIncludes() {
        listOf("cover_art", "author", "artist").forEach { addQueryParameter("includes[]", it) }
    }

    private fun apiUrl(vararg path: String, block: HttpUrl.Builder.() -> Unit): HttpUrl =
        API.toHttpUrl().newBuilder().apply {
            path.forEach { addPathSegment(it) }
            block()
        }.build()

    private suspend inline fun <reified T> get(url: HttpUrl): T =
        with(json) { client.newCall(GET(url, headers)).awaitSuccess().parseAs<T>() }

    companion object {
        const val NAME = "MangaDex · MokuMoku"
        private const val API = "https://api.mangadex.org"
        private const val UPLOADS = "https://uploads.mangadex.org"
        private const val REPORT = "https://api.mangadex.network/report"
        private const val PAGE_SIZE = 30
        private const val FEED_SIZE = 500
        private const val LATEST_SIZE = 60
        private const val MIN_READABLE = 5
        private const val COMPLETE = '+'
        private const val SHORT = '~'
        private const val NO_START = '-'
        private const val MAX_FEED = 10_000
        private const val NODE_LIFETIME = 10 * 60 * 1000L
        private val RATINGS = listOf("safe", "suggestive")
        private val UUID_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private const val LONG_STRIP = "Long Strip"
        private val MARKDOWN_LINK = Regex("\\[([^]]+)]\\([^)]+\\)")

        val ID: Long by lazy { MangaDexNative().id }

        /** MangaDex serves reduced covers by suffix; the full one is for hero images. */
        fun fullCover(url: String?): String? =
            url?.takeIf { it.startsWith("$UPLOADS/covers/") }?.removeSuffix(".512.jpg")?.removeSuffix(".256.jpg") ?: url
    }
}
