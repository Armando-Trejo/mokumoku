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
 * Images people chose as the cover of a favourite. One's own stay on the device; those of others are read once and kept
 * for a week, also when there is none, to spend few of the daily reads of the free plan.
 */
class Covers(context: Context, private val cloud: Cloud, private val store: MokuStore) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val folder = File(context.cacheDir, "covers").apply { mkdirs() }
    private val asked = ConcurrentHashMap<String, Long>()

    /** Grows with every image that arrives, for whoever is showing one. */
    private val _arrived = MutableStateFlow(0)
    val arrived: StateFlow<Int> = _arrived.asStateFlow()

    /** [uid] is null for one's own. */
    fun file(uid: String?, choice: String): File? = place(uid, choice).takeIf { it.length() > 0 }

    fun load(uid: String?, choice: String) {
        val owner = uid ?: cloud.user.value?.uid ?: return
        val slot = CoverChoice.place(choice) ?: return
        val place = place(uid, choice)
        val now = System.currentTimeMillis()
        if (place.length() > 0 && uid == null) return
        if (place.exists() && now - place.lastModified() in 0 until WEEK) return
        if (now - (asked.put(place.name, now) ?: 0) < RETRY) return
        scope.launch {
            try {
                // The slot may already hold a newer image than the one this profile speaks of.
                val image = cloud.read("covers/$owner/images/$slot")
                    ?.takeIf { it.getLong("at") == CoverChoice.date(choice) }
                    ?.getBlob("image")?.toBytes()
                if (image == null && uid == null) return@launch
                place.writeBytes(image ?: ByteArray(0))
                _arrived.update { it + 1 }
            } catch (e: Exception) {
                logcat(LogPriority.INFO, e) { "Could not load a cover" }
            }
        }
    }

    private fun place(uid: String?, choice: String) =
        if (uid == null) store.coverFile(choice) else File(folder, "$uid-$choice")

    private companion object {
        const val WEEK = 7 * 24 * 3_600_000L
        const val RETRY = 60_000L
    }
}
