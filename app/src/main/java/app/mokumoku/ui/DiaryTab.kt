package app.mokumoku.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.DiaryEntry
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.Stars
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.TabOptions
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data object DiarioTab : Tab {
    private fun readResolve(): Any = DiarioTab

    private val toTop = Channel<Unit>(Channel.CONFLATED)

    override val options: TabOptions
        @Composable get() = TabOptions(2u, stringResource(R.string.moku_tab_diary), rememberVectorPainter(MokuIcons.Diary))

    override suspend fun onReselect(navigator: Navigator) {
        toTop.send(Unit)
    }

    @Composable
    override fun Content() {
        val diary by remember { Injekt.get<MokuStore>() }.diary.collectAsState()
        val social = remember { Injekt.get<SocialRepository>() }
        val navigator = LocalNavigator.currentOrThrow
        val list = rememberLazyListState()
        var isPicking by remember { mutableStateOf(false) }
        var logging by remember { mutableStateOf<WorkRef?>(null) }
        var editing by remember { mutableStateOf<DiaryEntry?>(null) }
        LaunchedEffect(Unit) { toTop.receiveAsFlow().collect { list.animateScrollToItem(0) } }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.fillMaxSize().grain().statusBarsPadding()) {
                TabHeader(stringResource(R.string.moku_tab_diary)) {
                    if (social.cloud.isAvailable) {
                        NoticesButton(Modifier.padding(end = 8.dp), IconStyle.Outlined)
                        MokuIconButton(
                            MokuIcons.People,
                            stringResource(R.string.moku_community_title),
                            { navigator.push(CommunityScreen()) },
                            Modifier.padding(end = 8.dp),
                            IconStyle.Outlined,
                        )
                    }
                    MokuIconButton(
                        MokuIcons.Plus,
                        stringResource(R.string.moku_log_reading),
                        { isPicking = true },
                        Modifier.padding(end = 10.dp),
                        IconStyle.Outlined,
                    )
                }
                if (diary.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyState(
                                "記",
                                stringResource(R.string.moku_diary_empty_title),
                                stringResource(R.string.moku_diary_empty_text),
                                action = stringResource(R.string.moku_log_reading),
                                onAction = { isPicking = true },
                            )
                            TextAction(stringResource(R.string.moku_diary_history), { navigator.push(HistoryScreen()) })
                        }
                    }
                } else {
                    val months = remember(diary) { diary.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.day)) }.toList() }
                    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 32.dp)) {
                        months.forEachIndexed { index, (month, entries) ->
                            item(month.toString()) {
                                Column(Modifier.padding(horizontal = MokuGutter)) {
                                    if (index > 0) BrushLine(Modifier.padding(top = 16.dp))
                                    Text(
                                        month.format(DateTimeFormatter.ofPattern("LLLL yyyy"))
                                            .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                                        Modifier.padding(top = 12.dp, bottom = 4.dp),
                                        style = MaterialTheme.typography.headlineSmall,
                                    )
                                }
                            }
                            items(entries, key = { it.id }) { DiaryRow(it, Modifier.animateItem()) { editing = it } }
                        }
                    }
                }
            }
        }
        if (isPicking) {
            WorkPickerSheet(
                stringResource(R.string.moku_what_did_you_read),
                onPick = {
                    isPicking = false
                    logging = it
                },
                onDismiss = { isPicking = false },
            )
        }
        logging?.let { work ->
            EntrySheet(work, { logging = null }, startsAsReread = diary.any { it.work.canonicalId == work.canonicalId })
        }
        editing?.let { EntrySheet(it.work, { editing = null }, it) }
    }
}

@Composable
fun DiaryRow(entry: DiaryEntry, modifier: Modifier = Modifier, hideSpoiler: Boolean = false, onClick: () -> Unit) {
    val date = LocalDate.ofEpochDay(entry.day)
    var isRevealed by remember(entry.id) { mutableStateOf(!(hideSpoiler && entry.spoiler)) }
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MokuGutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.width(38.dp).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall)
            Text(
                date.format(DateTimeFormatter.ofPattern("LLL")).trimEnd('.').uppercase(),
                style = MokuMeta,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Cover(entry.work.coverUrl, entry.work.title, Modifier.width(66.dp), 12.dp)
        Column(Modifier.weight(1f)) {
            Text(entry.work.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(
                Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (entry.rating > 0) Stars(entry.rating)
                if (entry.reread) {
                    Icon(MokuIcons.Reread, null, Modifier.size(15.dp))
                    Tag(stringResource(R.string.moku_reread))
                }
                if (entry.hidden) {
                    Icon(MokuIcons.Lock, null, Modifier.size(15.dp))
                    Tag(stringResource(R.string.moku_only_me))
                }
            }
            if (entry.review.isNotBlank()) {
                if (isRevealed) {
                    Text(
                        entry.review,
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    SpoilerVeil { isRevealed = true }
                }
            }
            val panel: Any? = rememberPanelImage(entry)
            if (panel != null && isRevealed) {
                Spacer(Modifier.height(10.dp))
                AsyncImage(
                    panel,
                    stringResource(R.string.moku_panel_of, entry.work.title, ""),
                    Modifier.fillMaxWidth().heightIn(max = 190.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun rememberPanelImage(entry: DiaryEntry): Any? {
    val panels by remember { Injekt.get<MokuStore>() }.panels.collectAsState()
    return panels.firstOrNull { it.id == entry.panelId }?.let { File(it.path) } ?: entry.panelUrl
}

@Composable
fun SpoilerVeil(onReveal: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onReveal).heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MokuIcons.Lock, null, Modifier.size(16.dp), colors.onSurfaceVariant)
        Text(
            stringResource(R.string.moku_show_spoiler),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
    }
}
