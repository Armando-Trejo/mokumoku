package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import app.mokumoku.theme.MokuMark
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.extension.ExtensionsScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** More sources. Opened from Ajustes or by touching the "add" link of a repository, which brings its address. */
class SourcesScreen(private val address: String? = null) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val state by remember { Injekt.get<SourceSetup>() }.state.collectAsStateFlow()
        val title = when {
            state is State.Ready || state is State.Nothing -> R.string.moku_sources_done
            state is State.WrongAddress -> R.string.moku_sources_not_done
            address != null -> R.string.moku_sources_found
            else -> R.string.moku_welcome_sources
        }
        MokuPage(stringResource(R.string.moku_other_sources), navigator::pop) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()) {
                Text(
                    stringResource(title),
                    Modifier.padding(horizontal = MokuGutter).padding(top = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                // Once there is a result, only the result is said.
                if (title == R.string.moku_welcome_sources || title == R.string.moku_sources_found) {
                    Text(
                        stringResource(if (address == null) R.string.moku_welcome_sources_text else R.string.moku_sources_found_text),
                        Modifier.padding(horizontal = MokuGutter, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                    if (address == null) SourceSteps()
                }
                SourcesChoice(address, onSearch = { navigator.push(SearchScreen()) })
                ShareSourcesRow()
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

/** The whole thing at a glance: three drawings with two or three words each. No technical word is needed to follow them. */
@Composable
fun SourceSteps() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MokuGutter).padding(top = 10.dp, bottom = 18.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Step(1, R.string.moku_source_step_one) {
            Icon(MokuIcons.Comment, null, Modifier.size(30.dp), colors.onBackground)
            Bar(Modifier.fillMaxWidth(.8f))
        }
        Step(2, R.string.moku_source_step_two) {
            Icon(MokuIcons.Globe, null, Modifier.size(30.dp), colors.onBackground)
            Bar(Modifier.fillMaxWidth(.8f))
        }
        Step(3, R.string.moku_source_step_three) {
            MokuMark(24.dp)
            Box(Modifier.fillMaxWidth(.8f).height(20.dp).clip(CircleShape).background(colors.primary), Alignment.Center) {
                Icon(MokuIcons.Check, null, Modifier.size(13.dp), colors.onPrimary)
            }
        }
    }
}

@Composable
private fun RowScope.Step(number: Int, title: Int, drawing: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().height(96.dp).clip(shape).background(colors.surfaceContainerLow)
                .halftone(ToneFrom.BottomEnd, alpha = .6f)
                .border(moku.line, moku.lineColor, shape).padding(horizontal = 12.dp).clearAndSetSemantics {},
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
            drawing,
        )
        Text(
            "$number. ${stringResource(title)}",
            Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Bar(modifier: Modifier) = Box(modifier.height(6.dp).clip(CircleShape).background(colors.outline))

/** For who has nobody to ask: how to find them alone. */
@Composable
private fun SourceHelp(onDismiss: () -> Unit) = MokuSheet(onDismiss, stringResource(R.string.moku_source_help_title)) {
    listOf(
        R.string.moku_help_repository to R.string.moku_help_repository_text,
        R.string.moku_help_copy to R.string.moku_help_copy_text,
        R.string.moku_help_paste to R.string.moku_help_paste_text,
        R.string.moku_help_safe to R.string.moku_help_safe_text,
    ).forEach { (question, answer) ->
        Column(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
            Text(stringResource(question), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(answer),
                Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** Said wherever a work is missing: the usual reason is that it lives in a source that has not been added. */
@Composable
fun MissingWorkHint(modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.currentOrThrow
    MokuCard(modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
        Text(stringResource(R.string.moku_not_here_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.moku_not_here_text),
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        MokuPill(stringResource(R.string.moku_add_source), { navigator.push(SourcesScreen()) }, icon = MokuIcons.Plus, filled = false)
    }
}

/** One button that is always the next step: paste, activate, done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesChoice(initial: String? = null, onSearch: (() -> Unit)? = null) {
    val setup = remember { Injekt.get<SourceSetup>() }
    val state by setup.state.collectAsStateFlow()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var address by rememberSaveable { mutableStateOf(initial?.let(SourceSetup::addressesIn).orEmpty().joinToString(" ")) }
    var isEmptyPaste by remember { mutableStateOf(false) }
    // The address itself says nothing to most people: it is only shown to who has to write or correct it.
    var isWriting by rememberSaveable { mutableStateOf(false) }
    // Both kinds of Spanish are one choice here: repositories do not tell them apart.
    val languages = remember {
        Injekt.get<MokuPreferences>().languages.groupBy { it.code.substringBefore('-') }.values.toList()
    }
    var chosen by remember { mutableStateOf(languages.take(1).flatten().toSet()) }
    val isWorking = state is State.Looking || state is State.Adding
    LaunchedEffect(Unit) { setup.reset() }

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
        val message = when (val now = state) {
            State.Idle -> when {
                isEmptyPaste && address.isEmpty() -> stringResource(R.string.moku_paste_nothing)
                isFound && address.isNotEmpty() -> stringResource(R.string.moku_address_found)
                else -> null
            }
            State.Looking -> stringResource(R.string.moku_sources_looking)
            is State.Adding -> stringResource(R.string.moku_sources_adding, now.done, now.total)
            is State.Ready -> stringResource(R.string.moku_sources_ready, now.added) +
                if (now.failed > 0) " " + stringResource(R.string.moku_sources_failed, now.failed) else ""
            State.WrongAddress -> stringResource(R.string.moku_sources_wrong)
            State.Nothing -> stringResource(R.string.moku_sources_nothing)
        }
        if (message != null) {
            Text(
                message,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
                color = if (state is State.WrongAddress || address.isEmpty()) colors.error else colors.onBackground,
            )
        }
        (state as? State.Adding)?.let { ReadingProgress(it.done / it.total.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth()) }
        val isAsking = address.isEmpty()
        if (isAsking) {
            MokuPill(
                stringResource(R.string.moku_ask_friend),
                { context.sendText(context.getString(R.string.moku_ask_friend_message)) },
                Modifier.fillMaxWidth().padding(top = 4.dp),
                icon = MokuIcons.Comment,
            )
        }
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
                Modifier.fillMaxWidth().padding(top = if (isAsking) 0.dp else 4.dp),
                filled = !isAsking,
                enabled = !isWorking && (address.isEmpty() || SourceSetup.addressIn(address) != null),
                busy = isWorking,
            )
        }
        val isDone = state is State.Ready || state is State.Nothing
        if (isDone && onSearch != null) {
            MokuPill(stringResource(R.string.moku_search_manga), onSearch, Modifier.fillMaxWidth().padding(top = 4.dp), icon = MokuIcons.Search)
        }
        if (address.isNotEmpty() && !isWorking && !isDone) {
            TextAction(stringResource(R.string.moku_paste_another), {
                address = ""
                paste()
            }, Modifier.align(Alignment.CenterHorizontally))
        }
        // Said when it matters: with a link in place, before turning it on.
        if (address.isNotEmpty()) {
            if (state !is State.Ready) {
                Text(
                    stringResource(R.string.moku_sources_notice, SourceSetup.ownersOf(address)),
                    Modifier.padding(bottom = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            var isHelpOpen by rememberSaveable { mutableStateOf(false) }
            TextAction(stringResource(R.string.moku_source_help), { isHelpOpen = true }, Modifier.align(Alignment.CenterHorizontally), colors.onBackground)
            if (isHelpOpen) SourceHelp { isHelpOpen = false }
        }
    }
}

@Composable
private fun languageName(group: List<MangaLanguage>): String =
    if (group.first().code.startsWith("es")) stringResource(R.string.moku_spanish) else stringResource(group.first().label)
