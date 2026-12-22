package app.mokumoku.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.mokumoku.data.WorkOpener
import app.mokumoku.data.WorkRef
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Opens a work wherever it comes from. */
@Composable
fun rememberWorkNavigator(): (WorkRef) -> Unit {
    val navigator = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember(navigator) {
        { work ->
            scope.launch {
                val id = try {
                    Injekt.get<WorkOpener>().open(work)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (id != null) {
                    navigator.push(MangaScreen(id, fromSource = true))
                } else {
                    context.toast(context.getString(R.string.moku_work_unavailable))
                }
            }
        }
    }
}

fun Context.read(mangaId: Long, chapterId: Long) = startActivity(ReaderActivity.newIntent(this, mangaId, chapterId))

fun Context.findActivity(): Activity? = generateSequence(this) { (it as? ContextWrapper)?.baseContext }
    .filterIsInstance<Activity>().firstOrNull()

fun epochDayLabel(day: Long): String =
    LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@Composable
fun relativeTime(millis: Long): String = if (millis <= 0) {
    ""
} else if (System.currentTimeMillis() - millis in 0 until DateUtils.MINUTE_IN_MILLIS) {
    stringResource(R.string.moku_just_now)
} else {
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
}

/** Same name as the preference helper otherwise. */
@Composable
fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateFlow(): androidx.compose.runtime.State<T> =
    androidx.compose.runtime.produceState(value, this) { collect { value = it } }

@Composable
fun <T> kotlinx.coroutines.flow.Flow<T>.collectAsStateFlow(initial: T): androidx.compose.runtime.State<T> {
    val flow = remember { this }
    return androidx.compose.runtime.produceState(initial, flow) { flow.collect { value = it } }
}
