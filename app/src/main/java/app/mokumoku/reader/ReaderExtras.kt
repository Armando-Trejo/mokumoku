package app.mokumoku.reader

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mokumoku.data.WorkRef
import app.mokumoku.source.SourceSwitcher
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTheme
import app.mokumoku.theme.Seal
import app.mokumoku.theme.TextAction
import app.mokumoku.ui.ChapterComments
import app.mokumoku.ui.EntrySheet
import app.mokumoku.ui.collectAsStateFlow
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.isOnline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.coroutines.resume

/** What MokuMoku shows on top of the page. Only one at a time. */
sealed interface ReaderPanel {
    data class Crop(val page: Bitmap, val work: WorkRef, val chapter: String) : ReaderPanel

    /** With [volume] only that one was finished, and the note says which. */
    data class Review(val work: WorkRef, val volume: String? = null) : ReaderPanel
    data class Comments(val work: WorkRef, val chapter: String, val mangaId: Long, val chapterId: Long) : ReaderPanel

    /** [blocking] when there is no page behind it to go back to. */
    data class Failed(val mangaId: Long, val chapterId: Long, val blocking: Boolean) : ReaderPanel
}

/** The volume that was just finished, while its last page is still near. */
data class VolumeEnd(val work: WorkRef, val volume: String)

class ReaderExtras {
    val panel = MutableStateFlow<ReaderPanel?>(null)
    val volumeEnd = MutableStateFlow<VolumeEnd?>(null)

    /** Says which way the pages are turned, until the first one is. */
    val isShowingDirection = MutableStateFlow(false)

    /** Hides page number and filters for the instant a panel is captured. */
    val capturing = MutableStateFlow(false)

    /** Chapters whose end was already offered for review in this session. */
    val offered = mutableSetOf<Long>()

    /** Chapters whose pages failed and that were already offered elsewhere. */
    val unreadable = mutableSetOf<Long>()

    fun close() {
        panel.value = null
    }
}

/** What is on screen right now, exactly as the reader draws it. Null if Android refuses. */
suspend fun Window.capture(): Bitmap? {
    val view = decorView
    if (view.width <= 0 || view.height <= 0) return null
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(
                this,
                bitmap,
                { result -> continuation.resume(bitmap.takeIf { result == PixelCopy.SUCCESS }) },
                Handler(Looper.getMainLooper()),
            )
        } catch (e: IllegalArgumentException) {
            continuation.resume(null)
        }
    }
}

@Composable
fun ReaderExtrasOverlay(
    extras: ReaderExtras,
    /** With only the page on screen. */
    isReading: Boolean,
    onSwitched: (SourceSwitcher.Target) -> Unit,
    onRetry: (mangaId: Long, chapterId: Long) -> Unit,
    onLeave: () -> Unit,
) {
    MokuTheme {
        val panel by extras.panel.collectAsStateFlow()
        val volumeEnd by extras.volumeEnd.collectAsStateFlow()
        val isShowingDirection by extras.isShowingDirection.collectAsStateFlow()
        Box(Modifier.fillMaxSize()) {
            if (isShowingDirection && isReading && panel == null) DirectionHint(Modifier.align(Alignment.BottomCenter))
            volumeEnd?.takeIf { isReading && panel == null }?.let { end ->
                MokuPill(
                    stringResource(R.string.moku_rate_volume, end.volume),
                    {
                        extras.volumeEnd.value = null
                        extras.panel.value = ReaderPanel.Review(end.work, end.volume)
                    },
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 40.dp)
                        .background(MaterialTheme.colorScheme.background, CircleShape),
                    MokuIcons.StarFilled,
                    filled = false,
                )
            }
            when (val current = panel) {
                is ReaderPanel.Crop -> CropScreen(current, extras::close)
                is ReaderPanel.Review -> EntrySheet(
                    work = current.work,
                    onDismiss = extras::close,
                    heading = current.volume?.let { stringResource(R.string.moku_volume_finished_heading, it) }
                        ?: stringResource(R.string.moku_finished_heading),
                    note = current.volume?.let { stringResource(R.string.moku_volume_note, it) + " " }.orEmpty(),
                )
                is ReaderPanel.Comments -> MokuSheet(
                    onDismiss = extras::close,
                    title = stringResource(R.string.moku_comments),
                    scrollable = false,
                ) {
                    ChapterComments(current.work, current.chapter, current.mangaId, current.chapterId)
                }
                is ReaderPanel.Failed -> FailedScreen(
                    panel = current,
                    onSwitched = {
                        extras.close()
                        onSwitched(it)
                    },
                    onRetry = {
                        extras.close()
                        onRetry(current.mangaId, current.chapterId)
                    },
                    onClose = { if (current.blocking) onLeave() else extras.close() },
                )
                null -> Unit
            }
        }
    }
}

/** A chapter that did not load. One button moves the work elsewhere, on the same chapter. */
@Composable
private fun FailedScreen(
    panel: ReaderPanel.Failed,
    onSwitched: (SourceSwitcher.Target) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var nothing by remember { mutableStateOf(false) }
    // Without a connection no source works, so there is nothing to change.
    var offline by remember { mutableStateOf(!context.isOnline()) }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val type = androidx.compose.material3.MaterialTheme.typography
    BackHandler(onBack = onClose)
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Seal("読", size = 56.dp)
        Text(
            stringResource(
                when {
                    offline -> R.string.moku_offline_title
                    nothing -> R.string.moku_no_source_title
                    else -> R.string.moku_failed_title
                },
            ),
            style = type.headlineSmall,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            stringResource(
                when {
                    offline -> R.string.moku_offline_text
                    nothing -> R.string.moku_no_source_text
                    else -> R.string.moku_failed_text
                },
            ),
            style = type.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
        )
        MokuPill(
            text = stringResource(if (offline) R.string.moku_try_again else R.string.moku_change_source),
            icon = if (offline) null else MokuIcons.Swap,
            busy = busy,
            onClick = {
                val wasOffline = offline
                offline = !context.isOnline()
                if (offline) return@MokuPill
                if (wasOffline) return@MokuPill onRetry()
                busy = true
                nothing = false
                scope.launch {
                    val target = runCatching {
                        Injekt.get<SourceSwitcher>().switch(panel.mangaId, panel.chapterId)
                    }.getOrNull()
                    busy = false
                    if (target != null) onSwitched(target) else nothing = true
                }
            },
        )
        Box(Modifier.height(8.dp))
        if (!offline) TextAction(stringResource(R.string.moku_try_again), onRetry)
        TextAction(stringResource(R.string.moku_go_back), onClose)
    }
}

/** Manga goes from right to left, and nobody who comes from other books expects it. */
@Composable
private fun DirectionHint(modifier: Modifier) {
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
            .background(MaterialTheme.colorScheme.background, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.moku_direction_hint),
            Modifier.weight(1f, fill = false),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelLarge,
        )
        Icon(MokuIcons.PagesRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onBackground)
    }
}
