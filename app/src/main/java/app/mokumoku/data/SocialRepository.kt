package app.mokumoku.data

import android.content.Context
import android.graphics.Bitmap
import app.mokumoku.core.MokuPreferences
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Diary, reviews, comments, lists and friends. Writes to the device first and to the account after. */
class SocialRepository(
    private val store: MokuStore,
    val cloud: Cloud,
    private val preferences: MokuPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val user get() = cloud.user
    private val uid get() = cloud.user.value?.uid
    val authorName: String
        get() = store.profile.value.name.ifBlank { cloud.user.value?.name.orEmpty() }.take(60)

    init {
        cloud.user.map { it?.uid }.distinctUntilChanged().filterNotNull().onEach { id ->
            attempt("sign-in") { onSignedIn(id) }
        }.launchIn(scope)
    }

    // region Account

    private suspend fun onSignedIn(uid: String) {
        val firstTime = store.profile.value.ownerUid == null
        if (!firstTime && store.profile.value.ownerUid != uid) store.resetFor(uid)

        val remote = cloud.read("users/$uid")?.toProfile()
        store.updateProfile { local ->
            val remoteWins = remote != null && (firstTime || remote.updatedAt > local.updatedAt)
            local.copy(
                ownerUid = uid,
                name = pick(remote?.name, local.name, remoteWins).ifBlank { cloud.user.value?.name.orEmpty() },
                handle = pick(remote?.handle, local.handle, remoteWins),
                bio = pick(remote?.bio, local.bio, remoteWins),
                favorites = (if (remoteWins) remote.favorites.ifEmpty { local.favorites } else local.favorites),
                bannerUrl = if (local.bannerPath == null) remote?.bannerUrl ?: local.bannerUrl else local.bannerUrl,
                bestStreak = maxOf(local.bestStreak, remote?.bestStreak ?: 0),
                chaptersRead = maxOf(local.chaptersRead, remote?.chaptersRead ?: 0),
            )
        }
        val diary = cloud.query("diary/$uid/logs").mapNotNull { it.toDiaryEntry() }
        val lists = cloud.query("lists") { it.whereEqualTo("ownerUid", uid) }.mapNotNull { it.toMokuList() }
        val following = cloud.query("users/$uid/following").map { Friend(it.id, it.getString("name").orEmpty()) }
        store.merge(diary, lists, following)

        // Whatever was made without an account is published now.
        val remoteDiary = diary.associateBy { it.id }
        store.diary.value.filter { (remoteDiary[it.id]?.updatedAt ?: 0) < it.updatedAt }.forEach(::pushEntry)
        val remoteLists = lists.associateBy { it.id }
        store.lists.value.filter { (remoteLists[it.id]?.updatedAt ?: 0) < it.updatedAt }.forEach(::pushList)
        store.comments.value.forEach { publishComment(it) }
        pushProfile()
        uploadPendingImages()
        refreshActivity()
    }

    private fun pick(remote: String?, local: String, remoteWins: Boolean) =
        if (remoteWins) remote.orEmpty().ifBlank { local } else local.ifBlank { remote.orEmpty() }

    fun saveProfile(block: (MokuProfile) -> MokuProfile) {
        store.updateProfile(block)
        pushProfile()
    }

    fun pushProfile() {
        val id = uid ?: return
        val profile = store.profile.value
        cloud.write(
            "users/$id",
            mapOf(
                "name" to authorName,
                "handle" to profile.handle.lowercase().take(30),
                "bio" to profile.bio.take(300),
                "favorites" to profile.favorites.take(4).map { it.toMap() },
                "bannerUrl" to profile.bannerUrl,
                "languages" to preferences.languages.map { it.code },
                "streak" to profile.currentStreak(),
                "bestStreak" to profile.bestStreak,
                "chaptersRead" to profile.chaptersRead,
                "updatedAt" to profile.updatedAt,
            ),
        )
    }

    fun registerChapterRead() {
        store.registerReadingDay()
        pushProfile()
    }

    // endregion

    // region Diary and reviews

    fun saveEntry(entry: DiaryEntry) {
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        store.saveEntry(updated)
        pushEntry(updated)
    }

    fun deleteEntry(entry: DiaryEntry) {
        store.deleteEntry(entry.id)
        val id = uid ?: return
        cloud.delete("diary/$id/logs/${entry.id}")
        val previous = store.diary.value.firstOrNull { it.work.canonicalId == entry.work.canonicalId && it.isReview() }
        if (previous != null) pushReview(id, previous) else cloud.delete("manga/${entry.work.canonicalId}/reviews/$id")
    }

    private fun DiaryEntry.isReview() = rating > 0 || review.isNotBlank()

    private fun pushEntry(entry: DiaryEntry) {
        val id = uid ?: return
        cloud.write(
            "diary/$id/logs/${entry.id}",
            entry.work.toMap() + mapOf(
                "title" to entry.work.title.take(300),
                "day" to entry.day,
                "rating" to entry.rating,
                "reread" to entry.reread,
                "review" to entry.review.take(4000),
                "spoiler" to entry.spoiler,
                "panelUrl" to entry.panelUrl,
                "updatedAt" to entry.updatedAt,
            ),
        )
        val latest = store.diary.value.firstOrNull { it.work.canonicalId == entry.work.canonicalId && it.isReview() }
        if (latest?.id == entry.id) pushReview(id, entry)
    }

    private fun pushReview(uid: String, entry: DiaryEntry) = cloud.write(
        "manga/${entry.work.canonicalId}/reviews/$uid",
        mapOf(
            "uid" to uid,
            "author" to authorName,
            "rating" to entry.rating,
            "text" to entry.review.take(4000),
            "spoiler" to entry.spoiler,
            "reread" to entry.reread,
            "panelUrl" to entry.panelUrl,
            "updatedAt" to entry.updatedAt,
        ),
    )

    /** What other people wrote about a work. The reader's own review comes from the diary. */
    suspend fun reviews(canonicalId: String): List<WorkReview> = attempt("reviews") {
        cloud.query("manga/$canonicalId/reviews") {
            it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(40)
        }.map { doc ->
            WorkReview(
                uid = doc.id,
                author = doc.getString("author").orEmpty(),
                rating = doc.getDouble("rating") ?: 0.0,
                text = doc.getString("text").orEmpty(),
                spoiler = doc.getBoolean("spoiler") ?: false,
                reread = doc.getBoolean("reread") ?: false,
                panelUrl = doc.getString("panelUrl"),
                updatedAt = doc.getLong("updatedAt") ?: 0,
            )
        }.filter { it.uid != uid }
    }.orEmpty()

    // endregion

    // region Chapter comments

    suspend fun comments(canonicalId: String, chapter: String): List<ChapterComment> {
        val remote = attempt("comments") {
            cloud.query("manga/$canonicalId/chapters/$chapter/comments") {
                it.orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            }.map { doc ->
                ChapterComment(
                    id = doc.id,
                    canonicalId = canonicalId,
                    chapter = chapter,
                    uid = doc.getString("uid").orEmpty(),
                    author = doc.getString("author").orEmpty(),
                    text = doc.getString("text").orEmpty(),
                    createdAt = doc.getLong("createdAt") ?: 0,
                )
            }
        }.orEmpty()
        val waiting = store.comments.value.filter { it.canonicalId == canonicalId && it.chapter == chapter }
        return (remote + waiting).distinctBy { it.id }.sortedByDescending { it.createdAt }
    }

    fun isMine(comment: ChapterComment) = comment.uid.isEmpty() || comment.uid == uid

    /** Without an account it waits on the device and is published on sign-in. */
    fun addComment(canonicalId: String, chapter: String, text: String): ChapterComment {
        val comment = ChapterComment(
            canonicalId = canonicalId,
            chapter = chapter,
            uid = uid.orEmpty(),
            author = authorName,
            text = text.trim().take(1000),
        )
        if (uid == null) store.saveComment(comment) else publishComment(comment)
        return comment
    }

    private fun publishComment(comment: ChapterComment) {
        val id = uid ?: return
        cloud.write(
            "manga/${comment.canonicalId}/chapters/${comment.chapter}/comments/${comment.id}",
            mapOf("uid" to id, "author" to authorName, "text" to comment.text, "createdAt" to comment.createdAt),
        )
        store.deleteComment(comment.id)
    }

    fun deleteComment(comment: ChapterComment) {
        store.deleteComment(comment.id)
        if (comment.uid.isNotEmpty()) {
            cloud.delete("manga/${comment.canonicalId}/chapters/${comment.chapter}/comments/${comment.id}")
        }
    }

    // endregion

    // region Lists

    fun saveList(list: MokuList) {
        val updated = list.copy(
            ownerUid = uid.orEmpty(),
            ownerName = authorName,
            items = list.items.distinctBy { it.canonicalId }.take(200),
            updatedAt = System.currentTimeMillis(),
        )
        store.saveList(updated)
        pushList(updated)
    }

    fun deleteList(list: MokuList) {
        store.deleteList(list.id)
        if (uid != null) cloud.delete("lists/${list.id}")
    }

    fun cloneList(list: MokuList): MokuList {
        val copy = list.copy(id = newId(), isPublic = false)
        saveList(copy)
        return copy
    }

    private fun pushList(list: MokuList) {
        val id = uid ?: return
        cloud.write(
            "lists/${list.id}",
            mapOf(
                "ownerUid" to id,
                "ownerName" to authorName,
                "title" to list.title.take(100),
                "description" to list.description.take(500),
                "isPublic" to list.isPublic,
                "items" to list.items.map { it.toMap() },
                "updatedAt" to list.updatedAt,
            ),
        )
    }

    suspend fun publicLists(): List<MokuList> = attempt("lists") {
        cloud.query("lists") { it.whereEqualTo("isPublic", true).limit(40) }
            .mapNotNull { it.toMokuList() }
            .filter { it.ownerUid != uid && it.items.isNotEmpty() }
            .sortedByDescending { it.updatedAt }
    }.orEmpty()

    // endregion

    // region Friends

    suspend fun findPeople(handle: String): List<PublicProfile> {
        val wanted = handle.trim().removePrefix("@").lowercase()
        if (wanted.isEmpty()) return emptyList()
        return cloud.query("users") { it.whereEqualTo("handle", wanted).limit(10) }
            .map { PublicProfile(it.id, it.toProfile()) }
            .filter { it.uid != uid }
    }

    suspend fun profileOf(friendUid: String): PublicProfile? = coroutineScope {
        val diary = async { attempt("diary") { diaryOf(friendUid, 100) }.orEmpty() }
        val lists = async {
            attempt("lists") {
                cloud.query("lists") { it.whereEqualTo("ownerUid", friendUid).whereEqualTo("isPublic", true) }
                    .mapNotNull { it.toMokuList() }
            }.orEmpty()
        }
        val profile = cloud.read("users/$friendUid")?.toProfile()
        profile?.let { PublicProfile(friendUid, it, diary.await(), lists.await()) }
    }

    fun follow(friend: Friend) {
        store.setFollowing(store.following.value + friend)
        uid?.let {
            cloud.write(
                "users/$it/following/${friend.uid}",
                mapOf("name" to friend.name, "since" to System.currentTimeMillis()),
            )
        }
        scope.launch { refreshActivity() }
    }

    fun unfollow(friendUid: String) {
        store.setFollowing(store.following.value.filterNot { it.uid == friendUid })
        uid?.let { cloud.delete("users/$it/following/$friendUid") }
    }

    suspend fun refreshActivity() {
        if (uid == null) return
        val friends = store.following.value.take(30)
        val items = coroutineScope {
            friends.map { friend ->
                async {
                    attempt("activity") { diaryOf(friend.uid, 8) }?.map { FriendActivity(friend.uid, friend.name, it) }
                }
            }.awaitAll()
        }
        // Offline: what was already on the screen stays.
        if (friends.isNotEmpty() && items.all { it == null }) return
        store.setActivity(
            items.filterNotNull().flatten()
                .sortedWith(compareByDescending<FriendActivity> { it.entry.day }.thenByDescending { it.entry.updatedAt })
                .take(40),
        )
    }

    private suspend fun diaryOf(friendUid: String, limit: Long) = cloud.query("diary/$friendUid/logs") {
        it.orderBy("day", Query.Direction.DESCENDING).limit(limit)
    }.mapNotNull { it.toDiaryEntry() }

    // endregion

    // region Panels and banner

    suspend fun savePanel(bitmap: Bitmap, work: WorkRef, chapter: String): PanelCrop = withContext(Dispatchers.IO) {
        val id = newId()
        val file = File(store.panelFolder, "$id.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        PanelCrop(id = id, path = file.path, work = work, chapter = chapter).also { panel ->
            store.savePanel(panel)
            scope.launch { uploadPanel(panel) }
        }
    }

    private suspend fun uploadPanel(panel: PanelCrop): String? {
        val id = uid ?: return null
        val url = cloud.upload("users/$id/panels/${panel.id}.jpg", File(panel.path)) ?: return null
        // It may have been deleted while it was uploading.
        if (store.panels.value.any { it.id == panel.id }) store.savePanel(panel.copy(url = url))
        store.diary.value.filter { it.panelId == panel.id && it.panelUrl == null }
            .forEach { saveEntry(it.copy(panelUrl = url)) }
        if (store.profile.value.bannerPath == panel.path) saveProfile { it.copy(bannerUrl = url) }
        return url
    }

    private suspend fun uploadPendingImages() {
        for (panel in store.panels.value.filter { it.url == null }) {
            // Storage is not active: no point in trying the rest.
            uploadPanel(panel) ?: return
        }
    }

    fun deletePanel(panel: PanelCrop) {
        store.deletePanel(panel)
        pushProfile()
    }

    fun setBanner(panel: PanelCrop?) = saveProfile { it.copy(bannerPath = panel?.path, bannerUrl = panel?.url) }

    // endregion

    suspend fun signInWithGoogle(activity: Context) = cloud.signInWithGoogle(activity)

    private suspend fun <T> attempt(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        // A timeout is also a cancellation, but only of that request.
        if (e is kotlinx.coroutines.TimeoutCancellationException) null else throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Cloud: $what" }
        null
    }

    private fun WorkRef.toMap() = mapOf(
        "canonicalId" to canonicalId,
        "title" to title.take(300),
        "coverUrl" to coverUrl,
        // As text: the ids of the sources do not fit in a console number.
        "source" to source.toString(),
        "url" to url,
    )

    private fun Map<*, *>.toWorkRef(): WorkRef? {
        return WorkRef(
            canonicalId = this["canonicalId"] as? String ?: return null,
            title = this["title"] as? String ?: return null,
            coverUrl = this["coverUrl"] as? String,
            source = (this["source"] as? String)?.toLongOrNull() ?: 0,
            url = this["url"] as? String ?: "",
        )
    }

    private fun DocumentSnapshot.toDiaryEntry(): DiaryEntry? {
        return DiaryEntry(
            id = id,
            work = data?.toWorkRef() ?: return null,
            day = getLong("day") ?: return null,
            rating = getDouble("rating") ?: 0.0,
            reread = getBoolean("reread") ?: false,
            review = getString("review").orEmpty(),
            spoiler = getBoolean("spoiler") ?: false,
            panelUrl = getString("panelUrl"),
            updatedAt = getLong("updatedAt") ?: 0,
        )
    }

    private fun DocumentSnapshot.toMokuList(): MokuList? {
        return MokuList(
            id = id,
            ownerUid = getString("ownerUid") ?: return null,
            ownerName = getString("ownerName").orEmpty(),
            title = getString("title") ?: return null,
            description = getString("description").orEmpty(),
            isPublic = getBoolean("isPublic") ?: false,
            items = (get("items") as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.toWorkRef() },
            updatedAt = getLong("updatedAt") ?: 0,
        )
    }

    private fun DocumentSnapshot.toProfile() = MokuProfile(
        name = getString("name").orEmpty(),
        handle = getString("handle").orEmpty(),
        bio = getString("bio").orEmpty(),
        favorites = (get("favorites") as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.toWorkRef() },
        bannerUrl = getString("bannerUrl"),
        languages = (get("languages") as? List<*>).orEmpty().filterIsInstance<String>(),
        streak = getLong("streak")?.toInt() ?: 0,
        bestStreak = getLong("bestStreak")?.toInt() ?: 0,
        chaptersRead = getLong("chaptersRead")?.toInt() ?: 0,
        updatedAt = getLong("updatedAt") ?: 0,
    )

    companion object {
        /** 0 to 100 from the works both people rated, or null when there is nothing in common yet. */
        fun tasteMatch(mine: List<DiaryEntry>, theirs: List<DiaryEntry>): Int? {
            fun ratings(entries: List<DiaryEntry>) = entries.filter { it.rating > 0 }
                .groupBy { it.work.canonicalId }
                .mapValues { (_, all) -> all.maxBy { it.updatedAt }.rating }

            val other = ratings(theirs)
            val differences = ratings(mine).mapNotNull { (id, rating) -> other[id]?.let { abs(it - rating) } }
            if (differences.isEmpty()) return null
            return ((1 - differences.average() / 4.5) * 100).roundToInt().coerceIn(0, 100)
        }
    }
}
