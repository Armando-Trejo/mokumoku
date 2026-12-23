package app.mokumoku.source

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class MdList<T>(val data: List<T> = emptyList(), val limit: Int = 0, val offset: Int = 0, val total: Int = 0)

@Serializable
data class MdOne<T>(val data: T)

@Serializable
data class MdManga(
    val id: String,
    val attributes: MdMangaAttributes,
    val relationships: List<MdRelationship> = emptyList(),
)

// MangaDex sends [] instead of {} when a localized map is empty, hence JsonElement.
@Serializable
data class MdMangaAttributes(
    val title: JsonElement? = null,
    val altTitles: List<JsonElement> = emptyList(),
    val description: JsonElement? = null,
    val links: JsonElement? = null,
    val originalLanguage: String? = null,
    val publicationDemographic: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val tags: List<MdTag> = emptyList(),
    val lastChapter: String? = null,
    val chapterNumbersResetOnNewVolume: Boolean? = null,
)

@Serializable
data class MdTag(val attributes: MdTagAttributes)

@Serializable
data class MdTagAttributes(val name: JsonElement? = null, val group: String? = null)

@Serializable
data class MdAuthor(val id: String, val attributes: MdAuthorAttributes, val relationships: List<MdRelationship> = emptyList())

@Serializable
data class MdAuthorAttributes(val name: String)

@Serializable
data class MdRelationship(val id: String, val type: String, val attributes: JsonObject? = null) {
    fun text(key: String): String? = attributes?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
}

@Serializable
data class MdCover(val attributes: MdCoverAttributes)

@Serializable
data class MdCoverAttributes(val volume: String? = null, val fileName: String, val locale: String? = null)

@Serializable
data class MdChapter(
    val id: String,
    val attributes: MdChapterAttributes,
    val relationships: List<MdRelationship> = emptyList(),
)

@Serializable
data class MdChapterAttributes(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val translatedLanguage: String = "",
    val externalUrl: String? = null,
    val pages: Int = 0,
    val publishAt: String? = null,
)

@Serializable
data class MdAggregate(val volumes: JsonElement? = null)

@Serializable
data class MdAtHome(val baseUrl: String, val chapter: MdAtHomeChapter)

@Serializable
data class MdAtHomeChapter(
    val hash: String,
    val data: List<String> = emptyList(),
    val dataSaver: List<String> = emptyList(),
)

@Serializable
data class MdStatistics(val statistics: Map<String, MdStatistic> = emptyMap())

@Serializable
data class MdStatistic(val rating: MdRating? = null)

@Serializable
data class MdRating(val average: Double? = null, val bayesian: Double? = null)

internal fun JsonElement?.localized(vararg languages: String): String? {
    val map = this as? JsonObject ?: return null
    fun read(key: String) = map[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
    return languages.firstNotNullOfOrNull(::read)
}

internal fun JsonElement?.firstValue(): String? = (this as? JsonObject)?.keys?.firstNotNullOfOrNull { localized(it) }
