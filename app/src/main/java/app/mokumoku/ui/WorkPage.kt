package app.mokumoku.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.Coverage
import app.mokumoku.data.Discovery
import app.mokumoku.data.Friend
import app.mokumoku.data.MokuStore
import app.mokumoku.data.NewChapters
import app.mokumoku.data.Rereads
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkReview
import app.mokumoku.data.chapterLabel
import app.mokumoku.data.toRead
import app.mokumoku.data.toWorkRef
import app.mokumoku.source.Borrowed
import app.mokumoku.source.Category
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.GenreTags
import app.mokumoku.source.MangaDexChapters
import app.mokumoku.source.MokuMemo
import app.mokumoku.source.WorkFormat
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GuideLayer
import app.mokumoku.theme.GuideState
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Stars
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.WideFrom
import app.mokumoku.theme.appear
import app.mokumoku.theme.bring
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.guideTarget
import app.mokumoku.theme.isNarrow
import app.mokumoku.theme.isWide
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.manga.DownloadAction
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.isLocalOrStub
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel
import exh.source.MERGED_SOURCE_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Everything the page asks of the screen that owns the engine's state. */
class WorkActions(
    val back: () -> Unit,
    val open: (Chapter) -> Unit,
    val toggleSaved: () -> Unit,
    val refresh: () -> Unit,
    val sortAndFilter: () -> Unit,
    val showCover: () -> Unit,
    val select: (ChapterList.Item, Boolean, Boolean) -> Unit,
    val selectAll: (Boolean) -> Unit,
    val markRead: (List<Chapter>, Boolean) -> Unit,
    val markPrevious: (Chapter) -> Unit,
    val delete: (List<Chapter>) -> Unit,
    val download: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    val downloadMany: ((DownloadAction) -> Unit)?,
    val share: (() -> Unit)?,
    val categories: (() -> Unit)?,
    val changeCover: (() -> Unit)?,
)

