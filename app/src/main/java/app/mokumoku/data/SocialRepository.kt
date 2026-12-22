package app.mokumoku.data

import android.content.Context
import android.graphics.Bitmap
import app.mokumoku.core.MokuPreferences
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.text.Normalizer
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
        store.setBlocked(cloud.query("users/$uid/blocked").map { Friend(it.id, it.getString("name").orEmpty()) })
        val handle = store.profile.value.handle
        // Chosen without an account, and meanwhile somebody else took it.
        if (handle.isNotBlank() && claimHandle(handle) == HandleResult.Taken) store.updateProfile { it.copy(handle = "") }

        // Whatever was made without an account is published now.
        val remoteDiary = diary.associateBy { it.id }
        store.diary.value.filter { (remoteDiary[it.id]?.updatedAt ?: 0) < it.updatedAt }.forEach(::pushEntry)
        val remoteLists = lists.associateBy { it.id }
        store.lists.value.filter { (remoteLists[it.id]?.updatedAt ?: 0) < it.updatedAt }.forEach(::pushList)
        store.comments.value.forEach { publishComment(it) }
        pushProfile()
        uploadPendingImages()
        refreshActivity()
        refreshNotices()
    }

    enum class HandleResult { Saved, Taken, Offline }

    /** A username belongs to one person: it is reserved before it goes in the profile. */
    suspend fun claimHandle(handle: String): HandleResult {
        val id = uid ?: return HandleResult.Saved
        return try {
            val owner = cloud.read("handles/$handle")?.getString("uid")
            if (owner != null && owner != id) return HandleResult.Taken
            if (owner == null) cloud.writeNow("handles/$handle", mapOf("uid" to id))
            HandleResult.Saved
        } catch (e: FirebaseFirestoreException) {
            // Somebody took it between the two steps.
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) HandleResult.Taken else HandleResult.Offline
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            HandleResult.Offline
        }
    }

    /** The previous one is free for others only after the profile stops using it. */
    fun releaseHandle(handle: String) {
        if (uid != null && handle.isNotBlank()) cloud.delete("handles/$handle")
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
                "nameKey" to searchKey(authorName),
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
        cloud.delete("feed/${entry.id}")
        store.setFeed(store.feed.value.filterNot { it.id == entry.id })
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
        pushPost(id, entry)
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
            "postId" to entry.id.takeIf { preferences.shareDiary.get() },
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
                postId = doc.getString("postId"),
            )
        }.filter { it.uid != uid && !isBlocked(it.uid) }
    }.orEmpty()

    // endregion

    // region Comments

    /** Under a chapter, or under a post when [chapter] is [POST]. */
    private fun thread(id: String, chapter: String) =
        if (chapter == POST) "feed/$id/comments" else "manga/$id/chapters/$chapter/comments"

    /** Null when they could not be loaded and there is nothing on the device either. */
    suspend fun comments(canonicalId: String, chapter: String): List<ChapterComment>? {
        val remote = attempt("comments") {
            cloud.query(thread(canonicalId, chapter)) {
                it.orderBy("createdAt", Query.Direction.DESCENDING).limit(150)
            }.map { doc ->
                ChapterComment(
                    id = doc.id,
                    canonicalId = canonicalId,
                    chapter = chapter,
                    uid = doc.getString("uid").orEmpty(),
                    author = doc.getString("author").orEmpty(),
                    text = doc.getString("text").orEmpty(),
                    createdAt = doc.getLong("createdAt") ?: 0,
                    replyTo = doc.getString("replyTo"),
                    replyName = doc.getString("replyName"),
                    likedBy = doc.likedBy(),
                )
            }
        }
        val waiting = store.comments.value.filter { it.canonicalId == canonicalId && it.chapter == chapter }
        if (remote == null && waiting.isEmpty()) return null
        return (remote.orEmpty() + waiting).distinctBy { it.id }.filterNot { isBlocked(it.uid) }
    }

    fun isMine(comment: ChapterComment) = comment.uid.isEmpty() || comment.uid == uid

    /**
     * Without an account it waits on the device and is published on sign-in. [work] and [owner] tell
     * whoever is being answered what this is about.
     */
    fun addComment(
        canonicalId: String,
        chapter: String,
        text: String,
        work: WorkRef,
        answering: ChapterComment? = null,
        owner: String? = null,
    ): ChapterComment {
        val comment = ChapterComment(
            canonicalId = canonicalId,
            chapter = chapter,
            uid = uid.orEmpty(),
            author = authorName,
            text = text.trim().take(1000),
            replyTo = answering?.let { it.replyTo ?: it.id },
            replyName = answering?.author?.take(60),
        )
        if (uid == null) {
            store.saveComment(comment)
        } else {
            publishComment(comment)
            val postId = canonicalId.takeIf { chapter == POST }.orEmpty()
            setOfNotNull(answering?.uid, owner).forEach { notify(it, "reply", comment.id, comment.text, postId, work) }
        }
        return comment
    }

    private fun publishComment(comment: ChapterComment) {
        val id = uid ?: return
        cloud.write(
            "${thread(comment.canonicalId, comment.chapter)}/${comment.id}",
            buildMap {
                put("uid", id)
                put("author", authorName)
                put("text", comment.text)
                put("createdAt", comment.createdAt)
                comment.replyTo?.let { put("replyTo", it) }
                comment.replyName?.let { put("replyName", it) }
            },
        )
        store.deleteComment(comment.id)
    }

    fun deleteComment(comment: ChapterComment) {
        store.deleteComment(comment.id)
        if (comment.uid.isNotEmpty()) cloud.delete("${thread(comment.canonicalId, comment.chapter)}/${comment.id}")
    }

    /** The comment as it looks now, or null when there is no account to like it with. */
    fun toggleLike(comment: ChapterComment): ChapterComment? {
        val id = uid ?: return null
        val liked = id !in comment.likedBy
        cloud.setLiked("${thread(comment.canonicalId, comment.chapter)}/${comment.id}", id, liked)
        return comment.copy(likedBy = if (liked) comment.likedBy + id else comment.likedBy - id)
    }

    // endregion

    // region Community

    /** What everybody logged lately. Open to people without an account too. */
    suspend fun refreshFeed(): Boolean {
        val posts = attempt("feed") {
            cloud.query("feed") { it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(60) }.mapNotNull { it.toPost() }
        } ?: return false
        store.setFeed(posts.filterNot { isBlocked(it.uid) })
        return true
    }

    suspend fun post(id: String): FeedPost? = cloud.read("feed/$id")?.toPost()?.takeUnless { isBlocked(it.uid) }

    /** Friends' entries with their likes. Those that are not in the community can only be read. */
    suspend fun friendsFeed(): List<FeedPost> {
        refreshActivity()
        return withLikes(store.activity.value.filterNot { isBlocked(it.uid) }.map { FeedPost(it.uid, it.name, it.entry) })
    }

    suspend fun postsOf(person: PublicProfile, name: String): List<FeedPost> =
        withLikes(person.diary.map { FeedPost(person.uid, name, it) })

    private suspend fun withLikes(posts: List<FeedPost>): List<FeedPost> {
        val open = postsById(posts.map { it.id })
        return posts.map { post -> open[post.id]?.let { post.copy(likedBy = it.likedBy) } ?: post.copy(isOpen = false) }
    }

    suspend fun postsById(ids: List<String>): Map<String, FeedPost> = coroutineScope {
        ids.distinct().chunked(30).map { some ->
            async {
                attempt("likes") {
                    cloud.query("feed") { it.whereIn(FieldPath.documentId(), some) }.mapNotNull { it.toPost() }
                }.orEmpty()
            }
        }.awaitAll().flatten().associateBy { it.id }
    }

    fun toggleLike(post: FeedPost): FeedPost? {
        val id = uid ?: return null
        val liked = id !in post.likedBy
        cloud.setLiked("feed/${post.id}", id, liked)
        if (liked) notify(post.uid, "like", post.id, "", post.id, post.entry.work)
        val updated = post.copy(likedBy = if (liked) post.likedBy + id else post.likedBy - id)
        store.setFeed(store.feed.value.map { if (it.id == post.id) updated else it })
        return updated
    }

    private fun pushPost(uid: String, entry: DiaryEntry) {
        if (!preferences.shareDiary.get()) return
        // Merged, so an edit keeps the likes.
        cloud.write(
            "feed/${entry.id}",
            entry.work.toMap() + mapOf(
                "uid" to uid,
                "author" to authorName,
                "day" to entry.day,
                "rating" to entry.rating,
                "reread" to entry.reread,
                "review" to entry.review.take(4000),
                "spoiler" to entry.spoiler,
                "panelUrl" to entry.panelUrl,
                "updatedAt" to entry.updatedAt,
            ),
            merge = true,
        )
        // Seen at once, without waiting for the next refresh.
        val feed = store.feed.value
        val post = feed.firstOrNull { it.id == entry.id }?.copy(author = authorName, entry = entry)
            ?: FeedPost(uid, authorName, entry)
        store.setFeed((feed.filterNot { it.id == entry.id } + post).sortedByDescending { it.entry.updatedAt })
    }

    fun setSharing(isShared: Boolean) {
        preferences.shareDiary.set(isShared)
        val id = uid ?: return
        store.diary.value.forEach { if (isShared) pushPost(id, it) else cloud.delete("feed/${it.id}") }
        if (!isShared) store.setFeed(store.feed.value.filterNot { it.uid == id })
    }

    private fun notify(to: String, type: String, about: String, text: String, postId: String, work: WorkRef?) {
        val id = uid ?: return
        if (to.isEmpty() || to == id || isBlocked(to)) return
        cloud.write(
            // The same action twice is one notice.
            "users/$to/inbox/${id}_${type}_$about",
            mapOf(
                "type" to type,
                "from" to id,
                "name" to authorName,
                "text" to text.take(200),
                "postId" to postId,
                "work" to work?.toMap(),
                "createdAt" to System.currentTimeMillis(),
            ),
        )
    }

    private val _notices = MutableStateFlow<List<Notice>>(emptyList())
    val notices: StateFlow<List<Notice>> = _notices.asStateFlow()

    suspend fun refreshNotices(): Boolean {
        val id = uid ?: return true
        _notices.value = attempt("notices") {
            cloud.query("users/$id/inbox") { it.orderBy("createdAt", Query.Direction.DESCENDING).limit(60) }.map { doc ->
                Notice(
                    id = doc.id,
                    type = doc.getString("type").orEmpty(),
                    from = doc.getString("from").orEmpty(),
                    name = doc.getString("name").orEmpty(),
                    text = doc.getString("text").orEmpty(),
                    postId = doc.getString("postId").orEmpty(),
                    work = (doc.get("work") as? Map<*, *>)?.toWorkRef(),
                    createdAt = doc.getLong("createdAt") ?: 0,
                )
            }
        }?.filterNot { isBlocked(it.from) } ?: return false
        return true
    }

    fun isBlocked(person: String) = store.blocked.value.any { it.uid == person }

    fun block(person: Friend) {
        val id = uid ?: return
        unfollow(person.uid)
        store.setBlocked(store.blocked.value + person)
        store.setFeed(store.feed.value.filterNot { it.uid == person.uid })
        _notices.update { all -> all.filterNot { it.from == person.uid } }
        cloud.write(
            "users/$id/blocked/${person.uid}",
            mapOf("name" to person.name, "since" to System.currentTimeMillis()),
        )
        cloud.delete("users/$id/followers/${person.uid}")
    }

    fun unblock(person: String) {
        store.setBlocked(store.blocked.value.filterNot { it.uid == person })
        uid?.let { cloud.delete("users/$it/blocked/$person") }
    }

    fun report(author: String, path: String, text: String) {
        val id = uid ?: return
        cloud.write(
            "reports/${newId()}",
            mapOf(
                "from" to id,
                "author" to author,
                "path" to path.take(300),
                "text" to text.take(1000),
                "createdAt" to System.currentTimeMillis(),
            ),
        )
    }

    fun report(comment: ChapterComment) =
        report(comment.uid, "${thread(comment.canonicalId, comment.chapter)}/${comment.id}", comment.text)

    fun report(post: FeedPost) = report(post.uid, "feed/${post.id}", post.entry.review)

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
            .filter { it.ownerUid != uid && !isBlocked(it.ownerUid) && it.items.isNotEmpty() }
            .sortedByDescending { it.updatedAt }
    }.orEmpty()

    // endregion

    // region Friends

    /** By username or by name, from the first letters. */
    suspend fun findPeople(text: String): List<PublicProfile> = coroutineScope {
        val wanted = searchKey(text.trim().removePrefix("@"))
        if (wanted.isEmpty()) return@coroutineScope emptyList()
        listOf("handle", "nameKey").map { field ->
            async {
                cloud.query("users") {
                    it.whereGreaterThanOrEqualTo(field, wanted).whereLessThan(field, wanted + "\uf8ff").limit(20)
                }
            }
        }.awaitAll().flatten().toPeople()
    }

    /** Who has been around lately and is not followed yet. */
    suspend fun suggestions(): List<PublicProfile> = attempt("people") {
        cloud.query("users") { it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(40) }.toPeople()
            .filter { person -> store.following.value.none { it.uid == person.uid } }
            .take(12)
    }.orEmpty()

    private fun List<DocumentSnapshot>.toPeople() = distinctBy { it.id }
        .map { PublicProfile(it.id, it.toProfile()) }
        .filter { it.uid != uid && !isBlocked(it.uid) && (it.profile.name + it.profile.handle).isNotBlank() }

    suspend fun followers(): List<Friend>? {
        val id = uid ?: return emptyList()
        return attempt("followers") {
            cloud.query("users/$id/followers") { it.orderBy("since", Query.Direction.DESCENDING).limit(200) }
                .map { Friend(it.id, it.getString("name").orEmpty()) }
        }
    }

    suspend fun profileOf(friendUid: String): PublicProfile? = coroutineScope {
        val diary = async { attempt("diary") { diaryOf(friendUid, 100) }.orEmpty() }
        val lists = async {
            attempt("lists") {
                cloud.query("lists") { it.whereEqualTo("ownerUid", friendUid).whereEqualTo("isPublic", true) }
                    .mapNotNull { it.toMokuList() }
            }.orEmpty()
        }
        val followers = async { attempt("followers") { cloud.count("users/$friendUid/followers") } }
        val profile = cloud.read("users/$friendUid")?.toProfile()
        profile?.let { PublicProfile(friendUid, it, diary.await(), lists.await(), followers.await()) }
    }

    fun follow(friend: Friend) {
        store.setFollowing(store.following.value + friend)
        uid?.let {
            val now = System.currentTimeMillis()
            cloud.write("users/$it/following/${friend.uid}", mapOf("name" to friend.name.take(60), "since" to now))
            cloud.write("users/${friend.uid}/followers/$it", mapOf("name" to authorName, "since" to now))
            notify(friend.uid, "follow", "", "", "", null)
        }
        scope.launch { refreshActivity() }
    }

    fun unfollow(friendUid: String) {
        store.setFollowing(store.following.value.filterNot { it.uid == friendUid })
        uid?.let {
            cloud.delete("users/$it/following/$friendUid")
            cloud.delete("users/$friendUid/followers/$it")
        }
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

    private fun DocumentSnapshot.likedBy() = (get("likedBy") as? List<*>).orEmpty().filterIsInstance<String>()

    private fun DocumentSnapshot.toPost(): FeedPost? {
        return FeedPost(
            uid = getString("uid") ?: return null,
            author = getString("author").orEmpty(),
            entry = toDiaryEntry() ?: return null,
            likedBy = likedBy(),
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
        /** Stands for a chapter in the comments of a post. */
        const val POST = "post"

        /** "Ángela Ruiz" is found with "angela". */
        fun searchKey(name: String) =
            Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim().take(60)

        /** Conversations by the newest first, each with its replies in the order they were written. */
        fun threads(comments: List<ChapterComment>): List<ChapterComment> {
            val ids = comments.mapTo(HashSet()) { it.id }
            // When the first comment was deleted its replies stand on their own.
            val (replies, first) = comments.partition { it.replyTo != null && it.replyTo in ids }
            val byParent = replies.groupBy { it.replyTo }
            return first.sortedByDescending { it.createdAt }
                .flatMap { listOf(it) + byParent[it.id].orEmpty().sortedBy { reply -> reply.createdAt } }
        }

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
