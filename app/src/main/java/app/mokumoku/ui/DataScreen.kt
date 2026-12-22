package app.mokumoku.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.SaverImages
import app.mokumoku.data.ChapterNotices
import app.mokumoku.data.NewChapters
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        }
    }
}

/** What may use mobile data. The same in the welcome and in Ajustes. */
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

    ChapterNoticesChoice()
    DataGroup(R.string.moku_downloads, R.string.moku_downloads_summary) {
        network(!isWifiOnly) {
            downloads.downloadOnlyOverWifi.set(!it)
            resume()
        }
    }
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
    // Also after coming back from the settings of the phone.
    LifecycleResumeEffect(Unit) {
        isBlocked = !NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    DataGroup(R.string.moku_chapter_notices, R.string.moku_chapter_notices_summary) {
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
        TextAction(
            stringResource(R.string.moku_notices_blocked),
            {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            },
            Modifier.padding(horizontal = MokuGutter),
        )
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
