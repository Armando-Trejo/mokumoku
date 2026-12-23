package app.mokumoku.source

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Extra facts about a work that travel with it through the engine. */
data class MokuMemo(
    val anilistId: String? = null,
    val mangaDexId: String? = null,
    val year: Int? = null,
    val demographic: String? = null,
    /** 0 to 5. */
    val rating: Double? = null,
    /** The language it was first written in, as MangaDex says it. */
    val origin: String? = null,
) {
    /** The id shared by every source of the same work. */
    val canonicalId: String?
        get() = anilistId?.let { "al-$it" } ?: mangaDexId?.let { "md-$it" }

    fun toJson(base: JsonObject = JsonObject(emptyMap())): JsonObject = buildJsonObject {
        base.forEach { (key, value) -> put(key, value) }
        anilistId?.let { put(AL, JsonPrimitive(it)) }
        mangaDexId?.let { put(MD, JsonPrimitive(it)) }
        year?.let { put(YEAR, JsonPrimitive(it.toString())) }
        demographic?.let { put(DEMOGRAPHIC, JsonPrimitive(it)) }
        rating?.let { put(RATING, JsonPrimitive(it.toString())) }
        origin?.let { put(ORIGIN, JsonPrimitive(it)) }
    }

    companion object {
        private const val AL = "mokumoku.al"
        private const val MD = "mokumoku.md"
        private const val YEAR = "mokumoku.year"
        private const val DEMOGRAPHIC = "mokumoku.demographic"
        private const val RATING = "mokumoku.rating"
        private const val ORIGIN = "mokumoku.origin"

        fun from(json: JsonObject): MokuMemo {
            fun read(key: String) = json[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
            return MokuMemo(
                anilistId = read(AL),
                mangaDexId = read(MD),
                year = read(YEAR)?.toIntOrNull(),
                demographic = read(DEMOGRAPHIC),
                rating = read(RATING)?.toDoubleOrNull(),
                origin = read(ORIGIN),
            )
        }
    }
}
