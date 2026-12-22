package app.mokumoku.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.Seal
import app.mokumoku.theme.Tag
import app.mokumoku.theme.appear
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import eu.kanade.tachiyomi.R

/** The only thing between installing and reading. */
@Composable
fun WelcomeContent(onDone: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Column(Modifier.fillMaxSize().grain().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(start = MokuGutter, end = MokuGutter, top = 34.dp).appear()) {
                    Seal("目目", size = 58.dp, filled = true)
                    Spacer(Modifier.height(22.dp))
                    Text(stringResource(R.string.moku_welcome), style = MaterialTheme.typography.displayMedium)
                    Text(
                        stringResource(R.string.moku_welcome_text),
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                BrushLine(Modifier.padding(horizontal = MokuGutter, vertical = 18.dp))
                Column(Modifier.appear(2)) {
                    Tag(stringResource(R.string.moku_app_language), Modifier.padding(start = MokuGutter, bottom = 10.dp))
                    AppLanguageChoice()
                }
                Column(Modifier.padding(top = 26.dp).appear(4)) {
                    Tag(stringResource(R.string.moku_manga_languages), Modifier.padding(start = MokuGutter, bottom = 4.dp))
                    Text(
                        stringResource(R.string.moku_manga_languages_hint),
                        Modifier.padding(horizontal = MokuGutter),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    MangaLanguageChoice()
                }
            }
            MokuPill(
                stringResource(R.string.moku_start),
                onDone,
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 14.dp),
            )
        }
    }
}
