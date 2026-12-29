package app.mokumoku.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.mokumoku.core.DataUse
import app.mokumoku.data.FamousWorks
import app.mokumoku.data.FeedPost
import app.mokumoku.data.MokuStore
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.chapterLabel
import app.mokumoku.source.Audience
import app.mokumoku.source.Category
import app.mokumoku.source.GenreTags
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMark
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Stars
import app.mokumoku.theme.Tag
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.appear
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.halftone
import app.mokumoku.theme.skeleton
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.TabOptions
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

data object InicioTab : Tab {
    private fun readResolve(): Any = InicioTab

    private val toTop = Channel<Unit>(Channel.CONFLATED)

    /** Shelves of covers are alike: one that leaves the screen lends its pieces to the next. */
    private const val RAIL = "rail"

    override val options: TabOptions
        @Composable get() = TabOptions(0u, stringResource(R.string.moku_tab_home), rememberVectorPainter(MokuIcons.Home))

    override suspend fun onReselect(navigator: Navigator) {
        toTop.send(Unit)
    }

    @Composable
    override fun Content() {
        val model = rememberScreenModel { HomeModel() }
        val state by model.state.collectAsStateFlow()
        val feed by remember { Injekt.get<MokuStore>() }.feed.collectAsStateFlow()
        val navigator = LocalNavigator.currentOrThrow
        val list = rememberLazyListState()
        val askNotices = rememberNoticePermission()
        val allowNotices = rememberNoticeUnlock()
        val context = LocalContext.current
        var showModes by rememberSaveable { mutableStateOf(false) }
        val showOptions = rememberWorkMenu { navigator.push(MangaScreen(it, fromSource = true)) }

        androidx.compose.runtime.LaunchedEffect(Unit) {
            toTop.receiveAsFlow().collect { list.animateScrollToItem(0) }
        }
        androidx.compose.runtime.LaunchedEffect(state.reading) { if (model.shouldAskNotices()) askNotices() }
        // Also after coming back from the settings of the phone.
        LifecycleResumeEffect(Unit) {
            model.checkNotices(context.areChapterNoticesBlocked())
            onPauseOrDispose {}
        }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            BoxWithConstraints(Modifier.fillMaxSize().grain()) {
                // With room beside the words, the whole cover goes there and does not need so much height.
                val hasRoom = maxWidth >= 520.dp
                val heroHeight = if (hasRoom) (maxHeight * .56f).coerceIn(300.dp, 440.dp) else (maxHeight * .62f).coerceIn(360.dp, 720.dp)
                LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 32.dp)) {
                    item("hero", "hero") {
                        when {
                            state.hero.isNotEmpty() -> Hero(
                                state.hero,
                                state.saved,
                                heroHeight,
                                hasRoom,
                                parallax = { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset * .35f else 0f },
                                onOpen = { navigator.push(MangaScreen(it, fromSource = true)) },
                                onSave = {
                                    if (it !in state.saved) askNotices()
                                    model.toggleSaved(it)
                                },
                                onMore = { showOptions(it.id, it.title) },
                            )
                            state.isLoading -> Box(Modifier.fillMaxWidth().height(heroHeight).skeleton(0.dp))
                            else -> Box(Modifier.fillMaxWidth().heightIn(min = maxHeight * .8f), Alignment.Center) {
                                EmptyState(
                                    "目",
                                    stringResource(R.string.moku_offline_title),
                                    stringResource(R.string.moku_offline_text),
                                    action = stringResource(R.string.moku_try_again),
                                    onAction = model::refresh,
                                )
                            }
                        }
                    }
                    item("kinds", "kinds") { KindChips(state.kind, model::show, Modifier.padding(top = 14.dp)) }
                    // One reminder at a time. Missing a new chapter matters more than having fewer sources.
                    if (state.areNoticesBlocked && (state.reading.isNotEmpty() || state.saved.isNotEmpty())) {
                        item("notices", "reminder") {
                            Reminder(
                                R.string.moku_notices_off_title,
                                R.string.moku_notices_off_text,
                                R.string.moku_notices_off_action,
                                allowNotices,
                                model::hideNoticeReminder,
                            )
                        }
                    } else if (state.isSetupPending && !state.isOffline && !state.isEmpty) {
                        item("setup", "reminder") {
                            Reminder(
                                R.string.moku_welcome_sources,
                                R.string.moku_setup_reminder,
                                R.string.moku_setup_reminder_action,
                                { navigator.push(SourcesScreen()) },
                                model::remindSetupLater,
                            )
                        }
                    }
                    if (state.isOffline && !state.isEmpty) {
                        item("offline", "card") {
                            MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 8.dp), model::refresh) {
                                Text(stringResource(R.string.moku_offline_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.moku_offline_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (state.readingShown.isNotEmpty()) {
                        item("reading", "reading") {
                            ReadingRail(state.readingShown, { navigator.push(HistoryScreen()) }, { showOptions(it.id, it.title) })
                        }
                    } else if (state.isReadingLoading) {
                        item("reading", "reading") { ReadingRailLoading { navigator.push(HistoryScreen()) } }
                    }
                    if (state.arrivedShown.isNotEmpty()) {
                        item("arrived", RAIL) {
                            Rail(stringResource(R.string.moku_arrived), "着", state.arrivedShown, false, { state.arrivedChapters[it.id]?.whenArrived() })
                        }
                    }
                    if (!state.isEmpty || state.isLoading) {
                        fun shelf(shelf: FamousWorks.Shelf) = state.famous[shelf].orEmpty()
                        item("trending", RAIL) { Rail(stringResource(R.string.moku_trending), "人", state.trending, state.isFamousLoading) }
                        item("airing", RAIL) {
                            Rail(stringResource(R.string.moku_airing), "連", shelf(FamousWorks.Shelf.AIRING), false)
                        }
                        if (state.kind == null) {
                            item("strips", RAIL) {
                                Rail(stringResource(R.string.moku_strips), "縦", shelf(FamousWorks.Shelf.STRIP), false) {
                                    navigator.push(CategoryScreen(Category(format = WorkFormat.WEBTOON)))
                                }
                            }
                        }
                        item("explore", "explore") { ExploreSection(state.kind) }
                        state.becauseShown?.let { (title, works) ->
                            item("because", RAIL) { Rail(stringResource(R.string.moku_because, title), "縁", works, false) }
                        }
                        item("fresh", RAIL) { Rail(stringResource(R.string.moku_fresh), "初", shelf(FamousWorks.Shelf.FRESH), false) }
                        item("community", "community") { CommunitySection(remember(feed) { feed.take(12) }) }
                        item("classic", RAIL) { Rail(stringResource(R.string.moku_classics), "古", shelf(FamousWorks.Shelf.CLASSIC), false) }
                        item("now", RAIL) { Rail(stringResource(R.string.moku_now), "今", state.latest, state.isLoading) }
                        item("popular", RAIL) {
                            Rail(stringResource(R.string.moku_most_read), "読", state.popularRest, state.isLoading && !state.hasSources)
                        }
                        item("rising", RAIL) { Rail(stringResource(R.string.moku_rising), "新", state.rising, state.isLoading) }
                        item("free", RAIL) { Rail(stringResource(R.string.moku_free_comics), "自", state.freeShown, false) }
                    }
                }
                val overImage by remember {
                    derivedStateOf {
                        // Ends before the title and the button of the cover reach the bar.
                        val cover = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                        state.hero.isNotEmpty() && list.firstVisibleItemIndex == 0 &&
                            list.firstVisibleItemScrollOffset <= cover * .4f
                    }
                }
                StatusBarArt.Effect(overImage)
                HomeBar(
                    overImage = overImage,
                    onSearch = { navigator.push(SearchScreen()) },
                    onModes = { showModes = true },
                )
            }
        }
        if (showModes) ModeSheet { showModes = false }
    }

