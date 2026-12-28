package app.mokumoku.theme

import android.content.res.Configuration
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** From here there is room for two columns: an open foldable, a tablet or a phone lying down. */
val WideFrom: Dp = 600.dp

@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp.dp >= WideFrom

/** The outer screen of a foldable, where a title or a button has to say the same in fewer letters. */
@Composable
fun isNarrow(): Boolean = LocalConfiguration.current.screenWidthDp < 360

/** Covers side by side: three in the narrow screen of a closed foldable, larger ones when there is room. */
@Composable
fun coverCells(): GridCells = GridCells.Adaptive(
    when (LocalConfiguration.current.screenWidthDp) {
        in 0..<380 -> 92.dp
        in 380..<600 -> 104.dp
        else -> 124.dp
    },
)

/**
 * Two pages at once, like an open book: with the phone lying down, or with a foldable open, whose screen is
 * almost square and leaves for each page the width of a whole phone.
 */
fun Configuration.hasRoomForTwoPages(): Boolean =
    screenWidthDp > screenHeightDp || (smallestScreenWidthDp >= 600 && screenWidthDp >= screenHeightDp * .82f)
