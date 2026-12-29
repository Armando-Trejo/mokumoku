package app.mokumoku.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import tachiyomi.domain.chapter.model.Chapter
import java.math.BigDecimal
import java.math.RoundingMode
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
    /** Only for favourites. See [CoverChoice]. */
    val customCover: String? = null,
) : java.io.Serializable

@Immutable
@Serializable
data class MokuProfile(
    val name: String = "",
    val handle: String = "",
    val bio: String = "",
    val favorites: List<WorkRef> = emptyList(),
    /** What the person chose to show of what they read lately, and the genres they like. Null: the account says nothing of it. */
    val reading: List<WorkRef>? = null,
    val genres: List<String>? = null,
    /** When the banner was set, or with a minus sign when it was removed. Its image is kept with the covers. */
    val bannerAt: Long = 0,
    /** The saved panel it came from, and the address some older versions gave it. */
    val bannerPath: String? = null,
    val bannerUrl: String? = null,
    /** Small file on this device; the account has a copy in its own document. */
    val avatarPath: String? = null,
    /** When it was set or removed. */
    val avatarAt: Long = 0,
    val languages: List<String> = emptyList(),
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val chaptersRead: Int = 0,
    /** Epoch day of the last finished chapter. */
    val lastReadDay: Long = 0,
    /** Account this device's data belongs to. */
    val ownerUid: String? = null,
    /** Only the name and the username can be seen by others. */
    val isPrivate: Boolean = false,
    /** Kept out of what others see of the profile. */
    val hidesFavorites: Boolean = false,
    val hidesDiary: Boolean = false,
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
    /** Only for who wrote it: not in the profile, nor in Community, nor among the reviews. */
    val hidden: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
) : java.io.Serializable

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
    /** The comment that opened the conversation, never another reply. */
    val replyTo: String? = null,
    val replyName: String? = null,
    val likedBy: List<String> = emptyList(),
)

/** A diary entry as the community sees it. It shares the id of the entry. */
@Immutable
@Serializable
data class FeedPost(
    val uid: String,
    val author: String,
    val entry: DiaryEntry,
    val likedBy: List<String> = emptyList(),
    /** False when its author keeps it out of the community: it can be read, not liked or answered. */
    val isOpen: Boolean = true,
) : java.io.Serializable {
    val id get() = entry.id
}

@Immutable
data class Notice(
    val id: String,
    val type: String,
    val from: String,
    val name: String,
    val text: String,
    val postId: String,
    val work: WorkRef?,
    val createdAt: Long,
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

/** Where somebody is in the work of a group. [NOT_STARTED] until the first chapter is read. */
@Immutable
@Serializable
data class GroupMember(val name: String = "", val chapter: Double = NOT_STARTED, val at: Long = 0) : java.io.Serializable {
    companion object {
        const val NOT_STARTED = -1.0
    }
}

/** A few people reading the same work. Its [id] is the invitation. */
@Immutable
@Serializable
data class ReadingGroup(
    val id: String = newId(),
    val name: String,
    val work: WorkRef,
    val ownerUid: String,
    val members: Map<String, GroupMember> = emptyMap(),
    /** When somebody last wrote about each chapter. */
    val talk: Map<String, Long> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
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
    /** The same text in the community, where it is liked and answered. */
    val postId: String? = null,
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
    val followers: Int? = null,
)

/** Something a person asked to review. What it says is read from [path]: the report itself cannot be trusted. */
@Immutable
data class Report(
    val id: String,
    val path: String,
    val reason: String,
    val createdAt: Long,
)

/** What is behind a report now. */
@Immutable
data class ReportedContent(val uid: String, val name: String, val text: String)

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

/** 12.0 -> "12", 12.5 -> "12.5". Numbers come from sources as floats, so 10.1 arrives as 10.1000003. */
fun chapterLabel(number: Double): String =
    if (number < 0) "—" else BigDecimal(number).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** What is still to be read. The same chapter may be there in several versions, and reading one of them is enough. */
fun List<Chapter>.toRead(): List<Chapter> {
    val read = filter { it.read && it.isRecognizedNumber }.map { it.chapterNumber }.toSet()
    return filter { !it.read && it.chapterNumber !in read }
}
