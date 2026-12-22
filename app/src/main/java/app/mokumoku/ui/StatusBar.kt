package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Clock and battery go white while there is dark art behind them, whatever the mode. */
object StatusBarArt {
    private var holders by mutableIntStateOf(0)
    val isOverArt get() = holders > 0

    @Composable
    fun Effect(isOverArt: Boolean) {
        DisposableEffect(isOverArt) {
            if (isOverArt) holders++
            onDispose { if (isOverArt) holders-- }
        }
    }
}

/** Page colour behind the clock, so that content does not scroll through it. */
@Composable
fun StatusBarBand() {
    Box(
        Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
            .background(MaterialTheme.colorScheme.background),
    )
}
