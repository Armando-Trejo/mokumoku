package app.mokumoku.data

import app.mokumoku.core.StartGuard
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga

/** Reading the same work with a few people: how far each one is, and what they say about each chapter. */
class Groups(
    private val store: MokuStore,
    private val cloud: Cloud,
    private val social: SocialRepository,
    private val canonical: CanonicalResolver,
    private val getManga: GetManga,
    private val getChapters: GetChaptersByMangaId,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private var refreshedAt = 0L
    private var refreshedFor: String? = null
    private var push: Job? = null

    val all: StateFlow<List<ReadingGroup>> = store.groups

    val me get() = social.uid

    fun mine(group: ReadingGroup): GroupMember = group.members[social.uid] ?: GroupMember()

    fun isOwner(group: ReadingGroup) = group.ownerUid == social.uid

    /** False when it could not ask; what is on the device stays. */
    suspend fun refresh(isForced: Boolean = false): Boolean {
        val id = social.uid ?: return true
        val now = System.currentTimeMillis()
        if (!isForced && refreshedFor == id && now - refreshedAt < REFRESH_EVERY) return true
        val remote = guarded("groups") {
            cloud.query("groups") { it.whereArrayContains("memberIds", id).limit(MAX_GROUPS.toLong()) }
        }?.mapNotNull { it.toGroup() } ?: return false
        val before = store.groups.value.associateBy { it.id }
        val merged = remote.map { group ->
            val known = maxOf(before[group.id]?.members?.get(id)?.chapter ?: NOT_STARTED, readOnDevice(group.work))
            group.moved(id, known)
        }
        store.setGroups(merged)
        merged.filter { group -> remote.first { it.id == group.id }.members[id]?.chapter != group.members[id]?.chapter }
            .forEach { pushProgress(it) }
        refreshedAt = now
        refreshedFor = id
        return true
    }

    /** Null without an account, without a connection or with too many groups. */
    suspend fun create(work: WorkRef, name: String): ReadingGroup? {
        val id = social.uid ?: return null
        val group = ReadingGroup(
            name = name.trim().ifEmpty { work.title }.take(60),
            work = work,
            ownerUid = id,
            members = mapOf(id to GroupMember(social.authorName, readOnDevice(work), System.currentTimeMillis())),
        )
        guarded("create group") {
            cloud.writeNow(
                "groups/${group.id}",
                mapOf(
                    "name" to group.name,
                    "work" to with(social) { work.toMap() },
                    "ownerUid" to id,
                    "memberIds" to listOf(id),
                    "members" to mapOf(id to group.members.getValue(id).toMap()),
                    "createdAt" to group.createdAt,
                    "updatedAt" to group.updatedAt,
                ),
            )
        } ?: return null
        store.saveGroup(group)
        return group
    }

    sealed interface Invitation {
        data class Found(val group: ReadingGroup, val isMember: Boolean) : Invitation
        data object Gone : Invitation
        data object Offline : Invitation
    }

    suspend fun look(id: String): Invitation {
        val me = social.uid ?: return Invitation.Offline
        return try {
            val group = cloud.read("groups/$id")?.toGroup() ?: return Invitation.Gone
            Invitation.Found(group, isMember = me in group.members)
        } catch (e: TimeoutCancellationException) {
            Invitation.Offline
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Cloud: invitation" }
            Invitation.Offline
        }
    }

    enum class Joined { Yes, Refused, Offline }

    suspend fun join(group: ReadingGroup): Joined {
        val id = social.uid ?: return Joined.Offline
        val now = System.currentTimeMillis()
        val place = GroupMember(social.authorName, readOnDevice(group.work), now)
        return try {
            cloud.writeNow(
                "groups/${group.id}",
                mapOf(
                    "memberIds" to FieldValue.arrayUnion(id),
                    "members" to mapOf(id to place.toMap()),
                    "updatedAt" to now,
                ),
                merge = true,
            )
            store.saveGroup(group.copy(members = group.members + (id to place), updatedAt = now))
            Joined.Yes
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) Joined.Refused else Joined.Offline
        } catch (_: TimeoutCancellationException) {
            Joined.Offline
        }
    }

    /** For the owner this closes the group for everybody. */
    fun leave(group: ReadingGroup) {
        val id = social.uid ?: return
        store.deleteGroup(group.id)
        if (group.ownerUid == id) {
            cloud.delete("groups/${group.id}")
        } else {
            cloud.write("groups/${group.id}", withoutMember(id), merge = true)
        }
    }

    fun rename(group: ReadingGroup, name: String) {
        val now = System.currentTimeMillis()
        val chosen = name.trim().take(60).ifEmpty { return }
        store.saveGroup(group.copy(name = chosen, updatedAt = now))
        cloud.write("groups/${group.id}", mapOf("name" to chosen, "updatedAt" to now), merge = true)
    }

    /** They cannot come back with the same invitation. */
    fun remove(group: ReadingGroup, member: String) {
        store.saveGroup(group.copy(members = group.members - member))
        cloud.write("groups/${group.id}", withoutMember(member) + ("removed" to FieldValue.arrayUnion(member)), merge = true)
    }

    fun invite(group: ReadingGroup, friend: Friend) =
        social.notify(friend.uid, "group", group.id, group.name, group.id, group.work)

    /** A chapter was finished in the reader. Never goes back: reading something again is not losing progress. */
    fun registerChapter(manga: Manga, number: Float) {
        val uid = social.uid
        if (uid == null || number < 0) return
        // 10.7 kept with few digits comes out a little lower, and the chapter just read would stay closed.
        val chapter = chapterLabel(number.toDouble()).toDouble()
        scope.launch {
            // After signing in on another phone, the groups may not have been asked for yet.
            if (refreshedFor != uid) refresh()
            if (store.groups.value.isEmpty()) return@launch
            val id = canonical.resolve(manga)
            store.groups.value.filter { it.work.canonicalId == id || it.work.isSame(manga) }
                .forEach { advance(it, chapter) }
        }
    }

    /** Also for who read it on paper or in another app. */
    fun advance(group: ReadingGroup, chapter: Double) {
        val id = social.uid ?: return
        val moved = group.moved(id, chapter)
        if (moved == group) return
        store.saveGroup(moved)
        // Several chapters in a row are one write. If the app closes before, the next refresh sends it.
        push?.cancel()
        push = scope.launch {
            delay(PUSH_AFTER)
            store.groups.value.filter { mine(it).at > pushedAt }.forEach(::pushProgress)
            pushedAt = System.currentTimeMillis()
        }
    }

    private var pushedAt = System.currentTimeMillis()

    private fun pushProgress(group: ReadingGroup) {
        val id = social.uid ?: return
        cloud.write(
            "groups/${group.id}",
            mapOf(
                "members" to mapOf(id to mine(group).copy(name = social.authorName).toMap()),
                "updatedAt" to System.currentTimeMillis(),
            ),
            merge = true,
        )
    }

    /** Every chapter known on this device, or those people in the group have reached. */
    suspend fun chapters(group: ReadingGroup): List<Double> {
        val local = localWork(group.work)?.let { getChapters.await(it.id) }.orEmpty()
            .map { it.chapterNumber }.filter { it >= 0 }
        return knownChapters(group, local)
    }

    private suspend fun readOnDevice(work: WorkRef): Double =
        localWork(work)?.let { getChapters.await(it.id) }.orEmpty()
            .filter { it.read }.maxOfOrNull { it.chapterNumber }?.coerceAtLeast(NOT_STARTED) ?: NOT_STARTED

    private suspend fun localWork(work: WorkRef) = if (work.url.isEmpty()) null else getManga.await(work.url, work.source)

    private fun WorkRef.isSame(manga: Manga) = url.isNotEmpty() && url == manga.url && source == manga.source

    private fun GroupMember.toMap() = mapOf("name" to name.take(60), "chapter" to chapter, "at" to at)

    private fun DocumentSnapshot.toGroup(): ReadingGroup? {
        val work = with(social) { (get("work") as? Map<*, *>)?.toWorkRef() } ?: return null
        val members = (get("members") as? Map<*, *>).orEmpty().entries.mapNotNull { (uid, value) ->
            val member = value as? Map<*, *> ?: return@mapNotNull null
            uid.toString() to GroupMember(
                name = member["name"] as? String ?: "",
                chapter = (member["chapter"] as? Number)?.toDouble() ?: NOT_STARTED,
                at = (member["at"] as? Number)?.toLong() ?: 0,
            )
        }
        return ReadingGroup(
            id = id,
            name = getString("name") ?: work.title,
            work = work,
            ownerUid = getString("ownerUid") ?: return null,
            members = members.toMap(),
            talk = (get("talk") as? Map<*, *>).orEmpty().entries
                .mapNotNull { (chapter, at) -> (at as? Number)?.let { chapter.toString() to it.toLong() } }.toMap(),
            createdAt = getLong("createdAt") ?: 0,
            updatedAt = getLong("updatedAt") ?: 0,
        )
    }

    private suspend fun <T> guarded(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (_: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Cloud: $what" }
        null
    }

    companion object {
        const val NOT_STARTED = GroupMember.NOT_STARTED
        const val MAX_MEMBERS = 20
        private const val MAX_GROUPS = 20
        private const val REFRESH_EVERY = 10 * 60_000L
        private const val PUSH_AFTER = 60_000L
        private const val INVITE_PAGE = "https://armando-trejo.github.io/mokumoku/g/#"

        /** After the #, so the code never reaches the server of the page. */
        fun link(group: ReadingGroup) = INVITE_PAGE + group.id

        private val code = Regex("(?<![0-9a-z])[0-9a-f]{20}(?![0-9a-z])")

        /** From a link, a message with a link inside or the code alone. */
        fun codeIn(text: String): String? = code.find(text.lowercase())?.value

        fun withoutMember(uid: String): Map<String, Any> = mapOf(
            "memberIds" to FieldValue.arrayRemove(uid),
            "members" to mapOf(uid to FieldValue.delete()),
            "updatedAt" to System.currentTimeMillis(),
        )

        fun ReadingGroup.moved(uid: String, chapter: Double): ReadingGroup {
            val current = members[uid] ?: GroupMember()
            if (chapter <= current.chapter) return this
            return copy(members = members + (uid to current.copy(chapter = chapter, at = System.currentTimeMillis())))
        }

        /** Without a list of chapters it goes one by one up to the furthest reader, and one more. */
        fun knownChapters(group: ReadingGroup, local: List<Double>): List<Double> {
            val talked = group.talk.keys.mapNotNull { it.toDoubleOrNull() }
            val reached = group.members.values.map { it.chapter }.filter { it >= 0 }
            val base = local.ifEmpty { (1..((talked + reached).maxOrNull()?.toInt() ?: 0) + 1).map { it.toDouble() } }
            return (base + talked + reached).distinct().sorted()
        }

        /**
         * What is worth showing first: where people have talked, the last chapter read and the next one.
         * The rest opens on demand.
         */
        fun highlighted(group: ReadingGroup, chapters: List<Double>, reached: Double): List<Double> {
            val next = chapters.firstOrNull { it > reached }
            val last = chapters.lastOrNull { it <= reached }
            return chapters.filter { chapterLabel(it) in group.talk || it == next || it == last }
        }
    }
}
