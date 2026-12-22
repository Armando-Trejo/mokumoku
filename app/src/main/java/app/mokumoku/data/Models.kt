package app.mokumoku.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.util.UUID

/** A work as it is referred to in the diary, lists and favourites. */
@Immutable
@Serializable
data class WorkRef(
    val canonicalId: String,
    val title: String,
    val coverUrl: String? = null,
    /** Where to open it from. */
    val source: Long = 0,
    val url: String = "",
) : java.io.Serializable

@Immutable
@Serializable
data class MokuProfile(
    val name: String = "",
    val handle: String = "",
    val bio: String = "",
    val favorites: List<WorkRef> = emptyList(),
    /** File on this device; [bannerUrl] is its public copy. */
    val bannerPath: String? = null,
    val bannerUrl: String? = null,
    val languages: List<String> = emptyList(),
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val chaptersRead: Int = 0,
    /** Epoch day of the last finished chapter. */
    val lastReadDay: Long = 0,
    /** Account this device's data belongs to. */
    val ownerUid: String? = null,
    val updatedAt: Long = 0,
)

@Immutable
@Serializable
data class DiaryEntry(
    val id: String = newId(),
    val work: WorkRef,
    /** Epoch day. */
    val day: Long,
    /** 0.5 to 5 in halves, 0 when not rated. */
    val rating: Double = 0.0,
    val reread: Boolean = false,
    val review: String = "",
    val spoiler: Boolean = false,
    val panelId: String? = null,
    val panelUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Immutable
@Serializable
data class PanelCrop(
    val id: String = newId(),
    val path: String,
    val work: WorkRef,
    val chapter: String,
    val url: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
@Serializable
data class ChapterComment(
    val id: String = newId(),
    val canonicalId: String,
    val chapter: String,
    val uid: String = "",
    val author: String = "",
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
@Serializable
data class MokuList(
    val id: String = newId(),
    val ownerUid: String = "",
    val ownerName: String = "",
    val title: String,
    val description: String = "",
    val isPublic: Boolean = false,
    val items: List<WorkRef> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) : java.io.Serializable

@Immutable
@Serializable
data class Friend(val uid: String, val name: String)

@Immutable
@Serializable
data class FriendActivity(val uid: String, val name: String, val entry: DiaryEntry)

@Immutable
@Serializable
data class WorkReview(
    val uid: String,
    val author: String,
    val rating: Double,
    val text: String,
    val spoiler: Boolean,
    val reread: Boolean = false,
    val panelUrl: String? = null,
    val updatedAt: Long = 0,
)

@Immutable
data class CloudUser(val uid: String, val name: String, val email: String?)

/** A profile as other people see it. */
@Immutable
data class PublicProfile(
    val uid: String,
    val profile: MokuProfile,
    val diary: List<DiaryEntry> = emptyList(),
    val lists: List<MokuList> = emptyList(),
)

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

/** 12.0 -> "12", 12.5 -> "12.5". */
fun chapterLabel(number: Double): String =
    if (number < 0) {
        "—"
    } else if (number % 1.0 == 0.0) {
        number.toLong().toString()
    } else {
        number.toString()
    }
