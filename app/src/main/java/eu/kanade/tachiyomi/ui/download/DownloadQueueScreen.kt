package eu.kanade.tachiyomi.ui.download

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.DataUse
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** MOKU: the queue with the look of the app, instead of the list of Android views. */
object DownloadQueueScreen : Screen() {
    @Suppress("unused")
    private fun readResolve(): Any = DownloadQueueScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val manager = remember { Injekt.get<DownloadManager>() }
        val dataUse = remember { Injekt.get<DataUse>() }
        val isWifiOnly by remember { Injekt.get<DownloadPreferences>() }.downloadOnlyOverWifi.collectAsState()
        val saved by manager.queueState.collectAsState()
        val isRunning by manager.isDownloaderRunning.collectAsState(false)
        val network by remember { context.networkStateFlow() }.collectAsState(remember { context.activeNetworkState() })
        var showMenu by remember { mutableStateOf(false) }

        val queue = remember { mutableStateListOf<Download>().apply { addAll(saved) } }
        val list = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(list) { from, to ->
            // The first row is the summary
            if (from.index > 0 && to.index > 0) queue.add(to.index - 1, queue.removeAt(from.index - 1))
        }
        LaunchedEffect(saved, reorder.isAnyItemDragging) {
            if (!reorder.isAnyItemDragging) {
                queue.clear()
                queue.addAll(saved)
            }
        }

        val needsWifi = dataUse.needsWifi(saved.map { it.chapter.id }, isWifiOnly)
        val status = when {
            !network.isOnline -> R.string.moku_queue_offline
            needsWifi && !network.isWifi -> R.string.moku_queue_wifi
            isRunning -> R.string.moku_queue_running
            else -> R.string.moku_queue_paused
        }

        fun toggle() {
            scope.launch(Dispatchers.IO) { if (isRunning) manager.pauseDownloads() else manager.startDownloads() }
        }

        MokuPage(
            stringResource(R.string.moku_download_queue),
            navigator::pop,
            { if (saved.isNotEmpty()) MokuIconButton(MokuIcons.More, stringResource(R.string.moku_more), { showMenu = true }) },
        ) {
            if (saved.isEmpty()) {
                EmptyState(
                    "積",
                    stringResource(R.string.moku_queue_empty),
                    stringResource(R.string.moku_queue_empty_text),
                    Modifier.align(Alignment.Center),
                )
                return@MokuPage
            }
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = bottom + 32.dp)) {
                item("summary") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = MokuGutter, end = MokuGutter, top = 12.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (saved.size == 1) stringResource(R.string.moku_one_chapter) else stringResource(R.string.moku_many_chapters, saved.size),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                stringResource(status),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        MokuPill(
                            stringResource(if (isRunning) R.string.moku_pause else R.string.moku_resume),
                            ::toggle,
                            icon = if (isRunning) null else MokuIcons.Download,
                            filled = !isRunning,
                        )
                    }
                }
                items(queue, { it.chapter.id }) { download ->
                    ReorderableItem(reorder, download.chapter.id) { isDragging ->
                        QueueRow(
                            download,
                            isDragging = isDragging,
                            handle = Modifier.draggableHandle(onDragStopped = { manager.reorderQueue(queue.toList()) }),
                            onOpen = { navigator.push(MangaScreen(download.manga.id)) },
                            onRetry = {
                                download.status = Download.State.QUEUE
                                scope.launch(Dispatchers.IO) { manager.startDownloadNow(download.chapter.id) }
                            },
                            onCancel = { manager.cancelQueuedDownloads(listOf(download)) },
                        )
                    }
                }
            }
        }

        if (showMenu) {
            MokuSheet({ showMenu = false }, stringResource(R.string.moku_download_queue)) {
                @Composable
                fun option(title: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, run: () -> Unit) =
                    MokuRow(stringResource(title), icon = icon, onClick = {
                        showMenu = false
                        run()
                    }, trailing = {})
                option(R.string.moku_queue_first, MokuIcons.Up) {
                    manager.reorderQueue(saved.sortedWith(compareBy({ it.manga.id }, { it.chapter.chapterNumber })))
                }
                option(R.string.moku_queue_last, MokuIcons.Down) {
                    manager.reorderQueue(saved.sortedWith(compareBy({ it.manga.id }, { -it.chapter.chapterNumber })))
                }
                option(R.string.moku_queue_clear, MokuIcons.Trash) { manager.clearQueue() }
            }
        }
    }
}

@Composable
private fun QueueRow(
    download: Download,
    isDragging: Boolean,
    handle: Modifier,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val status by download.statusFlow.collectAsState()
    val progress by remember(download) { download.progressFlow }.collectAsState(download.progress)
    Row(
        Modifier.fillMaxWidth()
            .background(if (isDragging) colors.surfaceVariant else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen).padding(start = MokuGutter, end = 8.dp, top = 9.dp, bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(download.manga.asMangaCover(), download.manga.title, Modifier.width(44.dp).height(62.dp), 10.dp)
        Column(Modifier.weight(1f)) {
            Text(
                download.manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                download.chapter.name,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (status) {
                Download.State.DOWNLOADING -> InkProgress(progress / 100f, Modifier.padding(top = 9.dp))
                Download.State.ERROR -> Tag(stringResource(R.string.moku_queue_failed), Modifier.padding(top = 5.dp), colors.onBackground)
                Download.State.DOWNLOADED -> Tag(stringResource(R.string.moku_queue_done), Modifier.padding(top = 5.dp))
                else -> Tag(stringResource(R.string.moku_queue_waiting), Modifier.padding(top = 5.dp))
            }
        }
        if (status == Download.State.ERROR) {
            MokuIconButton(MokuIcons.Reread, stringResource(R.string.moku_try_again), onRetry)
        } else {
            Box(handle.size(40.dp, 46.dp), Alignment.Center) { Grip() }
        }
        MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_queue_remove), onCancel)
    }
}

/** Two rows of three dots, as the tone of the pages. */
@Composable
private fun Grip() {
    val color = colors.onSurfaceVariant
    Canvas(Modifier.size(10.dp, 18.dp)) {
        for (row in 0..2) {
            for (column in 0..1) {
                drawCircle(color, 1.6.dp.toPx(), Offset(size.width * (.2f + .6f * column), size.height * (.15f + .35f * row)))
            }
        }
    }
}

@Composable
private fun InkProgress(value: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(value.coerceIn(0f, 1f), label = "progress")
    val ink = colors.onBackground
    val track = colors.outlineVariant
    Canvas(modifier.fillMaxWidth().height(4.dp)) {
        val middle = size.height / 2
        val stroke = 3.dp.toPx()
        drawLine(track, Offset(stroke / 2, middle), Offset(size.width - stroke / 2, middle), 1.dp.toPx(), StrokeCap.Round)
        if (shown > 0f) {
            drawLine(ink, Offset(stroke / 2, middle), Offset((size.width - stroke) * shown + stroke / 2, middle), stroke, StrokeCap.Round)
        }
    }
}
