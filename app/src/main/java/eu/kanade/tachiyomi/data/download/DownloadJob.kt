package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.asFlow
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.mokumoku.core.DataUse
import app.mokumoku.ui.Notices
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.NetworkState
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.i18n.R
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.TimeUnit

/**
 * This worker is used to manage the downloader. The system can decide to stop the worker, in
 * which case the downloader is also stopped. It's also stopped while there's no network available.
 */
class DownloadJob(private val context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    private val downloadManager: DownloadManager = Injekt.get()
    private val downloadPreferences: DownloadPreferences = Injekt.get()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = applicationContext.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setContentTitle(applicationContext.getString(R.string.download_notifier_downloader_title))
            setSmallIcon(android.R.drawable.stat_sys_download)
            // KMK -->
            setColor(ContextCompat.getColor(applicationContext, eu.kanade.tachiyomi.R.color.ic_launcher))
            setLargeIcon(BitmapFactory.decodeResource(context.resources, eu.kanade.tachiyomi.R.drawable.komikku))
            // KMK <--
        }.build()
        return ForegroundInfo(
            Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    // MOKU --> Waits asleep for the allowed network instead of failing, and stops by itself when it is lost
    override suspend fun doWork(): Result {
        // Just connected, the network takes some seconds to be ready
        withTimeoutOrNull(SETTLE) { applicationContext.networkStateFlow().first { isAllowed(it) } }
            ?: isAllowed(applicationContext.activeNetworkState()).let { if (!it) return Result.retry() }
        if (!downloadManager.downloaderStart()) return Result.failure()

        setForegroundSafely()

        return try {
            // The downloader cancels this work when it finishes
            combine(
                applicationContext.networkStateFlow(),
                downloadPreferences.downloadOnlyOverWifi.changes(),
            ) { network, _ -> network }.first { !isAllowed(it) }
            Result.retry()
        } finally {
            if (downloadManager.isRunning) downloadManager.downloaderPause()
        }
    }

    private fun isAllowed(state: NetworkState) =
        state.isOnline && (state.isWifi || !needsWifi(downloadManager, downloadPreferences))
    // MOKU <--

    companion object {
        private const val TAG = "Downloader"
        private const val SETTLE = 20_000L // MOKU

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .addTag(TAG)
                // MOKU -->
                .setConstraints(constraints(context))
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                // MOKU <--
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }

        // MOKU -->
        private fun needsWifi(manager: DownloadManager, preferences: DownloadPreferences) = Injekt.get<DataUse>()
            .needsWifi(manager.queueState.value.map { it.chapter.id }, preferences.downloadOnlyOverWifi.get())

        private fun constraints(context: Context): Constraints {
            val needsWifi = needsWifi(Injekt.get(), Injekt.get())
            if (!needsWifi) return Constraints(requiredNetworkType = NetworkType.CONNECTED)
            if (!context.activeNetworkState().isWifi) {
                Notices.show(context.getString(eu.kanade.tachiyomi.R.string.moku_waiting_wifi))
            }
            val wifi = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            return Constraints.Builder().setRequiredNetworkRequest(wifi, NetworkType.CONNECTED).build()
        }
        // MOKU <--

        fun stop(context: Context) {
            WorkManager.getInstance(context)
                .cancelUniqueWork(TAG)
        }

        fun isRunning(context: Context): Boolean {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TAG)
                .get()
                .let { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }

        // MOKU --> Asleep until there is a network it may use
        fun isWaiting(context: Context): Boolean = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(TAG).get().any { it.state == WorkInfo.State.ENQUEUED }
        // MOKU <--

        fun isRunningFlow(context: Context): Flow<Boolean> {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkLiveData(TAG)
                .asFlow()
                .map { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }
    }
}
