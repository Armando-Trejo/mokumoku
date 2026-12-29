package app.mokumoku.source

import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R
import java.io.Serializable

enum class CategoryOrder(val key: String, @StringRes val label: Int) {
    POPULAR("followedCount", R.string.moku_order_popular),

    /** What the sources of the reader have, see [SourceShelf]. Only for strips. */
    SOURCES("", R.string.moku_order_sources),
    LATEST("latestUploadedChapter", R.string.moku_order_latest),
    BEST("rating", R.string.moku_order_best),
    NEW("createdAt", R.string.moku_order_new),
}

/** Any mix of audience, format and genres. Travels between screens. */
data class Category(
    val demographic: String? = null,
    val format: WorkFormat? = null,
    /** Names of [GenreTags]. */
    val genres: List<String> = emptyList(),
    /** Only what has its end. */
    val isFinished: Boolean = false,
) : Serializable {
    val origins get() = format?.origins.orEmpty()
    val tags get() = genres.mapNotNull(GenreTags::id) + listOfNotNull(format?.tag)
    /** Whether the sources of the reader can be asked for it. */
    val isStrip get() = format in STRIPS && demographic == null && genres.isEmpty() && !isFinished
    val isEmpty get() = demographic == null && format == null && genres.isEmpty() && !isFinished

    private companion object {
        val STRIPS = setOf(WorkFormat.WEBTOON, WorkFormat.MANHWA, WorkFormat.MANHUA)
    }
}

enum class WorkFormat(
    @StringRes val label: Int,
    @StringRes val summary: Int,
    val kanji: String,
    val origins: List<String> = emptyList(),
    val tag: String? = null,
    /** The name of [tag]. */
    val tagName: String? = null,
) {
    MANGA(R.string.moku_format_manga, R.string.moku_format_manga_summary, "漫画", listOf("ja")),
    MANHWA(R.string.moku_format_manhwa, R.string.moku_format_manhwa_summary, "만화", listOf("ko")),
    MANHUA(R.string.moku_format_manhua, R.string.moku_format_manhua_summary, "漫畫", listOf("zh", "zh-hk")),
    WEBTOON(R.string.moku_format_webtoon, R.string.moku_format_webtoon_summary, "縦", tag = "3e2b8dae-350e-4ab8-a8ce-016e844b9f0d", tagName = "Long Strip"),
    ONESHOT(R.string.moku_format_oneshot, R.string.moku_format_oneshot_summary, "読切", tag = "0234a31e-a729-4e28-9d6a-3f87c4966b9e", tagName = "Oneshot"),
    ;

    /** The first letter of its languages, as the list inside the app keeps them. */
    val originSigns get() = origins.joinToString("") { it.take(1) }

    companion object {
        /** What the home page and the library can be narrowed to. */
        val KINDS = listOf(MANGA, MANHWA, MANHUA, WEBTOON)
    }
}

enum class Audience(val key: String, @StringRes val label: Int, @StringRes val summary: Int, val kanji: String) {
    SHONEN("shounen", R.string.moku_shonen, R.string.moku_shonen_summary, "少年"),
    SHOJO("shoujo", R.string.moku_shojo, R.string.moku_shojo_summary, "少女"),
    SEINEN("seinen", R.string.moku_seinen, R.string.moku_seinen_summary, "青年"),
    JOSEI("josei", R.string.moku_josei, R.string.moku_josei_summary, "女性"),
}

/** The genres of MangaDex worth browsing, with the character of their tile. */
object GenreTags {
    class Genre(val name: String, val id: String, val kanji: String)

