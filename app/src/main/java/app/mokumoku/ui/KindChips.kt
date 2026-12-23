package app.mokumoku.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import eu.kanade.tachiyomi.R

/** Everything, or one kind of works only. */
@Composable
fun KindChips(
    selected: WorkFormat?,
    onSelect: (WorkFormat?) -> Unit,
    modifier: Modifier = Modifier,
    kinds: List<WorkFormat> = WorkFormat.KINDS,
    all: Int = R.string.moku_all,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = MokuGutter),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MokuChip(stringResource(all), selected == null, { onSelect(null) }, isTight = true)
        kinds.forEach { kind ->
            // Touching the chosen one again goes back to everything.
            MokuChip(stringResource(kind.label), selected == kind, { onSelect(kind.takeIf { it != selected }) }, isTight = true)
        }
    }
}
