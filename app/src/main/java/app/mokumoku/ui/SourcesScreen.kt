package app.mokumoku.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.SourceSetup
import app.mokumoku.data.SourceSetup.State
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
        MokuPage(stringResource(R.string.moku_other_sources), navigator::pop) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()) {
                Text(
                    stringResource(R.string.moku_welcome_sources_text),
                    Modifier.padding(horizontal = MokuGutter, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
                SourcesChoice(address)
                MokuRow(
                    stringResource(R.string.moku_sources_one_by_one),
                    icon = MokuIcons.Swap,
                    summary = stringResource(R.string.moku_sources_one_by_one_summary),
                    onClick = { navigator.push(ExtensionsScreen()) },
                )
            }
        }
    }
}

/** One button that is always the next step: paste, activate, done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesChoice(initial: String? = null) {
    val setup = remember { Injekt.get<SourceSetup>() }
    val state by setup.state.collectAsStateFlow()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var address by rememberSaveable { mutableStateOf(initial?.let(SourceSetup::addressIn).orEmpty()) }
    var isEmptyPaste by remember { mutableStateOf(false) }
    // Once there it stays, also while it is emptied to write another.
    var isWriting by rememberSaveable { mutableStateOf(address.isNotEmpty()) }
    // Both kinds of Spanish are one choice here: repositories do not tell them apart.
    val languages = remember {
        Injekt.get<MokuPreferences>().languages.groupBy { it.code.substringBefore('-') }.values.toList()
    }
    var chosen by remember { mutableStateOf(languages.take(1).flatten().toSet()) }
    val isWorking = state is State.Looking || state is State.Adding
    LaunchedEffect(Unit) { setup.reset() }

    fun paste() {
        val clip = context.getSystemService<android.content.ClipboardManager>()?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val found = SourceSetup.addressIn(text)
        isEmptyPaste = found == null
        isWriting = true
        if (found != null) {
            address = found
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
        if (languages.size > 1) {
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
            State.Idle -> stringResource(R.string.moku_paste_nothing).takeIf { isEmptyPaste && address.isEmpty() }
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
                color = if (state is State.WrongAddress || state is State.Idle) colors.error else colors.onBackground,
            )
        }
        (state as? State.Adding)?.let { ReadingProgress(it.done / it.total.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth()) }
        if (state !is State.Ready && state !is State.Nothing) {
            MokuPill(
                stringResource(if (address.isEmpty()) R.string.moku_paste_address else R.string.moku_activate_all),
                {
                    focus.clearFocus()
                    if (address.isEmpty()) paste() else SourceSetup.addressIn(address)?.let { setup.activate(it, chosen) }
                },
                Modifier.fillMaxWidth().padding(top = 4.dp),
                enabled = !isWorking && (address.isEmpty() || SourceSetup.addressIn(address) != null),
                busy = isWorking,
            )
        }
        if (address.isNotEmpty() && !isWorking) {
            TextAction(stringResource(R.string.moku_paste_another), {
                address = ""
                paste()
            })
        }
        Text(
            stringResource(R.string.moku_sources_notice),
            Modifier.padding(bottom = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun languageName(group: List<MangaLanguage>): String =
    if (group.first().code.startsWith("es")) stringResource(R.string.moku_spanish) else stringResource(group.first().label)
