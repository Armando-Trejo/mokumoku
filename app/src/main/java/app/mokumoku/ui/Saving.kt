package app.mokumoku.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.TextAction
import eu.kanade.presentation.category.visualName
import eu.kanade.tachiyomi.R
import tachiyomi.core.common.preference.CheckboxState
import tachiyomi.domain.category.model.Category

/** In which of their categories a title goes. It is already saved: closing it leaves it in none. */
@Composable
fun CategorySheet(
    categories: List<CheckboxState<Category>>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onSave: (List<Long>) -> Unit,
) {
    var chosen by remember {
        mutableStateOf(categories.filter { it is CheckboxState.State.Checked }.map { it.value.id }.toSet())
    }
    MokuSheet(
        onDismiss,
        stringResource(R.string.moku_category_which),
        footer = {
            MokuPill(
                stringResource(R.string.moku_save),
                {
                    onDismiss()
                    onSave(chosen.toList())
                },
                Modifier.fillMaxWidth(),
            )
        },
    ) {
        FlowRow(
            Modifier.padding(horizontal = MokuGutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categories.forEach {
                val id = it.value.id
                MokuChip(it.value.visualName, id in chosen, { chosen = if (id in chosen) chosen - id else chosen + id })
            }
        }
        TextAction(
            stringResource(R.string.moku_category_edit),
            {
                onDismiss()
                onEdit()
            },
            Modifier.padding(horizontal = MokuGutter - 10.dp, vertical = 6.dp),
        )
    }
}

/** They already have it from another source: the one they have goes first. */
@Composable
fun DuplicateDialog(title: String, onDismiss: () -> Unit, onOpen: () -> Unit, onSave: () -> Unit) {
    MokuDialog(
        title = stringResource(R.string.moku_duplicate_title, title),
        text = stringResource(R.string.moku_duplicate_text),
        confirm = stringResource(R.string.moku_duplicate_open),
        onConfirm = onOpen,
        onDismiss = onDismiss,
        other = stringResource(R.string.moku_duplicate_save),
        onOther = onSave,
    )
}
