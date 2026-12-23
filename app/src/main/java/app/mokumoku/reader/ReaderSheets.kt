package app.mokumoku.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTheme
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.colors
import eu.kanade.tachiyomi.R

/** What can be done with the page being touched. With two in sight, first one says with which. */
@Composable
fun PageSheet(
    hasPair: Boolean,
    onSave: (isSecond: Boolean) -> Unit,
    onSaveBoth: () -> Unit,
    onShare: (isCopy: Boolean, isSecond: Boolean) -> Unit,
    onShareBoth: (isCopy: Boolean) -> Unit,
    onCover: (isSecond: Boolean) -> Unit,
    onDismiss: () -> Unit,
) = MokuTheme {
    // Zero and one are each page, and two is both.
    var chosen by remember { mutableIntStateOf(0) }
    var isAsking by remember { mutableStateOf(false) }
    val share = { isCopy: Boolean ->
        if (chosen == 2) onShareBoth(isCopy) else onShare(isCopy, chosen == 1)
        onDismiss()
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_page_sheet)) {
        if (hasPair) {
            Row(
                Modifier.padding(horizontal = MokuGutter, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(R.string.moku_page_first, R.string.moku_page_second, R.string.moku_page_both)
                    .forEachIndexed { index, text -> MokuChip(stringResource(text), index == chosen, { chosen = index }) }
            }
        }
        MokuRow(
            stringResource(R.string.moku_page_save),
            icon = MokuIcons.Download,
            onClick = {
                if (chosen == 2) onSaveBoth() else onSave(chosen == 1)
                onDismiss()
            },
        )
        MokuRow(stringResource(R.string.moku_page_share), icon = MokuIcons.Share, onClick = { share(false) })
        MokuRow(stringResource(R.string.moku_page_copy), icon = MokuIcons.Copy, onClick = { share(true) })
        if (chosen != 2) {
            MokuRow(stringResource(R.string.moku_page_cover), icon = MokuIcons.Image, onClick = { isAsking = true })
        }
    }
    if (isAsking) {
        MokuDialog(
            title = stringResource(R.string.moku_page_cover),
            text = stringResource(R.string.moku_page_cover_text),
            confirm = stringResource(R.string.moku_page_cover_confirm),
            onConfirm = {
                onCover(chosen == 1)
                onDismiss()
            },
            onDismiss = { isAsking = false },
        )
    }
}

/** Over the page while another chapter is opened. */
@Composable
fun OpeningChapter() = MokuTheme {
    Box(
        Modifier.fillMaxSize().background(colors.background.copy(alpha = .86f)).pointerInput(Unit) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spinner()
            Text(
                stringResource(R.string.moku_opening),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onBackground,
            )
        }
    }
}
