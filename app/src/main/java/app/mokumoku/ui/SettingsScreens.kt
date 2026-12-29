package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuMode
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SocialRepository
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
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
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.updaterEnabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

@Composable
internal fun SettingsPage(title: Int, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    MokuPage(stringResource(title), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                .padding(bottom = 32.dp),
            content = content,
        )
    }
}

class MokuSettingsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val social = remember { Injekt.get<SocialRepository>() }
        val mode by preferences.mode.collectAsState()
        val user by social.user.collectAsStateFlow()
        val isModerator by social.isModerator.collectAsStateFlow()
        val pending by social.pendingReports.collectAsStateFlow()
        val context = LocalContext.current
        val guideIsBack = stringResource(R.string.moku_guide_again_done)
        SettingsPage(R.string.moku_settings, navigator::pop) {
            MokuRow(
                stringResource(R.string.moku_language),
                icon = MokuIcons.Globe,
                summary = stringResource(R.string.moku_language_summary),
                onClick = { navigator.push(LanguageScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_appearance),
                icon = MokuIcons.Contrast,
                summary = stringResource(mode.label),
                onClick = { navigator.push(AppearanceScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_reading_settings),
                icon = MokuIcons.Reader,
                summary = stringResource(R.string.moku_reading_settings_summary),
                onClick = { navigator.push(ReadingScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_chapter_notices),
                icon = MokuIcons.Bell,
                summary = stringResource(R.string.moku_notices_choice),
                onClick = { navigator.push(ChapterNoticesScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_data),
                icon = MokuIcons.Download,
                summary = stringResource(R.string.moku_data_summary),
                onClick = { navigator.push(DataScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_history),
                icon = MokuIcons.Clock,
                summary = stringResource(R.string.moku_history_summary),
                onClick = { navigator.push(HistoryScreen()) },
            )
            if (social.cloud.isAvailable) {
                MokuRow(
                    stringResource(R.string.moku_account),
                    icon = MokuIcons.Profile,
                    summary = user?.let { it.email ?: it.name } ?: stringResource(R.string.moku_guest),
                    onClick = { navigator.push(AccountScreen()) },
                )
            }
            if (isModerator) {
                MokuRow(
                    stringResource(R.string.moku_moderation),
                    icon = MokuIcons.Flag,
                    summary = if (pending == 0) {
                        stringResource(R.string.moku_reports_none)
                    } else {
                        plural(R.string.moku_one_report, R.string.moku_many_reports, pending)
                    },
                    onClick = { navigator.push(ModerationScreen()) },
                )
            }
            BrushLine(Modifier.padding(horizontal = MokuGutter, vertical = 14.dp))
            MokuRow(
                stringResource(R.string.moku_tour),
                icon = MokuIcons.Book,
                summary = stringResource(R.string.moku_tour_summary),
                onClick = { navigator.push(TourScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_guide_again),
                icon = MokuIcons.Reread,
                summary = stringResource(R.string.moku_guide_again_summary),
                onClick = {
                    Guides.forget()
                    context.toast(guideIsBack)
                },
                trailing = {},
            )
            MokuRow(
                stringResource(R.string.moku_privacy_and_rules),
                icon = MokuIcons.Lock,
                summary = stringResource(R.string.moku_privacy_and_rules_summary),
                onClick = { navigator.push(PrivacyScreen()) },
            )
            if (updaterEnabled) UpdateRow()
            LastErrorRow()
            MokuRow(
                stringResource(R.string.moku_expand),
                icon = MokuIcons.Swap,
                summary = stringResource(R.string.moku_other_sources_summary),
                onClick = { navigator.push(SourcesScreen()) },
            )
            MokuRow(
                stringResource(R.string.moku_advanced),
                icon = MokuIcons.More,
                summary = stringResource(R.string.moku_advanced_summary),
                onClick = { navigator.push(SettingsScreen()) },
            )
            Text(
                stringResource(R.string.moku_credits),
                Modifier.padding(horizontal = MokuGutter, vertical = 22.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** Only after a sudden close. Nothing is sent by itself: the person chooses where. */
@Composable
private fun LastErrorRow() {
    val context = LocalContext.current
    val error = remember { StartGuard.lastError(context) } ?: return
    MokuRow(
        stringResource(R.string.moku_send_error),
        icon = MokuIcons.Share,
        summary = stringResource(R.string.moku_send_error_summary),
        onClick = { context.shareError(error) },
    )
}

fun Context.shareError(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, getString(R.string.moku_send_error)))
}

/** Asks GitHub for a newer version of the app. */
@Composable
private fun UpdateRow() {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val isLatest = stringResource(R.string.moku_update_none)
    val failed = stringResource(R.string.moku_error_network)
    MokuRow(
        stringResource(R.string.moku_update_check),
        icon = MokuIcons.Download,
        summary = stringResource(R.string.moku_update_version, BuildConfig.VERSION_NAME),
        onClick = {
            if (!busy) {
                scope.launch {
                    busy = true
                    try {
                        when (val result = AppUpdateChecker().checkForUpdate(context, forceCheck = true, autoUpdate = false)) {
                            is GetApplicationRelease.Result.NewUpdate -> navigator.push(
                                UpdateScreen(result.release),
                            )
                            else -> context.toast(isLatest)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.WARN, e) { "Update check failed" }
                        context.toast(failed)
                    } finally {
                        busy = false
                    }
                }
            }
        },
        trailing = { if (busy) Spinner(modifier = Modifier.size(22.dp)) },
    )
}

class LanguageScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        SettingsPage(R.string.moku_language, navigator::pop) {
            Tag(stringResource(R.string.moku_app_language), Modifier.padding(start = MokuGutter, top = 12.dp, bottom = 10.dp))
            AppLanguageChoice()
            Tag(stringResource(R.string.moku_manga_languages), Modifier.padding(start = MokuGutter, top = 28.dp, bottom = 4.dp))
            Text(
                stringResource(R.string.moku_manga_languages_hint),
                Modifier.padding(horizontal = MokuGutter),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            MangaLanguageChoice()
        }
    }
}

/** Shared by the first screen and Ajustes, so both behave the same. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLanguageChoice() {
    val current = AppCompatDelegate.getApplicationLocales()[0]?.language ?: Locale.getDefault().language
    FlowRow(Modifier.padding(horizontal = MokuGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("es" to "Español", "en" to "English").forEach { (code, name) ->
            MokuChip(
                name,
                if (code == "es") current == "es" else current != "es",
                { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code)) },
            )
        }
    }
}

@Composable
fun MangaLanguageChoice() {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val chosen by preferences.languagesFlow.collectAsStateFlow(preferences.languages)
    MangaLanguageChoice(chosen) { preferences.languages = it }
}

@Composable
fun MangaLanguageChoice(chosen: List<MangaLanguage>, onChange: (List<MangaLanguage>) -> Unit) {
    val context = LocalContext.current
    val keepOne = stringResource(R.string.moku_keep_one_language)
    Column {
        (chosen + MangaLanguage.entries.filter { it !in chosen }).forEach { language ->
            val index = chosen.indexOf(language)
            val toggle: () -> Unit = {
                when {
                    index < 0 -> onChange(chosen + language)
                    chosen.size == 1 -> context.toast(keepOne)
                    else -> onChange(chosen - language)
                }
            }
            val name = stringResource(language.label)
            MokuRow(
                if (index >= 0) "${index + 1}.  $name" else name,
                onClick = toggle,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (index > 0) {
                            MokuIconButton(
                                MokuIcons.Up,
                                stringResource(R.string.moku_prefer_language, name),
                                { onChange(chosen.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                            )
                        }
                        MokuSwitch(index >= 0, { toggle() })
                    }
                },
            )
        }
    }
}

class AppearanceScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val mode by preferences.mode.collectAsState()
        SettingsPage(R.string.moku_appearance, navigator::pop) {
            LookChoices()
            Spacer(Modifier.height(14.dp))
            AnimatedVisibility(mode != MokuMode.PAPER) {
                SwitchRow(R.string.moku_texture, R.string.moku_texture_summary, preferences.texture)
            }
        }
    }
}

class ReadingScreen : Screen() {
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val reader = remember { Injekt.get<ReaderPreferences>() }
        val readingMode by reader.defaultReadingMode.collectAsState()
        SettingsPage(R.string.moku_reading_settings, navigator::pop) {
            Tag(stringResource(R.string.moku_reading_direction), Modifier.padding(start = MokuGutter, top = 12.dp, bottom = 10.dp))
            FlowRow(
                Modifier.padding(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ReadingMode.RIGHT_TO_LEFT to R.string.moku_mode_rtl,
                    ReadingMode.LEFT_TO_RIGHT to R.string.moku_mode_ltr,
                    ReadingMode.WEBTOON to R.string.moku_mode_webtoon,
                ).forEach { (value, label) ->
                    MokuChip(stringResource(label), readingMode == value.flagValue, { reader.defaultReadingMode.set(value.flagValue) })
                }
            }
            Spacer(Modifier.height(18.dp))
            SwitchRow(R.string.moku_auto_webtoon, R.string.moku_auto_webtoon_summary, reader.useAutoWebtoon)
            SwitchRow(R.string.moku_volume_keys, R.string.moku_volume_keys_summary, reader.readWithVolumeKeys)
            SwitchRow(R.string.moku_page_number, R.string.moku_page_number_summary, reader.showPageNumber)
            SwitchRow(R.string.moku_split_pages, R.string.moku_split_pages_summary, reader.dualPageSplitPaged)
            SwitchRow(R.string.moku_ask_review, R.string.moku_ask_review_summary, preferences.askForReview)
        }
    }
}

@Composable
internal fun SwitchRow(title: Int, summary: Int, preference: Preference<Boolean>) {
    val value by preference.collectAsState()
    MokuRow(
        stringResource(title),
        summary = stringResource(summary),
        onClick = { preference.set(!value) },
        trailing = { MokuSwitch(value, { preference.set(it) }) },
    )
}

class AccountScreen(private val isNew: Boolean = true) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val user by social.user.collectAsStateFlow()
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val profile by remember { Injekt.get<MokuStore>() }.profile.collectAsStateFlow()
        val isSuspended by social.isSuspended.collectAsStateFlow()
        var askSignOut by remember { mutableStateOf(false) }
        var askPrivate by remember { mutableStateOf(false) }
        val isNamePending by social.cloud.isNamePending.collectAsStateFlow()
        SettingsPage(R.string.moku_account, navigator::pop) {
            val account = user
            if (account == null) {
                SignInForm(isNew) { if (!social.cloud.isNamePending.value) navigator.pop() }
            } else if (isNamePending) {
                PublicNameForm(profile.name.ifBlank { account.name }) { name ->
                    social.cloud.nameChosen()
                    social.saveProfile { it.copy(name = name) }
                    navigator.pop()
                }
            } else if (social.isDeletionPending) {
                EmptyState(
                    "消",
                    stringResource(R.string.moku_delete_pending),
                    stringResource(R.string.moku_delete_pending_text),
                    action = stringResource(R.string.moku_delete_account),
                    onAction = { navigator.push(DeleteAccountScreen()) },
                )
            } else {
                EmptyState("友", social.authorName.ifBlank { account.name }, account.email.orEmpty())
                Text(
                    stringResource(R.string.moku_synced),
                    Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (isSuspended) {
                    Text(
                        stringResource(R.string.moku_suspended_text),
                        Modifier.fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(18.dp))
                val isPrivate = profile.isPrivate
                MokuRow(
                    stringResource(R.string.moku_private_diary),
                    icon = MokuIcons.Lock,
                    summary = stringResource(if (isPrivate) R.string.moku_private_diary_on else R.string.moku_private_diary_off),
                    onClick = { if (isPrivate) social.setPrivate(false) else askPrivate = true },
                    trailing = { MokuSwitch(isPrivate, { if (it) askPrivate = true else social.setPrivate(false) }) },
                )
                MokuRow(
                    stringResource(R.string.moku_visible),
                    icon = MokuIcons.Globe,
                    summary = stringResource(R.string.moku_visible_summary),
                    onClick = { navigator.push(VisibilityScreen()) },
                )
                MokuRow(
                    stringResource(R.string.moku_blocked_people),
                    icon = MokuIcons.People,
                    onClick = { navigator.push(BlockedScreen()) },
                )
                Spacer(Modifier.height(18.dp))
                MokuPill(
                    stringResource(R.string.moku_sign_out),
                    { askSignOut = true },
                    Modifier.fillMaxWidth().padding(horizontal = MokuGutter),
                    filled = false,
                )
                TextAction(
                    stringResource(R.string.moku_delete_account),
                    { navigator.push(DeleteAccountScreen()) },
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
                )
            }
        }
        if (askPrivate) {
            MokuDialog(
                stringResource(R.string.moku_private_diary),
                stringResource(R.string.moku_private_diary_text),
                stringResource(R.string.moku_private_diary_confirm),
                {
                    askPrivate = false
                    social.setPrivate(true)
                },
                { askPrivate = false },
            )
        }
        if (askSignOut) {
            MokuDialog(
                stringResource(R.string.moku_sign_out),
                stringResource(R.string.moku_sign_out_text),
                stringResource(R.string.moku_sign_out),
                {
                    askSignOut = false
                    social.cloud.signOut()
                },
                { askSignOut = false },
            )
        }
    }

    /** After entering with Google for the first time. */
    @Composable
    private fun PublicNameForm(suggested: String, onDone: (String) -> Unit) {
        var name by rememberSaveable { mutableStateOf(suggested) }
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.moku_public_name), style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(R.string.moku_public_name_text),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            MokuTextField(name, { name = it }, stringResource(R.string.moku_name), maxLength = 40, isLabelled = true)
            MokuPill(
                stringResource(R.string.moku_done),
                { onDone(name.trim()) },
                Modifier.fillMaxWidth(),
                enabled = name.isNotBlank(),
            )
        }
    }

    @Composable
    private fun SignInForm(startsNew: Boolean, onDone: () -> Unit) {
        val social = remember { Injekt.get<SocialRepository>() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        var isNew by rememberSaveable { mutableStateOf(startsNew) }
        var name by rememberSaveable { mutableStateOf("") }
        var email by rememberSaveable { mutableStateOf("") }
        // Never written to saved state.
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<Int?>(null) }
        val resetSent = stringResource(R.string.moku_reset_sent)

        fun attempt(onSuccess: () -> Unit = onDone, block: suspend () -> Unit) {
            if (busy) return
            scope.launch {
                busy = true
                error = null
                try {
                    block()
                    onSuccess()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: GetCredentialCancellationException) {
                    // Closed the Google window: nothing to say.
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Sign-in failed" }
                    error = e.message()
                } finally {
                    busy = false
                }
            }
        }

        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(if (isNew) R.string.moku_create_account else R.string.moku_welcome_back),
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                stringResource(if (isNew) R.string.moku_account_new_text else R.string.moku_account_text),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            if (social.cloud.hasGoogle) {
                MokuPill(
                    stringResource(R.string.moku_google),
                    { context.findActivity()?.let { activity -> attempt { social.signInWithGoogle(activity) } } },
                    Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
                Tag(stringResource(R.string.moku_or_email), Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp))
            }
            val isReady = email.contains('@') && password.length >= 6 && (!isNew || name.isNotBlank())
            val submit = {
                attempt {
                    if (isNew) social.cloud.signUp(name.trim(), email, password) else social.cloud.signIn(email, password)
                }
            }
            if (isNew) MokuTextField(name, { name = it }, stringResource(R.string.moku_name), maxLength = 40, isLabelled = true)
            MokuTextField(
                email,
                { email = it.trim() },
                stringResource(R.string.moku_email),
                isLabelled = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            MokuTextField(
                password,
                { password = it },
                stringResource(R.string.moku_password),
                isLabelled = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { if (isReady && !busy) submit() },
                visualTransformation = PasswordVisualTransformation(),
            )
            error?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = colors.error) }
            MokuPill(
                stringResource(if (isNew) R.string.moku_create_account else R.string.moku_sign_in),
                submit,
                Modifier.fillMaxWidth(),
                busy = busy,
                enabled = isReady,
            )
            if (isNew || social.cloud.hasGoogle) {
                val navigator = LocalNavigator.currentOrThrow
                Text(
                    buildAnnotatedString {
                        append(stringResource(R.string.moku_accept_rules))
                        append(' ')
                        withStyle(SpanStyle(colors.onBackground, textDecoration = TextDecoration.Underline)) {
                            append(stringResource(R.string.moku_read_rules))
                        }
                    },
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { navigator.push(PrivacyScreen()) }
                        .padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            TextAction(
                stringResource(if (isNew) R.string.moku_have_account else R.string.moku_need_account),
                {
                    isNew = !isNew
                    error = null
                },
                Modifier.align(Alignment.CenterHorizontally),
            )
            if (!isNew) {
                TextAction(
                    stringResource(R.string.moku_forgot),
                    {
                        if (email.contains('@')) {
                            attempt({ context.toast(resetSent) }) { social.cloud.resetPassword(email) }
                        } else {
                            error = R.string.moku_error_write_email
                        }
                    },
                    Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

internal fun Exception.message(): Int = when (this) {
    is FirebaseAuthWeakPasswordException -> R.string.moku_error_weak_password
    is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException -> R.string.moku_error_credentials
    is FirebaseAuthUserCollisionException -> R.string.moku_error_email_used
    is FirebaseNetworkException -> R.string.moku_error_network
    is FirebaseTooManyRequestsException -> R.string.moku_error_too_many
    is GetCredentialException -> R.string.moku_error_google
    else -> R.string.moku_error_account
}

/** What anyone can make their own, with or without an account: the app. */
@Composable
fun AppRows() {
    val navigator = LocalNavigator.currentOrThrow
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val mode by preferences.mode.collectAsState()
    Column {
        SectionTitle(stringResource(R.string.moku_your_app), seal = "設")
        MokuRow(
            stringResource(R.string.moku_appearance),
            icon = MokuIcons.Contrast,
            summary = stringResource(mode.label),
            onClick = { navigator.push(AppearanceScreen()) },
        )
        MokuRow(
            stringResource(R.string.moku_reading_settings),
            icon = MokuIcons.Reader,
            summary = stringResource(R.string.moku_reading_settings_summary),
            onClick = { navigator.push(ReadingScreen()) },
        )
        MokuRow(
            stringResource(R.string.moku_language),
            icon = MokuIcons.Globe,
            summary = stringResource(R.string.moku_language_summary),
            onClick = { navigator.push(LanguageScreen()) },
        )
        MokuRow(
            stringResource(R.string.moku_chapter_notices),
            icon = MokuIcons.Bell,
            summary = stringResource(R.string.moku_notices_choice),
            onClick = { navigator.push(ChapterNoticesScreen()) },
        )
        MokuRow(
            stringResource(R.string.moku_data),
            icon = MokuIcons.Download,
            summary = stringResource(R.string.moku_data_summary),
            onClick = { navigator.push(DataScreen()) },
        )
    }
}