    /** Something left to turn on, one at a time. It can be put away, and it goes alone once it is done. */
    @Composable
    private fun Reminder(title: Int, text: Int, action: Int, onOpen: () -> Unit, onHide: () -> Unit) {
        MokuCard(
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter).padding(top = 20.dp, bottom = 4.dp),
            onOpen,
            PaddingValues(start = 18.dp, top = 12.dp, end = 6.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(text),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    // The whole card opens it. This says what the touch does.
                    Text(stringResource(action), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
                MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_close), onHide)
            }
        }
    }

    @Composable
    private fun HomeBar(overImage: Boolean, onSearch: () -> Unit, onModes: () -> Unit) {
        Box {
            // Keeps the clock and the buttons legible over any art.
            if (overImage) {
                Box(
                    Modifier.fillMaxWidth().height(150.dp).background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = .78f),
                            .55f to Color.Black.copy(alpha = .5f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
            }
            AnimatedVisibility(!overImage, enter = fadeIn(), exit = fadeOut()) {
                Column(Modifier.fillMaxWidth().background(colors.background)) {
                    Box(Modifier.statusBarsPadding().height(62.dp))
                    BrushLine()
                }
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Its own ground over the art, as the buttons have: covers bring their own letters to this corner.
                Box(
                    Modifier.height(46.dp).clip(CircleShape)
                        .background(if (overImage) Color.Black.copy(alpha = .68f) else Color.Transparent)
                        .padding(horizontal = if (overImage) 16.dp else 6.dp)
                        .semantics { contentDescription = "MokuMoku" },
                    Alignment.Center,
                ) { MokuMark(21.dp, color = if (overImage) Color.White else colors.onBackground) }
                Spacer(Modifier.weight(1f))
                val style = if (overImage) IconStyle.OnImage else IconStyle.Outlined
                val solid = if (overImage) Modifier else Modifier.background(colors.background, CircleShape)
                LanguageButton(solid, style)
                MokuIconButton(MokuIcons.Contrast, stringResource(R.string.moku_appearance), onModes, solid, style)
                MokuIconButton(MokuIcons.Search, stringResource(R.string.moku_search), onSearch, solid, style)
            }
        }
    }

    @Composable
    private fun Hero(
        items: List<HeroItem>,
        saved: Set<Long>,
        height: Dp,
        hasRoom: Boolean,
        parallax: () -> Float,
        onOpen: (Long) -> Unit,
        onSave: (Long) -> Unit,
        onMore: (Manga) -> Unit,
    ) {
        val pager = rememberPagerState { items.size }
        Box(Modifier.fillMaxWidth().height(height)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { items[it].manga.id }) { page ->
                val item = items[page]
                val manga = item.manga
                Box(
                    Modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape)
                        .clickable(onClickLabel = manga.title) { onOpen(manga.id) },
                ) {
                    if (hasRoom) {
                        HeroBackdrop(manga, Modifier.fillMaxSize().graphicsLayer { translationY = parallax() })
                        Row(
                            Modifier.fillMaxSize().statusBarsPadding()
                                .padding(start = MokuGutter, end = MokuGutter, top = 68.dp, bottom = 34.dp),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(Modifier.weight(1f).appear()) { HeroWords(item, manga.id in saved, true, onOpen, onSave, onMore) }
                            Cover(manga.asMangaCover(), manga.title, Modifier.fillMaxHeight(), onLongClick = { onMore(manga) }) {
                                onOpen(manga.id)
                            }
                        }
                    } else {
                        HeroArt(manga, Modifier.fillMaxSize().graphicsLayer { translationY = parallax() })
                        Column(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                .padding(start = MokuGutter, end = MokuGutter, bottom = 34.dp).appear(),
                        ) { HeroWords(item, manga.id in saved, false, onOpen, onSave, onMore) }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.BottomStart).padding(horizontal = MokuGutter, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(items.size) { index ->
                    val width by animateDpAsState(if (pager.currentPage == index) 22.dp else 7.dp, label = "dot")
                    Box(
                        Modifier.size(width, 3.dp).clip(CircleShape)
                            .background(if (pager.currentPage == index) colors.onBackground else colors.outline),
                    )
                }
            }
        }
    }

    @Composable
    private fun HeroWords(
        item: HeroItem,
        isSaved: Boolean,
        isLarge: Boolean,
        onOpen: (Long) -> Unit,
        onSave: (Long) -> Unit,
        onMore: (Manga) -> Unit,
    ) {
        val context = LocalContext.current
        val manga = item.manga
        val facts = heroFacts(item)
        if (facts.isNotEmpty()) Tag(facts, color = colors.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            manga.title,
            style = when {
                manga.title.length > (if (isLarge) 48 else 28) -> MaterialTheme.typography.headlineLarge
                isLarge && manga.title.length <= 28 -> MaterialTheme.typography.displayMedium
                else -> MaterialTheme.typography.displaySmall
            },
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MokuPill(
                if (item.chapterId != null) {
                    stringResource(R.string.moku_continue_chapter, chapterLabel(item.chapterNumber ?: 0.0))
                } else {
                    stringResource(R.string.moku_read)
                },
                { if (item.chapterId != null) context.read(manga.id, item.chapterId) else onOpen(manga.id) },
                Modifier.weight(1f, fill = false),
                // Without it, the name and the two round buttons fit on the outer screen of a foldable.
                icon = MokuIcons.Book.takeIf { LocalConfiguration.current.screenWidthDp >= 380 },
            )
            MokuIconButton(
                if (isSaved) MokuIcons.BookmarkFilled else MokuIcons.Bookmark,
                stringResource(if (isSaved) R.string.moku_remove_library else R.string.moku_save),
                { onSave(manga.id) },
                Modifier.background(colors.background.copy(alpha = .6f), CircleShape),
                IconStyle.Outlined,
                size = 48.dp,
            )
            MokuIconButton(
                MokuIcons.More,
                stringResource(R.string.moku_options_of, manga.title),
                { onMore(manga) },
                Modifier.background(colors.background.copy(alpha = .6f), CircleShape),
                IconStyle.Outlined,
                size = 48.dp,
            )
        }
    }

    /** The same room as [ReadingRail], so that nothing moves when it arrives. */
    @Composable
    private fun ReadingRailLoading(onAll: () -> Unit) {
        Column(Modifier.padding(top = 26.dp)) {
            SectionTitle(stringResource(R.string.moku_reading_now), seal = "読", action = stringResource(R.string.moku_see_all), onAction = onAll)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(start = MokuGutter).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                repeat(2) { Box(Modifier.size(272.dp, 128.dp).skeleton()) }
            }
        }
    }

    /** What is being read, with the chapter that comes next. */
    @Composable
    private fun ReadingRail(works: List<ReadingItem>, onAll: () -> Unit, onMore: (Manga) -> Unit) {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        Column(Modifier.padding(top = 26.dp)) {
            SectionTitle(stringResource(R.string.moku_reading_now), seal = "読", action = stringResource(R.string.moku_see_all), onAction = onAll)
            Spacer(Modifier.height(8.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = MokuGutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(works, key = { it.manga.id }) { item ->
                    val manga = item.manga
                    MokuCard(
                        Modifier.width(272.dp),
                        {
                            if (item.chapterId != null) {
                                context.read(manga.id, item.chapterId)
                            } else {
                                navigator.push(MangaScreen(manga.id, fromSource = true))
                            }
                        },
                        padding = PaddingValues(10.dp),
                    ) {
                        Row(Modifier.height(108.dp), Arrangement.spacedBy(12.dp)) {
                            Cover(manga.asMangaCover(), manga.title, Modifier.width(72.dp), 10.dp) {
                                navigator.push(MangaScreen(manga.id, fromSource = true))
                            }
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        manga.title,
                                        Modifier.weight(1f).padding(top = 4.dp),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    MokuIconButton(
                                        MokuIcons.More,
                                        stringResource(R.string.moku_options_of, manga.title),
                                        { onMore(manga) },
                                        size = 40.dp,
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                if (item.hasNews) Tag(stringResource(R.string.moku_new_chapter), color = colors.onBackground)
                                Text(
                                    if (item.chapterId != null) {
                                        stringResource(R.string.moku_continue_chapter, chapterLabel(item.chapterNumber ?: 0.0))
                                    } else if (item.isElsewhere) {
                                        stringResource(R.string.moku_find_in_language)
                                    } else {
                                        stringResource(R.string.moku_up_to_date)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                ReadingProgress(item.progress, Modifier.padding(top = 8.dp, bottom = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Rail(
        title: String,
        seal: String,
        works: List<Manga>,
        loading: Boolean,
        caption: @Composable (Manga) -> String? = { null },
        onAll: (() -> Unit)? = null,
    ) {
        if (works.isEmpty() && !loading) return
        val navigator = LocalNavigator.currentOrThrow
        Column(Modifier.padding(top = 26.dp)) {
            SectionTitle(title, seal = seal, action = onAll?.let { stringResource(R.string.moku_see_all) }, onAction = onAll ?: {})
            Spacer(Modifier.height(8.dp))
            if (works.isEmpty()) {
                Row(Modifier.padding(start = MokuGutter).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
                    repeat(4) { Box(Modifier.size(122.dp, 183.dp).skeleton()) }
                }
            } else {
                WorkRail(works, caption = caption) { navigator.push(MangaScreen(it.id, fromSource = true)) }
            }
        }
    }

    @Composable
    private fun CommunitySection(posts: List<FeedPost>) {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        // A build without accounts has no community to show.
        if (!social.cloud.isAvailable) return
        Column(Modifier.padding(top = 26.dp)) {
            SectionTitle(
                stringResource(R.string.moku_home_community),
                seal = "友",
                action = stringResource(R.string.moku_see_all),
                onAction = { navigator.push(CommunityScreen()) },
            )
            Spacer(Modifier.height(8.dp))
            if (posts.isEmpty()) {
                MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter), { navigator.push(CommunityScreen()) }) {
                    Text(stringResource(R.string.moku_feed_empty_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.moku_feed_empty_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = MokuGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(posts, key = { it.id }) { post ->
                        MokuCard(Modifier.width(286.dp), { navigator.push(PostScreen(post.id, post)) }) {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Cover(post.entry.work.coverUrl, post.entry.work.title, Modifier.width(66.dp), 11.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        post.author.ifBlank { stringResource(R.string.moku_reader) },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        post.entry.work.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    if (post.entry.rating > 0) Stars(post.entry.rating)
                                    Text(relativeTime(post.entry.updatedAt), style = MokuMeta, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Covers that slide sideways. */
@Composable
fun WorkRail(works: List<Manga>, width: Dp = 122.dp, caption: @Composable (Manga) -> String? = { null }, onOpen: (Manga) -> Unit) {
    val showOptions = rememberWorkMenu { id -> works.firstOrNull { it.id == id }?.let(onOpen) }
    LazyRow(contentPadding = PaddingValues(horizontal = MokuGutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(works, key = { _, item -> item.id }) { index, manga ->
            Column(Modifier.width(width).appear(index)) {
                Cover(
                    manga.asMangaCover(),
                    manga.title,
                    Modifier.fillMaxWidth(),
                    onLongClick = { showOptions(manga.id, manga.title) },
                ) { onOpen(manga) }
                Spacer(Modifier.height(9.dp))
                Text(manga.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                caption(manga)?.let { Tag(it, Modifier.padding(top = 3.dp), maxLines = 2) }
            }
        }
    }
}

/** «Cap. 143 · hoy» */
@Composable
private fun Chapter.whenArrived(): String {
    val name = stringResource(R.string.moku_chapter_short, chapterLabel(chapterNumber))
    if (arrivedAt <= 0) return name
    return name + " · " + DateUtils.getRelativeTimeSpanString(arrivedAt, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS)
}

/** Shelves to look through without a title in mind. */
@Composable
private fun ExploreSection(kind: WorkFormat?) {
    val navigator = LocalNavigator.currentOrThrow
    Column(Modifier.padding(top = 26.dp)) {
        SectionTitle(
            stringResource(R.string.moku_explore),
            seal = "探",
            action = stringResource(R.string.moku_see_all),
            onAction = { navigator.push(ExploreScreen(kind)) },
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = MokuGutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Only Japan sorts its magazines by who reads them.
            if (kind == null || kind == WorkFormat.MANGA) {
                items(Audience.entries, key = { it.key }) {
                    ShelfTile(stringResource(it.label), it.kanji, null, 92.dp, Modifier.width(148.dp)) {
                        navigator.push(CategoryScreen(Category(it.key, kind)))
                    }
                }
            }
            if (kind == null) {
                items(listOf(WorkFormat.WEBTOON, WorkFormat.MANHWA, WorkFormat.MANHUA), key = { it.name }) {
                    ShelfTile(stringResource(it.label), it.kanji, null, 92.dp, Modifier.width(148.dp)) {
                        navigator.push(CategoryScreen(Category(format = it)))
                    }
                }
            }
            items(GenreTags.all.take(if (kind == null) 8 else 14), key = { it.id }) {
                ShelfTile(genreLabel(it.name), it.kanji, null, 92.dp, Modifier.width(148.dp)) {
                    navigator.push(CategoryScreen(Category(format = kind, genres = listOf(it.name))))
                }
            }
        }
    }
}

/** The colors of the cover behind the whole cover, out of focus. */
@Composable
private fun HeroBackdrop(manga: Manga, modifier: Modifier = Modifier) {
    val page = colors.background
    Box(modifier.background(colors.surfaceContainerHighest)) {
        AsyncImage(
            manga.asMangaCover(),
            null,
            Modifier.fillMaxSize().blur(26.dp, BlurredEdgeTreatment.Rectangle),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to page.copy(alpha = .94f), .5f to page.copy(alpha = .86f), 1f to page.copy(alpha = .5f))))
        Box(Modifier.fillMaxSize().halftone(ToneFrom.BottomEnd, alpha = .8f, cell = 9.dp))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.6f to Color.Transparent, 1f to page)))
    }
}

/** Full-bleed art that melts into the page. */
@Composable
fun HeroArt(manga: Manga, modifier: Modifier = Modifier) {
    val page = colors.background
    Box(modifier.background(colors.surfaceContainerHighest)) {
        // The reduced cover shows at once and the full one lands on top of it.
        AsyncImage(manga.asMangaCover(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        val full = MangaDexNative.fullCover(manga.thumbnailUrl)
        // Almost a megabyte each: only where it is free.
        val isGenerous = remember { Injekt.get<DataUse>().isGenerous }
        if (isGenerous && full != manga.thumbnailUrl) {
            AsyncImage(full, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    .28f to Color.Transparent,
                    .44f to page.copy(alpha = .56f),
                    .56f to page.copy(alpha = .8f),
                    .74f to page.copy(alpha = .95f),
                    .9f to page,
                    1f to page,
                ),
            ),
        )
        Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(.62f)
                .halftone(ToneFrom.BottomEnd, alpha = 1.1f, cell = 9.dp)
                .background(Brush.verticalGradient(.6f to Color.Transparent, 1f to page)),
        )
    }
}

@Composable
fun heroFacts(item: HeroItem): String = workFacts(item.memo.demographic, item.manga.genre?.firstOrNull { !it.startsWith("Content rating", ignoreCase = true) }, item.memo.year, item.memo.rating)

@Composable
fun workFacts(demographic: String?, genre: String?, year: Int?, rating: Double?): String = listOfNotNull(
    demographic?.let { key -> Audience.entries.firstOrNull { it.key == key.lowercase() }?.let { stringResource(it.label) } ?: key }
        ?: genre?.let(::genreLabel),
    year?.toString(),
    rating?.let { "★ " + String.format(Locale.US, "%.1f", it) },
).joinToString("  ·  ")

private fun Modifier.border(width: Dp, color: Color) = then(
    Modifier.drawWithContent {
        drawContent()
        drawCircle(color, style = androidx.compose.ui.graphics.drawscope.Stroke(width.toPx()))
    },
)
