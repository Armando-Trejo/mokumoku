package app.mokumoku.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.data.SocialRepository
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.Seal
import app.mokumoku.theme.Stars
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.appear
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private enum class WelcomePage { HELLO, READ, DIARY, LANGUAGES, SOURCES, LOOK, DATA, ACCOUNT }

/** The welcome again, from Ajustes. */
class TourScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        WelcomeContent(isFirstTime = false, onDone = navigator::pop)
    }
}

/** What the app does, what makes it different and the few choices worth making before reading. */
@Composable
fun WelcomeContent(isFirstTime: Boolean, onDone: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val hasAccounts = remember { social.cloud.isAvailable }
    val user by social.user.collectAsStateFlow()
    val pages = remember { WelcomePage.entries.filter { it != WelcomePage.ACCOUNT || (hasAccounts && isFirstTime) } }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val isLast = pager.currentPage == pages.lastIndex
    fun go(page: Int) = scope.launch { pager.animateScrollToPage(page) }

    // Back from signing in there is nothing left to ask.
    LaunchedEffect(user, pager.currentPage) {
        if (user != null && pages[pager.currentPage] == WelcomePage.ACCOUNT) onDone()
    }

    BackHandler(pager.currentPage > 0) { go(pager.currentPage - 1) }

    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Column(Modifier.fillMaxSize().grain().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f), key = { pages[it] }) { index ->
                when (pages[index]) {
                    WelcomePage.HELLO -> Hello()
                    WelcomePage.READ -> Read()
                    WelcomePage.DIARY -> Diary()
                    WelcomePage.LANGUAGES -> Choice("語", R.string.moku_welcome_languages, R.string.moku_manga_languages_hint) {
                        MangaLanguageChoice()
                    }
                    WelcomePage.SOURCES -> Choice("源", R.string.moku_welcome_sources, R.string.moku_welcome_sources_text) { SourcesChoice() }
                    WelcomePage.LOOK -> Choice("色", R.string.moku_welcome_look, R.string.moku_welcome_look_text) { LookChoices() }
                    WelcomePage.DATA -> Choice("電", R.string.moku_welcome_data, R.string.moku_welcome_data_text) { DataChoices() }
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
                            pages[pager.currentPage] == WelcomePage.ACCOUNT -> R.string.moku_without_account
                            else -> R.string.moku_start
                        },
                    ),
                    { if (isLast) onDone() else go(pager.currentPage + 1) },
                    filled = pages[pager.currentPage] != WelcomePage.ACCOUNT,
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
    Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp).halftone(ToneFrom.TopEnd, alpha = 2f, cell = 12.dp)) {
        Text(
            "目目",
            Modifier.align(Alignment.BottomStart).padding(start = MokuGutter - 4.dp, bottom = 4.dp).clearAndSetSemantics {},
            fontSize = 116.sp,
            lineHeight = 124.sp,
            letterSpacing = (-8).sp,
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Black,
            color = colors.onBackground,
        )
    }
    Column(Modifier.padding(top = 14.dp, bottom = 12.dp).appear()) {
        Title(R.string.moku_hello, R.string.moku_hello_text)
        Tag(stringResource(R.string.moku_app_language), Modifier.padding(start = MokuGutter, top = 12.dp, bottom = 10.dp))
        AppLanguageChoice()
    }
}

/** The page of a manga: panels of different size, one idea in each. */
@Composable
private fun Read() = Page {
    Title(R.string.moku_tour_read, R.string.moku_tour_read_text)
    Spacer(Modifier.height(8.dp))
    Column(Modifier.padding(horizontal = MokuGutter), Arrangement.spacedBy(10.dp)) {
        Panel("探", R.string.moku_tour_search, R.string.moku_tour_search_text, ToneFrom.TopEnd, Modifier.fillMaxWidth())
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
            Panel("巻", R.string.moku_tour_volumes, R.string.moku_tour_volumes_text, ToneFrom.Bottom, Modifier.weight(1f).fillMaxHeight())
            Panel("蔵", R.string.moku_tour_offline, R.string.moku_tour_offline_text, ToneFrom.Top, Modifier.weight(1f).fillMaxHeight())
        }
        Panel("無", R.string.moku_tour_free, R.string.moku_tour_free_text, ToneFrom.End, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Diary() = Page {
    Title(R.string.moku_tour_diary, R.string.moku_tour_diary_text)
    Spacer(Modifier.height(8.dp))
    Column(Modifier.padding(horizontal = MokuGutter), Arrangement.spacedBy(10.dp)) {
        Panel("記", R.string.moku_tour_log, R.string.moku_tour_log_text, ToneFrom.TopEnd, Modifier.fillMaxWidth()) {
            Stars(4.5, Modifier.padding(top = 10.dp), 20.dp, colors.primary)
        }
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
            Panel("齣", R.string.moku_tour_panel, R.string.moku_tour_panel_text, ToneFrom.Bottom, Modifier.weight(1f).fillMaxHeight())
            Panel("友", R.string.moku_tour_friends, R.string.moku_tour_friends_text, ToneFrom.Top, Modifier.weight(1f).fillMaxHeight())
        }
        Panel("棚", R.string.moku_tour_lists, R.string.moku_tour_lists_text, ToneFrom.End, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Panel(
    kanji: String,
    title: Int,
    text: Int,
    tone: ToneFrom,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(colors.surfaceContainerLow).halftone(tone, alpha = .5f)
            .border(moku.line * 1.5f, moku.lineColor, shape).padding(16.dp),
    ) {
        Seal(kanji, size = 36.dp, filled = true)
        Text(stringResource(title), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(text),
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        extra()
    }
}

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
