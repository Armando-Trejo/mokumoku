package app.mokumoku.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.mokumoku.theme.GuideState
import app.mokumoku.theme.GuideStep
import app.mokumoku.theme.rememberGuideState
import eu.kanade.tachiyomi.R
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What the buttons of each page are for. Every page tells it once. */
object Guides {
    const val WORK = "work"
    const val READER = "reader"
    const val LIBRARY = "library"
    const val COMMUNITY = "community"

    const val READ = "read"
    const val SAVE = "save"
    const val RATE = "rate"
    const val DOWNLOAD = "download"
    const val COMMENTS = "comments"
    const val MORE = "more"
    const val CHAPTER = "chapter"
    const val SETTINGS = "settings"
    const val SHELF = "shelf"
    const val OPTIONS = "options"
    const val FRIENDS = "friends"
    const val FEED = "feed"
    const val NOTICES = "notices"

    /** More than these, and nobody reads them. */
    private const val MOST = 5

    val reader = listOf(
        GuideStep(CHAPTER, R.string.moku_guide_chapter, R.string.moku_guide_chapter_text),
        GuideStep(COMMENTS, R.string.moku_guide_comments, R.string.moku_guide_comments_here_text),
        GuideStep(SETTINGS, R.string.moku_guide_settings, R.string.moku_guide_settings_text),
    )

    val library = listOf(
        GuideStep(SHELF, R.string.moku_guide_shelf, R.string.moku_guide_shelf_text),
        GuideStep(OPTIONS, R.string.moku_guide_options, R.string.moku_guide_options_text),
    )

    val community = listOf(
        GuideStep(FRIENDS, R.string.moku_guide_friends, R.string.moku_guide_friends_text),
        GuideStep(FEED, R.string.moku_guide_feed, R.string.moku_guide_feed_text),
        GuideStep(NOTICES, R.string.moku_guide_notices, R.string.moku_guide_notices_text),
    )

    /** The buttons of the chapters are further down: [toChapters] takes the page there. */
    fun work(
        canDownload: Boolean,
        hasChapters: Boolean,
        toChapters: suspend (onMove: () -> Unit) -> Unit,
    ): List<GuideStep> = listOfNotNull(
        GuideStep(READ, R.string.moku_guide_read, R.string.moku_guide_read_text),
        GuideStep(SAVE, R.string.moku_guide_save, R.string.moku_guide_save_text),
        GuideStep(RATE, R.string.moku_guide_rate, R.string.moku_guide_rate_text),
        GuideStep(DOWNLOAD, R.string.moku_guide_download, R.string.moku_guide_download_text, toChapters).takeIf { canDownload },
        GuideStep(COMMENTS, R.string.moku_guide_comments, R.string.moku_guide_comments_text, toChapters).takeIf { hasChapters },
        GuideStep(MORE, R.string.moku_guide_more, R.string.moku_guide_more_text),
    ).take(MOST)

    /** The guides already seen. Whoever used the app before they existed also sees them once. */
    internal val seen: Preference<Set<String>>
        get() = Injekt.get<PreferenceStore>().getStringSet("moku_guides_seen", emptySet())

    /** Every page tells it again. */
    fun forget() = seen.delete()
}

/** The guide of a page: it is over for good as soon as somebody answers to it. */
@Composable
fun rememberGuide(id: String, steps: List<GuideStep>): GuideState {
    val seen = remember { Guides.seen }
    val known by seen.collectAsState()
    return rememberGuideState(id !in known, steps) { seen.set(seen.get() + id) }
}
