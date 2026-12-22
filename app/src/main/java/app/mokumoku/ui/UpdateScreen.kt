package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.updater.AppUpdateDownloadJob
import kotlinx.coroutines.flow.MutableStateFlow
import tachiyomi.domain.release.model.Release

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val apk: Uri) : UpdateState
    data object Failed : UpdateState

    companion object {
        /** The download runs outside of the screen, which only looks at it. */
        val current = MutableStateFlow<UpdateState>(Idle)
    }
}

/** What is new, the download and the installation, without leaving the app or needing its notifications. */
class UpdateScreen(
    private val version: String,
    private val notes: String,
    private val page: String,
    private val file: String,
) : Screen() {
    constructor(release: Release) : this(release.version, release.info, release.releaseLink, release.downloadLink)

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val browser = LocalUriHandler.current
        val state by UpdateState.current.collectAsState()
        // Only while the person is on the way back from the settings of the phone.
        var isAsking by rememberSaveable { mutableStateOf(false) }
        val start = {
            UpdateState.current.value = UpdateState.Downloading(0)
            AppUpdateDownloadJob.start(context, file, version)
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            if (isAsking && context.packageManager.canRequestPackageInstalls()) {
                isAsking = false
                start()
            }
        }

        MokuPage(stringResource(R.string.moku_update_title), navigator::pop) {
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MokuGutter)) {
                    Text(
                        version.removePrefix("v"),
                        Modifier.padding(top = 18.dp),
                        style = MaterialTheme.typography.displayLarge,
                    )
                    Text(
                        stringResource(R.string.moku_update_keeps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(20.dp))
                    remember { releaseNotes(notes) }.forEach { Note(it) }
                    TextAction(stringResource(R.string.moku_update_page), { browser.openUri(page) }, Modifier.padding(vertical = 14.dp))
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (val current = state) {
                        is UpdateState.Downloading -> {
                            Text(
                                stringResource(R.string.moku_update_downloading, current.percent),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            ReadingProgress(current.percent / 100f)
                            Text(
                                stringResource(R.string.moku_update_background),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            TextAction(stringResource(R.string.moku_cancel), {
                                AppUpdateDownloadJob.stop(context)
                                UpdateState.current.value = UpdateState.Idle
                            })
                        }
                        is UpdateState.Ready -> {
                            Text(
                                stringResource(R.string.moku_update_ready),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            MokuPill(
                                stringResource(R.string.moku_update_install),
                                { context.install(current.apk) },
                                Modifier.fillMaxWidth(),
                                icon = MokuIcons.Check,
                            )
                        }
                        else -> {
                            val hint = when {
                                isAsking -> R.string.moku_update_permission
                                current == UpdateState.Failed -> R.string.moku_update_failed
                                else -> null
                            }
                            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
                            MokuPill(
                                stringResource(if (current == UpdateState.Failed) R.string.moku_retry else R.string.moku_update_now),
                                {
                                    if (context.packageManager.canRequestPackageInstalls()) {
                                        start()
                                    } else {
                                        isAsking = true
                                        context.startActivity(
                                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()),
                                        )
                                    }
                                },
                                Modifier.fillMaxWidth(),
                                icon = MokuIcons.Download,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Context.install(apk: Uri) = startActivity(
    Intent(Intent.ACTION_VIEW).setDataAndType(apk, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
)

data class ReleaseNote(val text: String, val kind: Kind) {
    enum class Kind { HEADING, BULLET, TEXT }
}

/** The notes are ours, so only what they use is understood: headings, bullets, bold and links. */
fun releaseNotes(markdown: String): List<ReleaseNote> = markdown.replace(Regex("<!--.*?-->|<!-->", RegexOption.DOT_MATCHES_ALL), "")
    .lines().map { it.trim() }.filter { it.isNotEmpty() && it.any(Char::isLetterOrDigit) }
    .map { line ->
        val text = line.trimStart('#', '-', '*', ' ')
            .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1").replace("**", "").replace("`", "")
        val kind = when {
            line.startsWith("#") -> ReleaseNote.Kind.HEADING
            line.startsWith("- ") || line.startsWith("* ") -> ReleaseNote.Kind.BULLET
            else -> ReleaseNote.Kind.TEXT
        }
        ReleaseNote(text, kind)
    }

@Composable
private fun Note(note: ReleaseNote) {
    when (note.kind) {
        ReleaseNote.Kind.HEADING -> Text(
            note.text,
            Modifier.padding(top = 14.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        ReleaseNote.Kind.TEXT -> Text(note.text, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyLarge)
        ReleaseNote.Kind.BULLET -> Row(
            Modifier.padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.padding(top = 9.dp).size(6.dp).clip(CircleShape).background(colors.onBackground))
            Text(note.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
