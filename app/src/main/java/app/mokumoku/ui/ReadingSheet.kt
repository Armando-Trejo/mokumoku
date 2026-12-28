package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.Traces
import app.mokumoku.data.WorkRef
import app.mokumoku.data.genresOf
import app.mokumoku.data.toWorkRef
import app.mokumoku.source.GenreTags
import app.mokumoku.theme.Cover
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private const val RECENT = 40

/** Which of the latest reads the profile shows. Closing it, in whatever way, keeps what was chosen. */
@Composable
fun ReadingSheet(onDismiss: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val shown = remember { Injekt.get<MokuStore>().profile.value.reading.orEmpty() }
    var chosen by rememberSaveable { mutableStateOf(ArrayList(shown)) }
    val works by produceState<List<WorkRef>?>(null) {
        value = withContext(Dispatchers.IO) {
            val getManga = Injekt.get<GetManga>()
            val canonical = Injekt.get<CanonicalResolver>()
            val recent = Injekt.get<Traces>().works.first().take(RECENT).mapNotNull { work ->
                getManga.await(work.last.mangaId)?.let { it.toWorkRef(canonical.peek(it)) }
            }
            (shown + recent).distinctBy { it.canonicalId }
        }
    }
    val limit = SocialRepository.SHARED_READING
    fun close() {
        if (chosen != shown) social.saveProfile { it.copy(reading = chosen.toList()) }
        onDismiss()
    }

    MokuSheet(::close, stringResource(R.string.moku_recent_reads_pick), scrollable = false) {
        Text(
            stringResource(R.string.moku_chosen, chosen.size, limit),
            Modifier.padding(horizontal = MokuGutter),
            style = MokuMeta,
            color = colors.onSurfaceVariant,
        )
        if (works?.isEmpty() == true) {
            Text(
                stringResource(R.string.moku_recent_reads_none),
                Modifier.padding(horizontal = MokuGutter, vertical = 28.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 200.dp, max = 460.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
            ) {
                items(works.orEmpty(), key = { it.canonicalId }) { work ->
                    val isChosen = chosen.any { it.canonicalId == work.canonicalId }
                    WorkChoice(work, isChosen, enabled = isChosen || chosen.size < limit) {
                        chosen = ArrayList(
                            if (isChosen) chosen.filterNot { it.canonicalId == work.canonicalId } else chosen + work,
                        )
                    }
                }
            }
        }
        MokuPill(
            stringResource(R.string.moku_done),
            ::close,
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp),
        )
    }
}

@Composable
private fun WorkChoice(work: WorkRef, isChosen: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(isChosen, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .alpha(if (enabled) 1f else .4f)
            .padding(horizontal = MokuGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(work.coverUrl, work.title, Modifier.width(46.dp), 10.dp)
        Text(
            work.title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(if (isChosen) colors.primary else colors.surfaceContainerLow)
                .border(moku.line, if (isChosen) colors.primary else colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isChosen) Icon(MokuIcons.Check, null, Modifier.size(16.dp), tint = colors.onPrimary)
        }
    }
}

/** Genres to choose from: the chosen ones and those read the most come first, the rest wait behind one more tap. */
@Composable
fun GenrePicker(chosen: List<String>, onChange: (List<String>) -> Unit) {
    val initial = remember { chosen }
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val genres by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            val read = genresOf(Injekt.get<GetLibraryManga>().await().map { it.manga })
            (initial + read + GenreTags.all.map { it.name }).distinct()
        }
    }
    val limit = SocialRepository.SHARED_GENRES
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.moku_genres_liked), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.moku_chosen, chosen.size, limit), style = MokuMeta, color = colors.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.take(if (showsAll) genres.size else FIRST_GENRES).forEach { name ->
                val isChosen = name in chosen
                MokuChip(
                    genreLabel(name),
                    isChosen,
                    {
                        if (isChosen) {
                            onChange(chosen - name)
                        } else if (chosen.size < limit) {
                            onChange(chosen + name)
                        }
                    },
                    Modifier.alpha(if (isChosen || chosen.size < limit) 1f else .4f),
                    isTight = true,
                )
            }
            if (!showsAll && genres.size > FIRST_GENRES) {
                MokuChip(stringResource(R.string.moku_more_genres), false, { showsAll = true }, icon = MokuIcons.Plus, isTight = true)
            }
        }
    }
}

private const val FIRST_GENRES = 9
