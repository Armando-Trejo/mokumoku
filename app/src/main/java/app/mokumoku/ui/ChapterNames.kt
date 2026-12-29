package app.mokumoku.ui

import androidx.compose.runtime.Composable
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val GENERIC_CHAPTER = Regex("""^(?:chapter|ch\.)\s*(\d+(?:\.\d+)?)(?=$|\s*[-:–|])""", RegexOption.IGNORE_CASE)

/** Sources in any language name their chapters «Chapter 12»; the reader sees it in the language of the app. */
@Composable
fun chapterTitle(name: String): String {
    val match = GENERIC_CHAPTER.find(name) ?: return name
    return stringResource(MR.strings.display_mode_chapter, match.groupValues[1]) + name.substring(match.range.last + 1)
}
