package app.mokumoku.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import app.mokumoku.theme.topLine
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import eu.kanade.presentation.util.Tab
import kotlinx.coroutines.launch

/** The four sections. Touching the open one goes back to its start. */
@Composable
fun MokuNavBar(tabs: List<Tab>) {
    Row(
        Modifier.fillMaxWidth().background(colors.background).topLine().navigationBarsPadding().height(66.dp).selectableGroup(),
    ) { tabs.forEach { NavItem(it, Modifier.weight(1f).fillMaxHeight()) } }
}

/** The same at the side, for tablets. */
@Composable
fun MokuNavRail(tabs: List<Tab>) {
    val isOverArt = StatusBarArt.isOverArt && !moku.isDark
    val clock = WindowInsets.statusBars
    Column(
        Modifier.fillMaxHeight().background(colors.background)
            .drawBehind {
                // The clock is above this bar and goes white over dark art.
                if (isOverArt) drawRect(Color(0xFF161616), size = Size(size.width, clock.getTop(this).toFloat()))
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .width(88.dp).selectableGroup(),
        verticalArrangement = Arrangement.Center,
    ) {
        // Closer together in a phone lying down, where they would not fit.
        tabs.forEach { NavItem(it, Modifier.fillMaxWidth().weight(1f, fill = false).height(80.dp)) }
    }
}

@Composable
private fun NavItem(tab: Tab, modifier: Modifier) {
    val tabs = LocalTabNavigator.current
    val navigator = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val selected = tabs.current::class == tab::class
    val source = remember { MutableInteractionSource() }
    val stroke by animateFloatAsState(if (selected) 1f else 0f, spring(.75f, Spring.StiffnessMediumLow), label = "stroke")
    val tint by animateColorAsState(if (selected) colors.onBackground else colors.onSurfaceVariant, label = "tint")
    val accent = colors.primary
    Column(
        modifier.selectable(selected, source, indication = null, role = Role.Tab) {
            if (selected) scope.launch { tab.onReselect(navigator) } else tabs.current = tab
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            tab.options.icon!!,
            null,
            Modifier.size(25.dp).graphicsLayer {
                scaleX = 1f + .1f * stroke
                scaleY = scaleX
            },
            tint = tint,
        )
        Text(
            tab.options.title,
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        // A stroke of the brush, thicker where it starts
        Canvas(Modifier.size(26.dp, 4.dp)) {
            val long = size.width * stroke.coerceIn(0f, 1f)
            if (long < 1f) return@Canvas
            val from = (size.width - long) / 2
            drawPath(
                Path().apply {
                    moveTo(from, size.height * .3f)
                    quadraticTo(from + long * .4f, -size.height * .1f, from + long, size.height * .45f)
                    quadraticTo(from + long * .4f, size.height * 1.1f, from, size.height * .95f)
                    close()
                },
                accent,
            )
        }
    }
}
