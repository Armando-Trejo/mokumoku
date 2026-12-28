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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import app.mokumoku.data.Avatars
import app.mokumoku.data.Friend
import app.mokumoku.data.Report
import app.mokumoku.data.ReportedContent
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.UseStats
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.updater.GITHUB_REPO
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What is kept and who sees it, and how to behave. The long version is in the repository. */
class PrivacyScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val uri = LocalUriHandler.current
        SettingsPage(R.string.moku_privacy_and_rules, navigator::pop) {
            SectionTitle(stringResource(R.string.moku_privacy), seal = "秘")
            Point(R.string.moku_privacy_guest, R.string.moku_privacy_guest_text)
            Point(R.string.moku_privacy_account, R.string.moku_privacy_account_text)
            Point(R.string.moku_privacy_visible, R.string.moku_privacy_visible_text)
            Point(R.string.moku_privacy_services, R.string.moku_privacy_services_text)
            Point(R.string.moku_privacy_delete, R.string.moku_privacy_delete_text)
            ShareUse()
            BrushLine(Modifier.padding(horizontal = MokuGutter, vertical = 22.dp))
            SectionTitle(stringResource(R.string.moku_rules), seal = "和")
            Point(R.string.moku_rules_respect, R.string.moku_rules_respect_text)
            Point(R.string.moku_rules_safe, R.string.moku_rules_safe_text)
            Point(R.string.moku_rules_spoilers, R.string.moku_rules_spoilers_text)
            Point(R.string.moku_rules_spam, R.string.moku_rules_spam_text)
            Point(R.string.moku_rules_after, R.string.moku_rules_after_text)
            Spacer(Modifier.height(18.dp))
            MokuRow(
                stringResource(R.string.moku_contact),
                icon = MokuIcons.Comment,
                summary = stringResource(R.string.moku_contact_text),
                onClick = { uri.openUri("https://github.com/$GITHUB_REPO/issues") },
            )
            MokuRow(
                stringResource(R.string.moku_source_code),
                icon = MokuIcons.Globe,
                summary = "github.com/$GITHUB_REPO",
                onClick = { uri.openUri("https://github.com/$GITHUB_REPO") },
            )
        }
    }

    /** Without an account nothing is sent, so there is nothing to turn off. */
    @Composable
    private fun ShareUse() {
        val user by remember { Injekt.get<SocialRepository>() }.user.collectAsStateFlow()
        val stats = remember { Injekt.get<UseStats>() }
        val isShared by stats.isShared.collectAsState()
        if (user == null) return
        MokuRow(
            stringResource(R.string.moku_share_use),
            summary = stringResource(R.string.moku_share_use_text),
            onClick = { stats.setShared(!isShared) },
            trailing = { MokuSwitch(isShared, stats::setShared) },
        )
    }

    @Composable
    private fun Point(title: Int, text: Int) {
        Column(
            Modifier.padding(horizontal = MokuGutter, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

class DeleteAccountScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val hasPassword = remember { social.cloud.hasPassword }
        // Never written to saved state.
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<Int?>(null) }
        val done = stringResource(R.string.moku_delete_done)

        fun delete() {
            if (busy) return
            scope.launch {
                busy = true
                error = null
                try {
                    if (hasPassword) {
                        social.cloud.confirmWithPassword(password)
                    } else {
                        social.cloud.confirmWithGoogle(context.findActivity() ?: return@launch)
                    }
                    social.deleteAccount()
                    context.toast(done)
                    navigator.popUntilRoot()
                } catch (_: GetCredentialCancellationException) {
                    // Closed the Google window: nothing was deleted.
                } catch (e: Exception) {
                    if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    logcat(LogPriority.WARN, e) { "Account deletion failed" }
                    error = if (e is kotlinx.coroutines.TimeoutCancellationException) R.string.moku_error_network else e.message()
                } finally {
                    busy = false
                }
            }
        }

        SettingsPage(R.string.moku_delete_account, navigator::pop) {
            Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.moku_delete_account_title), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(R.string.moku_delete_account_text), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.moku_delete_account_keeps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                if (hasPassword) {
                    MokuTextField(
                        password,
                        { password = it },
                        stringResource(R.string.moku_password),
                        isLabelled = true,
                        isWrong = error != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
                error?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = colors.error) }
                MokuPill(
                    stringResource(if (hasPassword) R.string.moku_delete_forever else R.string.moku_delete_with_google),
                    ::delete,
                    Modifier.fillMaxWidth(),
                    enabled = !hasPassword || password.length >= 6,
                    busy = busy,
                )
                TextAction(stringResource(R.string.moku_cancel), navigator::pop, Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

/** What was reported, for the people the owner of the project appointed. */
class ModerationScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var groups by remember { mutableStateOf<List<List<Report>>?>(null) }
        var failed by remember { mutableStateOf(false) }
        var isLoading by remember { mutableStateOf(true) }
        val notSaved = stringResource(R.string.moku_error_network)

        suspend fun load() {
            isLoading = true
            social.reports().let {
                failed = it == null
                groups = it
            }
            isLoading = false
        }
        LaunchedEffect(Unit) { load() }

        fun resolve(group: List<Report>, removeContent: Boolean) {
            scope.launch {
                if (social.resolve(group, removeContent)) {
                    groups = groups?.filterNot { it.first().path == group.first().path }
                } else {
                    context.toast(notSaved)
                }
            }
        }

        MokuPage(
            stringResource(R.string.moku_moderation),
            navigator::pop,
            actions = { TextAction(stringResource(R.string.moku_suspended_people), { navigator.push(SuspendedScreen()) }) },
        ) {
            when {
                isLoading -> Spinner(modifier = Modifier.align(Alignment.Center).size(28.dp))
                failed -> EmptyState(
                    "目",
                    stringResource(R.string.moku_offline_title),
                    stringResource(R.string.moku_error_network),
                    Modifier.align(Alignment.Center),
                    action = stringResource(R.string.moku_try_again),
                    onAction = { scope.launch { load() } },
                )
                groups.isNullOrEmpty() -> EmptyState(
                    "和",
                    stringResource(R.string.moku_reports_none),
                    stringResource(R.string.moku_reports_none_text),
                    Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = MokuGutter, end = MokuGutter, top = 8.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(groups.orEmpty(), key = { it.first().path }) { group ->
                        ReportCard(group, { navigator.push(FriendScreen(it)) }) { resolve(group, it) }
                    }
                }
            }
        }
    }

    /** [onResolve] gets whether the content must be removed. */
    @Composable
    private fun ReportCard(group: List<Report>, onPerson: (String) -> Unit, onResolve: (Boolean) -> Unit) {
        val social = remember { Injekt.get<SocialRepository>() }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val path = group.first().path
        val loaded by produceState<Result<ReportedContent?>?>(null, path) { value = Result.success(social.reported(path)) }
        val content = loaded?.getOrNull()
        // Of a whole profile only the photo is removed from here; for the rest the account is suspended.
        val isPerson = path.startsWith("users/")
        val avatars = remember { Injekt.get<Avatars>() }
        // What was reported may be newer than the copy on this device.
        val photo = if (isPerson) rememberAvatar(path.removePrefix("users/"), group.maxOf { it.createdAt }) else null
        var askSuspend by remember { mutableStateOf(false) }
        val suspended = stringResource(R.string.moku_suspended_done)
        val notSaved = stringResource(R.string.moku_error_network)
        MokuCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Tag(
                    listOf(
                        plural(R.string.moku_one_report, R.string.moku_many_reports, group.size),
                        relativeTime(group.maxOf { it.createdAt }),
                    ).joinToString("  ·  "),
                )
                Text(
                    group.map { it.reason }.distinct().map { stringResource(reportReason(it)) }.joinToString("  ·  "),
                    style = MaterialTheme.typography.titleMedium,
                )
                when {
                    loaded == null -> Spinner()
                    content == null -> Text(
                        stringResource(R.string.moku_report_gone),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    else -> {
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onPerson(content.uid) }
                                .heightIn(min = 44.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(content.uid, content.name, Modifier.padding(end = 8.dp), size = if (isPerson) 72.dp else 34.dp)
                            Text(
                                content.name.ifBlank { stringResource(R.string.moku_reader) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            Icon(MokuIcons.Chevron, null, Modifier.size(16.dp), colors.onSurfaceVariant)
                        }
                        if (content.text.isNotBlank()) Text(content.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (content != null && (!isPerson || photo != null)) {
                        MokuPill(
                            stringResource(if (isPerson) R.string.moku_remove_photo else R.string.moku_remove_content),
                            {
                                if (isPerson) avatars.forget(content.uid)
                                onResolve(true)
                            },
                            Modifier.weight(1f),
                        )
                    }
                    MokuPill(stringResource(R.string.moku_dismiss_report), { onResolve(false) }, Modifier.weight(1f), filled = false)
                }
                if (content != null) {
                    TextAction(
                        stringResource(R.string.moku_suspend),
                        { askSuspend = true },
                        Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
        if (askSuspend && content != null) {
            MokuDialog(
                stringResource(R.string.moku_suspend),
                stringResource(R.string.moku_suspend_text, content.name.ifBlank { stringResource(R.string.moku_reader) }),
                stringResource(R.string.moku_suspend),
                {
                    askSuspend = false
                    scope.launch {
                        val isDone = social.setSuspended(Friend(content.uid, content.name), true)
                        context.toast(if (isDone) suspended else notSaved)
                    }
                },
                { askSuspend = false },
            )
        }
    }
}

class SuspendedScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var people by remember { mutableStateOf<List<Friend>?>(null) }
        var isLoading by remember { mutableStateOf(true) }
        val notSaved = stringResource(R.string.moku_error_network)
        LaunchedEffect(Unit) {
            people = social.suspended()
            isLoading = false
        }
        MokuPage(stringResource(R.string.moku_suspended_people), navigator::pop) {
            when {
                isLoading -> Spinner(modifier = Modifier.align(Alignment.Center).size(28.dp))
                people.isNullOrEmpty() -> EmptyState(
                    "和",
                    stringResource(if (people == null) R.string.moku_offline_title else R.string.moku_suspended_none),
                    if (people == null) notSaved else "",
                    Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(people.orEmpty(), key = { it.uid }) { person ->
                        PersonRow(person.uid, person.name.ifBlank { stringResource(R.string.moku_reader) }, null, { navigator.push(FriendScreen(person.uid)) }) {
                            MokuPill(
                                stringResource(R.string.moku_restore),
                                {
                                    scope.launch {
                                        if (social.setSuspended(person, false)) people = people?.minus(person) else context.toast(notSaved)
                                    }
                                },
                                filled = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
