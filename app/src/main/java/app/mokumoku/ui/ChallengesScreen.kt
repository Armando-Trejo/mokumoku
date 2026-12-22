package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.Achievement
import app.mokumoku.data.Challenge
import app.mokumoku.data.DiaryEntry
import app.mokumoku.data.MokuProfile
import app.mokumoku.data.MokuStore
import app.mokumoku.data.ReadChapter
import app.mokumoku.data.ReadingLog
import app.mokumoku.data.currentStreak
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun rememberReadChapters(profile: MokuProfile): List<ReadChapter>? {
    val chapters by produceState<List<ReadChapter>?>(null, profile.chaptersRead) {
        value = Injekt.get<ReadingLog>().chapters().also { Injekt.get<MokuStore>().catchUp(it) }
    }
    return chapters
}

/** The streak, the goal of the year, the challenges of the month and the seals. */
class ChallengesScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val store = remember { Injekt.get<MokuStore>() }
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val profile by store.profile.collectAsState()
        val diary by store.diary.collectAsState()
        val goal by preferences.yearGoal.collectAsState()
        val loaded = rememberReadChapters(profile)
        val chapters = loaded.orEmpty()
        val today = remember { LocalDate.now() }
        var isSettingGoal by rememberSaveable { mutableStateOf(false) }

        MokuPage(stringResource(R.string.moku_challenges), navigator::pop) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                item("streak") {
                    Column(Modifier.padding(horizontal = MokuGutter).padding(top = 10.dp)) {
                        StreakCard(profile, chapters)
                    }
                }
                item("goal") {
                    Column(Modifier.padding(top = 24.dp)) {
                        SectionTitle(
                            stringResource(R.string.moku_goal_title, today.year),
                            seal = "的",
                            action = if (goal > 0) stringResource(R.string.moku_goal_change) else null,
                            onAction = { isSettingGoal = true },
                        )
                        Column(Modifier.padding(horizontal = MokuGutter, vertical = 6.dp)) {
                            if (goal > 0) {
                                val read = chapters.count { ReadingLog.yearOf(it.day) == today.year }
                                GoalProgress(read, goal, today)
                            } else {
                                Text(
                                    stringResource(R.string.moku_goal_text),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(14.dp))
                                MokuPill(stringResource(R.string.moku_goal_set), { isSettingGoal = true })
                            }
                        }
                    }
                }
                item("month") {
                    val name = today.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
                    SectionTitle(stringResource(R.string.moku_challenges_month, name), Modifier.padding(top = 26.dp), seal = "挑")
                }
                items(Challenge.entries, key = { it.name }) { ChallengeRow(it, it.progress(YearMonth.from(today), chapters, diary)) }
                item("seals") { Seals(profile, diary, chapters.size) }
                item("year") {
                    MokuRow(
                        stringResource(R.string.moku_year_title),
                        Modifier.padding(top = 18.dp),
                        icon = MokuIcons.Image,
                        summary = stringResource(R.string.moku_year_summary),
                        onClick = { navigator.push(YearScreen()) },
                    )
                }
            }
        }
        if (isSettingGoal) GoalSheet(goal, preferences.yearGoal::set) { isSettingGoal = false }
    }
}

