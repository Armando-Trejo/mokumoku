package app.mokumoku.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.DiaryEntry
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SameWorks
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.data.toWorkRef
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import app.mokumoku.theme.Cover
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.StarsInput
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.time.LocalDate

private const val REVIEW_LENGTH = 1000

/**
 * Stars, reread, spoiler, a panel and a couple of lines. The same sheet everywhere a work is logged.
 * The button says whether others are going to see it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntrySheet(
    work: WorkRef,
    onDismiss: () -> Unit,
    entry: DiaryEntry? = null,
    heading: String? = null,
    /** What the note says before anything is written. */
    note: String = "",
    startsAsReread: Boolean = false,
) {
    val social = remember { Injekt.get<SocialRepository>() }
    val store = remember { Injekt.get<MokuStore>() }
    val panels by store.panels.collectAsState()
    val context = LocalContext.current
    val today = LocalDate.now().toEpochDay()
    var rating by rememberSaveable { mutableDoubleStateOf(entry?.rating ?: 0.0) }
    var reread by rememberSaveable { mutableStateOf(entry?.reread ?: startsAsReread) }
    var spoiler by rememberSaveable { mutableStateOf(entry?.spoiler ?: false) }
    var hidden by rememberSaveable { mutableStateOf(entry?.hidden ?: false) }
    var review by rememberSaveable { mutableStateOf(entry?.review ?: note) }
    var day by rememberSaveable { mutableLongStateOf(entry?.day ?: today) }
    var panelId by rememberSaveable { mutableStateOf(entry?.panelId) }
    var askDelete by remember { mutableStateOf(false) }
    val workPanels = panels.filter { it.work.canonicalId == work.canonicalId }

    val isShared = remember { social.canPost && social.user.value != null }
    val isSeen = isShared && !hidden && (entry == null || entry.hidden)
    val saved = stringResource(if (isSeen) R.string.moku_published else R.string.moku_entry_saved)
    MokuSheet(
        onDismiss,
        // In sight also with the keyboard open.
        footer = {
            MokuPill(
                stringResource(if (isSeen) R.string.moku_publish else R.string.moku_save),
                {
                    val panel = workPanels.firstOrNull { it.id == panelId }
                    social.saveEntry(
                        (entry ?: DiaryEntry(work = work, day = day)).copy(
                            day = day,
                            rating = rating,
                            reread = reread,
                            spoiler = spoiler,
                            hidden = hidden,
                            review = review.trim(),
                            panelId = panel?.id,
                            panelUrl = panel?.url,
                        ),
                    )
                    context.toast(saved)
                    onDismiss()
                },
                Modifier.fillMaxWidth(),
            )
        },
    ) {
        Row(
            Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(work.coverUrl, work.title, Modifier.width(62.dp), 12.dp)
            Column(Modifier.weight(1f)) {
                Tag(heading ?: stringResource(if (entry == null) R.string.moku_log_reading else R.string.moku_edit_entry))
                Spacer(Modifier.height(4.dp))
                Text(work.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        StarsInput(rating, { rating = it }, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp))
        FlowRow(
            Modifier.padding(horizontal = MokuGutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MokuChip(stringResource(R.string.moku_reread), reread, { reread = !reread }, icon = MokuIcons.Reread)
            MokuChip(stringResource(R.string.moku_has_spoiler), spoiler, { spoiler = !spoiler }, icon = MokuIcons.Flag)
            MokuChip(stringResource(R.string.moku_only_me), hidden, { hidden = !hidden }, icon = MokuIcons.Lock)
        }
        Spacer(Modifier.height(14.dp))
        MokuTextField(
            review,
            { review = it },
            stringResource(R.string.moku_review_hint),
            Modifier.padding(horizontal = MokuGutter),
            singleLine = false,
            minLines = 3,
            maxLength = REVIEW_LENGTH,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (workPanels.isNotEmpty()) {
            Tag(
                stringResource(R.string.moku_attach_panel),
                Modifier.padding(start = MokuGutter, top = 18.dp, bottom = 8.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(workPanels, key = { it.id }) { panel ->
                    val chosen = panel.id == panelId
                    val shape = RoundedCornerShape(14.dp)
                    val label = stringResource(R.string.moku_panel_of, work.title, panel.chapter)
                    AsyncImage(
                        File(panel.path),
                        null,
                        Modifier.size(86.dp).clip(shape)
                            .border(if (chosen) 3.dp else 1.dp, if (chosen) colors.onBackground else colors.outlineVariant, shape)
                            .clickable(role = Role.Checkbox) { panelId = if (chosen) null else panel.id }
                            .semantics {
                                contentDescription = label
                                selected = chosen
                            },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Tag(stringResource(R.string.moku_entry_day))
                Text(
                    when (day) {
                        today -> stringResource(R.string.moku_today)
                        today - 1 -> stringResource(R.string.moku_yesterday)
                        else -> epochDayLabel(day)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            MokuIconButton(MokuIcons.Minus, stringResource(R.string.moku_day_before), { day-- }, style = IconStyle.Outlined)
            MokuIconButton(
                MokuIcons.Plus,
                stringResource(R.string.moku_day_after),
                { day++ },
                style = IconStyle.Outlined,
                enabled = day < today,
            )
        }
        if (entry != null) {
            TextAction(stringResource(R.string.moku_delete_entry), { askDelete = true }, Modifier.align(Alignment.CenterHorizontally))
        }
    }
    if (askDelete && entry != null) {
        MokuDialog(
            stringResource(R.string.moku_delete_entry_title),
            stringResource(R.string.moku_delete_entry_text),
            stringResource(R.string.moku_delete),
            {
                social.deleteEntry(entry)
                askDelete = false
                onDismiss()
            },
            { askDelete = false },
        )
    }
}

/** How many of the works read without saving them are offered. */
private const val RECENT = 40

/** Looks for a work in what the person already saved, read or reviewed, and then in the catalogue. */
@Composable
fun WorkPickerSheet(title: String, onPick: (WorkRef) -> Unit, onDismiss: () -> Unit) {
    val canonical = remember { Injekt.get<CanonicalResolver>() }
    val store = remember { Injekt.get<MokuStore>() }
    var query by rememberSaveable { mutableStateOf("") }
    var library by remember { mutableStateOf<List<WorkRef>>(emptyList()) }
    var found by remember { mutableStateOf<List<WorkRef>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val getManga = Injekt.get<GetManga>()
        val saved = Injekt.get<GetLibraryManga>().await().sortedByDescending { it.lastRead }.map { it.manga }
        val read = Injekt.get<GetHistory>().subscribe("", null, null, null).first()
            .map { it.mangaId }.distinct().take(RECENT).mapNotNull { getManga.await(it) }
        library = Injekt.get<SameWorks>().together(saved + read) { it.id }
            .map { copies -> copies.first().let { it.toWorkRef(canonical.peek(it)) } } + store.diary.value.map { it.work }
    }
    LaunchedEffect(query) {
        found = emptyList()
        isSearching = query.trim().length > 1
        if (!isSearching) return@LaunchedEffect
        delay(350)
        val sources = Injekt.get<SourceManager>()
        sources.isInitialized.first { it }
        val native = sources.get(MangaDexNative.ID) as MangaDexNative
        found = try {
            native.getSearchManga(1, query.trim(), native.getFilterList()).mangas.map {
                WorkRef(
                    MokuMemo.from(it.memo).canonicalId ?: CanonicalResolver.titleId(it.title),
                    it.title,
                    it.thumbnail_url,
                    native.id,
                    it.url,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        isSearching = false
    }

    val wanted = CanonicalResolver.normalize(query)
    val shown = (library.filter { CanonicalResolver.normalize(it.title).contains(wanted) } + found).distinctBy { it.canonicalId }
    MokuSheet(onDismiss, title, scrollable = false, isToEdge = true) {
        MokuTextField(
            query,
            { query = it },
            stringResource(R.string.moku_search_hint),
            Modifier.padding(horizontal = MokuGutter),
            icon = MokuIcons.Search,
        )
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 500.dp).padding(top = 10.dp),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            items(shown, key = { it.canonicalId }) { work ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(work) }
                        .padding(horizontal = MokuGutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(work.coverUrl, work.title, Modifier.width(46.dp), 10.dp)
                    Text(work.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) {
                    if (isSearching) {
                        Spinner()
                    } else if (shown.isEmpty()) {
                        Text(
                            if (query.isBlank()) {
                                stringResource(R.string.moku_picker_hint)
                            } else {
                                stringResource(R.string.moku_no_results_title, query.trim())
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
