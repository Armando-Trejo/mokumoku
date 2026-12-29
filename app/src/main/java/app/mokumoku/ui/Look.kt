package app.mokumoku.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.core.Contrast
import app.mokumoku.core.Halftone
import app.mokumoku.core.MokuAccent
import app.mokumoku.core.MokuMode
import app.mokumoku.core.MokuPreferences
import app.mokumoku.theme.MokuEye
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuLook
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuSlider
import app.mokumoku.theme.Tag
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import eu.kanade.tachiyomi.R
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.abs

@Composable
fun ModeSheet(onDismiss: () -> Unit) {
    MokuSheet(onDismiss, stringResource(R.string.moku_appearance)) { LookChoices() }
}

/** Background, accent and screen tone. The same in the quick menu, in the welcome and in Ajustes: the app is the sample. */
@Composable
fun LookChoices() {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val mode by preferences.mode.collectAsState()
    val accent by preferences.accent.collectAsState()
    val warmth by preferences.warmth.collectAsState()
    val pattern by preferences.halftone.collectAsState()
    val strength by preferences.halftoneStrength.collectAsState()

    // The current kind first: what is on screen is always in sight.
    val (same, other) = remember { MokuMode.entries.partition { it.isDark == mode.isDark } }
    listOf(same, other).forEach { group ->
        LookTitle(if (group.first().isDark) R.string.moku_modes_dark else R.string.moku_modes_light)
        LookRow {
            group.forEach { option ->
                MokuLook(option, warmth, accent, pattern, strength, false) {
                    ModeTile(option, option == mode) { preferences.selectMode(option) }
                }
            }
        }
    }
    AnimatedVisibility(mode == MokuMode.KINDLE) {
        Column(Modifier.padding(horizontal = MokuGutter)) {
            var position by remember { mutableFloatStateOf(warmth.toFloat()) }
            val label = stringResource(R.string.moku_warmth)
            Text(label, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium)
            MokuSlider(position, 0f..100f, label, onDone = { preferences.selectWarmth(position.toInt()) }) { position = it }
        }
    }

    LookTitle(R.string.moku_accent)
    LookRow {
        MokuAccent.entries.forEach { option ->
            AccentDot(stringResource(option.label), option.argb, accent == option.argb) { preferences.accent.set(option.argb) }
        }
    }
    Column(Modifier.padding(horizontal = MokuGutter)) {
        val hues = remember { List(13) { Color.hsv(it * 30f % 360f, .74f, .88f) } }
        val isOwn = accent != 0 && MokuAccent.entries.none { it.argb == accent }
        var hue by remember { mutableFloatStateOf(if (accent == 0) 0f else hueOf(accent)) }
        // The knob follows the dots too, not only the finger.
        LaunchedEffect(accent) {
            val chosen = if (accent == 0) 0f else hueOf(accent)
            if (abs(chosen - hue) > 2f) hue = chosen
        }
        val label = stringResource(R.string.moku_accent_own)
        Text(
            label,
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isOwn) colors.onBackground else colors.onSurfaceVariant,
        )
        MokuSlider(
            hue,
            0f..359f,
            label,
            track = hues,
            thumb = if (accent == 0) Color.Unspecified else Color(accent),
        ) {
            hue = it
            preferences.accent.set(android.graphics.Color.HSVToColor(floatArrayOf(it, .74f, .88f)))
        }
    }

    LookTitle(R.string.moku_halftone)
    LookRow { Halftone.entries.forEach { option -> ToneTile(option, option == pattern) { preferences.halftone.set(option) } } }
    AnimatedVisibility(pattern != Halftone.NONE) {
        Column(Modifier.padding(horizontal = MokuGutter)) {
            var position by remember { mutableFloatStateOf(strength.toFloat()) }
            val label = stringResource(R.string.moku_halftone_strength)
            Text(label, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium)
            MokuSlider(position, 10f..100f, label) {
                position = it
                preferences.halftoneStrength.set(it.toInt())
            }
        }
    }
}

private fun hueOf(argb: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }[0]

@Composable
private fun LookTitle(title: Int) =
    Tag(stringResource(title), Modifier.padding(start = MokuGutter, top = 20.dp, bottom = 10.dp))

@Composable
private fun LookRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MokuGutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

/** A small page drawn with the real colours of the mode. */
@Composable
private fun ModeTile(mode: MokuMode, selected: Boolean, onClick: () -> Unit) {
    val label = stringResource(mode.label)
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.size(104.dp, 132.dp).clip(shape).background(colors.background)
            .halftone(ToneFrom.TopEnd, alpha = 1.3f, cell = 6.dp)
            .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            MokuEye(22.dp)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(34.dp, 8.dp).clip(CircleShape).background(colors.primary))
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) CheckMark(Modifier.align(Alignment.TopEnd).padding(10.dp))
    }
}

@Composable
private fun CheckMark(modifier: Modifier) {
    Box(modifier.size(24.dp).clip(CircleShape).background(colors.primary), Alignment.Center) {
        Icon(MokuIcons.Check, null, Modifier.size(15.dp), tint = colors.onPrimary)
    }
}

@Composable
private fun AccentDot(label: String, argb: Int, selected: Boolean, onClick: () -> Unit) {
    val fill = if (argb == 0) colors.onBackground else Color(argb)
    Column(
        Modifier.width(62.dp).clip(RoundedCornerShape(14.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).border(if (selected) 2.5.dp else 0.dp, if (selected) colors.onBackground else Color.Transparent, CircleShape)
                .padding(5.dp).clip(CircleShape).background(fill),
            Alignment.Center,
        ) {
            val mark = if (argb == 0) colors.background else Color(Contrast.over(argb))
            if (selected) Icon(MokuIcons.Check, null, Modifier.size(18.dp), tint = mark)
        }
        Text(
            label,
            Modifier.padding(top = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize),
            color = if (selected) colors.onBackground else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun ToneTile(pattern: Halftone, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tokens = moku
    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp, 64.dp).clip(shape).background(colors.surfaceContainerLow)
                .then(
                    remember(pattern, tokens) { tokens.copy(halftone = pattern, halftoneStrength = 1f) }
                        .let { sample -> Modifier.halftone(ToneFrom.BottomEnd, alpha = 1.6f, tokens = sample) },
                )
                .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
                .selectable(selected, role = Role.RadioButton, onClick = onClick),
        ) { if (selected) CheckMark(Modifier.align(Alignment.TopStart).padding(8.dp)) }
        Text(
            stringResource(pattern.label),
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.onBackground else colors.onSurfaceVariant,
        )
    }
}