/** The days in a row, and the last seven one by one. */
@Composable
fun StreakCard(profile: MokuProfile, chapters: List<ReadChapter>, onClick: (() -> Unit)? = null) {
    val today = remember { LocalDate.now() }
    val streak = profile.currentStreak()
    MokuCard(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(streak.toString(), style = MaterialTheme.typography.displayLarge, maxLines = 1)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (streak == 1) R.string.moku_streak_day else R.string.moku_streak_days),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        when {
                            streak == 0 -> R.string.moku_streak_start
                            profile.lastReadDay == today.toEpochDay() -> R.string.moku_streak_done
                            else -> R.string.moku_streak_keep
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (onClick != null) Icon(MokuIcons.Chevron, null, Modifier.size(20.dp), colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        // The streak also counts what is no longer in the history.
        val read = remember(chapters, profile) {
            chapters.mapTo(HashSet()) { it.day } + (0 until profile.streak).map { profile.lastReadDay - it }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
            (6 downTo 0).forEach { ago ->
                val day = today.minusDays(ago.toLong())
                val isRead = day.toEpochDay() in read
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(if (isRead) colors.onBackground else colors.surfaceContainerHighest)
                            .border(if (ago == 0) 2.dp else moku.line, if (ago == 0) colors.onBackground else colors.outlineVariant, CircleShape),
                        Alignment.Center,
                    ) { if (isRead) Icon(MokuIcons.Check, null, Modifier.size(16.dp), colors.background) }
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ago == 0) colors.onBackground else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalProgress(read: Int, goal: Int, today: LocalDate) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(read.toString(), style = MaterialTheme.typography.displaySmall)
        Text(
            stringResource(R.string.moku_goal_of, goal),
            Modifier.padding(bottom = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
    ReadingProgress(read / goal.toFloat(), Modifier.padding(vertical = 10.dp))
    val expected = goal.toLong() * today.dayOfYear / today.lengthOfYear()
    Text(
        when {
            read >= goal -> stringResource(R.string.moku_goal_done)
            read >= expected -> stringResource(R.string.moku_goal_on_time)
            else -> plural(R.string.moku_goal_behind_one, R.string.moku_goal_behind, (expected - read).toInt())
        },
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun ChallengeRow(challenge: Challenge, progress: Int) {
    val isDone = progress >= challenge.goal
    val title = when (challenge) {
        Challenge.CHAPTERS -> R.string.moku_challenge_chapters
        Challenge.DAYS_IN_A_ROW -> R.string.moku_challenge_days
        Challenge.NEW_WORKS -> R.string.moku_challenge_works
        Challenge.DIARY -> R.string.moku_challenge_diary
        Challenge.REVIEWS -> R.string.moku_challenge_reviews
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 11.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (isDone) colors.onBackground else colors.surfaceContainerLow)
                .border(moku.line, colors.outlineVariant, CircleShape),
            Alignment.Center,
        ) { if (isDone) Icon(MokuIcons.Check, null, Modifier.size(18.dp), colors.background) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title, challenge.goal), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Tag("$progress/${challenge.goal}")
            }
            ReadingProgress(progress / challenge.goal.toFloat())
        }
    }
}

@Composable
private fun Seals(profile: MokuProfile, diary: List<DiaryEntry>, read: Int) {
    val all = Achievement.entries.map { it to it.progress(profile, diary, read) }
    Column(Modifier.padding(top = 26.dp)) {
        SectionTitle(stringResource(R.string.moku_seals), seal = "印")
        Text(
            stringResource(R.string.moku_seals_text, all.count { (seal, count) -> count >= seal.goal }, all.size),
            Modifier.padding(horizontal = MokuGutter),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Column(Modifier.padding(horizontal = MokuGutter, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            all.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (seal, count) ->
                        val isEarned = count >= seal.goal
                        Column(
                            Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Seal(seal.seal, Modifier.alpha(if (isEarned) 1f else .45f), 60.dp, filled = isEarned)
                            Text(
                                stringResource(seal.label()),
                                style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.Center,
                            )
                            Tag(if (isEarned) stringResource(R.string.moku_seal_earned) else "$count/${seal.goal}")
                        }
                    }
                }
            }
        }
    }
}

private fun Achievement.label() = when (this) {
    Achievement.FIRST_CHAPTER -> R.string.moku_seal_first_chapter
    Achievement.HUNDRED -> R.string.moku_seal_hundred
    Achievement.THOUSAND -> R.string.moku_seal_thousand
    Achievement.WEEK -> R.string.moku_seal_week
    Achievement.MONTH -> R.string.moku_seal_month
    Achievement.SEASON -> R.string.moku_seal_season
    Achievement.FIRST_ENTRY -> R.string.moku_seal_first_entry
    Achievement.TEN_REVIEWS -> R.string.moku_seal_reviews
    Achievement.FIFTY_ENTRIES -> R.string.moku_seal_entries
}

@Composable
private fun GoalSheet(goal: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (goal > 0) goal.toString() else "") }
    val chosen = text.toIntOrNull() ?: 0
    MokuSheet(onDismiss, stringResource(R.string.moku_goal_set)) {
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100, 250, 500, 1000).forEach { MokuChip(it.toString(), chosen == it, { text = it.toString() }) }
            }
            MokuTextField(
                text,
                { text = it.filter(Char::isDigit) },
                stringResource(R.string.moku_goal_field),
                maxLength = 5,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isLabelled = true,
            )
            MokuPill(stringResource(R.string.moku_save), {
                onSave(chosen)
                onDismiss()
            }, Modifier.fillMaxWidth(), enabled = chosen > 0)
            if (goal > 0) {
                TextAction(stringResource(R.string.moku_goal_remove), {
                    onSave(0)
                    onDismiss()
                })
            }
        }
    }
}
