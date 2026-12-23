package app.mokumoku.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.Edition
import app.mokumoku.source.EditionFinder
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.colors
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The search of the same work, more complete, in the other sources of the reader. */
@Stable
class BetterEdition {
    var progress by mutableStateOf<EditionFinder.Progress?>(null)
    var found by mutableStateOf<Edition?>(null)
    var isMoving by mutableStateOf(false)
    var hasFailed by mutableStateOf(false)

    /** The source that was left to come here. */
    var cameFrom by mutableStateOf<String?>(null)
    val isBusy get() = progress != null || isMoving

    /** The other sources were already asked, and this is the one that stays. */
    var hasLooked by mutableStateOf(false)

    /** There were other sources to ask. */
    var hasOthers by mutableStateOf(false)

    /** They did not answer, so nothing is known of what they have. */
    var isUnheard by mutableStateOf(false)

    /** "Read" was touched while the beginning of the story was still being looked for. */
    var willRead by mutableStateOf(false)

    /** What is open is in a language that the reader did not choose. */
    var isOtherLanguage by mutableStateOf(false)
}

/**
 * When what is open begins late, has holes or has nothing, looks in the other sources. If nothing was read or saved it
 * goes there by itself; otherwise it only offers it, because what is saved belongs to the reader.
 */
@Composable
fun rememberBetterEdition(state: MangaScreenModel.State.Success, hasStarted: Boolean): BetterEdition {
    val manga = state.manga
    val finder = remember { Injekt.get<EditionFinder>() }
    val navigator = LocalNavigator.currentOrThrow
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val languages by preferences.languagesFlow.collectAsStateFlow(preferences.languages)
    val better = remember(manga.id, languages) { BetterEdition() }
    LaunchedEffect(manga.id) {
        finder.arrival(manga.id)?.let { better.cameFrom = it }
        if (finder.wasAwaited(manga.id)) better.willRead = true
    }
    LaunchedEffect(manga.id, languages, state.isRefreshingData, state.chapters.size) {
        // The list of chapters may still be arriving.
        delay(600)
        if (state.isRefreshingData || better.found != null || better.isMoving) return@LaunchedEffect
        try {
            val numbers = state.chapters.map { it.chapter.chapterNumber.toFloat() }
            better.hasOthers = withContext(Dispatchers.IO) { finder.hasOthers() }
            val edition = withContext(Dispatchers.IO) {
                if (!better.hasOthers || !finder.isPoor(manga, numbers)) return@withContext null
                finder.better(manga, numbers) {
                    better.progress = it
                    better.isUnheard = it.isUnheard
                }
            }
            if (edition == null) {
                better.hasLooked = true
                return@LaunchedEffect
            }
            better.isOtherLanguage = finder.isInOtherLanguage(manga)
            // Opened in another language on purpose: the way to one's own is offered, not taken. Nor is one that the
            // reader did not choose opened without asking.
            if (manga.favorite || hasStarted || better.isOtherLanguage || edition.isEnglishOnly) {
                better.found = edition
                better.hasLooked = true
            } else {
                better.isMoving = true
                val id = withContext(Dispatchers.IO) { finder.move(manga, edition, keepsProgress = false, isOwnIdea = true) }
                if (better.willRead) finder.readOnArrival(id)
                navigator.replace(MangaScreen(id, fromSource = true))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            better.isMoving = false
            better.hasLooked = true
        } finally {
            better.progress = null
        }
    }
    return better
}

/** Says what is being done, or what was found, in the same place. */
@Composable
fun BetterEditionCard(better: BetterEdition, manga: Manga, hasStarted: Boolean, isOnlyWay: Boolean) {
    val finder = remember { Injekt.get<EditionFinder>() }
    val navigator = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val found = better.found
    val progress = better.progress
    MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp).animateContentSize()) {
        when {
            found != null -> {
                Text(
                    stringResource(
                        when {
                            better.isOtherLanguage -> R.string.moku_better_yours
                            isOnlyWay -> R.string.moku_better_only
                            else -> R.string.moku_better_title
                        },
                        found.sourceName,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        editionFacts(found),
                        stringResource(R.string.moku_better_keeps).takeIf { manga.favorite || hasStarted },
                        stringResource(R.string.moku_better_failed).takeIf { better.hasFailed },
                    ).joinToString(". ") { it.trimEnd('.') } + ".",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                MokuPill(
                    stringResource(R.string.moku_better_go),
                    { scope.moveTo(finder, manga, found, hasStarted, better) { navigator.replace(MangaScreen(it, true)) } },
                    icon = MokuIcons.Swap,
                    // With something to read here, reading is the main action.
                    filled = isOnlyWay,
                    busy = better.isMoving,
                )
            }
            progress != null || better.isMoving -> Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(modifier = Modifier.size(22.dp))
                Text(
                    if (progress != null && progress.asked < progress.total) {
                        stringResource(R.string.moku_better_looking)
                    } else {
                        stringResource(R.string.moku_better_choosing)
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            else -> Text(
                stringResource(
                    R.string.moku_better_arrived,
                    remember(manga.source) { Injekt.get<SourceManager>().getOrStub(manga.source).name },
                    better.cameFrom.orEmpty(),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun CoroutineScope.moveTo(
    finder: EditionFinder,
    manga: Manga,
    edition: Edition,
    hasStarted: Boolean,
    better: BetterEdition,
    onMoved: (Long) -> Unit,
) = launch {
    better.isMoving = true
    better.hasFailed = false
    try {
        // Half a move would leave the shelf without the work.
        onMoved(withContext(Dispatchers.IO + NonCancellable) { finder.move(manga, edition, hasStarted) })
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        better.isMoving = false
        better.hasFailed = true
    }
}

/** "chapters 1 to 120", "4 chapters, between 1 and 145", or what is known of it. */
@Composable
fun editionFacts(edition: Edition): String {
    val coverage = edition.coverage
    return listOfNotNull(
        stringResource(R.string.moku_only_english).takeIf { edition.isEnglishOnly },
        when {
            coverage == null || coverage.count == 0 -> null
            coverage.count == 1 -> plural(R.string.moku_one_chapter, R.string.moku_many_chapters, 1)
            coverage.isWhole -> stringResource(R.string.moku_chapters_range, coverage.first, coverage.last)
            else -> stringResource(R.string.moku_chapters_between, coverage.count, coverage.first, coverage.last)
        },
    ).joinToString("  ·  ")
}

/** All the sources that have the work, with how much of it each one has. */
@Composable
fun EditionsSheet(manga: Manga, hasStarted: Boolean, onDismiss: () -> Unit) {
    val finder = remember { Injekt.get<EditionFinder>() }
    val navigator = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val better = remember { BetterEdition() }
    var editions by remember { mutableStateOf<List<Edition>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(manga.id, attempt) {
        editions = try {
            finder.editions(manga) {
                better.progress = it
                better.isUnheard = it.isUnheard
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        better.progress = null
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_change_source)) {
        val list = editions
        if (list == null || better.isMoving) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner(modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                val progress = better.progress
                Text(
                    if (progress != null && progress.asked < progress.total) {
                        stringResource(R.string.moku_asking_sources, progress.asked, progress.total)
                    } else {
                        stringResource(R.string.moku_better_choosing)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            Text(
                stringResource(
                    when {
                        better.hasFailed -> R.string.moku_better_failed
                        list.isEmpty() && better.isUnheard -> R.string.moku_editions_unheard
                        list.isEmpty() -> R.string.moku_editions_none
                        else -> R.string.moku_editions_text
                    },
                ),
                Modifier.padding(horizontal = MokuGutter).padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            list.forEach { edition ->
                MokuRow(
                    edition.sourceName,
                    icon = MokuIcons.Swap,
                    summary = editionFacts(edition),
                    onClick = {
                        scope.moveTo(finder, manga, edition, hasStarted, better) {
                            onDismiss()
                            navigator.replace(MangaScreen(it, true))
                        }
                    },
                )
            }
            val onAdd = {
                onDismiss()
                navigator.push(SourcesScreen(startsNow = true, title = manga.title))
            }
            if (list.isEmpty() && better.isUnheard) {
                MokuPill(
                    stringResource(R.string.moku_try_again),
                    {
                        editions = null
                        attempt++
                    },
                    Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                )
            } else if (list.isEmpty()) {
                MokuPill(
                    stringResource(R.string.moku_expand),
                    onAdd,
                    Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                    icon = MokuIcons.Plus,
                )
            } else {
                MokuRow(
                    stringResource(R.string.moku_expand),
                    icon = MokuIcons.Plus,
                    summary = stringResource(R.string.moku_editions_add),
                    onClick = onAdd,
                )
            }
        }
    }
}
