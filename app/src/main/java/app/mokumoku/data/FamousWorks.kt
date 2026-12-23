package app.mokumoku.data

import app.mokumoku.core.MokuPreferences
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import logcat.LogPriority
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.time.LocalDate

/**
 * What everyone is reading, wherever it can be read. The catalogue of MangaDex only offers what has chapters there,
 * and the best known works do not: these lists come from AniList and their works open in the sources of the reader.
 */
class FamousWorks(
    private val titles: TitleIndex,
    private val preferences: MokuPreferences,
    private val opener: WorkOpener,
    private val sources: SourceManager,
    private val getManga: GetManga,
    private val network: NetworkHelper,
    private val json: Json,
) {
    enum class Shelf { TRENDING, AIRING, STRIP, FRESH, CLASSIC }

    /** What was found last time and whether it is still recent. */
    suspend fun remembered(): Pair<Map<Shelf, List<Manga>>, Boolean> {
        val parts = preferences.famous.get().split('|')
        val at = parts.first().toLongOrNull()?.takeIf { parts.size == Shelf.entries.size + 1 } ?: return emptyMap<Shelf, List<Manga>>() to false
        val works = Shelf.entries.associateWith { shelf ->
            parts[shelf.ordinal + 1].split(',').mapNotNull { it.toLongOrNull() }.mapNotNull { getManga.await(it) }
        }
        return works to (System.currentTimeMillis() - at in 0..LIFETIME && works.values.all { it.isNotEmpty() })
    }

    /** Asks again. Without an answer from AniList, the most followed works of the list inside the app. */
    suspend fun load(): Map<Shelf, List<Manga>> {
        sources.isInitialized.first { it }
        val native = sources.get(MangaDexNative.ID) as MangaDexNative
        val lists = try {
            withTimeout(TIMEOUT) { ask() }
        } catch (e: CancellationException) {
            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            null
        } catch (e: Exception) {
            logcat(LogPriority.INFO, e) { "AniList did not answer" }
            null
        }
        if (lists == null) {
            return fetch(
                native,
                mapOf(
                    Shelf.TRENDING to titles.having(emptyList(), null, "").take(SIZE).map { it.mangaDexId },
                    Shelf.STRIP to titles.having(listOf(STRIP_TAG), null, "").take(SIZE).map { it.mangaDexId },
                ),
                emptyMap(),
            )
        }
        val ids = identify(native, lists.values.flatten().distinctBy { it.id })
        // Strips have their own shelf; nothing is repeated from one to the next.
        val strips = lists[Shelf.STRIP].orEmpty().mapNotNullTo(HashSet()) { ids[it.id] }
        val taken = mutableSetOf<String>()
        val names = titles.names()
        val chosen = lists.mapValues { (shelf, works) ->
            val found = works.mapNotNull { ids[it.id] }.distinct()
            val isBlend = shelf == Shelf.TRENDING || shelf == Shelf.STRIP
            // A trend may last a day: the well known go first.
            (if (isBlend) found.sortedBy { names.byId(it)?.rank ?: Int.MAX_VALUE } else found)
                .filter { shelf == Shelf.STRIP || (it !in taken && it !in strips) }.take(SIZE)
                .also { if (shelf != Shelf.STRIP) taken += it }
        }
        val works = fetch(native, chosen, ids.entries.associate { (anilist, mangaDex) -> mangaDex to anilist.toString() })
        if (works.values.all { it.isNotEmpty() }) {
            val rows = Shelf.entries.joinToString("|") { shelf -> works[shelf].orEmpty().joinToString(",") { it.id.toString() } }
            preferences.famous.set("${System.currentTimeMillis()}|$rows")
        }
        return works
    }

    private suspend fun fetch(
        native: MangaDexNative,
        shelves: Map<Shelf, List<String>>,
        /** The work each one should be, to leave out those that only share a name. */
        expected: Map<String, String>,
    ): Map<Shelf, List<Manga>> {
        val found = shelves.values.flatten().distinct().chunked(MAX_IDS).flatMap { native.getByIds(it) }.filter { work ->
            val memo = MokuMemo.from(work.memo)
            memo.anilistId == null || expected[memo.mangaDexId]?.let { it == memo.anilistId } != false
        }
        val saved = opener.save(found, MangaDexNative.ID).associateBy { it.url.substringAfterLast('/') }
        return shelves.mapValues { (_, ids) -> ids.mapNotNull(saved::get) }
    }

    /** From the works of AniList to their ids in MangaDex. Most are in the list inside the app and cost nothing. */
    private suspend fun identify(native: MangaDexNative, works: List<Media>): Map<Int, String> {
        val names = titles.names()
        val ids = mutableMapOf<Int, String>()
        val unknown = mutableListOf<Media>()
        for (work in works) {
            val known = work.names.flatMap(Editions::foldedNames).firstNotNullOfOrNull(names.byName)
            when {
                known == null -> unknown += work
                !known.isMature -> ids[work.id] = known.mangaDexId
            }
        }
        // The newest ones are not in the list yet.
        coroutineScope {
            unknown.take(MAX_LOOKUPS).map { work -> async { work.id to lookUp(native, work) } }.awaitAll()
        }.forEach { (id, found) -> if (found != null) ids[id] = found }
        return ids
    }

    private suspend fun lookUp(native: MangaDexNative, work: Media): String? {
        val name = work.names.firstOrNull() ?: return null
        val options: List<SManga> = try {
            native.findByTitle(name).map { it.first }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return options.map { MokuMemo.from(it.memo) }.firstOrNull { it.anilistId == work.id.toString() }?.mangaDexId
    }

    private suspend fun ask(): Map<Shelf, List<Media>> {
        val body = buildJsonObject { put("query", query(LocalDate.now().year)) }.toString().toRequestBody("application/json".toMediaType())
        val answer = with(json) { network.client.newCall(POST(ADDRESS, body = body)).awaitSuccess().parseAs<Answer>() }.data
        return mapOf(
            Shelf.TRENDING to answer.trending.media.take(TRENDS) + answer.top.media,
            Shelf.AIRING to answer.airing.media,
            Shelf.STRIP to answer.strip.media.take(TRENDS) + answer.stripTop.media,
            Shelf.FRESH to answer.fresh.media,
            Shelf.CLASSIC to answer.classic.media,
        )
    }

    @Serializable
    private data class Answer(val data: Lists)

    @Serializable
    private data class Lists(
        val trending: Works,
        /** The most read of all times, so the famous ones are there on a slow week too. */
        val top: Works,
        val airing: Works,
        val strip: Works,
        val stripTop: Works,
        val fresh: Works,
        val classic: Works,
    )

    @Serializable
    private data class Works(val media: List<Media>)

    @Serializable
    private data class Media(val id: Int, val title: Title) {
        val names get() = listOfNotNull(title.romaji, title.english).filter { it.isNotBlank() }
    }

    @Serializable
    private data class Title(val romaji: String? = null, val english: String? = null)

    private companion object {
        const val ADDRESS = "https://graphql.anilist.co"
        const val STRIP_TAG = "Long Strip"
        const val SIZE = 18
        const val MAX_IDS = 100

        /** Of the trends, how many: further down they are hardly known. */
        const val TRENDS = 30
        const val MAX_LOOKUPS = 16
        const val TIMEOUT = 15_000L
        const val LIFETIME = 12 * 60 * 60 * 1000L

        fun query(year: Int): String {
            fun list(name: String, filters: String, size: Int = 50) =
                "$name:Page(perPage:$size){media(type:MANGA,isAdult:false,format_not:NOVEL,$filters){id title{romaji english}}}"
            return "query{" +
                list("trending", "sort:TRENDING_DESC") +
                list("top", "sort:POPULARITY_DESC", 14) +
                list("airing", "status:RELEASING,sort:POPULARITY_DESC") +
                list("strip", "countryOfOrigin:KR,sort:TRENDING_DESC") +
                list("stripTop", "countryOfOrigin:KR,sort:POPULARITY_DESC", 14) +
                list("fresh", "startDate_greater:${year - 1}0101,sort:POPULARITY_DESC") +
                list("classic", "startDate_lesser:20060101,sort:POPULARITY_DESC") + "}"
        }
    }
}