@Composable
fun WorkPage(given: MangaScreenModel.State.Success, snackbar: SnackbarHostState, actions: WorkActions) {
    val state = rememberReadable(given)
    val manga = state.manga
    val navigator = LocalNavigator.currentOrThrow
    val askNotices = rememberNoticePermission()
    val store = remember { Injekt.get<MokuStore>() }
    val social = remember { Injekt.get<SocialRepository>() }
    val resolver = remember { Injekt.get<CanonicalResolver>() }
    val diary by store.diary.collectAsState()
    val user by social.user.collectAsState()
    val work by produceState(manga.toWorkRef(resolver.peek(manga)), manga.id, manga.title, manga.memo) {
        value = manga.toWorkRef(resolver.resolve(manga))
    }
    val mine = diary.firstOrNull { it.work.canonicalId == work.canonicalId }
    val blocked by remember { Injekt.get<MokuStore>() }.blocked.collectAsState()
    val reviews by produceState<List<WorkReview>?>(null, work.canonicalId, user?.uid, mine, blocked) {
        value = social.reviews(work.canonicalId)
    }
    val similar by produceState(emptyList<Manga>(), manga.id, manga.genre) {
        value = try {
            withContext(Dispatchers.IO) { Injekt.get<Discovery>().similarTo(manga) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val read = state.chapters.count { it.chapter.read }
    LaunchedEffect(manga.id, state.chapters.size, read) {
        if (state.chapters.isNotEmpty()) Injekt.get<NewChapters>().seen(manga.id, state.chapters.map { it.chapter })
    }
    val chapters = state.processedChapters
    val isSelecting = chapters.any { it.selected }
    val list = rememberLazyListState()
    val chapterList = rememberLazyListState()
    val isCompact by remember {
        derivedStateOf {
            // Before the title of the cover reaches the arrow, not after.
            val hero = list.layoutInfo.visibleItemsInfo.firstOrNull()?.takeIf { it.index == 0 }
            hero == null || -hero.offset > hero.size * .62f
        }
    }
    // The button of the bar comes in once the one of the page is gone, so that there are never two.
    val barHeight = WindowInsets.statusBars.getTop(LocalDensity.current) + with(LocalDensity.current) { 62.dp.roundToPx() }
    val isReadGone by remember(barHeight) {
        derivedStateOf {
            val actions = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "actions" }
            actions == null || actions.offset + actions.size / 2 < barHeight
        }
    }
    // With two columns the clock is over the cover and the battery over the page: both go on the page.
    StatusBarArt.Effect(!isCompact && !isWide())
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var isGrouping by rememberSaveable { mutableStateOf(false) }
    var isGoingTo by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var isLogging by rememberSaveable { mutableStateOf(false) }
    var showAllReviews by rememberSaveable { mutableStateOf(false) }
    var shownChapters by rememberSaveable(manga.id) { mutableIntStateOf(FIRST_CHAPTERS) }

    BackHandler(isSelecting) { actions.selectAll(false) }

    val hasStarted = state.chapters.any { it.chapter.read || it.chapter.lastPageRead > 0 }
    val next = remember(state.chapters) {
        val inOrder = state.chapters.map { it.chapter }.sortedBy { it.chapterNumber }
        // After the last chapter read, or the one left halfway; from the very first when nothing was read.
        val last = inOrder.indexOfLast { it.read || it.lastPageRead > 0 }
        val toRead = inOrder.toRead().toSet()
        inOrder.drop(last.coerceAtLeast(0)).firstOrNull { it in toRead } ?: inOrder.firstOrNull { it in toRead }
    }
    val first = remember(state.chapters) { state.chapters.minByOrNull { it.chapter.chapterNumber }?.chapter }
    val rereads = remember { Injekt.get<Rereads>() }
    val place by remember(manga.id) { rereads.changes(manga.id) }.collectAsState(remember(manga.id) { rereads.of(manga.id) })
    val again = remember(state.chapters, place) { Rereads.chapterOf(place, state.chapters.map { it.chapter }, next?.chapterNumber) }
    // The button goes on with what was open last, and the other way is offered below it.
    val isRereading = again != null && place?.isLast == true
    val upNext = if (isRereading) again else next
    // A chapter opened ahead of the others does not hide the one that was left behind.
    val skipped = remember(state.chapters, next) {
        val before = state.chapters.map { it.chapter }.sortedBy { it.chapterNumber }
            .takeWhile { next == null || it.chapterNumber < next.chapterNumber }
        val index = before.indexOf(before.toRead().firstOrNull())
        before.getOrNull(index)?.takeIf { next != null && (it.lastPageRead > 0 || index > 0) }
    }
    val otherWay = when {
        again == null -> skipped?.let { R.string.moku_go_to_unread to it }
        !isRereading -> R.string.moku_go_on_rereading to again
        next != null -> R.string.moku_go_to_unread to (skipped ?: next)
        first != null && first.chapterNumber < again.chapterNumber -> R.string.moku_read_from_start to first
        else -> null
    }
    // The bar shares its width with the title.
    val shortLabel = if (hasStarted && upNext != null) {
        stringResource(R.string.moku_chapter_short, chapterLabel(upNext.chapterNumber))
    } else {
        stringResource(R.string.moku_read)
    }
    val readLabel = when {
        hasStarted && upNext != null -> stringResource(R.string.moku_continue_chapter, chapterLabel(upNext.chapterNumber))
        hasStarted -> stringResource(R.string.moku_read_again)
        else -> stringResource(R.string.moku_read)
    }
    val isMissingStart = first != null && first.chapterNumber >= 2
    val coverage = remember(state.chapters) { Coverage.of(state.chapters.map { it.chapter.chapterNumber.toFloat() }) }
    // What was read in another language is not listed, but it is carried over to the edition that is found.
    val hasProgress = hasStarted || given.chapters.any { it.chapter.read || it.chapter.lastPageRead > 0 }
    val better = rememberBetterEdition(state, hasProgress, actions.refresh)
    // Without chapters, nothing is said until the other sources were asked.
    val isStuck = first == null && !state.isRefreshingData && !better.isBusy && better.hasLooked
    // Nothing in the chosen languages, here or elsewhere: the card says it, and the empty list adds nothing.
    val saysNoLanguage = isStuck && !state.hasFailed && better.found?.isEnglishOnly != false && !state.source.isLocalOrStub()
    // Nobody wants to begin a story by its end: while its first chapters are being looked for, reading waits for them.
    val isWaiting = isMissingStart && !hasStarted && !manga.favorite && !better.hasLooked
    val onRead: () -> Unit = { if (isWaiting) better.willRead = true else (upNext ?: first)?.let(actions.open) }
    LaunchedEffect(better.willRead, isWaiting, first?.id, state.isRefreshingData) {
        if (better.willRead && !isWaiting && first != null && !state.isRefreshingData) {
            better.willRead = false
            onRead()
        }
    }
    val isLocal = state.source.isLocalOrStub()
    var showEditions by rememberSaveable { mutableStateOf(false) }
    val onChangeSource = { showEditions = true }.takeIf { !isLocal && state.source.id != MERGED_SOURCE_ID }
    var isSplit by remember { mutableStateOf(false) }
    val canDownload = actions.downloadMany != null && chapters.isNotEmpty()
    val hasChapters = chapters.isNotEmpty()
    val steps = remember(canDownload, hasChapters) {
        Guides.work(canDownload, hasChapters) { onMove -> (if (isSplit) chapterList else list).bring("chapters", onMove) }
    }
    val guide = rememberGuide(Guides.WORK, steps)
    val isAtTop by remember {
        derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 24 && !list.isScrollInProgress }
    }

    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        BoxWithConstraints(Modifier.fillMaxSize().grain()) {
            // An open foldable keeps the work on one side of the fold and its chapters on the other.
            val hasRoom = maxWidth >= WideFrom
            SideEffect { isSplit = hasRoom }
            val side = if (maxWidth < 900.dp) maxWidth / 2 else 440.dp
            val heroHeight = (maxHeight * .6f).coerceIn(if (hasRoom) 260.dp else 340.dp, if (hasRoom) side * 1.35f else 680.dp)

            fun LazyListScope.aboutWork() {
                item("hero") {
                    Box(Modifier.fillMaxWidth().height(heroHeight)) {
                        HeroArt(
                            manga,
                            Modifier.fillMaxSize().clickable(
                                onClickLabel = stringResource(R.string.moku_see_cover),
                                onClick = actions.showCover,
                            ).graphicsLayer {
                                val offset = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
                                translationY = offset * .42f
                                alpha = 1f - (offset / size.height.coerceAtLeast(1f)) * .7f
                            },
                        )
                        WorkHeading(state, Modifier.align(Alignment.BottomStart))
                    }
                }
                item("actions") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isStuck && !state.hasFailed && onChangeSource != null) {
                            MokuPill(
                                stringResource(R.string.moku_change_source),
                                onChangeSource,
                                Modifier.weight(1f),
                                icon = MokuIcons.Swap,
                            )
                        } else if (isStuck) {
                            MokuPill(
                                stringResource(R.string.moku_try_again),
                                actions.refresh,
                                Modifier.weight(1f),
                                icon = MokuIcons.Reread,
                            )
                        } else {
                            MokuPill(
                                // The number of the chapter is what must not be cut.
                                if (isNarrow()) shortLabel else readLabel,
                                onRead,
                                Modifier.weight(1f).guideTarget(guide, Guides.READ),
                                icon = MokuIcons.Book,
                                enabled = first != null,
                                busy = first == null || better.willRead,
                            )
                        }
                        MokuIconButton(
                            if (manga.favorite) MokuIcons.BookmarkFilled else MokuIcons.Bookmark,
                            stringResource(if (manga.favorite) R.string.moku_remove_library else R.string.moku_save),
                            {
                                if (!manga.favorite) askNotices()
                                actions.toggleSaved()
                            },
                            Modifier.guideTarget(guide, Guides.SAVE),
                            style = IconStyle.Outlined,
                            size = 50.dp,
                        )
                        MokuIconButton(
                            MokuIcons.Star,
                            stringResource(R.string.moku_log_reading),
                            { isLogging = true },
                            Modifier.guideTarget(guide, Guides.RATE),
                            style = IconStyle.Outlined,
                            size = 50.dp,
                        )
                    }
                    otherWay?.let { (text, chapter) ->
                        TextAction(
                            stringResource(text, chapterLabel(chapter.chapterNumber)),
                            { actions.open(chapter) },
                            Modifier.padding(start = MokuGutter - 10.dp),
                        )
                    }
                }
                if (better.found != null || better.isBusy || better.cameFrom != null) {
                    item("better") { BetterEditionCard(better, manga, hasStarted, isOnlyWay = first == null) }
                } else if (coverage.missing > 0 && better.hasLooked && !hasStarted && !isLocal && !state.isRefreshingData) {
                    item("missing") { MissingChapters(manga.title, state.source.name.substringBefore(" · "), coverage, better, onChangeSource) }
                }
                if (isStuck && state.hasFailed) {
                    item("failed") { CouldNotLoad(onChangeSource) }
                } else if (saysNoLanguage) {
                    item("nolanguage") { NothingInLanguages(manga.title) }
                }
                item("about") { About(manga) }
                if (mine != null) {
                    item("mine") {
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionTitle(stringResource(R.string.moku_your_entry), seal = "記")
                            DiaryRow(mine) { isLogging = true }
                        }
                    }
                }
            }

            fun LazyListScope.reading() {
                // Without a single chapter, the card above already says it and offers the way out.
                if (state.chapters.isNotEmpty() || state.isRefreshingData) {
                    chapterItems(
                        state,
                        chapters,
                        shownChapters,
                        { shownChapters = it },
                        isSelecting,
                        actions,
                        onChangeSource,
                        saysNoLanguage,
                        !isLocal,
                        better,
                        guide,
                        { showDownloads = true },
                        { isGoingTo = true },
                        { chapter -> place?.page?.takeIf { chapter.id == again?.id } },
                    ) { chapter ->
                        navigator.push(
                            CommentsScreen(work, chapterLabel(chapter.chapterNumber), manga.id, chapter.id),
                        )
                    }
                }
                if (onChangeSource != null && state.chapters.isNotEmpty() && !state.isRefreshingData) {
                    item("othersources") {
                        MokuRow(
                            stringResource(R.string.moku_more_elsewhere),
                            Modifier.padding(top = 10.dp),
                            icon = MokuIcons.Swap,
                            summary = stringResource(R.string.moku_more_elsewhere_text),
                            onClick = onChangeSource,
                        )
                    }
                }
                if (similar.isNotEmpty()) {
                    item("similar") {
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionTitle(stringResource(R.string.moku_related), seal = "縁")
                            WorkRail(similar, 104.dp) { navigator.push(MangaScreen(it.id, true)) }
                        }
                    }
                }
                reviewItems(social, reviews, user?.uid, work.canonicalId, showAllReviews, { showAllReviews = true }) { isLogging = true }
            }

            val bar = @Composable { WorkBar(manga.title, shortLabel, isCompact, first != null && isReadGone, guide, actions.back, onRead) { showMenu = true } }
            if (hasRoom) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(side).fillMaxHeight()) {
                        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 32.dp)) { aboutWork() }
                        bar()
                        StatusBarBand()
                    }
                    VerticalDivider(color = colors.outlineVariant)
                    LazyColumn(
                        Modifier.weight(1f).fillMaxHeight().statusBarsPadding(),
                        chapterList,
                        contentPadding = PaddingValues(bottom = 110.dp),
                    ) { reading() }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 110.dp)) {
                    aboutWork()
                    reading()
                }
                bar()
            }
            AnimatedVisibility(
                isSelecting,
                Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) { SelectionBar(chapters.filter { it.selected }, actions) }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                NoticeCard(it.visuals.message, action = it.visuals.actionLabel, onAction = it::performAction)
            }
            GuideLayer(guide, first != null && !isStuck && !isSelecting && !state.isRefreshingData && isAtTop) {
                list.animateScrollToItem(0)
            }
        }
    }

    if (isLogging) EntrySheet(work, { isLogging = false }, mine)
    if (isGrouping) {
        NewGroupSheet(work, { isGrouping = false }) {
            isGrouping = false
            navigator.push(GroupScreen(it.id, isNew = true))
        }
    }
    if (showMenu) {
        WorkSheet(
            manga.id,
            manga.title,
            { showMenu = false },
            options = listOfNotNull(
                WorkOption(R.string.moku_group_start, MokuIcons.People) { isGrouping = true },
                WorkOption(R.string.moku_refresh, MokuIcons.Reread, actions.refresh),
                onChangeSource?.let { WorkOption(R.string.moku_change_source, MokuIcons.Swap, it) },
                actions.changeCover?.let { WorkOption(R.string.moku_change_cover, MokuIcons.Image, it) },
                actions.categories?.let { WorkOption(R.string.moku_categories, MokuIcons.Library, it) },
            ),
            onSave = actions.toggleSaved,
            onDownload = actions.downloadMany,
        )
    }
    if (showEditions) EditionsSheet(manga, hasStarted) { showEditions = false }
    if (isGoingTo) GoToChapter(state.chapters.map { it.chapter }, actions.open) { isGoingTo = false }
    if (showDownloads) {
        DownloadSheet({ showDownloads = false }) {
            askNotices()
            actions.downloadMany?.invoke(it)
        }
    }
}

