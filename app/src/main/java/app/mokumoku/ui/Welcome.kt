package app.mokumoku.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.SourceSetup
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuMark
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.Seal
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.appear
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.halftone
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private enum class WelcomePage { HELLO, TOUR, LANGUAGES, SOURCES, ACCOUNT }

/** The welcome again, from Ajustes. */
class TourScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        WelcomeContent(isFirstTime = false, onDone = navigator::pop)
    }
}

/** What the app does in a few seconds, and the only choices needed before reading. The rest waits in Ajustes. */
@Composable
fun WelcomeContent(isFirstTime: Boolean, onDone: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val hasAccounts = remember { social.cloud.isAvailable }
    val user by social.user.collectAsStateFlow()
    val pages = remember { WelcomePage.entries.filter { it != WelcomePage.ACCOUNT || (hasAccounts && isFirstTime) } }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val page = pages[pager.currentPage]
    val isLast = pager.currentPage == pages.lastIndex
    var scene by rememberSaveable { mutableStateOf(Scene.SEARCH) }
    fun go(by: Int) {
        val next = Scene.entries.getOrNull(scene.ordinal + by)
        if (page == WelcomePage.TOUR && next != null) {
            scene = next
        } else {
            scope.launch { pager.animateScrollToPage(pager.currentPage + by) }
        }
    }

    val isCatalogShort by remember { Injekt.get<SourceSetup>().isPending }.collectAsState(false)

    // Back from signing in there is nothing left to ask.
    LaunchedEffect(user, pager.currentPage) {
        if (user != null && page == WelcomePage.ACCOUNT) onDone()
    }

    BackHandler(pager.currentPage > 0) { go(-1) }

    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Column(Modifier.fillMaxSize().grain().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f), key = { pages[it] }) { index ->
                when (pages[index]) {
                    WelcomePage.HELLO -> Hello()
                    WelcomePage.TOUR -> TourScenes(scene, page == WelcomePage.TOUR && !pager.isScrollInProgress) { scene = it }
                    WelcomePage.LANGUAGES -> Choice("語", R.string.moku_welcome_languages, R.string.moku_manga_languages_hint) {
                        MangaLanguageChoice()
                    }
                    WelcomePage.SOURCES -> Choice("源", R.string.moku_welcome_sources, R.string.moku_welcome_sources_text) {
                        CatalogPicture(1.5f)
                        ExpandCatalog()
                    }
                    WelcomePage.ACCOUNT -> Account()
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 12.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterVertically,
            ) {
                pages.indices.forEach { index ->
                    val isOn = index == pager.currentPage
                    Box(
                        Modifier.animateContentSize().size(if (isOn) 22.dp else 7.dp, 7.dp).clip(CircleShape)
                            .background(if (isOn) colors.primary else colors.outline),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (!isLast) TextAction(stringResource(R.string.moku_skip), onDone)
                MokuPill(
                    stringResource(
                        when {
                            !isLast -> R.string.moku_next
                            page == WelcomePage.ACCOUNT -> R.string.moku_without_account
                            else -> R.string.moku_start
                        },
                    ),
                    { if (isLast) onDone() else go(1) },
                    // Where the page has a button of its own, that one is the main one.
                    filled = page != WelcomePage.ACCOUNT && !(page == WelcomePage.SOURCES && isCatalogShort),
                )
            }
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 20.dp, bottom = 16.dp),
    content = content,
)

@Composable
private fun Title(title: Int, text: Int) {
    Text(
        stringResource(title),
        Modifier.padding(horizontal = MokuGutter).semantics { heading() },
        style = MaterialTheme.typography.displaySmall,
    )
    Text(
        stringResource(text),
        Modifier.padding(horizontal = MokuGutter, vertical = 10.dp).widthIn(max = 520.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun Hello() = Column(Modifier.fillMaxSize()) {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(1100, 150, LinearOutSlowInEasing)) }
    Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp).halftone(ToneFrom.TopEnd, alpha = 2f, cell = 12.dp)) {
        ClockShade()
        MokuMark(
            84.dp,
            Modifier.align(Alignment.BottomStart).padding(start = MokuGutter, bottom = 18.dp).clearAndSetSemantics {},
            drawn = { drawn.value },
        )
    }
    Column(Modifier.padding(top = 14.dp, bottom = 12.dp).appear()) {
        Title(R.string.moku_hello, R.string.moku_hello_text)
        Tag(stringResource(R.string.moku_app_language), Modifier.padding(start = MokuGutter, top = 12.dp, bottom = 10.dp))
        AppLanguageChoice()
    }
}

/** The dots fade under the clock and the battery, so that both can be read. */
@Composable
private fun ClockShade() = Box(
    Modifier.fillMaxWidth().height(80.dp).background(
        Brush.verticalGradient(.45f to colors.background, 1f to colors.background.copy(alpha = 0f)),
    ),
)

@Composable
private fun Choice(seal: String, title: Int, text: Int, content: @Composable ColumnScope.() -> Unit) = Page {
    Seal(seal, Modifier.padding(start = MokuGutter, bottom = 16.dp), 44.dp, filled = true)
    Title(title, text)
    content()
}

@Composable
private fun Account() {
    val navigator = LocalNavigator.currentOrThrow
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 120.dp).halftone(ToneFrom.TopEnd, alpha = 1.6f, cell = 10.dp)) {
            ClockShade()
            Seal("友", Modifier.align(Alignment.BottomStart).padding(start = MokuGutter), 72.dp, filled = true)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 22.dp, bottom = 12.dp)) {
            Title(R.string.moku_welcome_account, R.string.moku_welcome_account_text)
            MokuPill(
                stringResource(R.string.moku_welcome_account_action),
                { navigator.push(AccountScreen()) },
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 12.dp),
            )
        }
    }
}
