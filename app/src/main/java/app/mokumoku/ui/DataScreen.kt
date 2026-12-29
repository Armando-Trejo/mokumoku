package app.mokumoku.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.SaverImages
import app.mokumoku.data.ChapterNotices
import app.mokumoku.data.NewChapters
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.util.system.isOnline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class DataScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        SettingsPage(R.string.moku_data, navigator::pop) {
            DataChoices()
            Spacer(Modifier.height(18.dp))
            MokuRow(
                stringResource(R.string.moku_download_queue),
                icon = MokuIcons.Download,
                summary = stringResource(R.string.moku_download_queue_summary),
                onClick = { navigator.push(DownloadQueueScreen) },
            )
            EraseDownloads()
        }
    }
}

/** How much the downloaded chapters take, and how to get that room back. */
@Composable
private fun EraseDownloads() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { Injekt.get<DownloadManager>() }
    val amount by produceState(manager.getDownloadCount()) {
        Injekt.get<DownloadCache>().changes.collect { value = manager.getDownloadCount() }
    }
    val bytes by produceState(0L, amount) { value = withContext(Dispatchers.IO) { manager.downloadedBytes() } }
    var isAsking by remember { mutableStateOf(false) }
    if (amount == 0) return
    val size = Formatter.formatShortFileSize(context, bytes).takeIf { bytes > 0 }
    val chapters = plural(R.string.moku_one_chapter, R.string.moku_many_chapters, amount)
    MokuRow(
        stringResource(R.string.moku_erase_all),
        icon = MokuIcons.Trash,
        summary = listOfNotNull(chapters, size).joinToString(" · "),
        onClick = { isAsking = true },
        trailing = {},
    )
    if (isAsking) {
        MokuDialog(
            stringResource(R.string.moku_erase_all_title),
            stringResource(R.string.moku_erase_all_text),
            confirm = stringResource(R.string.moku_history_clear_yes),
            onConfirm = {
                isAsking = false
                scope.launch(NonCancellable) { manager.deleteAll() }
            },
            onDismiss = { isAsking = false },
        )
    }
}

/** When a new chapter is announced. */
class ChapterNoticesScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        SettingsPage(R.string.moku_chapter_notices, navigator::pop) { ChapterNoticesChoice() }
    }
}

/** What is downloaded by itself, and what may use mobile data. */
@Composable
fun DataChoices() {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val downloads = remember { Injekt.get<DownloadPreferences>() }
    val scope = rememberCoroutineScope()
    val isWifiOnly by downloads.downloadOnlyOverWifi.collectAsState()
    val onMobile by preferences.preloadOnMobile.collectAsState()
    val amount by preferences.preloadChapters.collectAsState()
    val saver by preferences.saverImages.collectAsState()

    // What was waiting starts at once with the new permission.
    fun resume() = scope.launch(Dispatchers.IO) {
        val manager = Injekt.get<DownloadManager>()
        if (manager.queueState.value.isNotEmpty()) manager.startDownloads()
    }

    @Composable
    fun network(isMobile: Boolean, onChange: (Boolean) -> Unit) {
        MokuChip(stringResource(R.string.moku_wifi_only), !isMobile, { onChange(false) })
        MokuChip(stringResource(R.string.moku_wifi_and_mobile), isMobile, { onChange(true) })
    }

    DataGroup(R.string.moku_downloads, R.string.moku_downloads_summary) {
        network(!isWifiOnly) {
            downloads.downloadOnlyOverWifi.set(!it)
            resume()
        }
    }
    Spacer(Modifier.height(8.dp))
    SwitchRow(R.string.moku_auto_download, R.string.moku_auto_download_summary, downloads.downloadNewChapters)
    val slots by downloads.removeAfterReadSlots.collectAsState()
    fun eraseRead(isOn: Boolean) = downloads.removeAfterReadSlots.set(if (isOn) 0 else -1)
    MokuRow(
        stringResource(R.string.moku_auto_erase),
        summary = stringResource(R.string.moku_auto_erase_summary),
        onClick = { eraseRead(slots < 0) },
        trailing = { MokuSwitch(slots >= 0, ::eraseRead) },
    )
    DataGroup(R.string.moku_preload, R.string.moku_preload_summary) {
        listOf(0, 1, 3, 5).forEach {
            MokuChip(
                if (it == 0) stringResource(R.string.moku_off) else it.toString(),
                amount == it || (it == 5 && amount == 4),
                { preferences.preloadChapters.set(it) },
            )
        }
    }
    AnimatedVisibility(amount > 0) {
        Column {
            DataGroup(null, null) {
                network(onMobile) {
                    preferences.preloadOnMobile.set(it)
                    resume()
                }
            }
        }
    }
    DataGroup(R.string.moku_saver, R.string.moku_saver_summary) {
        SaverImages.entries.forEach { MokuChip(stringResource(it.label), saver == it, { preferences.saverImages.set(it) }) }
    }
}

