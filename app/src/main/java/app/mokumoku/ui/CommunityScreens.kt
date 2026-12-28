package app.mokumoku.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.core.MokuPreferences
import app.mokumoku.data.FeedPost
import app.mokumoku.data.Friend
import app.mokumoku.data.MokuStore
import app.mokumoku.data.Notice
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GuideLayer
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Stars
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import app.mokumoku.theme.guideTarget
import app.mokumoku.theme.moku
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What everybody reads, and what the people one follows read. */
class CommunityScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val store = remember { Injekt.get<MokuStore>() }
        val everyone by store.feed.collectAsState()
        val following by store.following.collectAsState()
        val user by social.user.collectAsState()
        val scope = rememberCoroutineScope()
        var showFriends by rememberSaveable { mutableStateOf(false) }
        var friends by remember { mutableStateOf<List<FeedPost>?>(null) }
        var isLoading by remember { mutableStateOf(true) }
        var isOffline by remember { mutableStateOf(false) }

        var hasOlder by remember { mutableStateOf(true) }
        var isLoadingOlder by remember { mutableStateOf(false) }
        var isPicking by rememberSaveable { mutableStateOf(false) }
        var sharing by rememberSaveable { mutableStateOf<WorkRef?>(null) }

        suspend fun load(isForced: Boolean) {
            isLoading = true
            if (showFriends) friends = social.friendsFeed(isForced) else isOffline = !social.refreshFeed(isForced)
            if (isForced) hasOlder = true
            isLoading = false
        }
        LaunchedEffect(showFriends, user?.uid, following.size) { load(isForced = false) }
        LaunchedEffect(user?.uid) { social.refreshNotices(5 * SocialRepository.MINUTE) }

        val matches = rememberMatches()
        val guide = rememberGuide(Guides.COMMUNITY, Guides.community)
        Box(Modifier.fillMaxSize()) {
            MokuPage(
                stringResource(R.string.moku_community_title),
                navigator::pop,
                actions = {
                    MokuIconButton(MokuIcons.Search, stringResource(R.string.moku_find_people_action), { navigator.push(FriendsScreen()) }, Modifier.guideTarget(guide, Guides.FRIENDS))
                    NoticesButton(Modifier.guideTarget(guide, Guides.NOTICES))
                    Spacer(Modifier.width(6.dp))
                },
            ) {
                Column {
                    Row(Modifier.padding(horizontal = MokuGutter, vertical = 8.dp).guideTarget(guide, Guides.FEED), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MokuChip(stringResource(R.string.moku_for_everyone), !showFriends, { showFriends = false })
                        MokuChip(stringResource(R.string.moku_from_following), showFriends, { showFriends = true })
                    }
                    val posts = if (showFriends) friends else everyone
                    val list = rememberLazyListState()
                    // The list holds on to what it was showing, which would leave the newest one hidden above.
                    LaunchedEffect(posts?.firstOrNull()?.id) { if (list.firstVisibleItemIndex <= 2) list.scrollToItem(0) }
                    PullToRefreshBox(isLoading && !posts.isNullOrEmpty(), { scope.launch { load(isForced = true) } }, Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 40.dp)) {
                            // Whoever keeps the diary out of here has nothing to post.
                            if (user != null && social.canPost) {
                                item("share") {
                                    ShareRow(
                                        user?.uid.orEmpty(),
                                        social.authorName,
                                        { isPicking = true },
                                        Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                                    )
                                }
                            }
                            item("people") {
                                if (user == null) {
                                    JoinCard({ navigator.push(AccountScreen()) }, Modifier.padding(horizontal = MokuGutter, vertical = 8.dp))
                                } else if (matches == null || matches.isNotEmpty()) {
                                    val isAlike = matches == null || matches.first().inCommon.weight > 0
                                    SectionTitle(
                                        stringResource(if (isAlike) R.string.moku_alike else R.string.moku_suggestions),
                                        seal = "縁",
                                        action = stringResource(R.string.moku_see_all),
                                        onAction = { navigator.push(FriendsScreen()) },
                                    )
                                    PeopleRow(matches, Modifier.padding(top = 4.dp, bottom = 14.dp))
                                }
                            }
                            if (posts.isNullOrEmpty()) {
                                item {
                                    when {
                                        showFriends && user == null -> EmptyState(
                                            "友",
                                            stringResource(R.string.moku_friends_guest_title),
                                            stringResource(R.string.moku_friends_guest_text),
                                            action = stringResource(R.string.moku_create_account),
                                            onAction = { navigator.push(AccountScreen()) },
                                        )
                                        isLoading -> Box(Modifier.fillMaxWidth().padding(60.dp), Alignment.Center) { Spinner() }
                                        showFriends -> EmptyState(
                                            "友",
                                            stringResource(R.string.moku_feed_empty_title),
                                            stringResource(R.string.moku_friends_feed_empty),
                                            action = stringResource(R.string.moku_find_people_action),
                                            onAction = { navigator.push(FriendsScreen()) },
                                        )
                                        isOffline -> EmptyState(
                                            "目",
                                            stringResource(R.string.moku_offline_title),
                                            stringResource(R.string.moku_offline_text),
                                            action = stringResource(R.string.moku_try_again),
                                            onAction = { scope.launch { load(isForced = true) } },
                                        )
                                        else -> EmptyState(
                                            "話",
                                            stringResource(R.string.moku_feed_empty_title),
                                            stringResource(R.string.moku_feed_empty_text),
                                        )
                                    }
                                }
                            }
                            items(posts.orEmpty(), key = { it.id }) { post ->
                                Column(Modifier.animateItem()) {
                                    PostCard(post, onOpen = { navigator.push(PostScreen(post.id, post)) }) { changed ->
                                        friends = friends?.mapNotNull { if (it.id == post.id) changed else it }
                                    }
                                    BrushLine(Modifier.padding(horizontal = MokuGutter))
                                }
                            }
                            if (!showFriends && hasOlder && !posts.isNullOrEmpty()) {
                                item("older") {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) {
                                        MokuPill(
                                            stringResource(R.string.moku_older_posts),
                                            {
                                                scope.launch {
                                                    isLoadingOlder = true
                                                    social.olderFeed()?.let { hasOlder = it }
                                                    isLoadingOlder = false
                                                }
                                            },
                                            filled = false,
                                            busy = isLoadingOlder,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Without an account, the invitation to join says it better.
            GuideLayer(guide, isReady = !isLoading && user != null)
        }
        if (isPicking) {
            WorkPickerSheet(
                stringResource(R.string.moku_what_did_you_read),
                onPick = {
                    isPicking = false
                    sharing = it
                    // What one posts is among everybody's.
                    showFriends = false
                },
                onDismiss = { isPicking = false },
            )
        }
        sharing?.let { work ->
            EntrySheet(
                work,
                { sharing = null },
                startsAsReread = store.diary.value.any { it.work.canonicalId == work.canonicalId },
                isPost = true,
            )
        }
    }
}

/** The way in to post: it looks like the box where one would write. */
@Composable
private fun ShareRow(uid: String, name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(colors.surfaceContainerLow)
            .border(moku.line, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(uid, name, size = 36.dp)
        Text(
            stringResource(R.string.moku_share_reading),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Icon(MokuIcons.Edit, null, Modifier.size(20.dp), colors.onBackground)
    }
}

/** One reading with its conversation. [known] avoids a wait when it comes from a list. */
class PostScreen(private val postId: String, private val known: FeedPost? = null) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        var post by remember { mutableStateOf(known) }
        var isLoading by remember { mutableStateOf(known == null) }
        LaunchedEffect(postId) {
            if (known?.isOpen == false) return@LaunchedEffect
            try {
                social.post(postId)?.let { post = it }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            } catch (_: Exception) {
                // What came from the list stays.
            }
            isLoading = false
        }
        MokuPage(stringResource(R.string.moku_post), navigator::pop) {
            val shown = post
            when {
                shown == null && isLoading -> Spinner(modifier = Modifier.align(Alignment.Center))
                shown == null -> EmptyState(
                    "話",
                    stringResource(R.string.moku_post_gone),
                    stringResource(R.string.moku_offline_text),
                    Modifier.align(Alignment.Center),
                )
                !shown.isOpen -> Column {
                    PostCard(shown, isWhole = true) { if (it == null) navigator.pop() }
                    Text(
                        stringResource(R.string.moku_post_closed),
                        Modifier.padding(horizontal = MokuGutter, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                else -> Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
                    Conversation(shown.entry.work, shown.id, SocialRepository.POST, shown.uid) {
                        Column {
                            PostCard(shown, isWhole = true) { if (it == null) navigator.pop() else post = it }
                            BrushLine(Modifier.padding(horizontal = MokuGutter))
                        }
                    }
                }
            }
        }
    }
}

/** [onChange] gets the post as it looks after a like, or null when it must leave the screen. */
@Composable
fun PostCard(
    post: FeedPost,
    modifier: Modifier = Modifier,
    isWhole: Boolean = false,
    onOpen: (() -> Unit)? = null,
    onChange: (FeedPost?) -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val social = remember { Injekt.get<SocialRepository>() }
    val user by social.user.collectAsState()
    val openWork = rememberWorkNavigator()
    val entry = post.entry
    val isMine = post.uid == user?.uid
    val name = post.author.ifBlank { stringResource(R.string.moku_reader) }
    var isHidden by rememberSaveable(post.id) { mutableStateOf(entry.spoiler && !isMine) }
    Column(
        modifier.fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
            .padding(start = MokuGutter, end = MokuGutter, top = 16.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .clickable(enabled = !isMine, role = Role.Button) { navigator.push(FriendScreen(post.uid)) },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(post.uid, name, size = 40.dp)
                Column {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Tag(relativeTime(entry.updatedAt))
                }
            }
            if (!isMine && user != null) {
                PersonMenu(name, { social.report(post, it) }) {
                    social.block(Friend(post.uid, name))
                    onChange(null)
                }
            }
        }
        Row(
            Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(11.dp))
                .clickable(role = Role.Button) { openWork(entry.work) },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(entry.work.coverUrl, entry.work.title, Modifier.width(62.dp), 11.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.work.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (entry.rating > 0) Stars(entry.rating)
                if (entry.reread) Tag(stringResource(R.string.moku_reread))
            }
        }
        if (isHidden && (entry.review.isNotBlank() || entry.panelUrl != null)) {
            SpoilerVeil { isHidden = false }
        } else {
            if (entry.review.isNotBlank()) {
                Text(
                    entry.review,
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = if (isWhole) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            entry.panelUrl?.let {
                AsyncImage(
                    it,
                    stringResource(R.string.moku_panel_of, entry.work.title, ""),
                    Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(max = if (isWhole) 420.dp else 220.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Row(Modifier.offset(x = (-10).dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (post.isOpen) {
                LikeButton(user?.uid in post.likedBy, post.likedBy.size) {
                    val liked = social.toggleLike(post)
                    if (liked != null) onChange(liked) else navigator.push(AccountScreen())
                }
                if (onOpen != null) {
                    MokuIconButton(MokuIcons.Comment, stringResource(R.string.moku_comment_action), onOpen)
                }
            }
            MokuIconButton(MokuIcons.Share, stringResource(R.string.moku_share), { context.share(post) })
        }
    }
}

private fun Context.share(post: FeedPost) {
    val title = post.entry.work.title
    val text = post.entry.review.takeIf { it.isNotBlank() && !post.entry.spoiler }
        ?.let { "$title\n\n“$it”\n${post.author}" }
        ?: getString(R.string.moku_read_with, title)
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

@Composable
fun LikeButton(isLiked: Boolean, count: Int, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val label = stringResource(if (isLiked) R.string.moku_unlike else R.string.moku_like)
    Row(
        Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .clickable(role = Role.Button) {
                if (!isLiked) {
                    scope.launch {
                        scale.snapTo(.7f)
                        scale.animateTo(1f)
                    }
                }
                onClick()
            }
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (isLiked) MokuIcons.HeartFilled else MokuIcons.Heart,
            null,
            Modifier.size(22.dp).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
        if (count > 0) Text(count.toString(), style = MaterialTheme.typography.labelLarge)
    }
}

/** Report and block, for anything written by somebody else. */
@Composable
fun PersonMenu(name: String, onReport: (String) -> Unit, onBlock: (() -> Unit)?) {
    val context = LocalContext.current
    var isOpen by remember { mutableStateOf(false) }
    var isReporting by remember { mutableStateOf(false) }
    var askBlock by remember { mutableStateOf(false) }
    MokuIconButton(MokuIcons.More, stringResource(R.string.moku_more), { isOpen = true })
    if (isOpen) {
        MokuSheet({ isOpen = false }, name) {
            MokuRow(
                stringResource(R.string.moku_report),
                icon = MokuIcons.Flag,
                summary = stringResource(R.string.moku_report_text),
                onClick = {
                    isOpen = false
                    isReporting = true
                },
            )
            if (onBlock != null) {
                MokuRow(
                    stringResource(R.string.moku_block),
                    icon = MokuIcons.Lock,
                    onClick = {
                        isOpen = false
                        askBlock = true
                    },
                )
            }
        }
    }
    if (isReporting) {
        val sent = stringResource(R.string.moku_report_sent)
        MokuSheet({ isReporting = false }, stringResource(R.string.moku_report_why)) {
            SocialRepository.REPORT_REASONS.forEach { reason ->
                MokuRow(
                    stringResource(reportReason(reason)),
                    onClick = {
                        onReport(reason)
                        isReporting = false
                        context.toast(sent)
                    },
                )
            }
        }
    }
    if (askBlock && onBlock != null) {
        MokuDialog(
            stringResource(R.string.moku_block_title, name),
            stringResource(R.string.moku_block_text),
            stringResource(R.string.moku_block),
            {
                askBlock = false
                onBlock()
            },
            { askBlock = false },
        )
    }
}

fun reportReason(reason: String): Int = when (reason) {
    "abuse" -> R.string.moku_reason_abuse
    "sexual" -> R.string.moku_reason_sexual
    "spam" -> R.string.moku_reason_spam
    "spoiler" -> R.string.moku_reason_spoiler
    "rights" -> R.string.moku_reason_rights
    else -> R.string.moku_reason_other
}

// region Notices

@Composable
fun NoticesButton(modifier: Modifier = Modifier, style: IconStyle = IconStyle.Plain) {
    val navigator = LocalNavigator.currentOrThrow
    val social = remember { Injekt.get<SocialRepository>() }
    val preferences = remember { Injekt.get<MokuPreferences>() }
    val user by social.user.collectAsState()
    val notices by social.notices.collectAsState()
    val seen by remember { preferences.noticesSeen.changes() }.collectAsState(preferences.noticesSeen.get())
    if (user == null) return
    val unread = notices.count { it.createdAt > seen }
    Box(modifier) {
        MokuIconButton(MokuIcons.Bell, stringResource(R.string.moku_notices), { navigator.push(NoticesScreen()) }, style = style)
        if (unread > 0) {
            Seal(
                if (unread > 9) "9+" else unread.toString(),
                Modifier.align(Alignment.TopEnd),
                size = 20.dp,
                filled = true,
            )
        }
    }
}

class NoticesScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val preferences = remember { Injekt.get<MokuPreferences>() }
        val notices by social.notices.collectAsState()
        // Fixed on entry, so what is new stays marked while it is being read.
        val seenBefore = rememberSaveable { preferences.noticesSeen.get() }
        var isLoading by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            social.refreshNotices()
            isLoading = false
            social.notices.value.maxOfOrNull { it.createdAt }?.let { if (it > seenBefore) preferences.noticesSeen.set(it) }
        }
        val openWork = rememberWorkNavigator()

        fun open(notice: Notice) {
            when {
                notice.type == "follow" -> navigator.push(FriendScreen(notice.from))
                notice.type.startsWith("group") -> navigator.push(GroupScreen(notice.postId))
                notice.postId.isNotEmpty() -> navigator.push(PostScreen(notice.postId))
                notice.work != null -> openWork(notice.work)
            }
        }
        MokuPage(stringResource(R.string.moku_notices), navigator::pop) {
            when {
                notices.isEmpty() && isLoading -> Spinner(modifier = Modifier.align(Alignment.Center))
                notices.isEmpty() -> EmptyState(
                    "鈴",
                    stringResource(R.string.moku_notices_empty_title),
                    stringResource(R.string.moku_notices_empty_text),
                    Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    items(notices, key = { it.id }) { NoticeRow(it, it.createdAt > seenBefore) { open(it) } }
                }
            }
        }
    }

    @Composable
    private fun NoticeRow(notice: Notice, isNew: Boolean, onClick: () -> Unit) {
        val name = notice.name.ifBlank { stringResource(R.string.moku_reader) }
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = MokuGutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(notice.from, name, size = 42.dp, filled = isNew)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(
                        when (notice.type) {
                            "follow" -> R.string.moku_notice_follow
                            "like" -> R.string.moku_notice_like
                            "group" -> R.string.moku_notice_group
                            "groupreply" -> R.string.moku_notice_group_reply
                            else -> R.string.moku_notice_reply
                        },
                        name,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (notice.text.isNotBlank()) {
                    Text(notice.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Tag(listOfNotNull(relativeTime(notice.createdAt), notice.work?.title).joinToString(" · "))
            }
            notice.work?.let { Cover(it.coverUrl, it.title, Modifier.width(40.dp), 8.dp) }
        }
    }
}

// endregion

/** Everybody hidden from this account, with the way back. */
class BlockedScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val blocked by remember { Injekt.get<MokuStore>() }.blocked.collectAsState()
        MokuPage(stringResource(R.string.moku_blocked_people), navigator::pop) {
            if (blocked.isEmpty()) {
                EmptyState("静", stringResource(R.string.moku_blocked_empty), stringResource(R.string.moku_blocked_hint), Modifier.align(Alignment.Center))
                return@MokuPage
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(blocked, key = { it.uid }) { person ->
                    PersonRow(person.uid, person.name.ifBlank { stringResource(R.string.moku_reader) }, null, null) {
                        MokuPill(stringResource(R.string.moku_unblock), { social.unblock(person.uid) }, filled = false)
                    }
                }
            }
        }
    }
}

@Composable
fun PersonRow(uid: String, name: String, handle: String?, onClick: (() -> Unit)?, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = MokuGutter, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(uid, name, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (handle != null) Text(handle, style = MokuMeta, color = colors.onSurfaceVariant, maxLines = 1)
        }
        trailing()
    }
}

/** Follows from the list itself, without opening the profile. */
@Composable
fun FollowButton(uid: String, name: String, modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.currentOrThrow
    val social = remember { Injekt.get<SocialRepository>() }
    val following by remember { Injekt.get<MokuStore>() }.following.collectAsState()
    val user by social.user.collectAsState()
    val isFollowing = following.any { it.uid == uid }
    MokuPill(
        stringResource(if (isFollowing) R.string.moku_unfollow else R.string.moku_follow),
        {
            when {
                user == null -> navigator.push(AccountScreen())
                isFollowing -> social.unfollow(uid)
                else -> social.follow(Friend(uid, name))
            }
        },
        modifier,
        filled = !isFollowing,
    )
}
