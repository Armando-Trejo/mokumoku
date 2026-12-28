package app.mokumoku.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** Diary, reviews, comments, lists and friends. Writes to the device first and to the account after. */
class SocialRepository(
    private val store: MokuStore,
    val cloud: Cloud,
    private val preferences: MokuPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)

    // The free plan has a daily number of reads for everybody together, so nothing is asked for twice in a row.
    private class Seen(val value: Any, val at: Long)
    private val seen = ConcurrentHashMap<String, Seen>()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> remembered(key: String, maxAge: Long, load: suspend () -> T?): T? {
        seen[key]?.takeIf { System.currentTimeMillis() - it.at < maxAge }?.let { return it.value as T }
        return load()?.also { seen[key] = Seen(it, System.currentTimeMillis()) }
    }

    private fun isRecent(time: Long, maxAge: Long) = System.currentTimeMillis() - time in 0 until maxAge

    private val _notices = MutableStateFlow<List<Notice>>(emptyList())
    val notices: StateFlow<List<Notice>> = _notices.asStateFlow()
    private val _isModerator = MutableStateFlow(false)
    val isModerator: StateFlow<Boolean> = _isModerator.asStateFlow()
    private val _pendingReports = MutableStateFlow(0)
    val pendingReports: StateFlow<Int> = _pendingReports.asStateFlow()

    /** Can read, but the server refuses whatever this account publishes. */
    private val _isSuspended = MutableStateFlow(false)
    val isSuspended: StateFlow<Boolean> = _isSuspended.asStateFlow()

    val user get() = cloud.user
    /** Nobody while the account is being deleted: nothing of it may be written again. */
    internal val uid get() = cloud.user.value?.uid?.takeIf { it != preferences.deletingAccount.get() }

    /** The deletion started and was interrupted. */
    val isDeletionPending get() = cloud.user.value?.uid.let { it != null && it == preferences.deletingAccount.get() }
    val authorName: String
        get() = store.profile.value.name.ifBlank { cloud.user.value?.name.orEmpty() }.take(60)

    init {
        runCatching { adoptBanner() }
        cloud.user.map { it?.uid }.distinctUntilChanged().onEach { id ->
            seen.clear()
            _notices.value = emptyList()
            _isModerator.value = false
            _isSuspended.value = false
            _pendingReports.value = 0
            // What is written without an account is compared with it on the next sign-in.
            if (id == null) preferences.forgetSync() else attempt("sign-in") { onSignedIn(id) }
        }.launchIn(scope)
    }

    // region Account

    private suspend fun onSignedIn(uid: String) {
        if (preferences.deletingAccount.get() == uid) return
        val owner = store.profile.value.ownerUid
        val firstTime = owner == null
        if (!firstTime && owner != uid) store.resetFor(uid)
        val now = System.currentTimeMillis()
        val lastSync = preferences.syncedAt.get()
        val isFull = owner != uid || lastSync == 0L || !isRecent(preferences.fullSyncAt.get(), WEEK)

        val localDate = store.profile.value.updatedAt
        val remote = remoteProfile(uid)
        val remoteWins = remote != null && (firstTime || remote.updatedAt > localDate)
        val sentOn = (remote?.updatedAt ?: 0).let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
        store.receiveProfile { local ->
            val goesOn = remote != null && remote.streak > local.currentStreak() && sentOn >= LocalDate.now().toEpochDay() - 1
            local.copy(
                ownerUid = uid,
                name = pick(remote?.name, local.name, remoteWins).ifBlank { cloud.user.value?.name.orEmpty() },
                handle = pick(remote?.handle, local.handle, remoteWins),
                bio = pick(remote?.bio, local.bio, remoteWins),
                favorites = (if (remoteWins) remote.favorites.keeping(local.favorites) else local.favorites),
                // An account that was last saved from an older version does not know of them.
                reading = if (remoteWins) remote.reading ?: local.reading else local.reading ?: remote?.reading,
                genres = if (remoteWins) remote.genres ?: local.genres else local.genres ?: remote?.genres,
                // The last change wins, also when it was to remove it.
                bannerAt = listOfNotNull(local.bannerAt, remote?.bannerAt).maxBy { abs(it) },
                bannerUrl = if (local.bannerPath == null) remote?.bannerUrl ?: local.bannerUrl else local.bannerUrl,
                // The account keeps the streak but not its day: it was still alive when it was last sent.
                streak = if (goesOn) remote.streak else local.streak,
                lastReadDay = if (goesOn) sentOn else local.lastReadDay,
                bestStreak = maxOf(local.bestStreak, remote?.bestStreak ?: 0),
                chaptersRead = mergedCount(
                    local.chaptersRead,
                    remote?.chaptersRead,
                    isFirstTime = firstTime,
                    remoteWins = remoteWins,
                    wasLowered = preferences.countLowered.get(),
                ),
                // The account decides: another device must not make public what was hidden from this one.
                isPrivate = remote?.isPrivate ?: local.isPrivate,
                hidesFavorites = if (remoteWins) remote.hidesFavorites else local.hidesFavorites,
                hidesDiary = if (remoteWins) remote.hidesDiary else local.hidesDiary,
                updatedAt = maxOf(local.updatedAt, remote?.updatedAt ?: now),
            )
        }
        preferences.countLowered.set(false)
        attempt("photo") { syncAvatar(uid, remote, isFirstTime = firstTime, isFull = isFull) }
        attempt("covers") { syncCovers(uid, remote) }
        attempt("banner") { syncBanner(uid, remote) }
        // With a margin for clocks that do not agree.
        val since = if (isFull) 0 else lastSync - HOUR
        val diary = cloud.query("diary/$uid/logs", Source.SERVER) {
            if (isFull) it else it.whereGreaterThan("updatedAt", since)
        }.mapNotNull { it.toDiaryEntry() } +
            cloud.query("users/$uid/private", Source.SERVER) { it.whereGreaterThan("loggedAt", since) }
                .mapNotNull { log -> log.toDiaryEntry()?.let { it.copy(id = it.id.removePrefix(LOG)) } }
        if (isFull || !isRecent(lastSync, DAY)) {
            val lists = cloud.query("lists", Source.SERVER) { it.whereEqualTo("ownerUid", uid) }.mapNotNull { it.toMokuList() }
            val following = cloud.query("users/$uid/following", Source.SERVER).map { it.toFriend() }
            store.merge(diary, if (store.profile.value.isPrivate) lists.keepingVisibility() else lists, following)
            store.setBlocked(cloud.query("users/$uid/blocked", Source.SERVER).map { it.toFriend() })
            if (isFull) publishMissing(diary, lists)
        } else {
            store.merge(diary, emptyList(), emptyList())
        }
        store.comments.value.forEach { publishComment(it) }
        if (isFull || remote == null || localDate > remote.updatedAt) pushProfile()
        preferences.syncedAt.set(now)
        if (isFull) preferences.fullSyncAt.set(now)

        _isSuspended.value = attempt("suspended") { cloud.read("banned/$uid") } != null
        _isModerator.value = attempt("moderator") { cloud.read("moderators/$uid") } != null
        uploadPendingImages()
        refreshActivity()
        refreshNotices()
    }

    /** While the profile is private the account only has hidden copies: which ones were public is known here. */
    private fun List<WorkRef>.keeping(local: List<WorkRef>) =
        CoverChoice.keepChosen(this, local) { store.coverFile(it).length() > 0 }.ifEmpty { local }

    private fun List<MokuList>.keepingVisibility() = map { list ->
        list.copy(isPublic = store.lists.value.firstOrNull { it.id == list.id }?.isPublic ?: list.isPublic)
    }

    /** Whatever was made without an account. */
    private suspend fun publishMissing(remoteDiary: List<DiaryEntry>, remoteLists: List<MokuList>) {
        val handle = store.profile.value.handle
        // Chosen without an account, and meanwhile somebody else took it.
        if (handle.isNotBlank() && claimHandle(handle) == HandleResult.Taken) store.updateProfile { it.copy(handle = "") }
        val entries = remoteDiary.associateBy { it.id }
        store.diary.value.filter { (entries[it.id]?.updatedAt ?: 0) < it.updatedAt }
            .forEach { pushEntry(it, wasKept = entries[it.id]?.hidden == true) }
        val lists = remoteLists.associateBy { it.id }
        store.lists.value.filter { (lists[it.id]?.updatedAt ?: 0) < it.updatedAt }.forEach(::pushList)
    }

    private suspend fun remoteProfile(uid: String): MokuProfile? {
        val visible = cloud.read("users/$uid")?.toProfile() ?: return null
        // Only there while something is kept out of sight.
        val whole = cloud.read("users/$uid/private/profile")?.toProfile() ?: return visible
        if (visible.isPrivate || whole.updatedAt >= visible.updatedAt) return whole.copy(isPrivate = visible.isPrivate)
        return visible.copy(hidesFavorites = whole.hidesFavorites, hidesDiary = whole.hidesDiary)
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
        val before = store.profile.value.favorites
        store.updateProfile(block)
        val after = store.profile.value.favorites
        if (before != after) {
            store.pruneCovers()
            uid?.let { freeSlots(it, before, after) }
        }
        pushProfile()
    }

    private var profilePush: Job? = null

    fun pushProfile() {
        val id = uid ?: return
        if (cloud.holdsProfile) return
        profilePush?.cancel()
        val profile = store.profile.value
        val whole = mapOf(
            "name" to authorName,
            "nameKey" to searchKey(authorName),
            "handle" to profile.handle.lowercase().take(30),
            "bio" to profile.bio.take(300),
            "favorites" to profile.favorites.take(4).map { it.toMap() + ("customCover" to it.customCover) },
            "bannerUrl" to profile.bannerUrl,
            "bannerAt" to profile.bannerAt,
            "avatarAt" to profile.avatarAt,
            "languages" to preferences.languages.map { it.code },
            "streak" to profile.currentStreak(),
            "bestStreak" to profile.bestStreak,
            "chaptersRead" to profile.chaptersRead,
            "updatedAt" to profile.updatedAt,
            "isPrivate" to profile.isPrivate,
        ) + listOfNotNull(
            profile.reading?.let { works -> "reading" to works.take(SHARED_READING).map { it.toMap() } },
            profile.genres?.let { "genres" to it.take(SHARED_GENRES) },
        )
        if (profile.hasPrivateCopy) {
            val choices = mapOf("hidesFavorites" to profile.hidesFavorites, "hidesDiary" to profile.hidesDiary)
            cloud.write("users/$id/private/profile", whole + choices)
        }
        val visible = when {
            profile.isPrivate -> whole.filterKeys { it in PRIVATE_FIELDS }
            profile.hidesFavorites -> whole - "favorites"
            else -> whole
        }
        cloud.write("users/$id", visible)
    }

    /** What others cannot see is kept apart, so that it is there on the next device. */
    private val MokuProfile.hasPrivateCopy get() = isPrivate || hidesFavorites || hidesDiary

    private fun dropPrivateCopy(uid: String) {
        if (!store.profile.value.hasPrivateCopy) cloud.delete("users/$uid/private/profile")
    }

    fun setFavoritesHidden(isHidden: Boolean) {
        val id = uid ?: return
        saveProfile { it.copy(hidesFavorites = isHidden) }
        dropPrivateCopy(id)
    }

    /** Takes the diary and its reviews out of the profile, or brings back all but what is only for its author. */
    fun setDiaryHidden(isHidden: Boolean) {
        val id = uid ?: return
        saveProfile { it.copy(hidesDiary = isHidden) }
        dropPrivateCopy(id)
        store.diary.value.filterNot { it.hidden }.forEach { pushEntry(it, wasKept = !isHidden) }
    }

    /** Chapters that are no longer in the history, or all of them. */
    fun forgetChapters(count: Int?) {
        store.forgetChapters(count)
        preferences.countLowered.set(true)
        pushProfile()
    }

    /** What is erased from the history is not shown in the profile either. */
    fun unshare(isGone: (WorkRef) -> Boolean) {
        if (store.profile.value.reading.orEmpty().none(isGone)) return
        saveProfile { old -> old.copy(reading = old.reading?.filterNot(isGone)) }
    }

    fun registerChapterRead() {
        store.registerReadingDay()
        // Several chapters in a row are one write. If the app closes before, the next start sends it.
        profilePush?.cancel()
        profilePush = scope.launch {
            delay(5 * 60_000L)
            profilePush = null
            pushProfile()
        }
    }

    private val isShared get() = preferences.shareDiary.get() && !store.profile.value.isPrivate

    /** Whether others see in Community what is logged now, unless it is kept for oneself. */
    val canPost get() = isShared && !store.profile.value.hidesDiary

    /** Takes everything out of sight, or brings back what was public before. Comments are always public. */
    fun setPrivate(isPrivate: Boolean) {
        val id = uid ?: return
        saveProfile { it.copy(isPrivate = isPrivate) }
        val entries = store.diary.value
        if (isPrivate) {
            entries.forEach { cloud.delete("feed/${it.id}") }
            entries.map { it.work.canonicalId }.distinct().forEach { cloud.delete("manga/$it/reviews/$id") }
            store.setFeed(store.feed.value.filterNot { it.uid == id })
            // Posts written on another device that this one does not know yet.
            scope.launch {
                attempt("hide") { cloud.query("feed") { it.whereEqualTo("uid", id) }.forEach { cloud.delete(it.reference.path) } }
            }
        } else {
            dropPrivateCopy(id)
            if (isShared) entries.forEach { pushPost(id, it) }
            entries.filter { it.isReview() && !it.isKept }.distinctBy { it.work.canonicalId }.forEach { pushReview(id, it) }
        }
        store.lists.value.filter { it.isPublic }.forEach(::pushList)
    }

    /**
     * Deletes the account and everything it wrote, with the identity just confirmed. First it finds it all, so that
     * without a connection nothing is left half done. The diary stays on this device.
     */
    suspend fun deleteAccount() {
        val id = cloud.user.value?.uid ?: return
        // Goes on when the screen is left: half an account is worse than any of the two.
        scope.async { eraseAccount(id) }.await()
    }

    private suspend fun eraseAccount(id: String) {
        profilePush?.cancel()
        cloud.flush()
        suspend fun all(collection: String) = cloud.query(collection, Source.SERVER)
        suspend fun own(collection: String, field: String) =
            cloud.query(collection, Source.SERVER) { it.whereEqualTo(field, id) }

        val written = cloud.queryEverywhere("comments") { it.whereEqualTo("uid", id) } +
            cloud.queryEverywhere("inbox") { it.whereEqualTo("from", id) } +
            own("feed", "uid") + own("lists", "ownerUid") + own("groups", "ownerUid")
        val joined = cloud.query("groups", Source.SERVER) { it.whereArrayContains("memberIds", id) }
            .filter { it.getString("ownerUid") != id }
        val diary = all("diary/$id/logs")
        val following = all("users/$id/following")
        val followers = all("users/$id/followers")
        val personal = diary + following + followers + all("library/$id/entries") +
            all("users/$id/blocked") + all("users/$id/inbox") + all("users/$id/private")
        val reviews = (diary.mapNotNull { it.getString("canonicalId") } + store.diary.value.map { it.work.canonicalId })
            .distinct().map { "manga/$it/reviews/$id" }
        val handles = own("handles", "uid")
        val images = (diary.mapNotNull { it.getString("panelUrl") } + store.panels.value.mapNotNull { it.url }).distinct()

        preferences.deletingAccount.set(id)
        images.forEach { cloud.deleteImage(it) }
        joined.forEach { cloud.writeNow(it.reference.path, Groups.withoutMember(id), merge = true) }
        cloud.deleteNow(
            written.map { it.reference.path } + reviews +
                following.map { "users/${it.id}/followers/$id" } + followers.map { "users/${it.id}/following/$id" },
        )
        cloud.deleteNow(personal.map { it.reference.path } + "users/$id" + "activity/$id" + "avatars/$id" + coverPaths(id) + handles.map { it.reference.path })
        cloud.deleteUser()
        store.unlink()
        store.setFeed(store.feed.value.filterNot { it.uid == id })
        preferences.deletingAccount.set("")
    }

    // endregion

    // region Diary and reviews

    fun saveEntry(entry: DiaryEntry) {
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        val wasKept = store.diary.value.any { it.id == entry.id && it.hidden }
        store.saveEntry(updated)
        pushEntry(updated, wasKept)
    }

    fun deleteEntry(entry: DiaryEntry) {
        store.deleteEntry(entry.id)
        val id = uid ?: return
        if (entry.isKept) cloud.delete("users/$id/private/$LOG${entry.id}")
        withdraw(id, entry)
    }

    /** Out of the profile, of Community and of the reviews, where an earlier one takes its place. */
    private fun withdraw(uid: String, entry: DiaryEntry) {
        cloud.delete("diary/$uid/logs/${entry.id}")
        cloud.delete("feed/${entry.id}")
        store.setFeed(store.feed.value.filterNot { it.id == entry.id })
        val previous = visibleReview(entry.work)
        if (previous != null) pushReview(uid, previous) else cloud.delete("manga/${entry.work.canonicalId}/reviews/$uid")
    }

    private fun DiaryEntry.isReview() = rating > 0 || review.isNotBlank()

    /** Nobody else may see it, because of itself or of the whole diary. */
    private val DiaryEntry.isKept get() = hidden || store.profile.value.hidesDiary

    private fun visibleReview(work: WorkRef) =
        store.diary.value.firstOrNull { it.work.canonicalId == work.canonicalId && it.isReview() && !it.isKept }

    /** [wasKept] when the account has it among what only its author sees. */
    private fun pushEntry(entry: DiaryEntry, wasKept: Boolean) {
        val id = uid ?: return
        val data = entry.work.toMap() + mapOf(
            "title" to entry.work.title.take(300),
            "day" to entry.day,
            "rating" to entry.rating,
            "reread" to entry.reread,
            "review" to entry.review.take(4000),
            "spoiler" to entry.spoiler,
            "panelUrl" to entry.panelUrl,
            "updatedAt" to entry.updatedAt,
        )
        if (entry.isKept) {
            // The profile lives in the same place and has no such date.
            cloud.write("users/$id/private/$LOG${entry.id}", data + mapOf("hidden" to entry.hidden, "loggedAt" to entry.updatedAt))
            withdraw(id, entry)
            return
        }
        cloud.write("diary/$id/logs/${entry.id}", data)
        if (wasKept) cloud.delete("users/$id/private/$LOG${entry.id}")
        pushPost(id, entry)
        if (visibleReview(entry.work)?.id == entry.id) pushReview(id, entry)
    }

    private fun pushReview(uid: String, entry: DiaryEntry) {
        if (store.profile.value.isPrivate || entry.isKept) return
        cloud.write(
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
                "postId" to entry.id.takeIf { isShared },
            ),
        )
    }

    /** What other people wrote about a work. The reader's own review comes from the diary. */
    suspend fun reviews(canonicalId: String): List<WorkReview> = remembered("reviews/$canonicalId", 10 * MINUTE) {
        attempt("reviews") { loadReviews(canonicalId) }
    }.orEmpty().filter { it.uid != uid && !isBlocked(it.uid) }

    private suspend fun loadReviews(canonicalId: String) =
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
        }

    // endregion

    // region Comments

    /** Under a chapter, or under a post when [chapter] is [POST]. */
    private fun thread(id: String, chapter: String) = when {
        chapter == POST -> "feed/$id/comments"
        id.startsWith(GROUP) -> "groups/${id.removePrefix(GROUP)}/chapters/$chapter/comments"
        else -> "manga/$id/chapters/$chapter/comments"
    }

    /** Null when they could not be loaded and there is nothing on the device either. */
    suspend fun comments(canonicalId: String, chapter: String): List<ChapterComment>? {
        val remote = attempt("comments") {
            cloud.query(thread(canonicalId, chapter)) {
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
            val group = canonicalId.takeIf { it.startsWith(GROUP) }?.removePrefix(GROUP)
            if (group != null) announceTalk(group, chapter, comment.createdAt)
            val postId = group ?: canonicalId.takeIf { chapter == POST }.orEmpty()
            // What is said in a group may give away a chapter the other person has not reached.
            val text = if (group == null) comment.text else ""
            val type = if (group == null) "reply" else "groupreply"
            setOfNotNull(answering?.uid, owner).forEach { notify(it, type, comment.id, text, postId, work) }
        }
        return comment
    }

    private fun announceTalk(groupId: String, chapter: String, at: Long) {
        store.groups.value.firstOrNull { it.id == groupId }?.let {
            store.saveGroup(it.copy(talk = it.talk + (chapter to at), updatedAt = at))
        }
        cloud.write("groups/$groupId", mapOf("talk" to mapOf(chapter to at), "updatedAt" to at), merge = true)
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
    suspend fun refreshFeed(isForced: Boolean = true): Boolean {
        val now = System.currentTimeMillis()
        if (!isForced && isRecent(preferences.feedAt.get(), 5 * MINUTE)) return true
        // Between whole ones, only what is new: each post on the screen counts towards the daily allowance.
        val newest = store.feed.value.maxOfOrNull { it.entry.updatedAt }
            ?.takeIf { !isForced && isRecent(preferences.feedFullAt.get(), 6 * HOUR) }
        val posts = attempt("feed") {
            cloud.query("feed", Source.SERVER) {
                val latest = it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(FEED_PAGE)
                if (newest == null) latest else latest.whereGreaterThan("updatedAt", newest)
            }.mapNotNull { it.toPost() }
        } ?: return false
        // With a whole page of new ones there may be others in between.
        val isWhole = newest == null || posts.size >= FEED_PAGE
        val visible = posts.filterNot { isBlocked(it.uid) }
        store.setFeed(if (isWhole) visible else (visible + store.feed.value).distinctBy { it.id }.take(100))
        preferences.feedAt.set(now)
        if (isWhole) preferences.feedFullAt.set(now)
        return true
    }

    /** The posts before the last one on the screen. False when there are no more, null when it could not ask. */
    suspend fun olderFeed(): Boolean? {
        val shown = store.feed.value
        val last = shown.minOfOrNull { it.entry.updatedAt } ?: return false
        val posts = attempt("feed") {
            cloud.query("feed", Source.SERVER) {
                it.orderBy("updatedAt", Query.Direction.DESCENDING).whereLessThan("updatedAt", last).limit(FEED_PAGE)
            }.mapNotNull { it.toPost() }
        } ?: return null
        store.setFeed((shown + posts.filterNot { isBlocked(it.uid) }).distinctBy { it.id })
        return posts.size >= FEED_PAGE
    }

    suspend fun post(id: String): FeedPost? = cloud.read("feed/$id")?.toPost()?.takeUnless { isBlocked(it.uid) }

    /** Friends' entries with their likes. Those that are not in the community can only be read. */
    suspend fun friendsFeed(force: Boolean = false): List<FeedPost> {
        if (force) seen.remove(FRIENDS)
        refreshActivity(if (force) 0 else HOUR)
        return remembered(FRIENDS, 5 * MINUTE) { friendsWithLikes() }.orEmpty()
    }

    private suspend fun friendsWithLikes(): List<FeedPost> {
        return withLikes(store.activity.value.filterNot { isBlocked(it.uid) }.map { FeedPost(it.uid, it.name, it.entry) })
    }

    suspend fun postsOf(person: PublicProfile, name: String): List<FeedPost> =
        remembered("posts/${person.uid}", 5 * MINUTE) { withLikes(person.diary.map { FeedPost(person.uid, name, it) }) }
            .orEmpty()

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
        seen.remove("posts/${post.uid}")
        seen.remove(FRIENDS)
        if (liked) notify(post.uid, "like", post.id, "", post.id, post.entry.work)
        val updated = post.copy(likedBy = if (liked) post.likedBy + id else post.likedBy - id)
        store.setFeed(store.feed.value.map { if (it.id == post.id) updated else it })
        return updated
    }

    private fun pushPost(uid: String, entry: DiaryEntry) {
        if (!isShared || entry.isKept) return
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
        store.diary.value.forEach { if (this.isShared) pushPost(id, it) else cloud.delete("feed/${it.id}") }
        if (!isShared) store.setFeed(store.feed.value.filterNot { it.uid == id })
    }

    internal fun notify(to: String, type: String, about: String, text: String, postId: String, work: WorkRef?) {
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

    /** The ones already on the device are not asked for again. */
    suspend fun refreshNotices(maxAge: Long = 0): Boolean {
        val id = uid ?: return true
        if (seen[NOTICES]?.let { isRecent(it.at, maxAge) } == true) return true
        if (_isModerator.value) attempt("reports") { cloud.count("reports") }?.let { _pendingReports.value = it }
        val path = "users/$id/inbox"
        val known = attempt("notices") {
            cloud.query(path, Source.CACHE) { it.orderBy("createdAt", Query.Direction.DESCENDING).limit(NOTICES_SHOWN) }
        }.orEmpty()
        val latest = known.firstOrNull()?.getLong("createdAt") ?: 0
        val fresh = attempt("notices") {
            cloud.query(path, Source.SERVER) {
                it.orderBy("createdAt", Query.Direction.DESCENDING).whereGreaterThan("createdAt", latest).limit(NOTICES_SHOWN)
            }
        }
        _notices.value = (fresh.orEmpty() + known).distinctBy { it.id }.map { it.toNotice() }.filterNot { isBlocked(it.from) }
        if (fresh == null) return false
        seen[NOTICES] = Seen(Unit, System.currentTimeMillis())
        return true
    }

    private fun DocumentSnapshot.toNotice() = Notice(
        id = id,
        type = getString("type").orEmpty(),
        from = getString("from").orEmpty(),
        name = getString("name").orEmpty(),
        text = getString("text").orEmpty(),
        postId = getString("postId").orEmpty(),
        work = (get("work") as? Map<*, *>)?.toWorkRef(),
        createdAt = getLong("createdAt") ?: 0,
    )

    fun isBlocked(person: String) = store.blocked.value.any { it.uid == person }

    fun block(person: Friend) {
        val id = uid ?: return
        unfollow(person.uid)
        store.setBlocked(store.blocked.value + person)
        seen.clear()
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

    private fun report(author: String, path: String, text: String, reason: String) {
        val id = uid ?: return
        cloud.write(
            // The same person reporting the same thing twice is one report.
            "reports/${id}_${path.replace('/', '_').takeLast(200)}",
            mapOf(
                "from" to id,
                "author" to author,
                "path" to path.take(300),
                "text" to text.take(1000),
                "reason" to reason,
                "createdAt" to System.currentTimeMillis(),
            ),
        )
    }

    fun report(comment: ChapterComment, reason: String) =
        report(comment.uid, "${thread(comment.canonicalId, comment.chapter)}/${comment.id}", comment.text, reason)

    fun report(post: FeedPost, reason: String) =
        // What is not in the community was read in the diary of its author.
        report(post.uid, if (post.isOpen) "feed/${post.id}" else "users/${post.uid}", post.entry.review, reason)

    fun report(review: WorkReview, canonicalId: String, reason: String) =
        report(review.uid, "manga/$canonicalId/reviews/${review.uid}", review.text, reason)

    fun report(list: MokuList, reason: String) = report(list.ownerUid, "lists/${list.id}", list.title, reason)

    fun reportPerson(person: Friend, reason: String) = report(person.uid, "users/${person.uid}", person.name, reason)

    // endregion

    // region Moderation, refused by the server to anybody else

    /** What was reported, each with everybody's reports on it. Null when they could not be loaded. */
    suspend fun reports(): List<List<Report>>? = attempt("reports") {
        cloud.query("reports", Source.SERVER) { it.orderBy("createdAt", Query.Direction.DESCENDING).limit(100) }.map { doc ->
            Report(
                id = doc.id,
                path = doc.getString("path").orEmpty(),
                reason = doc.getString("reason").orEmpty(),
                createdAt = doc.getLong("createdAt") ?: 0,
            )
        }.also { _pendingReports.value = it.size }.groupBy { it.path }.values.toList()
    }

    /** Null when it is no longer there. */
    suspend fun reported(path: String): ReportedContent? = attempt("reported") {
        val doc = cloud.read(path) ?: return@attempt null
        ReportedContent(
            uid = doc.getString("uid") ?: doc.getString("ownerUid") ?: doc.id,
            name = (doc.getString("author") ?: doc.getString("ownerName") ?: doc.getString("name")).orEmpty(),
            text = listOf("text", "review", "title", "description", "bio").mapNotNull { doc.getString(it) }
                .filter { it.isNotBlank() }.joinToString("\n"),
        )
    }

    /** False when it did not reach the server: the report stays to try again. */
    suspend fun resolve(reports: List<Report>, removeContent: Boolean): Boolean = attempt("resolve") {
        if (removeContent) {
            // Of a profile only the photo and the covers are removed: for the rest the account is suspended.
            val reported = reports.first().path
            val path = reported.replace(Regex("^users/"), "avatars/")
            cloud.deleteNow(listOf(path) + if (path != reported) coverPaths(path.removePrefix("avatars/")) else emptyList())
            store.setFeed(store.feed.value.filterNot { path == "feed/${it.id}" })
        }
        cloud.deleteNow(reports.map { "reports/${it.id}" })
        _pendingReports.update { (it - reports.size).coerceAtLeast(0) }
        true
    } ?: false

    suspend fun suspended(): List<Friend>? = attempt("suspended") { cloud.query("banned").map { it.toFriend() } }

    suspend fun setSuspended(person: Friend, isSuspended: Boolean): Boolean = attempt("suspend") {
        val path = "banned/${person.uid}"
        if (isSuspended) {
            cloud.writeNow(path, mapOf("name" to person.name.take(60), "since" to System.currentTimeMillis(), "by" to uid))
        } else {
            cloud.deleteNow(listOf(path))
        }
        true
    } ?: false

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
                "isPublic" to (list.isPublic && !store.profile.value.isPrivate),
                "items" to list.items.map { it.toMap() },
                "updatedAt" to list.updatedAt,
            ),
        )
    }

    suspend fun publicLists(): List<MokuList> = remembered("lists", 10 * MINUTE) {
        attempt("lists") {
            cloud.query("lists") { it.whereEqualTo("isPublic", true).limit(40) }
                .mapNotNull { it.toMokuList() }
                .filter { it.ownerUid != uid && !isBlocked(it.ownerUid) && it.items.isNotEmpty() }
                .sortedByDescending { it.updatedAt }
        }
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
    suspend fun suggestions(): List<PublicProfile> = remembered("people", 30 * MINUTE) {
        attempt("people") {
            cloud.query("users") { it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(30) }.toPeople()
        }
    }.orEmpty().filter { person -> !person.profile.isPrivate && store.following.value.none { it.uid == person.uid } }

    private fun List<DocumentSnapshot>.toPeople() = distinctBy { it.id }
        .map { PublicProfile(it.id, it.toProfile()) }
        .filter { it.uid != uid && !isBlocked(it.uid) && (it.profile.name + it.profile.handle).isNotBlank() }

    suspend fun followers(): List<Friend>? {
        val id = uid ?: return emptyList()
        return attempt("followers") {
            cloud.query("users/$id/followers") { it.orderBy("since", Query.Direction.DESCENDING).limit(100) }
                .map { it.toFriend() }
        }
    }

    suspend fun profileOf(friendUid: String): PublicProfile? =
        remembered("profile/$friendUid", 5 * MINUTE) { loadProfile(friendUid) }

    private suspend fun loadProfile(friendUid: String): PublicProfile? = coroutineScope {
        val profile = cloud.read("users/$friendUid")?.toProfile() ?: return@coroutineScope null
        val followers = async { attempt("followers") { cloud.count("users/$friendUid/followers") } }
        if (profile.isPrivate) return@coroutineScope PublicProfile(friendUid, profile, followers = followers.await())
        val diary = async { attempt("diary") { diaryOf(friendUid, 40) }.orEmpty() }
        val lists = async {
            attempt("lists") {
                cloud.query("lists") { it.whereEqualTo("ownerUid", friendUid).whereEqualTo("isPublic", true) }
                    .mapNotNull { it.toMokuList() }
            }.orEmpty()
        }
        PublicProfile(friendUid, profile, diary.await(), lists.await(), followers.await())
    }

    fun follow(friend: Friend) {
        store.setFollowing(store.following.value + friend)
        uid?.let {
            val now = System.currentTimeMillis()
            cloud.write("users/$it/following/${friend.uid}", mapOf("name" to friend.name.take(60), "since" to now))
            cloud.write("users/${friend.uid}/followers/$it", mapOf("name" to authorName, "since" to now))
            notify(friend.uid, "follow", "", "", "", null)
        }
        seen.remove(FRIENDS)
        seen.remove("profile/${friend.uid}")
        scope.launch {
            val latest = attempt("activity") { diaryOf(friend.uid, 8) }.orEmpty()
            addActivity(latest.map { FriendActivity(friend.uid, friend.name, it) })
        }
    }

    fun unfollow(friendUid: String) {
        store.setFollowing(store.following.value.filterNot { it.uid == friendUid })
        seen.remove(FRIENDS)
        seen.remove("profile/$friendUid")
        uid?.let {
            cloud.delete("users/$it/following/$friendUid")
            cloud.delete("users/$friendUid/followers/$it")
        }
    }

    /** Once a day everything again; in between, only what is new. */
    suspend fun refreshActivity(maxAge: Long = HOUR) {
        if (uid == null || isRecent(preferences.activityAt.get(), maxAge)) return
        val now = System.currentTimeMillis()
        val since = preferences.activityAt.get().takeIf { isRecent(preferences.activityFullAt.get(), DAY) }
        val friends = store.following.value.take(30)
        val items = coroutineScope {
            friends.map { friend ->
                async {
                    attempt("activity") { diaryOf(friend.uid, 8, since) }?.map { FriendActivity(friend.uid, friend.name, it) }
                }
            }.awaitAll()
        }
        // Offline: what was already on the screen stays.
        if (friends.isNotEmpty() && items.all { it == null }) return
        if (since == null) store.setActivity(emptyList())
        addActivity(items.filterNotNull().flatten())
        preferences.activityAt.set(now)
        if (since == null) preferences.activityFullAt.set(now)
    }

    private fun addActivity(items: List<FriendActivity>) = store.setActivity(
        (items + store.activity.value).distinctBy { it.entry.id }
            .sortedWith(compareByDescending<FriendActivity> { it.entry.day }.thenByDescending { it.entry.updatedAt })
            .take(40),
    )

    /** The latest ones, or those written after [since]. Empty when their author made the profile private. */
    private suspend fun diaryOf(friendUid: String, limit: Long, since: Long? = null): List<DiaryEntry> = try {
        cloud.query("diary/$friendUid/logs") {
            if (since == null) {
                it.orderBy("day", Query.Direction.DESCENDING).limit(limit)
            } else {
                it.orderBy("updatedAt", Query.Direction.DESCENDING).whereGreaterThan("updatedAt", since - HOUR / 4).limit(limit)
            }
        }.mapNotNull { it.toDiaryEntry() }
    } catch (e: FirebaseFirestoreException) {
        if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
        store.setActivity(store.activity.value.filterNot { it.uid == friendUid })
        emptyList()
    }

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

    /** Without where or with what it was taken: only the pixels are kept. */
    suspend fun setAvatar(bitmap: Bitmap) = withContext(Dispatchers.IO) {
        saveAvatar(bitmap.toJpeg(MAX_AVATAR))
    }

    /** The account refuses a larger one, so when a lower quality is not enough it is made smaller. */
    private fun Bitmap.toJpeg(most: Int): ByteArray = listOf(88, 75, 60, 40).firstNotNullOfOrNull { quality ->
        ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            .takeIf { it.size <= most || width < 64 || height < 64 }
    } ?: scale(width * 7 / 10, height * 7 / 10).toJpeg(most)

    fun removeAvatar() = saveAvatar(null)

    private fun saveAvatar(image: ByteArray?) {
        store.setAvatar(image, System.currentTimeMillis())
        uid?.let { pushAvatar(it, image) }
        saveProfile { it }
    }

    private fun pushAvatar(id: String, image: ByteArray?) {
        if (image == null) {
            cloud.delete("avatars/$id")
        } else {
            cloud.write("avatars/$id", mapOf("image" to Blob.fromBytes(image), "updatedAt" to store.profile.value.avatarAt))
        }
    }

    /** The last change wins, on this device or on another. */
    private suspend fun syncAvatar(id: String, remote: MokuProfile?, isFirstTime: Boolean, isFull: Boolean) {
        val local = store.profile.value
        val there = remote?.avatarAt ?: 0
        val file = local.avatarPath?.let(::File)?.takeIf { it.exists() }
        when {
            there > local.avatarAt || (isFirstTime && there > 0) -> {
                val image = cloud.read("avatars/$id")?.getBlob("image")?.toBytes()
                // Without one in the account, the one that was chosen before signing in is not lost.
                if (image == null && isFirstTime && file != null) saveAvatar(file.readBytes()) else store.setAvatar(image, there)
            }
            local.avatarAt > there -> pushAvatar(id, file?.readBytes())
            file != null -> confirmImage("avatars/$id", "avatar-$there") { pushAvatar(id, file.readBytes()) }
            isFull && there > 0 -> cloud.read("avatars/$id")?.getBlob("image")?.let { store.setAvatar(it.toBytes(), there) }
        }
    }

    /**
     * Sends again an image that never reached the account. One that was there and is not was removed by a moderator:
     * nobody else sees it, but whoever chose it does not lose it.
     */
    private suspend fun confirmImage(path: String, name: String, send: () -> Unit) {
        val confirmed = preferences.confirmedImages.get()
        if (name in confirmed) return
        val there = cloud.read(path)
        when {
            there == null -> send()
            !there.metadata.hasPendingWrites() -> preferences.confirmedImages.set(confirmed + name)
        }
    }

    /** An image of one's own as the cover of a favourite. */
    suspend fun setFavoriteCover(canonicalId: String, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val favorites = store.profile.value.favorites
        val replaced = favorites.firstOrNull { it.canonicalId == canonicalId }?.customCover
        val choice = CoverChoice.next(favorites.map { it.customCover }, replaced, System.currentTimeMillis())
        store.coverFile(choice).writeBytes(bitmap.toJpeg(MAX_COVER))
        uid?.let { pushCover(it, choice) }
        setFavoriteCover(canonicalId, choice)
    }

    /** [choice] is the address of an official cover, or null for the one of the work. */
    fun setFavoriteCover(canonicalId: String, choice: String?) = saveProfile { profile ->
        profile.copy(
            favorites = profile.favorites.map { if (it.canonicalId == canonicalId) it.copy(customCover = choice) else it },
        )
    }

    private fun pushCover(id: String, choice: String) {
        val file = store.coverFile(choice).takeIf { it.length() > 0 } ?: return
        cloud.write(
            "covers/$id/images/${CoverChoice.place(choice)}",
            mapOf("image" to Blob.fromBytes(file.forAccount() ?: return), "at" to CoverChoice.date(choice)),
        )
    }

    /** The banner is kept whole on the device, and the account gets a lighter copy. */
    private fun File.forAccount(): ByteArray? {
        if (length() <= MAX_COVER) return readBytes()
        val bitmap = BitmapFactory.decodeFile(path) ?: return null
        val width = minOf(bitmap.width, BANNER_WIDTH)
        return bitmap.scale(width, (bitmap.height * width / bitmap.width).coerceAtLeast(1)).toJpeg(MAX_COVER)
    }

    private fun freeSlots(id: String, before: List<WorkRef>, after: List<WorkRef>) {
        val used = after.mapNotNull { CoverChoice.slot(it.customCover) }
        (before.mapNotNull { CoverChoice.slot(it.customCover) } - used.toSet()).distinct()
            .forEach { cloud.delete("covers/$id/images/$it") }
    }

    private fun coverPaths(id: String) = (0 until CoverChoice.SLOTS).map { "covers/$id/images/$it" } + bannerPlace(id)

    private fun bannerPlace(id: String) = "covers/$id/images/banner"

    /** Sends the images the account does not have. Those that came from another device arrive when they are shown. */
    private suspend fun syncCovers(id: String, remote: MokuProfile?) {
        val there = remote?.favorites.orEmpty()
        val known = there.map { it.customCover }
        store.pruneCovers()
        freeSlots(id, there, store.profile.value.favorites)
        store.profile.value.favorites.forEach { work ->
            val choice = work.customCover ?: return@forEach
            val slot = CoverChoice.slot(choice) ?: return@forEach
            if (choice !in known) {
                pushCover(id, choice)
            } else if (store.coverFile(choice).length() > 0) {
                confirmImage("covers/$id/images/$slot", choice) { pushCover(id, choice) }
            }
        }
    }

    /** The image is copied, so that deleting the panel does not take the banner with it. */
    fun setBanner(panel: PanelCrop?) {
        scope.launch {
            val now = System.currentTimeMillis()
            if (panel == null) {
                saveProfile { it.copy(bannerAt = -now, bannerPath = null, bannerUrl = null) }
                uid?.let { cloud.delete(bannerPlace(it)) }
            } else {
                attempt("banner") {
                    val choice = CoverChoice.banner(now)!!
                    File(panel.path).copyTo(store.coverFile(choice), overwrite = true)
                    saveProfile { it.copy(bannerAt = now, bannerPath = panel.path, bannerUrl = panel.url) }
                    uid?.let { pushCover(it, choice) }
                }
            }
            store.pruneCovers()
        }
    }

    /** Until 1.9.0 the banner was the file of the panel itself. */
    private fun adoptBanner() {
        val profile = store.profile.value
        val file = profile.bannerPath?.let(::File)?.takeIf { profile.bannerAt == 0L && it.length() > 0 } ?: return
        val now = System.currentTimeMillis()
        file.copyTo(store.coverFile(CoverChoice.banner(now)!!), overwrite = true)
        store.receiveProfile { it.copy(bannerAt = now) }
    }

    private suspend fun syncBanner(id: String, remote: MokuProfile?) {
        val at = store.profile.value.bannerAt
        val isKnown = remote?.bannerAt == at
        val choice = CoverChoice.banner(at)
        when {
            choice == null -> if (at != 0L && !isKnown) cloud.delete(bannerPlace(id))
            store.coverFile(choice).length() == 0L -> Unit
            isKnown -> confirmImage(bannerPlace(id), choice) { pushCover(id, choice) }
            else -> pushCover(id, choice)
        }
        // A banner from an older version is not in the profile that the account has.
        if (at != 0L && !isKnown) pushProfile()
    }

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

    internal fun WorkRef.toMap() = mapOf(
        "canonicalId" to canonicalId,
        "title" to title.take(300),
        "coverUrl" to publicCover(coverUrl),
        // As text: the ids of the sources do not fit in a console number.
        "source" to source.toString(),
        "url" to url,
    )

    internal fun Map<*, *>.toWorkRef(): WorkRef? {
        return WorkRef(
            canonicalId = this["canonicalId"] as? String ?: return null,
            title = this["title"] as? String ?: return null,
            coverUrl = this["coverUrl"] as? String,
            source = (this["source"] as? String)?.toLongOrNull() ?: 0,
            url = this["url"] as? String ?: "",
        )
    }

    private fun DocumentSnapshot.toFriend() = Friend(id, getString("name").orEmpty())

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
            hidden = getBoolean("hidden") ?: false,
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
        favorites = (get("favorites") as? List<*>).orEmpty().mapNotNull { item ->
            val work = item as? Map<*, *> ?: return@mapNotNull null
            work.toWorkRef()?.copy(customCover = CoverChoice.valid(work["customCover"] as? String))
        },
        reading = (get("reading") as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toWorkRef() },
        genres = (get("genres") as? List<*>)?.filterIsInstance<String>(),
        bannerUrl = getString("bannerUrl"),
        bannerAt = getLong("bannerAt") ?: 0,
        avatarAt = getLong("avatarAt") ?: 0,
        languages = (get("languages") as? List<*>).orEmpty().filterIsInstance<String>(),
        streak = getLong("streak")?.toInt() ?: 0,
        bestStreak = getLong("bestStreak")?.toInt() ?: 0,
        chaptersRead = getLong("chaptersRead")?.toInt() ?: 0,
        isPrivate = getBoolean("isPrivate") ?: false,
        hidesFavorites = getBoolean("hidesFavorites") ?: false,
        hidesDiary = getBoolean("hidesDiary") ?: false,
        updatedAt = getLong("updatedAt") ?: 0,
    )

    companion object {
        /** Stands for a chapter in the comments of a post. */
        const val POST = "post"

        /** What fits in a profile. The rules of the server have the same limits. */
        const val SHARED_READING = 6
        const val SHARED_GENRES = 6

        /** Before the id of a group, where the id of a work goes. */
        const val GROUP = "group:"

        /** What can be told apart in a report. */
        val REPORT_REASONS = listOf("abuse", "sexual", "spam", "spoiler", "rights", "other")

        const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR
        private const val WEEK = 7 * DAY

        /** The rules accept a little more. */
        private const val MAX_AVATAR = 30_000
        private const val MAX_COVER = 60_000
        private const val BANNER_WIDTH = 900
        private const val FEED_PAGE = 30L
        private const val NOTICES_SHOWN = 60L
        private const val FRIENDS = "friends"
        private const val NOTICES = "notices"

        /** All that is known of a private profile. */
        private val PRIVATE_FIELDS = setOf("name", "nameKey", "handle", "avatarAt", "updatedAt", "isPrivate")

        /** Before the id of an entry that only its author sees. */
        private const val LOG = "log_"

        /** The larger number is right except when chapters were taken out on purpose, here or on another device. */
        fun mergedCount(local: Int, remote: Int?, isFirstTime: Boolean, remoteWins: Boolean, wasLowered: Boolean) = when {
            remote == null -> local
            isFirstTime -> maxOf(local, remote)
            wasLowered -> local
            remoteWins -> remote
            else -> maxOf(local, remote)
        }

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