@Composable
private fun WorkHeading(state: MangaScreenModel.State.Success, modifier: Modifier) {
    val manga = state.manga
    val memo = remember(manga.memo) { MokuMemo.from(manga.memo) }
    Column(
        modifier.fillMaxWidth().widthIn(max = 720.dp)
            .padding(start = MokuGutter, end = MokuGutter, bottom = 14.dp).appear(),
    ) {
        val facts = workFacts(memo.demographic, manga.genre?.firstOrNull { !it.startsWith("Content rating", ignoreCase = true) }, memo.year, memo.rating)
        if (facts.isNotEmpty()) Tag(facts, color = colors.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            manga.title,
            style = if (manga.title.length > 28) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val people = listOfNotNull(manga.author, manga.artist).flatMap { it.split(", ") }
            .map { it.substringBefore(" (").trim() }.filter { it.isNotEmpty() }.distinct().take(3).joinToString(", ")
        val status = when (manga.status.toInt()) {
            SManga.ONGOING -> stringResource(R.string.moku_status_ongoing)
            SManga.COMPLETED, SManga.PUBLISHING_FINISHED -> stringResource(R.string.moku_status_completed)
            SManga.ON_HIATUS -> stringResource(R.string.moku_status_hiatus)
            SManga.CANCELLED -> stringResource(R.string.moku_status_cancelled)
            else -> null
        }
        Text(
            listOfNotNull(people.ifBlank { null }, status).joinToString("  ·  "),
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WorkBar(
    title: String,
    readLabel: String,
    isCompact: Boolean,
    canRead: Boolean,
    guide: GuideState,
    onBack: () -> Unit,
    onRead: () -> Unit,
    onMenu: () -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        if (!isCompact) {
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
        AnimatedVisibility(isCompact, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(colors.background)) {
                Box(Modifier.statusBarsPadding().height(62.dp))
                BrushLine()
            }
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val style = if (isCompact) IconStyle.Plain else IconStyle.OnImage
            MokuIconButton(MokuIcons.Back, stringResource(R.string.moku_back), onBack, style = style)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (isCompact) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (isCompact && canRead) {
                MokuPill(readLabel, onRead, Modifier.widthIn(max = 170.dp), icon = MokuIcons.Book)
            }
            MokuIconButton(MokuIcons.More, stringResource(R.string.moku_more), onMenu, Modifier.guideTarget(guide, Guides.MORE), style)
        }
    }
}

private val BLANK_LINES = Regex("\\n\\s*\\n")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun About(manga: Manga) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val text = manga.description.orEmpty().trim()
    Column(Modifier.padding(horizontal = MokuGutter, vertical = 12.dp).animateContentSize()) {
        if (text.isNotEmpty()) {
            Text(
                // Closed, a blank line would use up one of the few that fit.
                if (isOpen) text else text.replace(BLANK_LINES, "\n"),
                Modifier.fillMaxWidth().clickable { isOpen = !isOpen },
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                maxLines = if (isOpen) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val genres = manga.genre.orEmpty()
        if (isOpen && genres.isNotEmpty()) {
            FlowRow(
                Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val navigator = LocalNavigator.currentOrThrow
                genres.forEach { name ->
                    val known = GenreTags.find(name)
                    val strip = WorkFormat.WEBTOON.takeIf { name.equals("long strip", ignoreCase = true) }
                    if (known != null || strip != null) {
                        MokuChip(genreLabel(name), false, {
                            navigator.push(CategoryScreen(Category(format = strip, genres = listOfNotNull(known?.name))))
                        })
                    }
                }
            }
        }
        if (text.length > 180 || genres.isNotEmpty()) {
            TextAction(
                stringResource(if (isOpen) R.string.moku_less else R.string.moku_more_info),
                { isOpen = !isOpen },
                Modifier.offset(x = (-10).dp),
            )
        }
    }
}

/** Trying again is the button above. */
@Composable
private fun CouldNotLoad(onChangeSource: (() -> Unit)?) {
    MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
        Text(stringResource(R.string.moku_load_failed_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.moku_load_failed_text),
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        if (onChangeSource != null) {
            MokuPill(
                stringResource(R.string.moku_change_source),
                onChangeSource,
                Modifier.padding(top = 12.dp),
                icon = MokuIcons.Swap,
                filled = false,
            )
        }
    }
}

/** The chapters depend on the languages, so the way to change them is where they are missed. */
@Composable
private fun NothingInLanguages(title: String) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
        Text(stringResource(R.string.moku_nothing_yours_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.moku_nothing_yours_text),
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpandPill(title)
            MokuPill(stringResource(R.string.moku_change_languages), { isOpen = true }, icon = MokuIcons.Globe, filled = false)
        }
    }
    if (isOpen) LanguageSheet { isOpen = false }
}

/**
 * The page as the reader may see it: only the chapters in their languages. What they read in another one
 * stays stored, and comes back if they choose that language.
 */
@Composable
private fun rememberReadable(given: MangaScreenModel.State.Success): MangaScreenModel.State.Success {
    val finder = remember { Injekt.get<EditionFinder>() }
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val languages by preferences.languagesFlow.collectAsStateFlow(preferences.languages)
    val isLoaded by finder.isLoaded.collectAsState()
    return remember(given, languages, isLoaded) {
        val isReadable = finder.readable(given.manga)
        val chapters = given.chapters.filter { isReadable(it.chapter.url, it.chapter.scanlator) }
        if (chapters.size == given.chapters.size) given else given.copy(chapters = chapters)
    }
}

/** Said before reading: what is missing here, that it was already looked for, and where it may be. */
@Composable
private fun MissingChapters(title: String, source: String, coverage: Coverage, better: BetterEdition, onSeeOthers: (() -> Unit)?) {
    MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp)) {
        Text(stringResource(R.string.moku_missing_title), style = MaterialTheme.typography.titleMedium)
        Text(
            listOf(
                if (coverage.first > 1) {
                    stringResource(R.string.moku_missing_start, coverage.first, source)
                } else {
                    if (coverage.missing == 1) {
                        stringResource(R.string.moku_missing_one, source)
                    } else {
                        stringResource(R.string.moku_missing_many, coverage.missing, source)
                    }
                },
                stringResource(
                    when {
                        better.isUnheard -> R.string.moku_missing_unheard
                        better.hasOthers -> R.string.moku_missing_looked
                        else -> R.string.moku_missing_elsewhere
                    },
                ),
            ).joinToString(" "),
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpandPill(title)
            if (better.hasOthers && onSeeOthers != null) {
                MokuPill(stringResource(R.string.moku_see_others), onSeeOthers, icon = MokuIcons.Swap, filled = false)
            }
        }
    }
}