    val all = listOf(
        Genre("Action", "391b0423-d847-456f-aff0-8b0cfc03066b", "闘"),
        Genre("Romance", "423e2eae-a7a2-4a8b-ac03-a8351462d71d", "恋"),
        Genre("Fantasy", "cdc58593-87dd-415e-bbc0-2ec27bf404cc", "幻"),
        Genre("Isekai", "ace04997-f6bd-436e-b261-779182193d3d", "異"),
        Genre("Comedy", "4d32cc48-9f00-4cca-9b5a-a839f0764984", "笑"),
        Genre("Adventure", "87cc87cd-a395-47af-b27a-93258283bbc6", "冒"),
        Genre("Horror", "cdad7e68-1419-41dd-bdce-27753074a640", "怖"),
        Genre("Mystery", "ee968100-4191-4968-93d3-f82d72be7e46", "謎"),
        Genre("Drama", "b9af3a63-f058-46de-a9a0-e0c13906197a", "劇"),
        Genre("Slice of Life", "e5301a23-ebd9-49dd-a0cb-2add944c7fe9", "日"),
        Genre("School Life", "caaa44eb-cd40-4177-b930-79d3ef2afe87", "校"),
        Genre("Sports", "69964a64-2f90-4d33-beeb-f3ed2875eb4c", "球"),
        Genre("Supernatural", "eabc5b4c-6aff-42f3-b657-3e90cbd00b75", "霊"),
        Genre("Psychological", "3b60b75c-a2d7-4860-ab56-05f391bb889c", "心"),
        Genre("Sci-Fi", "256c8bd9-4904-4360-bf4f-508a76d67183", "未"),
        Genre("Martial Arts", "799c202e-7daa-44eb-9cf7-8a3c0441531e", "武"),
        Genre("Boys' Love", "5920b825-4181-4a17-beeb-9918b0ff7a30", "薔"),
        Genre("Girls' Love", "a3c67850-4684-404e-9b7f-c69850ee5da6", "百"),
        Genre("Historical", "33771934-028e-4cb3-8744-691e866a923e", "史"),
        Genre("Thriller", "07251805-a27e-4d59-b488-f0bfbec15168", "緊"),
        Genre("Tragedy", "f8f62932-27da-4fe4-8ee1-6779a8c5edba", "悲"),
        Genre("Mecha", "50880a9d-5440-4732-9afb-8f457127e836", "機"),
        Genre("Magic", "a1f53773-c69a-4ce5-8cab-fffcd90b1565", "魔"),
        Genre("Villainess", "d14322ac-4d6f-4e9b-afd9-629d5f4d8a41", "悪"),
        Genre("Reincarnation", "0bc90acb-ccc1-44ca-a34a-b9f3a73259d0", "転"),
        Genre("Survival", "5fff9cde-849c-4d78-aab0-0d52b2ee1d25", "生"),
        Genre("Cooking", "ea2bc92d-1c26-4930-9b7c-d5c0dc1b6869", "食"),
        Genre("Music", "f42fbf9e-188a-447b-9fdc-f19dc1e4d685", "音"),
        Genre("Video Games", "9438db5a-7e2a-4ac0-b39e-e0d95a34b8a8", "遊"),
        Genre("Crime", "5ca48985-9a9d-4bd8-be29-80dc0303db72", "罪"),
        Genre("Demons", "39730448-9a5f-48a2-85b0-a70db87b1233", "鬼"),
        Genre("Monsters", "36fd93ea-e8b8-445e-b836-358f02b3d33d", "怪"),
        Genre("Vampires", "d7d1730f-6eb0-4ba6-9437-602cac38664c", "血"),
        Genre("Samurai", "81183756-1453-4c81-aa9e-f6e1b63be016", "侍"),
        Genre("Ninja", "489dd859-9b61-4c37-af75-5b18e88daafc", "忍"),
        Genre("Superhero", "7064a261-a137-4d3a-8848-2d385de3a99c", "英"),
        Genre("Magical Girls", "81c836c9-914a-4eca-981a-560dad663e73", "星"),
        Genre("Medical", "c8cbe35b-1b2b-4a3f-9c37-db84c4514856", "医"),
        Genre("Post-Apocalyptic", "9467335a-1b83-4497-9231-765337a00b96", "滅"),
        Genre("Time Travel", "292e862b-2d17-4062-90a2-0356caa4ae27", "時"),
        Genre("Wuxia", "acc803a4-c95a-4c22-86fc-eb6b582d82a2", "侠"),
        Genre("Award Winning", "0a39b5a1-b235-4886-a747-1d05d216532d", "賞"),
        Genre("Full Color", "f5ba408b-0e7a-484d-8d49-4e9125ac96de", "色"),
    )

    private val byName = all.associateBy { it.name.lowercase() }

    fun find(name: String): Genre? = byName[name.trim().lowercase()]
    fun id(name: String): String? = find(name)?.id
}