@Composable
private fun ChapterNoticesChoice() {
    val context = LocalContext.current
    val newChapters = remember { Injekt.get<NewChapters>() }
    var notices by remember { mutableStateOf(newChapters.notices) }
    var isBlocked by remember { mutableStateOf(false) }
    val askPermission = rememberNoticePermission()
    val allow = rememberNoticeUnlock()
    var isSavingBattery by remember { mutableStateOf(false) }
    // Also after coming back from the settings of the phone.
    LifecycleResumeEffect(Unit) {
        isBlocked = context.areChapterNoticesBlocked()
        isSavingBattery = context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == false
        onPauseOrDispose {}
    }
    DataGroup(null, R.string.moku_chapter_notices_summary) {
        ChapterNotices.entries.forEach {
            val label = when (it) {
                ChapterNotices.OFF -> R.string.moku_off
                ChapterNotices.WIFI -> R.string.moku_wifi_only
                ChapterNotices.ANY -> R.string.moku_wifi_and_mobile
            }
            MokuChip(stringResource(label), notices == it, {
                notices = it
                newChapters.setNotices(context, it)
                if (it != ChapterNotices.OFF) askPermission()
            })
        }
    }
    AnimatedVisibility(isBlocked && notices != ChapterNotices.OFF) {
        TextAction(stringResource(R.string.moku_notices_blocked), allow, Modifier.padding(horizontal = MokuGutter))
    }
    AnimatedVisibility(!isBlocked && notices != ChapterNotices.OFF) {
        Column {
            LastLook(newChapters)
            if (isSavingBattery) {
                NoticeLine(stringResource(R.string.moku_notices_battery), stringResource(R.string.moku_notices_battery_allow)) {
                    context.askToWorkInBackground()
                }
            }
        }
    }
}

/** When it was looked for the last time, and a button not to wait for the next. */
@Composable
private fun LastLook(newChapters: NewChapters) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checkedAt by newChapters.checkedAt.collectAsState()
    val isLooking by remember { LibraryUpdateJob.isLooking(context) }.collectAsStateFlow(false)
    val text = when {
        isLooking -> stringResource(R.string.moku_notices_looking)
        checkedAt == 0L -> stringResource(R.string.moku_notices_never_checked)
        else -> stringResource(R.string.moku_notices_checked, relativeTime(checkedAt))
    }
    NoticeLine(text, stringResource(R.string.moku_notices_look).takeUnless { isLooking }) {
        if (context.isOnline()) {
            scope.launch(Dispatchers.IO) { LibraryUpdateJob.lookNow(context) }
        } else {
            Notices.show(context.getString(R.string.moku_offline_title))
        }
    }
}

@Composable
private fun NoticeLine(text: String, action: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = MokuGutter, top = 8.dp, end = MokuGutter - 10.dp).heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (action != null) TextAction(action, onAction, color = colors.onSurface)
    }
}

@SuppressLint("BatteryLife")
private fun Context.askToWorkInBackground() {
    try {
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri()))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DataGroup(title: Int?, summary: Int?, content: @Composable () -> Unit) {
    Column(Modifier.padding(start = MokuGutter, end = MokuGutter, top = if (title == null) 10.dp else 20.dp)) {
        if (title != null) Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        if (summary != null) {
            Text(
                stringResource(summary),
                Modifier.padding(top = 2.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
