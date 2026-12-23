package app.mokumoku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import app.mokumoku.theme.pressable
import eu.kanade.tachiyomi.R
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The reading languages, in sight wherever they decide what is shown, and changed right there. */
@Composable
fun LanguageButton(modifier: Modifier = Modifier, style: IconStyle = IconStyle.Outlined, size: Dp = 46.dp) {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val chosen by preferences.languagesFlow.collectAsStateFlow(preferences.languages)
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val tint = if (style == IconStyle.OnImage) Color.White else colors.onBackground
    val names = chosen.map { stringResource(it.label) }.joinToString(", ")
    val description = stringResource(R.string.moku_reading_in, names)
    Row(
        modifier.pressable(source).height(size).clip(CircleShape)
            .then(
                if (style == IconStyle.OnImage) {
                    Modifier.background(Color.Black.copy(alpha = .68f))
                } else {
                    Modifier.border(moku.line, moku.lineColor, CircleShape)
                },
            )
            .clickable(source, null, role = Role.Button) { isOpen = true }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    isOpen = true
                    true
                }
            }
            .padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MokuIcons.Globe, null, Modifier.size(19.dp), tint)
        Text(shortLanguages(chosen), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
    }
    if (isOpen) LanguageSheet { isOpen = false }
}

/** "ES", "EN·ES" or "EN+2": both kinds of Spanish read the same here. */
fun shortLanguages(chosen: List<MangaLanguage>): String {
    val codes = chosen.map { it.short.substringBefore('-') }.distinct()
    return if (codes.size > 2) "${codes.first()}+${codes.size - 1}" else codes.joinToString("·")
}

@Composable
fun LanguageSheet(onDismiss: () -> Unit) {
    val preferences = remember { Injekt.get<MokuPreferences>() }
    var chosen by remember { mutableStateOf(preferences.languages) }
    // All at once and when leaving: with each touch, the page below would load again and take this sheet with it.
    DisposableEffect(Unit) {
        onDispose { if (chosen != preferences.languages) preferences.languages = chosen }
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_manga_languages)) {
        Text(
            stringResource(R.string.moku_reading_in_text),
            Modifier.padding(horizontal = MokuGutter).padding(bottom = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        MangaLanguageChoice(chosen) { chosen = it }
        MokuPill(
            stringResource(R.string.moku_done),
            onDismiss,
            Modifier.padding(horizontal = MokuGutter).padding(top = 12.dp),
            icon = MokuIcons.Check,
        )
    }
}
