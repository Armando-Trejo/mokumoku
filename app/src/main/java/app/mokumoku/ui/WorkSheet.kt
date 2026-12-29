package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.ChapterNotices
import app.mokumoku.data.MokuStore
import app.mokumoku.data.NewChapters
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.Traces
import app.mokumoku.data.WorkRef
import app.mokumoku.data.chapterLabel
import app.mokumoku.data.toWorkRef
import app.mokumoku.source.EditionFinder
import app.mokumoku.theme.Cover
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import app.mokumoku.theme.plural
import app.mokumoku.theme.pressable
import eu.kanade.domain.chapter.interactor.SetReadStatus
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.presentation.manga.DownloadAction
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Something more to do with a title, which only the page that shows it can do. */
@Immutable
class WorkOption(@param:StringRes val label: Int, val icon: ImageVector, val run: () -> Unit)

private enum class WorkStep { OPTIONS, RATE, DOWNLOAD, LISTS, READ }

private const val NO_WORK = -1L

/** The options of a title over whatever is on screen: from its three dots or holding its cover. */
@Composable
fun rememberWorkMenu(onOpen: (Long) -> Unit): (mangaId: Long, title: String) -> Unit {
    var chosen by rememberSaveable { mutableLongStateOf(NO_WORK) }
    var name by rememberSaveable { mutableStateOf("") }
    if (chosen != NO_WORK) {
        WorkSheet(chosen, name, { chosen = NO_WORK }, {
            chosen = NO_WORK
            onOpen(it)
        })
    }
    return remember {
        { mangaId, title ->
            name = title
            chosen = mangaId
        }
    }
}

