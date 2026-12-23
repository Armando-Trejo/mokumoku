package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.SourceSetup
import app.mokumoku.data.SourceSetup.State
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.extension.ExtensionsScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * More sources, with one touch. With [hasLink], for who brings one: pasted here, or by touching it, and then it is in [address].
 * From where a [title] was missing it [startsNow], and at the end it goes back to look for it.
 */
class SourcesScreen(
    private val address: String? = null,
    private val hasLink: Boolean = address != null,
    private val startsNow: Boolean = false,
    private val title: String? = null,
) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val state by remember { Injekt.get<SourceSetup>() }.state.collectAsStateFlow()
        val heading = when {
            state is State.Ready || state is State.Nothing -> R.string.moku_sources_done
            state is State.WrongAddress -> R.string.moku_sources_not_done
            address != null -> R.string.moku_sources_found
            hasLink -> R.string.moku_have_link
            else -> R.string.moku_welcome_sources
        }
        MokuPage(stringResource(R.string.moku_sources_list), navigator::pop) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()) {
                Text(
                    stringResource(heading),
                    Modifier.padding(horizontal = MokuGutter).padding(top = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                // Once there is a result, only the result is said.
                val text = when (heading) {
                    R.string.moku_welcome_sources -> R.string.moku_expand_text
                    R.string.moku_sources_found -> R.string.moku_sources_found_text
                    else -> null
                }
                if (text != null) {
                    Text(
                        stringResource(text),
                        Modifier.padding(horizontal = MokuGutter, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (hasLink) {
                    SourcesChoice(address, onSearch = { navigator.push(SearchScreen()) })
                } else {
                    CatalogPicture()
                    ExpandCatalog(startsNow, title) { navigator.push(SearchScreen(title.orEmpty())) }
                    ShareSourcesRow()
                    MokuRow(
                        stringResource(R.string.moku_have_link),
                        icon = MokuIcons.Plus,
                        onClick = { navigator.push(SourcesScreen(hasLink = true)) },
                    )
                    MokuRow(
                        stringResource(R.string.moku_sources_one_by_one),
                        icon = MokuIcons.Swap,
                        onClick = { navigator.push(ExtensionsScreen()) },
                    )
                    MokuRow(
                        stringResource(R.string.moku_my_installed),
                        icon = MokuIcons.Check,
                        onClick = { navigator.push(ExtensionsScreen(isOnlyInstalled = true)) },
                    )
                }
            }
        }
    }
}

/** Shelves up to the ceiling: more to read. From "Give My Regards to Black Jack", by Shuho Sato. */
@Composable
fun CatalogPicture(ratio: Float = 1.9f) {
    val shape = RoundedCornerShape(18.dp)
    Image(
        painterResource(R.drawable.moku_library),
        null,
        Modifier.padding(horizontal = MokuGutter).padding(top = 8.dp, bottom = 18.dp).widthIn(max = 520.dp).fillMaxWidth()
            .aspectRatio(ratio).clip(shape).border(moku.line, moku.lineColor, shape),
        contentScale = ContentScale.Crop,
    )
}

/** One touch: the link comes from the project, so there is nothing to look for, copy or understand. */
@Composable
fun ExpandCatalog(startsNow: Boolean = false, title: String? = null, onSearch: (() -> Unit)? = null) {
    val setup = remember { Injekt.get<SourceSetup>() }
    val state by setup.state.collectAsStateFlow()
    val languages = remember { languageGroups() }
    // One language at a time, the first one alone: each brings many sources.
    var language by rememberSaveable { mutableIntStateOf(0) }
    var hasStarted by rememberSaveable { mutableStateOf(false) }
    fun expand(index: Int) {
        language = index
        setup.expand(languages[index].toSet())
    }
    LaunchedEffect(Unit) {
        setup.reset()
        if (startsNow && !hasStarted) {
            hasStarted = true
            expand(0)
        }
    }
    val isWorking = state is State.Looking || state is State.Adding
    val isDone = state is State.Ready || state is State.Nothing
    Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = MokuGutter), Arrangement.spacedBy(12.dp)) {
        SetupMessage(state)
        if (!isDone) {
            val hasFailed = state is State.Unavailable || state is State.Offline
            MokuPill(
                stringResource(if (hasFailed) R.string.moku_try_again else R.string.moku_expand),
                { expand(language) },
                Modifier.fillMaxWidth(),
                icon = if (hasFailed) null else MokuIcons.Plus,
                enabled = !isWorking,
                busy = isWorking,
                // There is nothing to do about it now, so going on stays the main button.
                filled = state !is State.Unavailable,
            )
            Text(
                stringResource(R.string.moku_expand_notice),
                Modifier.padding(bottom = 18.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            if (onSearch != null) {
                MokuPill(
                    stringResource(if (title == null) R.string.moku_search_manga else R.string.moku_search_again),
                    onSearch,
                    Modifier.fillMaxWidth(),
                    icon = MokuIcons.Search,
                )
            }
            languages.getOrNull(language + 1)?.let { next ->
                MokuPill(
                    stringResource(R.string.moku_expand_also, languageName(next).lowercase()),
                    { expand(language + 1) },
                    Modifier.fillMaxWidth(),
                    filled = false,
                )
            }
        }
    }
}

/** Where a title or its chapters are missing, the way out is always the same and starts at once. */
@Composable
fun ExpandPill(title: String) {
    val navigator = LocalNavigator.currentOrThrow
    MokuPill(
        stringResource(R.string.moku_expand),
        { navigator.push(SourcesScreen(startsNow = true, title = title)) },
        icon = MokuIcons.Plus,
        filled = false,
    )
}

/** How it goes, or [idle] while nothing has been asked. */
@Composable
private fun SetupMessage(state: State, idle: String? = null, isWrong: Boolean = false) {
    val message = when (state) {
        State.Idle -> idle
        State.Looking -> stringResource(R.string.moku_sources_looking)
        is State.Adding -> stringResource(R.string.moku_sources_adding, state.done, state.total)
        is State.Ready -> stringResource(R.string.moku_sources_ready, state.added) +
            if (state.failed > 0) " " + stringResource(R.string.moku_sources_failed, state.failed) else ""
        State.WrongAddress -> stringResource(R.string.moku_sources_wrong)
        State.Nothing -> stringResource(R.string.moku_sources_nothing)
        State.Unavailable -> stringResource(R.string.moku_expand_unavailable)
        State.Offline -> stringResource(R.string.moku_expand_offline)
    } ?: return
    Text(
        message,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
        color = if (isWrong || state is State.WrongAddress) colors.error else colors.onBackground,
    )
    if (state is State.Adding) ReadingProgress(state.done / state.total.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth())
}

/** Both kinds of Spanish are one choice here: repositories do not tell them apart. */
private fun languageGroups() = Injekt.get<MokuPreferences>().languages.groupBy { it.code.substringBefore('-') }.values.toList()

/** For who already has them: a friend turns on the same ones by touching the link. */
@Composable
private fun ShareSourcesRow() {
    val context = LocalContext.current
    val link by remember { Injekt.get<SourceSetup>().shareLink }.collectAsState(null)
    link?.let {
        MokuRow(
            stringResource(R.string.moku_share_sources),
            icon = MokuIcons.Share,
            summary = stringResource(R.string.moku_share_sources_summary),
            onClick = { context.sendText(context.getString(R.string.moku_share_sources_message, it)) },
        )
    }
}

private fun Context.sendText(text: String) =
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

/** Said wherever a work is missing: the usual reason is that it lives in a source that has not been added. */
@Composable
fun MissingWorkHint(title: String) {
    MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
        Text(stringResource(R.string.moku_not_here_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.moku_not_here_text),
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        ExpandPill(title)
    }
}

/** For who already has a link. One button that is always the next step: paste, activate, done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesChoice(initial: String?, onSearch: () -> Unit) {
    val setup = remember { Injekt.get<SourceSetup>() }
    val state by setup.state.collectAsStateFlow()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var address by rememberSaveable { mutableStateOf(initial?.let(SourceSetup::addressesIn).orEmpty().joinToString(" ")) }
    var isEmptyPaste by remember { mutableStateOf(false) }
    // The address itself says nothing to most people: it is only shown to who has to write or correct it.
    var isWriting by rememberSaveable { mutableStateOf(false) }
    val languages = remember { languageGroups() }
    var chosen by remember { mutableStateOf(languages.take(1).flatten().toSet()) }
    val isWorking = state is State.Looking || state is State.Adding

    // Back from the browser with the link copied, it is already in its place.
    val clipboard = remember { context.getSystemService<android.content.ClipboardManager>() }
    val isFront = LocalWindowInfo.current.isWindowFocused
    var seenUntil by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var isFound by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isFront) {
        val copiedAt = clipboard?.primaryClipDescription?.timestamp ?: 0
        if (!isFront || address.isNotEmpty() || copiedAt <= seenUntil) return@LaunchedEffect
        seenUntil = copiedAt
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (SourceSetup.isRepository(text)) {
            address = SourceSetup.addressesIn(text).joinToString(" ")
            isFound = true
        }
    }

    fun paste() {
        val clip = clipboard?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val found = SourceSetup.addressesIn(text)
        isEmptyPaste = found.isEmpty()
        isWriting = found.isEmpty()
        if (found.isNotEmpty()) {
            address = found.joinToString(" ")
            isFound = true
            setup.reset()
        }
    }

    LaunchedEffect(Unit) {
        setup.reset()
        if (address.isEmpty()) paste()
    }

    Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = MokuGutter), Arrangement.spacedBy(12.dp)) {
        if (isWriting) {
            MokuTextField(
                address,
                {
                    address = it.trim()
                    setup.reset()
                },
                stringResource(R.string.moku_repository_address),
                Modifier.padding(top = 8.dp),
                isLabelled = true,
                isWrong = state is State.WrongAddress || (isEmptyPaste && address.isEmpty()),
            )
        }
        if (languages.size > 1 && address.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                languages.forEach { group ->
                    val isOn = group.first() in chosen
                    MokuChip(
                        languageName(group),
                        isOn,
                        { if (!isWorking) chosen = if (isOn) (chosen - group.toSet()).ifEmpty { chosen } else chosen + group },
                    )
                }
            }
        }
        val hasNothing = isEmptyPaste && address.isEmpty()
        SetupMessage(
            state,
            when {
                hasNothing -> stringResource(R.string.moku_paste_nothing)
                isFound && address.isNotEmpty() -> stringResource(R.string.moku_address_found)
                else -> null
            },
            isWrong = hasNothing,
        )
        if (state !is State.Ready && state !is State.Nothing) {
            MokuPill(
                stringResource(
                    when {
                        address.isEmpty() -> R.string.moku_paste_address
                        state is State.WrongAddress -> R.string.moku_try_again
                        else -> R.string.moku_activate_all
                    },
                ),
                {
                    focus.clearFocus()
                    if (address.isEmpty()) paste() else setup.activate(address, chosen)
                },
                Modifier.fillMaxWidth().padding(top = 4.dp),
                enabled = !isWorking && (address.isEmpty() || SourceSetup.addressIn(address) != null),
                busy = isWorking,
            )
        }
        val isDone = state is State.Ready || state is State.Nothing
        if (isDone) {
            MokuPill(stringResource(R.string.moku_search_manga), onSearch, Modifier.fillMaxWidth().padding(top = 4.dp), icon = MokuIcons.Search)
        }
        if (address.isNotEmpty() && !isWorking && !isDone) {
            TextAction(stringResource(R.string.moku_paste_another), {
                address = ""
                paste()
            }, Modifier.align(Alignment.CenterHorizontally))
        }
        // Said when it matters: with a link in place, before turning it on.
        if (address.isNotEmpty() && !isDone) {
            Text(
                stringResource(R.string.moku_sources_notice, SourceSetup.ownersOf(address)),
                Modifier.padding(bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun languageName(group: List<MangaLanguage>): String =
    if (group.first().code.startsWith("es")) stringResource(R.string.moku_spanish) else stringResource(group.first().label)
