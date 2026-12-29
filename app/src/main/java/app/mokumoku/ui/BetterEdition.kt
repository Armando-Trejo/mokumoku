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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.Edition
import app.mokumoku.data.SameWorks
import app.mokumoku.source.Borrowed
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
    var cameForLanguage by mutableStateOf(false)
    val isBusy get() = progress != null || isMoving

    /** The other sources are being asked for the chapters that are missing here. */
    var isCompleting by mutableStateOf(false)

    /** The chapters that they added. */
    var added by mutableStateOf<EditionFinder.Added?>(null)

    /** The other sources were already asked, and this is the one that stays. */
    var hasLooked by mutableStateOf(false)

    /** There were other sources to ask. */
    var hasOthers by mutableStateOf(false)

    /** They did not answer, so nothing is known of what they have. */
    var isUnheard by mutableStateOf(false)

    /** "Read" was touched while the beginning of the story was still being looked for. */
    var willRead by mutableStateOf(false)

    /** The source that failed was already asked a second time. */
    var hasRetried = false

    /** What is open is in a language that the reader did not choose. */
    var isOtherLanguage by mutableStateOf(false)
}

/**
 * When what is open begins late, has holes or has nothing, looks in the other sources. If nothing was read or saved it
 * goes there by itself; otherwise it only offers it, because what is saved belongs to the reader.
 */
@Composable
fun rememberBetterEdition(state: MangaScreenModel.State.Success, hasStarted: Boolean, onRetry: () -> Unit): BetterEdition {
    val manga = state.manga
    val finder = remember { Injekt.get<EditionFinder>() }
    val navigator = LocalNavigator.currentOrThrow
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val languages by preferences.languagesFlow.collectAsStateFlow(preferences.languages)
    val better = remember(manga.id, languages) { BetterEdition() }
    LaunchedEffect(manga.id) {
        finder.arrival(manga.id)?.let {
            better.cameFrom = it.from
            better.cameForLanguage = it.forLanguage
        }
        if (finder.wasAwaited(manga.id)) better.willRead = true
    }
    val latest by rememberUpdatedState(state)
    // What others lend is added by this same search, and is no reason to start it again.
    val own = remember(state.chapters) { state.chapters.count { !Borrowed.isBorrowed(it.chapter.url) } }
    LaunchedEffect(manga.id, languages, state.isRefreshingData, own) {
        // The list of chapters may still be arriving.
        delay(600)
        finder.awaitSources()
        if (state.isRefreshingData || better.found != null || better.isMoving) return@LaunchedEffect
        if (own == 0 && better.hasRetried) {
            better.hasRetried = false
            better.hasLooked = true
            return@LaunchedEffect
        }
        fun numbers() = latest.chapters.map { it.chapter.chapterNumber.toFloat() }
        suspend fun look(): Edition? = withContext(Dispatchers.IO) {
            // A source in another language is always worth leaving, even with only the built-in one to go to.
            val isWorthIt = better.hasOthers || finder.isInOtherLanguage(manga)
            if (!isWorthIt || !finder.isPoor(manga, numbers())) return@withContext null
            finder.better(manga, numbers()) {
                better.progress = it
                better.isUnheard = it.isUnheard
            }
        }
        try {
            better.hasOthers = withContext(Dispatchers.IO) { finder.hasOthers() }
            if (own > 0) withContext(Dispatchers.IO) { finder.refresh(manga) }
            // Read before from another source, it goes on from there.
            val isFollowed = own > 0 && Injekt.get<SameWorks>().follow(manga)
            // Who already reads it here stays here: what is missing comes from the others.
            val isSettled = manga.favorite || hasStarted || isFollowed
            val canComplete = better.hasOthers && own > 0 && !finder.isInOtherLanguage(manga)
            var edition = if (isSettled && canComplete) null else look()
            if (edition == null && canComplete) {
                better.progress = null
                val added = finder.complete(manga, latest.chapters.map { it.chapter }) {
                    better.isCompleting = true
                    better.isUnheard = it.isUnheard
                }
                better.isCompleting = false
                if (added != null && added.count > 0) better.added = added
                if (isSettled) edition = look()
            }
            if (edition == null) {
                // A source that failed may answer the second time, and there is no other one to go to.
                if (own == 0 && latest.hasFailed) {
                    better.hasRetried = true
                    onRetry()
                } else {
                    better.hasLooked = true
                }
                return@LaunchedEffect
            }
            better.isOtherLanguage = finder.isInOtherLanguage(manga)
            // With nothing here for them to read, they are taken to their edition, saved or not.
            val hasNothing = latest.chapters.isEmpty() && (!latest.hasFailed || better.isOtherLanguage)
            if (!hasNothing && (isSettled || better.isOtherLanguage)) {
                better.found = edition
                better.hasLooked = true
            } else {
                better.isMoving = true
                val id = withContext(Dispatchers.IO) {
                    finder.move(manga, edition, keepsProgress = isSettled, isOwnIdea = true, forLanguage = hasNothing)
                }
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
            better.isCompleting = false
        }
    }
    return better
}

/** What the other sources add to the chapters, said next to them. */
@Composable
fun AddedChapters(better: BetterEdition, modifier: Modifier = Modifier) {
    val added = better.added
    if (!better.isCompleting && added == null) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (added == null) Spinner(modifier = Modifier.size(16.dp))
        Text(
            when {
                added == null -> stringResource(R.string.moku_added_looking)
                added.count == 1 -> stringResource(R.string.moku_added_one, added.sources.joinToString())
                else -> stringResource(R.string.moku_added_many, added.count, added.sources.joinToString())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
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
                    if (better.cameForLanguage) R.string.moku_better_arrived_language else R.string.moku_better_arrived,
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
