package app.mokumoku.data

import android.content.Context
import app.mokumoku.core.StartGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Profile photos of other people. Each one is a small document that is read once and kept on the device for a week,
 * also when there is no photo, so a list full of people does not spend the daily reads of the free plan.
 */
class Avatars(context: Context, private val cloud: Cloud) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val folder = File(context.cacheDir, "avatars").apply { mkdirs() }

    /** An empty file stands for somebody without a photo. The name carries the date: a new photo is a new file. */
    private val _files = MutableStateFlow(
        folder.listFiles().orEmpty().sortedBy { it.date }.associateBy { it.name.substringBeforeLast('-') },
    )
    val files: StateFlow<Map<String, File>> = _files.asStateFlow()

    private val asked = ConcurrentHashMap<String, Long>()

    /** [since] is when the photo changed for the last time, when it is known. */
    fun load(uid: String, since: Long = 0) {
        if (uid.isEmpty() || !cloud.isAvailable) return
        val now = System.currentTimeMillis()
        val kept = _files.value[uid]?.date ?: 0
        if (kept >= since && now - kept in 0 until WEEK) return
        // Without a connection it is tried again later, not on every row that appears.
        if (now - (asked.put(uid, now) ?: 0) < RETRY) return
        scope.launch {
            try {
                val image = cloud.read("avatars/$uid")?.getBlob("image")?.toBytes() ?: ByteArray(0)
                val file = File(folder, "$uid-${maxOf(System.currentTimeMillis(), since)}")
                file.writeBytes(image)
                val previous = _files.value[uid]
                _files.update { it + (uid to file) }
                if (previous != file) previous?.delete()
            } catch (e: Exception) {
                logcat(LogPriority.INFO, e) { "Could not load a photo" }
            }
        }
    }

    /** It was removed by a moderator. */
    fun forget(uid: String) {
        _files.value[uid]?.delete()
        _files.update { it - uid }
        asked.remove(uid)
    }

    private val File.date get() = name.substringAfterLast('-').toLongOrNull() ?: 0

    private companion object {
        const val WEEK = 7 * 24 * 3_600_000L
        const val RETRY = 60_000L
    }
}