/** From here on, looking for a chapter by scrolling takes a while. */
private const val LONG_SERIES = 30

/** Enough to begin; what comes after the list should not be a thousand rows away. */
private const val FIRST_CHAPTERS = 15
private const val MORE_CHAPTERS = 20

private val VOLUME = Regex("^Vol\\. ([^ ]+)")

private fun androidx.compose.foundation.lazy.LazyListScope.chapterItems(
    state: MangaScreenModel.State.Success,
    chapters: List<ChapterList.Item>,
    shown: Int,
    onShow: (Int) -> Unit,
    isSelecting: Boolean,
    actions: WorkActions,
    onChangeSource: (() -> Unit)?,
    /** The card above already says that there is nothing in the chosen languages. */
    saysNoLanguage: Boolean,
    /** The files of the phone are in the language they are in. */
    hasLanguages: Boolean,
    better: BetterEdition,
    guide: GuideState,
    onDownload: () -> Unit,
    onGoTo: () -> Unit,
    /** Where the chapter that is being read again was left. */
    pageAgain: (Chapter) -> Int?,
    onComments: (Chapter) -> Unit,
) {
    item("chapters") {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = MokuGutter, end = 10.dp, top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Seal("話", size = 30.dp)
                Text(
                    plural(R.string.moku_one_chapter, R.string.moku_many_chapters, chapters.size),
                    Modifier.weight(1f),
                    // Next to three buttons, on a narrow phone it does not fit at its size.
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
                    maxLines = 1,
                    style = MaterialTheme.typography.titleLarge,
                )
                if (hasLanguages) LanguageButton(size = 40.dp)
                if (actions.downloadMany != null && chapters.isNotEmpty()) {
                    MokuIconButton(MokuIcons.Download, stringResource(R.string.moku_download), onDownload, Modifier.guideTarget(guide, Guides.DOWNLOAD))
                }
                MokuIconButton(MokuIcons.ListIcon, stringResource(R.string.moku_sort_filter), actions.sortAndFilter)
            }
            AddedChapters(better, Modifier.padding(horizontal = MokuGutter, vertical = 4.dp))
            if (chapters.size > LONG_SERIES) {
                TextAction(stringResource(R.string.moku_go_to_chapter), onGoTo, Modifier.padding(start = 10.dp), colors.onBackground)
            }
        }
    }
    if (chapters.isEmpty() && !saysNoLanguage) {
        item("nochapters") {
            if (state.isRefreshingData) {
                Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { Spinner() }
            } else {
                EmptyState(
                    "話",
                    stringResource(R.string.moku_no_chapters_title),
                    stringResource(R.string.moku_no_chapters_text),
                    action = stringResource(if (onChangeSource != null) R.string.moku_change_source else R.string.moku_try_again),
                    onAction = onChangeSource ?: actions.refresh,
                )
            }
        }
    }
    val volumes = MangaDexChapters.tidyVolumes(chapters.map { VOLUME.find(it.chapter.name)?.groupValues?.get(1) })
    val hasVolumes = volumes.any { it != null }
    chapters.take(shown).forEachIndexed { index, item ->
        if (hasVolumes && (index == 0 || volumes[index] != volumes[index - 1])) {
            item("v$index", "volume") {
                Tag(
                    volumes[index]?.let { stringResource(R.string.moku_volume_n, it) } ?: stringResource(R.string.moku_no_volume),
                    Modifier.padding(start = MokuGutter, end = MokuGutter, top = 20.dp, bottom = 4.dp),
                    colors.onBackground,
                )
            }
        }
        item("c" + item.id, "chapter") {
            ChapterRow(item, hasVolumes, isSelecting, actions, guide.takeIf { index == 0 }, pageAgain(item.chapter)) { onComments(item.chapter) }
        }
    }
    val left = chapters.size - shown
    if (left > 0) {
        item("morechapters") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter).padding(top = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MokuPill(
                    stringResource(R.string.moku_more_chapters),
                    { onShow(shown + MORE_CHAPTERS) },
                    Modifier.fillMaxWidth(),
                    icon = MokuIcons.ChevronDown,
                    filled = false,
                )
                if (left > MORE_CHAPTERS) {
                    TextAction(stringResource(R.string.moku_all_chapters, chapters.size), { onShow(chapters.size) })
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(
    item: ChapterList.Item,
    hasVolumes: Boolean,
    isSelecting: Boolean,
    actions: WorkActions,
    guide: GuideState?,
    pageAgain: Int?,
    onComments: () -> Unit,
) {
    val chapter = item.chapter
    val page = if (chapter.read) pageAgain else chapter.lastPageRead.toInt()
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth()
            .background(if (item.selected) colors.surfaceContainerHighest else Color.Transparent)
            .combinedClickable(
                onClick = { if (isSelecting) actions.select(item, !item.selected, false) else actions.open(chapter) },
                onLongClickLabel = stringResource(R.string.moku_select),
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    actions.select(item, !item.selected, true)
                },
            )
            .padding(start = MokuGutter, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).alpha(if (page == null) .5f else 1f)) {
            val listed = if (hasVolumes) chapter.name.replaceFirst(VOLUME, "").removePrefix(" · ") else chapter.name
            Text(
                chapterTitle(listed).ifBlank { stringResource(R.string.moku_chapter_short, chapterLabel(chapter.chapterNumber)) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val facts = listOfNotNull(
                relativeTime(chapter.dateUpload).ifBlank { null },
                page?.takeIf { it > 0 }?.let { stringResource(R.string.moku_page_n, it + 1) },
                // The longest one goes last: it is what gets cut.
                chapter.scanlator?.ifBlank { null },
                // Another source has it.
                remember(chapter.url) { Borrowed.lender(chapter.url)?.let { Injekt.get<SourceManager>().getOrStub(it).name } }
                    ?.let { stringResource(R.string.moku_from_source, it) },
            )
            if (facts.isNotEmpty()) Tag(facts.joinToString(" · "))
        }
        if (isSelecting) {
            Box(Modifier.size(46.dp), Alignment.Center) {
                if (item.selected) Icon(MokuIcons.Check, stringResource(R.string.moku_selected), Modifier.size(22.dp))
            }
        } else {
            MokuIconButton(
                MokuIcons.Comment,
                stringResource(if (chapter.read) R.string.moku_comments else R.string.moku_comments_locked),
                onComments,
                // Nothing is locked or paid: it only warns that they may tell what happens.
                Modifier.guideTarget(guide, Guides.COMMENTS).alpha(if (chapter.read) 1f else .6f),
            )
            if (actions.download != null) DownloadButton(item, actions.download, actions.delete)
        }
    }
}

@Composable
private fun DownloadButton(
    item: ChapterList.Item,
    onDownload: (List<ChapterList.Item>, ChapterDownloadAction) -> Unit,
    onDelete: (List<Chapter>) -> Unit,
) {
    when (item.downloadState) {
        Download.State.QUEUE, Download.State.DOWNLOADING -> {
            val label = stringResource(R.string.moku_cancel_download)
            Box(
                Modifier.size(46.dp).clickable(onClickLabel = label) { onDownload(listOf(item), ChapterDownloadAction.CANCEL) },
                Alignment.Center,
            ) { Spinner(modifier = Modifier.size(20.dp)) }
        }
        Download.State.DOWNLOADED -> MokuIconButton(
            MokuIcons.Downloaded,
            stringResource(R.string.moku_delete_download),
            { onDelete(listOf(item.chapter)) },
        )
        else -> MokuIconButton(
            MokuIcons.Download,
            stringResource(R.string.moku_download),
            { onDownload(listOf(item), ChapterDownloadAction.START) },
        )
    }
}

/** In a long series, the chapter is written instead of looked for. */
@Composable
private fun GoToChapter(chapters: List<Chapter>, onOpen: (Chapter) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val number = text.replace(',', '.').toDoubleOrNull()
    val found = remember(number, chapters) { chapters.firstOrNull { number != null && chapterLabel(it.chapterNumber) == chapterLabel(number) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val read = {
        if (found != null) {
            onDismiss()
            onOpen(found)
        }
    }
    MokuSheet(
        onDismiss,
        stringResource(R.string.moku_go_to_chapter),
        footer = {
            MokuPill(
                when {
                    found != null -> stringResource(R.string.moku_read_chapter, chapterLabel(found.chapterNumber))
                    number != null -> stringResource(R.string.moku_chapter_not_here, chapterLabel(number))
                    else -> stringResource(R.string.moku_read)
                },
                read,
                Modifier.fillMaxWidth(),
                icon = MokuIcons.Book.takeIf { found != null || number == null },
                enabled = found != null,
            )
        },
    ) {
        MokuTextField(
            text,
            { text = it },
            stringResource(R.string.moku_go_to_chapter_hint),
            Modifier.focusRequester(focus),
            maxLength = 6,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { read() }),
        )
    }
}

@Composable
private fun SelectionBar(selected: List<ChapterList.Item>, actions: WorkActions) {
    val chapters = selected.map { it.chapter }
    Row(
        Modifier.navigationBarsPadding().padding(12.dp).background(colors.onBackground, CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides colors.background,
        ) {
            Text(selected.size.toString(), Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.titleMedium)
            val allRead = chapters.isNotEmpty() && chapters.all { it.read }
            MokuIconButton(
                if (allRead) MokuIcons.Reread else MokuIcons.Check,
                stringResource(if (allRead) R.string.moku_mark_unread else R.string.moku_mark_read),
                { actions.markRead(chapters, !allRead) },
                ink = colors.background,
            )
            if (chapters.size == 1) {
                MokuIconButton(
                    MokuIcons.Down,
                    stringResource(R.string.moku_mark_previous),
                    { actions.markPrevious(chapters.first()) },
                    ink = colors.background,
                )
            }
            actions.download?.let { download ->
                MokuIconButton(MokuIcons.Download, stringResource(R.string.moku_download), {
                    download(selected, ChapterDownloadAction.START)
                    actions.selectAll(false)
                }, ink = colors.background)
            }
            if (selected.any { it.isDownloaded }) {
                MokuIconButton(MokuIcons.Trash, stringResource(R.string.moku_delete_download), { actions.delete(chapters) }, ink = colors.background)
            }
            MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_cancel), { actions.selectAll(false) }, ink = colors.background)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.reviewItems(
    social: SocialRepository,
    reviews: List<WorkReview>?,
    uid: String?,
    canonicalId: String,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onWrite: () -> Unit,
) {
    if (!social.cloud.isAvailable) return
    val others = reviews.orEmpty().filter { it.uid != uid }
    item("reviews") {
        Column(Modifier.padding(top = 28.dp)) {
            SectionTitle(
                stringResource(R.string.moku_reviews),
                seal = "評",
                action = stringResource(R.string.moku_write_review),
                onAction = onWrite,
            )
            val rated = reviews.orEmpty().filter { it.rating > 0 }
            if (rated.isNotEmpty()) {
                Row(
                    Modifier.padding(horizontal = MokuGutter, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("%.1f".format(rated.map { it.rating }.average()), style = MaterialTheme.typography.displaySmall)
                    Tag(plural(R.string.moku_one_rating, R.string.moku_many_ratings, rated.size))
                }
            }
            if (others.isEmpty()) {
                Text(
                    stringResource(R.string.moku_reviews_empty),
                    Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
    items(if (showAll) others else others.take(4), key = { "r" + it.uid }) { review ->
        ReviewRow(
            review,
            onReport = if (uid == null) null else { reason -> social.report(review, canonicalId, reason) },
            onBlock = { social.block(Friend(review.uid, review.author)) },
        )
    }
    if (!showAll && others.size > 4) {
        item("morereviews") {
            TextAction(stringResource(R.string.moku_see_all), onShowAll, Modifier.padding(horizontal = MokuGutter))
        }
    }
}

@Composable
private fun ReviewRow(review: WorkReview, onReport: ((String) -> Unit)?, onBlock: () -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    var isHidden by rememberSaveable(review.uid) { mutableStateOf(review.spoiler) }
    val name = review.author.ifBlank { stringResource(R.string.moku_reader) }
    Column(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 12.dp)) {
        Row(
            Modifier.clickable { navigator.push(FriendScreen(review.uid)) },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(review.uid, name, size = 38.dp)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (review.rating > 0) Stars(review.rating)
                    if (review.reread) Icon(MokuIcons.Reread, stringResource(R.string.moku_reread), Modifier.size(15.dp))
                }
            }
            if (onReport != null) PersonMenu(name, onReport, onBlock)
        }
        if (isHidden) {
            SpoilerVeil { isHidden = false }
        } else {
            if (review.text.isNotBlank()) {
                Text(review.text, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
            }
            review.panelUrl?.let {
                AsyncImage(
                    it,
                    null,
                    Modifier.padding(top = 10.dp).fillMaxWidth().height(180.dp)
                        .background(colors.surfaceContainerHighest, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
                )
            }
        }
        review.postId?.let { id ->
            TextAction(
                stringResource(R.string.moku_see_replies),
                {
                    navigator.push(PostScreen(id))
                },
                Modifier.offset(x = (-10).dp),
            )
        }
    }
}
