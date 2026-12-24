package app.mokumoku.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.ChapterNotices
import app.mokumoku.data.MokuStore
import app.mokumoku.data.NewChapters
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.Traces
import app.mokumoku.data.chapterLabel
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.manga.model.Manga
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything read on this device, by day, and what to do so that it is not. */
class HistoryScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val traces = remember { Injekt.get<Traces>() }
        val works by traces.works.collectAsState(null)
        val traceless by traces.traceless.collectAsState(emptyList())
        var chosen by remember { mutableStateOf<Pair<Long, String>?>(null) }
        var askAll by rememberSaveable { mutableStateOf(false) }

        MokuPage(
            stringResource(R.string.moku_history),
            navigator::pop,
            actions = {
                if (!works.isNullOrEmpty()) {
                    MokuIconButton(MokuIcons.Trash, stringResource(R.string.moku_history_clear), { askAll = true })
                }
            },
        ) {
            val current = works
            when {
                current == null -> Spinner(modifier = Modifier.align(Alignment.Center))
                current.isEmpty() && traceless.isEmpty() -> EmptyState(
                    "歴",
                    stringResource(R.string.moku_history_empty_title),
                    stringResource(R.string.moku_history_empty_text),
                    Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item("note") {
                        Text(
                            stringResource(if (current.isEmpty()) R.string.moku_history_empty_text else R.string.moku_history_note),
                            Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    current.groupBy { it.last.day() }.forEach { (day, read) ->
                        item("day$day", "day") {
                            Tag(dayLabel(day), Modifier.padding(start = MokuGutter, top = 18.dp, bottom = 4.dp))
                        }
                        items(read.map { it.last }, { it.mangaId }, { "work" }) { work ->
                            WorkLine(
                                work.coverData,
                                work.title,
                                stringResource(R.string.moku_history_chapter, chapterLabel(work.chapterNumber)),
                                { navigator.push(MangaScreen(work.mangaId, fromSource = true)) },
                            ) { chosen = work.mangaId to work.title }
                        }
                    }
                    if (traceless.isNotEmpty()) {
                        item("traceless") {
                            Column(Modifier.padding(top = 26.dp)) {
                                SectionTitle(stringResource(R.string.moku_traceless), seal = "影")
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                        items(traceless, { "t${it.id}" }, { "work" }) { work: Manga ->
                            WorkLine(
                                work,
                                work.title,
                                stringResource(R.string.moku_traceless_on),
                                { navigator.push(MangaScreen(work.id, fromSource = true)) },
                            ) { chosen = work.id to work.title }
                        }
                    }
                }
            }
        }
        chosen?.let { (id, title) -> TracesSheet(id, title) { chosen = null } }
        if (askAll) {
            val done = stringResource(R.string.moku_history_cleared)
            MokuDialog(
                stringResource(R.string.moku_history_clear_title),
                stringResource(R.string.moku_history_clear_text),
                stringResource(R.string.moku_history_clear_yes),
                {
                    askAll = false
                    scope.launch {
                        withContext(NonCancellable) { traces.forgetAll() }
                        context.toast(done)
                    }
                },
                { askAll = false },
            )
        }
    }

    private fun HistoryWithRelations.day(): Long =
        Instant.ofEpochMilli(readAt?.time ?: 0).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    @Composable
    private fun dayLabel(day: Long): String {
        val today = LocalDate.now().toEpochDay()
        return when (day) {
            today -> stringResource(R.string.moku_today)
            today - 1 -> stringResource(R.string.moku_yesterday)
            else -> epochDayLabel(day)
        }
    }

    @Composable
    private fun WorkLine(cover: Any?, title: String, detail: String, onOpen: () -> Unit, onMore: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
                .padding(start = MokuGutter, end = 10.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(cover, title, Modifier.width(52.dp), 10.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            MokuIconButton(MokuIcons.More, stringResource(R.string.moku_history_of, title), onMore)
        }
    }
}

/** What one work leaves behind. The same sheet in the start page, the history and the page of the work. */
@Composable
fun TracesSheet(mangaId: Long, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val traces = remember { Injekt.get<Traces>() }
    val works by traces.works.collectAsState(emptyList())
    val traceless by traces.traceless.collectAsState(emptyList())
    val isTraceless = traceless.any { it.id == mangaId }
    val forgotten = stringResource(R.string.moku_history_removed)
    // Leaving the sheet must not stop it halfway.
    fun change(isOn: Boolean) {
        scope.launch { withContext(NonCancellable) { traces.setTraceless(mangaId, isOn) } }
    }
    val newChapters = remember { Injekt.get<NewChapters>() }
    var notices by remember { mutableStateOf(newChapters.notices) }
    val muted by newChapters.mutedFlow.collectAsState(emptySet())
    val askNotices = rememberNoticePermission()
    fun announce(isOn: Boolean) {
        newChapters.setMuted(mangaId, !isOn)
        if (!isOn) return
        // With all the notices off, this switch alone would promise something that never comes.
        if (notices == ChapterNotices.OFF) newChapters.setNotices(context, ChapterNotices.WIFI)
        notices = newChapters.notices
        askNotices()
    }
    MokuSheet(onDismiss, title) {
        val isAnnounced = notices != ChapterNotices.OFF && mangaId !in muted
        MokuRow(
            stringResource(R.string.moku_announce),
            icon = MokuIcons.Bell,
            summary = stringResource(R.string.moku_announce_summary),
            onClick = { announce(!isAnnounced) },
            trailing = { MokuSwitch(isAnnounced, ::announce) },
        )
        if (works.any { mangaId in it.ids }) {
            MokuRow(
                stringResource(R.string.moku_history_remove),
                icon = MokuIcons.Trash,
                summary = stringResource(R.string.moku_history_remove_summary),
                onClick = {
                    scope.launch {
                        withContext(NonCancellable) { traces.forget(mangaId) }
                        context.toast(forgotten)
                        onDismiss()
                    }
                },
                trailing = {},
            )
        }
        MokuRow(
            stringResource(R.string.moku_traceless_read),
            icon = MokuIcons.Lock,
            summary = stringResource(R.string.moku_traceless_summary),
            onClick = { change(!isTraceless) },
            trailing = { MokuSwitch(isTraceless, ::change) },
        )
    }
}

/** What other people find when they open this profile. */
class VisibilityScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val profile by remember { Injekt.get<MokuStore>() }.profile.collectAsState()
        val isShared by remember { Injekt.get<MokuPreferences>() }.shareDiary.collectAsState()
        SettingsPage(R.string.moku_visible, navigator::pop) {
            if (profile.isPrivate) {
                Note(R.string.moku_visible_private)
                MokuRow(
                    stringResource(R.string.moku_account),
                    icon = MokuIcons.Lock,
                    summary = stringResource(R.string.moku_private_diary_on),
                    onClick = { navigator.push(AccountScreen()) },
                )
            } else {
                Choice(R.string.moku_visible_favorites, R.string.moku_visible_favorites_summary, !profile.hidesFavorites) {
                    social.setFavoritesHidden(!it)
                }
                Choice(R.string.moku_visible_diary, R.string.moku_visible_diary_summary, !profile.hidesDiary) {
                    social.setDiaryHidden(!it)
                }
                if (!profile.hidesDiary) {
                    Choice(R.string.moku_share_diary, R.string.moku_share_diary_summary, isShared, social::setSharing)
                }
                Note(R.string.moku_visible_note)
            }
            MokuRow(
                stringResource(R.string.moku_history),
                icon = MokuIcons.Clock,
                summary = stringResource(R.string.moku_history_summary),
                onClick = { navigator.push(HistoryScreen()) },
            )
        }
    }

    @Composable
    private fun Choice(title: Int, summary: Int, isOn: Boolean, onChange: (Boolean) -> Unit) = MokuRow(
        stringResource(title),
        summary = stringResource(summary),
        onClick = { onChange(!isOn) },
        trailing = { MokuSwitch(isOn, onChange) },
    )

    @Composable
    private fun Note(text: Int) = Text(
        stringResource(text),
        Modifier.padding(horizontal = MokuGutter, vertical = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
    )
}
