package app.mokumoku.data

import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import com.google.firebase.firestore.FieldValue
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.LocalDate

/**
 * What the panel of the owner is made of. Each account sends once a day which days it opened the app and how many
 * chapters it finished on each, and adds one to the readers of its titles, without saying whose they are.
 */
class UseStats(
    private val cloud: Cloud,
    private val preferences: MokuPreferences,
    private val readingLog: ReadingLog,
    private val getManga: GetManga,
    private val canonical: CanonicalResolver,
    store: PreferenceStore,
) {
    /** Whoever does not want to be counted turns it off in the privacy screen. */
    val isShared: Preference<Boolean> = store.getBoolean("moku_share_use", true)

    /** The last delivery: "uid|day|version". */
    private val sent = store.getString(Preference.appStateKey("moku_use_sent"), "")

    /** The days the app was opened, also those without a finished chapter: "uid|day,day". */
    private val opened = store.getString(Preference.appStateKey("moku_use_days"), "")

    /** The titles this account already added itself to: "uid|title". */
    private val counted = store.getStringSet(Preference.appStateKey("moku_use_titles"), emptySet())

    private val turn = Mutex()
    private var tried = "" to 0L

    init {
        // Also for who signs in without leaving the app.
        scope.launch {
            cloud.user.map { it?.uid }.distinctUntilChanged().collect { if (it != null) send() }
        }
    }

    /** Off also deletes what had been sent. */
    fun setShared(value: Boolean) {
        isShared.set(value)
        scope.launch {
            if (value) {
                tried = "" to 0L
                send()
            } else {
                turn.withLock {
                    val uid = cloud.user.value?.uid
                    if (uid != null && !isShared.get()) cloud.delete("activity/$uid")
                    sent.delete()
                    opened.delete()
                }
            }
        }
    }

    private suspend fun send() {
        turn.withLock { deliver() }
    }

    /** What can be ruled out is ruled out first: most of the time there is nothing to do. */
    private suspend fun deliver() {
        val uid = cloud.user.value?.uid ?: return
        if (!isShared.get() || preferences.deletingAccount.get() == uid) return
        val today = LocalDate.now().toEpochDay()
        val delivery = "$uid|$today|${BuildConfig.VERSION_NAME}"
        val now = System.currentTimeMillis()
        if (sent.get() == delivery || (tried.first == uid && now - tried.second in 0 until RETRY)) return
        tried = uid to now

        val usedOn = (openedDays(opened.get(), uid) + today).filter { it in today - WINDOW..today }.toSortedSet()
        opened.set("$uid|${usedOn.joinToString(",")}")
        val read = attempt("use") { readingLog.byWork() } ?: return
        attempt("use") {
            cloud.writeNow(
                "activity/$uid",
                mapOf(
                    "joinedAt" to (cloud.joinedAt ?: 0L),
                    "version" to BuildConfig.VERSION_NAME,
                    "days" to days(read, usedOn, today),
                    "updatedAt" to now,
                ),
            )
        } ?: return
        sent.set(delivery)
        attempt("titles") { countTitles(uid, read, today, now) }
    }

    /** One more reader for each title of the last month, only the first time. */
    private suspend fun countTitles(uid: String, read: List<ReadChapter>, today: Long, now: Long) {
        val works = read.filter { it.day in today - MONTH..today }.sortedByDescending { it.day }.map { it.mangaId }.distinct()
        var left = TITLES_PER_DAY
        for (id in works) {
            if (left == 0) break
            val work = getManga.await(id)?.let { it.toWorkRef(canonical.peek(it)) } ?: continue
            val mark = "$uid|${work.canonicalId}"
            if (work.title.isBlank() || mark in counted.get()) continue
            val reader = mutableMapOf<String, Any?>(
                "title" to work.title.take(300),
                "readers" to FieldValue.increment(1),
                "updatedAt" to now,
            )
            publicCover(work.coverUrl)?.takeIf { it.length <= 1000 }?.let { reader["coverUrl"] = it }
            cloud.write("titles/${work.canonicalId}", reader, merge = true)
            counted.set(counted.get() + mark)
            left--
        }
    }

    companion object {
        /** The days sent, besides today. */
        private const val WINDOW = 30L
        private const val MONTH = 30L
        private const val TITLES_PER_DAY = 10
        private const val RETRY = 30 * 60 * 1000L
        private const val AFTER_OPENING = 5_000L

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)

        /** Each time the app comes to the front. Everything happens later and in the background. */
        fun onOpen() {
            scope.launch {
                delay(AFTER_OPENING)
                Injekt.get<UseStats>().send()
            }
        }

        /** The chapters finished on each day the app was used, by epoch day. Today is always there, even with none. */
        fun days(read: List<ReadChapter>, opened: Set<Long>, today: Long): Map<String, Int> {
            val window = today - WINDOW..today
            val finished = read.groupingBy { it.day }.eachCount()
            return (finished.keys + opened + today).filter { it in window }.sorted()
                .associate { it.toString() to (finished[it] ?: 0) }
        }

        /** Those of another account do not count. */
        fun openedDays(saved: String, uid: String): Set<Long> =
            saved.takeIf { it.substringBefore('|') == uid }?.substringAfter('|', "").orEmpty()
                .split(',').mapNotNull { it.toLongOrNull() }.toSet()
    }
}

/** Null when it did not work, which is only written in the log. */
internal suspend fun <T> Any.attempt(what: String, block: suspend () -> T): T? = try {
    block()
} catch (e: TimeoutCancellationException) {
    null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    logcat(LogPriority.WARN, e) { "Panel: $what" }
    null
}