/** What can be done with a title, the same from anywhere in the app. */
@Composable
fun WorkSheet(
    mangaId: Long,
    title: String,
    onDismiss: () -> Unit,
    /** None on the page of the title itself. */
    onOpen: ((Long) -> Unit)? = null,
    options: List<WorkOption> = emptyList(),
    onSave: (() -> Unit)? = null,
    onDownload: ((DownloadAction) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val actions = remember { WorkSheetActions() }
    val manga by produceState<Manga?>(null, mangaId) {
        actions.getManga.subscribe(mangaId).catch { }.collect { value = it }
    }
    val diary by actions.store.diary.collectAsState()
    val work by produceState<WorkRef?>(null, manga?.ogTitle) {
        val known = manga ?: return@produceState
        value = known.toWorkRef(actions.resolver.peek(known))
        value = known.toWorkRef(actions.resolver.resolve(known))
    }
    val mine = diary.firstOrNull { it.work.canonicalId == work?.canonicalId }
    val askNotices = rememberNoticePermission()
    var step by rememberSaveable { mutableStateOf(WorkStep.OPTIONS) }

    /** What was asked for is finished even if the sheet is gone. */
    fun run(block: suspend () -> Unit) {
        scope.launch { withContext(NonCancellable) { block() } }
    }

    when (step) {
        WorkStep.OPTIONS -> MokuSheet(onDismiss) {
            val shown = manga
            WorkSheetHeading(shown, title, onOpen?.let { open -> { open(mangaId) } })
            WorkTiles(
                shown,
                mine?.rating ?: 0.0,
                onSave = {
                    if (onSave != null) {
                        onSave()
                    } else if (shown != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        run { actions.save(shown.id, !shown.favorite) }
                    }
                    if (shown?.favorite == false) askNotices()
                },
                onRate = { step = WorkStep.RATE },
                onDownload = { step = WorkStep.DOWNLOAD }.takeIf { shown == null || actions.isOnline(shown) },
                onShare = shown?.let {
                    {
                        onDismiss()
                        context.shareWork(it.title)
                    }
                },
            )
            if (onOpen != null) {
                MokuRow(stringResource(R.string.moku_work_open), icon = MokuIcons.Book, onClick = { onOpen(mangaId) })
            }
            options.forEach { option ->
                MokuRow(stringResource(option.label), icon = option.icon, onClick = {
                    onDismiss()
                    option.run()
                })
            }
            MokuRow(stringResource(R.string.moku_list_add), icon = MokuIcons.ListIcon, onClick = { step = WorkStep.LISTS })
            ReadMark(mangaId, actions) { step = WorkStep.READ }
            WorkTraces(mangaId, actions, onDismiss)
        }
        WorkStep.RATE -> work?.let { EntrySheet(it, onDismiss, mine) }
        WorkStep.DOWNLOAD -> DownloadSheet(onDismiss) { action ->
            askNotices()
            if (onDownload != null) onDownload(action) else manga?.let { run { actions.download(context, it, action) } }
        }
        WorkStep.LISTS -> work?.let { ListPicker(it, onDismiss) }
        WorkStep.READ -> {
            val chapters by actions.chapters(mangaId)
            val isRead = chapters?.second != 0
            val count = chapters?.let { (all, unread) -> if (isRead) unread else all } ?: 0
            MokuDialog(
                stringResource(if (isRead) R.string.moku_all_read_title else R.string.moku_all_unread_title),
                if (count == 1) {
                    stringResource(if (isRead) R.string.moku_all_read_one else R.string.moku_all_unread_one, title)
                } else {
                    stringResource(if (isRead) R.string.moku_all_read_text else R.string.moku_all_unread_text, count, title)
                },
                stringResource(if (isRead) R.string.moku_mark_read else R.string.moku_mark_unread),
                onConfirm = {
                    manga?.let { run { actions.setReadStatus.await(it, isRead) } }
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun WorkSheetHeading(manga: Manga?, title: String, onOpen: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
            // The close button is at the end.
            .padding(start = MokuGutter, end = 60.dp, top = 4.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(manga?.asMangaCover(), title, Modifier.width(54.dp), 10.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            manga?.author?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WorkTiles(
    manga: Manga?,
    rating: Double,
    onSave: () -> Unit,
    onRate: () -> Unit,
    onDownload: (() -> Unit)?,
    onShare: (() -> Unit)?,
) {
    val isSaved = manga?.favorite == true
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MokuGutter).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WorkTile(
            if (isSaved) MokuIcons.BookmarkFilled else MokuIcons.Bookmark,
            stringResource(if (isSaved) R.string.moku_saved else R.string.moku_save),
            isSaved,
            onClick = onSave,
        )
        WorkTile(
            if (rating > 0) MokuIcons.StarFilled else MokuIcons.Star,
            if (rating > 0) ratingLabel(rating) else stringResource(R.string.moku_rate),
            rating > 0,
            onClick = onRate,
        )
        if (onDownload != null) WorkTile(MokuIcons.Download, stringResource(R.string.moku_download), false, onClick = onDownload)
        if (onShare != null) WorkTile(MokuIcons.Share, stringResource(R.string.moku_share), false, onClick = onShare)
    }
}

private fun ratingLabel(rating: Double): String = if (rating % 1 == 0.0) rating.toInt().toString() else rating.toString()

@Composable
private fun RowScope.WorkTile(icon: ImageVector, label: String, isOn: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    val background by animateColorAsState(if (isOn) colors.primary else Color.Transparent, label = "tile")
    val ink = if (isOn) colors.onPrimary else colors.onBackground
    Column(
        Modifier.weight(1f).pressable(source).clip(shape).background(background)
            .border(moku.line, if (isOn) colors.primary else colors.outlineVariant, shape)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .semantics { selected = isOn }
            .heightIn(min = 80.dp).padding(horizontal = 5.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(24.dp), ink)
        Spacer(Modifier.height(8.dp))
        // The four names keep one size, also on the outer screen of a foldable.
        val isNarrow = LocalConfiguration.current.screenWidthDp < 380
        val style = if (isNarrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
        Text(
            label,
            color = ink,
            style = style,
            autoSize = TextAutoSize.StepBased(8.sp, style.fontSize, .5.sp),
            maxLines = 1,
        )
    }
}

/** Only once its chapters are known. */
@Composable
private fun ReadMark(mangaId: Long, actions: WorkSheetActions, onClick: () -> Unit) {
    val chapters by actions.chapters(mangaId)
    val (all, unread) = chapters ?: return
    if (all == 0) return
    MokuRow(
        stringResource(if (unread == 0) R.string.moku_all_unread else R.string.moku_all_read),
        icon = MokuIcons.Check,
        onClick = onClick,
    )
}

/** Recommends a work, with the page where the app is. */
fun Context.shareWork(title: String) {
    val text = getString(R.string.moku_share_work, title) + "\n" + HOME_PAGE
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

private const val HOME_PAGE = "https://armando-trejo.github.io/mokumoku/"

/** What the app keeps of the reading, and whether it says that there is more to read. */
@Composable
private fun WorkTraces(mangaId: Long, actions: WorkSheetActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val traces = remember { Injekt.get<Traces>() }
    val works by traces.works.collectAsState(emptyList())
    val traceless by traces.traceless.collectAsState(emptyList())
    val isTraceless = traceless.any { it.id == mangaId }
    val forgotten = stringResource(R.string.moku_history_removed)
    var leaving by remember { mutableStateOf<Manga?>(null) }
    var isHiding by remember { mutableStateOf(false) }
    fun hide(isOn: Boolean) {
        scope.launch { withContext(NonCancellable) { traces.setTraceless(mangaId, isOn) } }
    }
    fun change(isOn: Boolean) {
        // It also takes away what was read until today, and that does not come back.
        if (isOn && works.any { mangaId in it.ids }) isHiding = true else hide(isOn)
    }
    val newChapters = remember { Injekt.get<NewChapters>() }
    var notices by remember { mutableStateOf(newChapters.notices) }
    val muted by newChapters.mutedFlow.collectAsState(emptySet())
    val askNotices = rememberNoticePermission()
    fun announce(isOn: Boolean) {
        newChapters.setMuted(mangaId, !isOn)
        if (!isOn) return
        // Asked for one work, it has to work: with all the notices off, they come back.
        if (notices == ChapterNotices.OFF) newChapters.setNotices(context, ChapterNotices.WIFI)
        notices = newChapters.notices
        askNotices()
    }
    val isAnnounced = notices != ChapterNotices.OFF && mangaId !in muted
    MokuRow(
        stringResource(R.string.moku_announce),
        icon = MokuIcons.Bell,
        onClick = { announce(!isAnnounced) },
        trailing = { MokuSwitch(isAnnounced, ::announce) },
    )
    MokuRow(
        stringResource(R.string.moku_traceless_read),
        icon = MokuIcons.Lock,
        summary = stringResource(R.string.moku_traceless_short),
        onClick = { change(!isTraceless) },
        trailing = { MokuSwitch(isTraceless, ::change) },
    )
    if (works.any { mangaId in it.ids }) {
        MokuRow(
            stringResource(R.string.moku_history_remove),
            icon = MokuIcons.Trash,
            onClick = { scope.launch { leaving = actions.getManga.await(mangaId) } },
            trailing = {},
        )
    }
    if (isHiding) {
        MokuDialog(
            stringResource(R.string.moku_traceless_title),
            stringResource(R.string.moku_traceless_text),
            confirm = stringResource(R.string.moku_traceless_confirm),
            onConfirm = {
                isHiding = false
                hide(true)
            },
            onDismiss = { isHiding = false },
        )
    }
    leaving?.let { manga ->
        val hasDownloads = remember(manga.id) { actions.hasDownloads(manga) }
        fun leave(isAll: Boolean) {
            scope.launch {
                withContext(NonCancellable) {
                    traces.forget(mangaId)
                    if (isAll) actions.remove(manga)
                }
                context.toast(forgotten)
                onDismiss()
            }
        }
        val hasMore = manga.favorite || hasDownloads
        MokuDialog(
            stringResource(R.string.moku_forget_title),
            stringResource(
                when {
                    manga.favorite -> R.string.moku_forget_text_saved
                    hasDownloads -> R.string.moku_forget_text_downloads
                    else -> R.string.moku_forget_text
                },
            ),
            confirm = stringResource(if (hasMore) R.string.moku_forget_only else R.string.moku_forget),
            onConfirm = { leave(isAll = false) },
            onDismiss = { leaving = null },
            other = when {
                manga.favorite -> stringResource(R.string.moku_forget_saved_too)
                hasDownloads -> stringResource(R.string.moku_forget_downloads_too)
                else -> null
            },
            onOther = { leave(isAll = true) },
        )
    }
}

/** How much of a title to keep on the phone. */
@Composable
fun DownloadSheet(onDismiss: () -> Unit, onChoose: (DownloadAction) -> Unit) {
    MokuSheet(onDismiss, stringResource(R.string.moku_download)) {
        listOf(
            R.string.moku_download_next to DownloadAction.NEXT_1_CHAPTER,
            R.string.moku_download_5 to DownloadAction.NEXT_5_CHAPTERS,
            R.string.moku_download_10 to DownloadAction.NEXT_10_CHAPTERS,
            R.string.moku_download_unread to DownloadAction.UNREAD_CHAPTERS,
        ).forEach { (label, action) ->
            MokuRow(stringResource(label), icon = MokuIcons.Download, trailing = {}, onClick = {
                onChoose(action)
                onDismiss()
            })
        }
    }
}

/** The lists of the reader, saying in which ones the title already is. The first one is made here. */
@Composable
private fun ListPicker(work: WorkRef, onDismiss: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val lists by remember { Injekt.get<MokuStore>() }.lists.collectAsState()
    var isCreating by rememberSaveable { mutableStateOf(lists.isEmpty()) }
    if (isCreating) {
        ListEditor(null, { if (lists.isEmpty()) onDismiss() else isCreating = false }) {
            social.saveList(it.copy(items = listOf(work)))
            onDismiss()
        }
        return
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_list_add)) {
        // In their place while they are changed, although the last one touched goes first elsewhere.
        val order = remember { lists.map { it.id } }
        lists.sortedBy { order.indexOf(it.id) }.forEach { list ->
            val isIn = list.items.any { it.canonicalId == work.canonicalId }
            MokuRow(
                list.title,
                Modifier.semantics { selected = isIn },
                icon = MokuIcons.ListIcon,
                summary = plural(R.string.moku_one_work, R.string.moku_many_works, list.items.size),
                onClick = {
                    val others = list.items.filterNot { it.canonicalId == work.canonicalId }
                    social.saveList(list.copy(items = if (isIn) others else others + work))
                },
                trailing = { Icon(if (isIn) MokuIcons.Check else MokuIcons.Plus, null, Modifier.size(22.dp)) },
            )
        }
        MokuRow(stringResource(R.string.moku_new_list), icon = MokuIcons.Edit, onClick = { isCreating = true })
    }
}

/** What the options do when the page of the title is not there to do it. */
private class WorkSheetActions(
    val getManga: GetManga = Injekt.get(),
    val store: MokuStore = Injekt.get(),
    val resolver: CanonicalResolver = Injekt.get(),
    val setReadStatus: SetReadStatus = Injekt.get(),
    private val updateManga: UpdateManga = Injekt.get(),
    private val getChapters: GetChaptersByMangaId = Injekt.get(),
    private val getNextChapters: GetNextChapters = Injekt.get(),
    private val updateFromRemote: UpdateMangaFromRemote = Injekt.get(),
    private val downloads: DownloadManager = Injekt.get(),
    private val sources: SourceManager = Injekt.get(),
) {
    /** How many chapters there are and how many are not read. */
    @Composable
    fun chapters(mangaId: Long) = produceState<Pair<Int, Int>?>(null, mangaId) {
        value = getChapters.await(mangaId).let { all -> all.size to all.count { !it.read } }
    }

    suspend fun save(mangaId: Long, isSaved: Boolean) = updateManga.awaitUpdateFavorite(mangaId, isSaved)

    fun hasDownloads(manga: Manga): Boolean = downloads.getDownloadCount(manga) > 0

    /** Out of the library, with what was downloaded. */
    suspend fun remove(manga: Manga) {
        save(manga.id, false)
        downloads.deleteManga(manga, sources.getOrStub(manga.source))
    }

    fun isOnline(manga: Manga): Boolean = sources.get(manga.source) is HttpSource

    suspend fun download(context: Context, manga: Manga, action: DownloadAction) = try {
        val wanted = withContext(Dispatchers.IO) {
            // Never opened, its chapters are not known yet.
            if (getChapters.await(manga.id).isEmpty()) updateFromRemote(manga, fetchDetails = false, fetchChapters = true)
            val readable = Injekt.get<EditionFinder>().readable(manga)
            val missing = getNextChapters.await(manga.id)
                .filter { readable(it.url, it.scanlator) }
                .distinctBy { if (it.chapterNumber >= 0) it.chapterNumber else -1.0 - it.id }
                .filterNot { downloads.isChapterDownloaded(it.name, it.scanlator, it.url, manga.ogTitle, manga.source) }
            when (action) {
                DownloadAction.NEXT_1_CHAPTER -> missing.take(1)
                DownloadAction.NEXT_5_CHAPTERS -> missing.take(5)
                DownloadAction.NEXT_10_CHAPTERS -> missing.take(10)
                else -> missing
            }.also { if (it.isNotEmpty()) downloads.downloadChapters(manga, it) }
        }
        context.toast(
            when (wanted.size) {
                0 -> context.getString(R.string.moku_download_none)
                1 -> context.getString(R.string.moku_downloading_one)
                else -> context.getString(R.string.moku_downloading_many, wanted.size)
            },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        context.toast(context.getString(R.string.moku_download_offline))
    }
}

/** Which downloads are erased, and that the chapters are still there. */
@Composable
fun DeleteDownloadsDialog(chapters: List<Chapter>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MokuDialog(
        title = chapters.singleOrNull()?.let { stringResource(R.string.moku_erase_one_title, chapterLabel(it.chapterNumber)) }
            ?: stringResource(R.string.moku_erase_many_title, chapters.size),
        text = stringResource(R.string.moku_erase_text),
        confirm = stringResource(R.string.moku_history_clear_yes),
        onConfirm = {
            onDismiss()
            onConfirm()
        },
        onDismiss = onDismiss,
    )
}
