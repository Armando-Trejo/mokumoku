package app.mokumoku.data

import android.app.Application
import app.mokumoku.core.StartGuard
import app.mokumoku.source.Loan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Everything personal lives here first. The cloud is a copy, never a requirement. */
class MokuStore(context: Application, private val json: Json) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val folder = File(context.filesDir, "moku").apply { mkdirs() }
    val panelFolder = File(folder, "panels").apply { mkdirs() }
    private val avatarFolder = File(folder, "avatar").apply { mkdirs() }
    private val coverFolder = File(folder, "covers").apply { mkdirs() }

    private val _profile = persisted("profile", MokuProfile.serializer(), MokuProfile())
    private val _diary = persisted("diary", ListSerializer(DiaryEntry.serializer()), emptyList())
    private val _panels = persisted("panels", ListSerializer(PanelCrop.serializer()), emptyList())
    private val _lists = persisted("lists", ListSerializer(MokuList.serializer()), emptyList())
    private val _comments = persisted("comments", ListSerializer(ChapterComment.serializer()), emptyList())
    private val _following = persisted("following", ListSerializer(Friend.serializer()), emptyList())
    private val _activity = persisted("activity", ListSerializer(FriendActivity.serializer()), emptyList())
    private val _blocked = persisted("blocked", ListSerializer(Friend.serializer()), emptyList())
    private val _feed = persisted("feed", ListSerializer(FeedPost.serializer()), emptyList())
    private val _groups = persisted("groups", ListSerializer(ReadingGroup.serializer()), emptyList())
    private val _canonical =
        persisted("canonical", MapSerializer(String.serializer(), String.serializer()), emptyMap())
    private val _pushedLibrary =
        persisted("library-pushed", MapSerializer(String.serializer(), String.serializer()), emptyMap())
    private val _loans = persisted("lenders", MapSerializer(String.serializer(), Loan.serializer()), emptyMap())
    private val languagesByWork =
        persisted("chapter-languages", MapSerializer(String.serializer(), String.serializer()), emptyMap())

    /** The works that are here only in English (false), and those that the reader asked to read so (true). */
    private val english =
        persisted("english-works", MapSerializer(String.serializer(), Boolean.serializer()), emptyMap())
    val englishWorks = english.asStateFlow()

    /** Which sources complete the chapters of each work, by its source and address. */
    val loans: StateFlow<Map<String, Loan>> = _loans.asStateFlow()

    val profile: StateFlow<MokuProfile> = _profile.asStateFlow()
    val diary: StateFlow<List<DiaryEntry>> = _diary.asStateFlow()
    val panels: StateFlow<List<PanelCrop>> = _panels.asStateFlow()
    val lists: StateFlow<List<MokuList>> = _lists.asStateFlow()
    val comments: StateFlow<List<ChapterComment>> = _comments.asStateFlow()
    val following: StateFlow<List<Friend>> = _following.asStateFlow()
    val activity: StateFlow<List<FriendActivity>> = _activity.asStateFlow()
    val blocked: StateFlow<List<Friend>> = _blocked.asStateFlow()

    /** The last community feed seen, so it is there without a connection. */
    val feed: StateFlow<List<FeedPost>> = _feed.asStateFlow()
    val groups: StateFlow<List<ReadingGroup>> = _groups.asStateFlow()
    val canonical: StateFlow<Map<String, String>> = _canonical.asStateFlow()
    val pushedLibrary: StateFlow<Map<String, String>> = _pushedLibrary.asStateFlow()

    fun updateProfile(block: (MokuProfile) -> MokuProfile) =
        _profile.update { block(it).copy(updatedAt = System.currentTimeMillis()) }

    /** What came from the account keeps its own date, so the next change can be told from it. */
    fun receiveProfile(block: (MokuProfile) -> MokuProfile) = _profile.update(block)

    /** A new name each time, so that the previous photo is not shown from memory. */
    fun setAvatar(image: ByteArray?, at: Long) {
        val file = image?.let { File(avatarFolder, "$at.jpg").apply { writeBytes(it) } }
        _profile.update { it.copy(avatarPath = file?.path, avatarAt = at) }
        avatarFolder.listFiles().orEmpty().filter { it != file }.forEach { it.delete() }
    }

    /** Where the image of [choice] is, or will be. */
    fun coverFile(choice: String) = File(coverFolder, "$choice.jpg")

    /** Images of favourites that are no longer there, or that changed. A recent one may be about to be used. */
    fun pruneCovers() {
        val profile = _profile.value
        val used = (profile.favorites.map { it.customCover } + CoverChoice.banner(profile.bannerAt))
            .mapNotNull { choice -> choice?.let { coverFile(it).name } }
        val limit = System.currentTimeMillis() - 10 * 60_000L
        coverFolder.listFiles().orEmpty().filter { it.name !in used && it.lastModified() < limit }.forEach { it.delete() }
    }

    fun saveEntry(entry: DiaryEntry) = _diary.update { list ->
        (list.filterNot { it.id == entry.id } + entry).newestFirst()
    }

    fun deleteEntry(id: String) = _diary.update { list -> list.filterNot { it.id == id } }

    fun savePanel(panel: PanelCrop) = _panels.update { list ->
        (list.filterNot { it.id == panel.id } + panel).sortedByDescending { it.createdAt }
    }

    fun deletePanel(panel: PanelCrop) {
        File(panel.path).delete()
        _panels.update { list -> list.filterNot { it.id == panel.id } }
        // The banner has its own copy of the image.
        _profile.update { if (it.bannerPath == panel.path) it.copy(bannerPath = null) else it }
    }

    fun saveList(list: MokuList) = _lists.update { all ->
        (all.filterNot { it.id == list.id } + list).sortedByDescending { it.updatedAt }
    }

    fun deleteList(id: String) = _lists.update { all -> all.filterNot { it.id == id } }

    fun setGroups(groups: List<ReadingGroup>) {
        _groups.value = groups.sortedByDescending { it.updatedAt }
    }

    fun saveGroup(group: ReadingGroup) = _groups.update { all ->
        (all.filterNot { it.id == group.id } + group).sortedByDescending { it.updatedAt }
    }

    fun deleteGroup(id: String) = _groups.update { all -> all.filterNot { it.id == id } }

    fun saveComment(comment: ChapterComment) = _comments.update { all ->
        all.filterNot { it.id == comment.id } + comment
    }

    fun deleteComment(id: String) = _comments.update { all -> all.filterNot { it.id == id } }

    fun setFollowing(friends: List<Friend>) {
        _following.value = friends.distinctBy { it.uid }
        _activity.update { all -> all.filter { item -> friends.any { it.uid == item.uid } } }
    }

    fun setActivity(items: List<FriendActivity>) {
        _activity.value = items
    }

    fun setBlocked(people: List<Friend>) {
        _blocked.value = people.distinctBy { it.uid }
    }

    fun setFeed(posts: List<FeedPost>) {
        _feed.value = posts
    }

    fun rememberCanonical(key: String, id: String) = _canonical.update { it + (key to id) }

    fun setLoan(key: String, loan: Loan) = _loans.update { all ->
        // That a work needs nobody is only worth knowing for some days.
        val old = System.currentTimeMillis() - 15 * 86_400_000L
        all.filterValues { it.lenders.isNotEmpty() || it.lookedAt > old } + (key to loan)
    }

    fun isReadInEnglish(mangaId: Long) = english.value[mangaId.toString()] == true

    fun readInEnglish(mangaId: Long) = english.update { it + (mangaId.toString() to true) }

    /** What the source turned out to have: with nothing but English the page of the work offers it. */
    fun noteEnglish(mangaId: Long, isOnlyEnglish: Boolean) = english.update {
        val work = mangaId.toString()
        when {
            it[work] == true -> it
            isOnlyEnglish -> it + (work to false)
            else -> it - work
        }
    }

    /** Remembers with which languages the chapters of a work were listed; true when they changed since. */
    fun chapterLanguagesChanged(mangaId: Long, signature: String): Boolean {
        val previous = languagesByWork.value[mangaId.toString()]
        if (previous != signature) languagesByWork.update { it + (mangaId.toString() to signature) }
        return previous != null && previous != signature
    }

    /** They could not be listed: next time it is tried again. */
    fun chapterLanguagesPending(mangaId: Long) = languagesByWork.update { it + (mangaId.toString() to "") }

    fun setPushedLibrary(value: Map<String, String>) {
        _pushedLibrary.value = value
    }

    /** Merges what came from the cloud. The most recent version of each item wins. */
    fun merge(diary: List<DiaryEntry>, lists: List<MokuList>, following: List<Friend>) {
        _diary.update { local ->
            (local + diary).groupBy { it.id }.map { (_, versions) -> versions.maxBy { it.updatedAt } }.newestFirst()
        }
        _lists.update { local ->
            (local + lists).groupBy { it.id }.map { (_, versions) -> versions.maxBy { it.updatedAt } }
                .sortedByDescending { it.updatedAt }
        }
        _following.update { local -> (local + following).distinctBy { it.uid } }
    }

    /** Another account signed in on this device: its data must not mix with the previous one's. */
    fun resetFor(uid: String) {
        _panels.value.forEach { File(it.path).delete() }
        avatarFolder.listFiles().orEmpty().forEach { it.delete() }
        coverFolder.listFiles().orEmpty().forEach { it.delete() }
        _panels.value = emptyList()
        _diary.value = emptyList()
        _lists.value = emptyList()
        _comments.value = emptyList()
        _groups.value = emptyList()
        _following.value = emptyList()
        _activity.value = emptyList()
        _blocked.value = emptyList()
        _pushedLibrary.value = emptyMap()
        _profile.value = MokuProfile(ownerUid = uid)
    }

    /** The account no longer exists. What was read and written stays on this device, without an owner. */
    fun unlink() {
        _following.value = emptyList()
        _activity.value = emptyList()
        _blocked.value = emptyList()
        _comments.value = emptyList()
        _groups.value = emptyList()
        _pushedLibrary.value = emptyMap()
        _panels.update { all -> all.map { it.copy(url = null) } }
        _diary.update { all -> all.map { it.copy(panelUrl = null) } }
        _lists.update { all -> all.map { it.copy(ownerUid = "") } }
        _profile.update {
            it.copy(ownerUid = null, handle = "", bannerUrl = null, isPrivate = false, hidesFavorites = false, hidesDiary = false)
        }
    }

    fun registerReadingDay(today: Long = LocalDate.now().toEpochDay()) = _profile.update { current ->
        val streak = nextStreak(current.streak, current.lastReadDay, today)
        current.copy(
            streak = streak,
            bestStreak = maxOf(current.bestStreak, streak),
            chaptersRead = current.chaptersRead + 1,
            lastReadDay = today,
            updatedAt = System.currentTimeMillis(),
        )
    }

    /** Takes [count] chapters out of the number read, or all of them. The days of the streak stay. */
    fun forgetChapters(count: Int?) = _profile.update { current ->
        current.copy(
            chaptersRead = if (count == null) 0 else (current.chaptersRead - count).coerceAtLeast(0),
            updatedAt = System.currentTimeMillis(),
        )
    }

    /** Counts what is in the reading history and was not read here, such as a restored backup. */
    fun catchUp(chapters: List<ReadChapter>, today: Long = LocalDate.now().toEpochDay()) = _profile.update { current ->
        caughtUp(current, chapters, today)
    }

    private fun List<DiaryEntry>.newestFirst() =
        sortedWith(compareByDescending<DiaryEntry> { it.day }.thenByDescending { it.updatedAt })

    @OptIn(FlowPreview::class)
    private fun <T> persisted(name: String, serializer: KSerializer<T>, default: T): MutableStateFlow<T> {
        val file = File(folder, "$name.json")
        val initial = try {
            if (file.exists()) json.decodeFromString(serializer, file.readText()) else default
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Could not read $name, a copy is kept" }
            runCatching { file.copyTo(File(folder, "$name.broken.json"), overwrite = true) }
            default
        }
        return MutableStateFlow(initial).also { flow ->
            flow.drop(1).debounce(250).onEach { value ->
                // Written aside and renamed, so a sudden stop never leaves half a file.
                // Without space left it stays in memory, and the next change tries again.
                try {
                    val temporary = File(folder, "$name.tmp")
                    temporary.writeText(json.encodeToString(serializer, value))
                    if (!temporary.renameTo(file)) {
                        temporary.copyTo(file, overwrite = true)
                        temporary.delete()
                    }
                } catch (e: IOException) {
                    logcat(LogPriority.ERROR, e) { "Could not save $name" }
                }
            }.launchIn(scope)
        }
    }

    companion object {
        fun caughtUp(profile: MokuProfile, chapters: List<ReadChapter>, today: Long): MokuProfile {
            val days = profile.daysRead(chapters)
            val last = if (today in days) today else today - 1
            val run = days.runUntil(today)
            val goesOn = run > profile.currentStreak(today)
            val caughtUp = profile.copy(
                streak = if (goesOn) run else profile.streak,
                lastReadDay = if (goesOn) maxOf(last, profile.lastReadDay) else profile.lastReadDay,
                bestStreak = maxOf(profile.bestStreak, ReadingLog.longestRun(days)),
                chaptersRead = maxOf(profile.chaptersRead, chapters.size),
            )
            return if (caughtUp == profile) profile else caughtUp.copy(updatedAt = System.currentTimeMillis())
        }

        fun nextStreak(streak: Int, lastDay: Long, today: Long): Int = when (lastDay) {
            today -> streak.coerceAtLeast(1)
            today - 1 -> streak + 1
            else -> 1
        }
    }
}

/** The streak as of today: it is over once a full day passes without reading. */
fun MokuProfile.currentStreak(today: Long = LocalDate.now().toEpochDay()): Int =
    if (lastReadDay >= today - 1) streak else 0

/** Every day with something read: those of the history, and those of the streak, which may no longer be in it. */
fun MokuProfile.daysRead(chapters: List<ReadChapter>): Set<Long> =
    chapters.flatMapTo(HashSet()) { it.days } + (0 until streak).map { lastReadDay - it }

/** The days in a row up to today, or up to yesterday while there is still time to read today. */
fun Set<Long>.runUntil(today: Long): Int =
    generateSequence(if (today in this) today else today - 1) { it - 1 }.takeWhile { it in this }.count()
