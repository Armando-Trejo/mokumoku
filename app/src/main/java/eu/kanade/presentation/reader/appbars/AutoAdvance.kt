package eu.kanade.presentation.reader.appbars

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.MokuChip
import eu.kanade.tachiyomi.R

/** MOKU: moves the strip by itself. Null is off. */
@Composable
fun AutoAdvance(seconds: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val current = seconds?.toFloatOrNull()
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.moku_auto_advance),
            Modifier.padding(end = 4.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
        )
        MokuChip(stringResource(R.string.moku_off), current == null, { onSelect(null) })
        listOf(2, 4, 7).forEach { time ->
            MokuChip(stringResource(R.string.moku_seconds, time), current == time.toFloat(), { onSelect(time.toString()) })
        }
    }
}
