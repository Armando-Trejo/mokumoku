package app.mokumoku.core

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.CoroutineExceptionHandler
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.time.Instant

/**
 * Keeps one failure from leaving the app impossible to open: after closing on start several times in a row, it opens
 * without the account. Also keeps the last error on the device, for its owner to send if they want.
 */
object StartGuard {
    private const val EARLY = 15_000L
    private const val LIMIT = 2
    private const val FAILURES = "failures"

    /** The screen shown after an error runs in a process of its own, which must not touch the data of the app. */
    var isMainProcess = true
        private set

    /** Only for this start. The session is kept. */
    var isCloudPaused = false
        private set

    fun begin(app: Application) {
        isMainProcess = processName()?.let { it == app.packageName } ?: true
        if (!isMainProcess) return
        isCloudPaused = shouldPause(preferences(app).getInt(FAILURES, 0))
        Handler(Looper.getMainLooper()).postDelayed({ preferences(app).edit().putInt(FAILURES, 0).apply() }, EARLY)
    }

    /** The process is about to end, so everything is written before returning and nothing may fail. */
    fun onCrash(context: Context, error: Throwable) {
        runCatching {
            val uptime = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
            val failures = failuresAfter(preferences(context).getInt(FAILURES, 0), uptime)
            preferences(context).edit().putInt(FAILURES, failures).commit()
        }
        runCatching { errorFile(context).writeText(describe(error)) }
    }

    /** Null when the app has never closed by itself. */
    fun lastError(context: Context): String? {
        val error = runCatching { errorFile(context).takeIf { it.exists() }?.readText() }.getOrNull()
        val closures = runCatching { closures(context) }.getOrDefault(emptyList())
        if (error == null && closures.isEmpty()) return null
        return (listOf(error ?: describe(null)) + closures).joinToString("\n")
    }

    /** What the system noted, which includes what cannot be caught here: no memory, not answering, native code. */
    private fun closures(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val names = mapOf(
            ApplicationExitInfo.REASON_CRASH to "CRASH",
            ApplicationExitInfo.REASON_CRASH_NATIVE to "NATIVE CRASH",
            ApplicationExitInfo.REASON_ANR to "NOT RESPONDING",
            ApplicationExitInfo.REASON_LOW_MEMORY to "LOW MEMORY",
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "RESOURCES",
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "START",
        )
        val crashes = setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE)
        // Being closed for memory or for work while in the background is what Android does with every app.
        return context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 20)
            .filter { it.reason in names && (it.reason in crashes || it.importance <= VISIBLE) }
            .take(5)
            .map { "${Instant.ofEpochMilli(it.timestamp)} ${names[it.reason]} ${it.rss / 1024} MB ${it.description.orEmpty()}" }
    }

    fun describe(error: Throwable?): String =
        "MokuMoku ${BuildConfig.VERSION_NAME} (${BuildConfig.COMMIT_SHA})\n" +
            "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "${Instant.now()}\n\n${error?.stackTraceToString().orEmpty().take(MAX_LENGTH)}"

    fun failuresAfter(previous: Int, uptime: Long) = if (uptime < EARLY) previous + 1 else 0
    fun shouldPause(failures: Int) = failures >= LIMIT

    /** For work in the background: what fails there is noted, and never closes the app. */
    val quiet = CoroutineExceptionHandler { _, error ->
        logcat(LogPriority.ERROR, error) { "Background work failed" }
    }

    private fun processName(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Application.getProcessName()
    } else {
        runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000').trim() }.getOrNull()
    }?.takeIf { it.isNotEmpty() }

    private fun preferences(context: Context) = context.getSharedPreferences("moku_start", Context.MODE_PRIVATE)
    private fun errorFile(context: Context) = File(context.filesDir, "last-error.txt")
    private const val VISIBLE = ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    private const val MAX_LENGTH = 20_000
}
