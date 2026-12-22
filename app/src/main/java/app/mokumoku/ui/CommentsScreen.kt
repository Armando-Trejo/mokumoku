package app.mokumoku.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.ChapterComment
import app.mokumoku.data.Friend
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.Seal
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.chapter.interactor.SetReadStatus
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.launch
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class CommentsScreen(
    private val work: WorkRef,
    private val chapter: String,
    private val mangaId: Long,
    private val chapterId: Long,
) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        MokuPage(stringResource(R.string.moku_chapter_short, chapter), navigator::pop) {
            ChapterComments(work, chapter, mangaId, chapterId, Modifier.fillMaxSize().navigationBarsPadding().imePadding())
        }
    }
}

/** Closed until the chapter is read; also shown over the reader when a chapter ends. */
@Composable
fun ChapterComments(work: WorkRef, chapter: String, mangaId: Long, chapterId: Long, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    val isRead by produceState<Boolean?>(null, chapterId, reload) {
        val current = Injekt.get<GetChapter>().await(chapterId)
        // The same chapter may be read in another language or from another group.
        value = current?.read == true || Injekt.get<GetChaptersByMangaId>().await(mangaId)
            .any { it.read && it.chapterNumber == current?.chapterNumber }
    }
    Box(modifier) {
        when (isRead) {
            null -> Spinner(modifier = Modifier.align(Alignment.Center).padding(40.dp))
            false -> EmptyState(
                "封",
                stringResource(R.string.moku_locked_title),
                stringResource(R.string.moku_locked_text),
                Modifier.align(Alignment.Center),
                action = stringResource(R.string.moku_already_read),
                onAction = {
                    scope.launch {
                        Injekt.get<GetChapter>().await(chapterId)?.let { Injekt.get<SetReadStatus>().await(true, it) }
                        reload++
                    }
                },
            )
            true -> Conversation(work, work.canonicalId, chapter)
        }
    }
}

/** The comments of a chapter, or those of a post under its own [header]. */
@Composable
fun Conversation(
    work: WorkRef,
    threadId: String,
    chapter: String,
    owner: String? = null,
    header: (@Composable () -> Unit)? = null,
) {
    val social = remember { Injekt.get<SocialRepository>() }
    val user by social.user.collectAsState()
    val navigator = LocalNavigator.current
    var comments by remember { mutableStateOf<List<ChapterComment>?>(null) }
    var hasFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var answering by remember { mutableStateOf<ChapterComment?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(threadId, chapter, user?.uid, attempt) {
        val loaded = social.comments(threadId, chapter)
        hasFailed = loaded == null && social.cloud.isAvailable
        comments = loaded.orEmpty()
    }
    LaunchedEffect(answering) { if (answering != null) runCatching { focus.requestFocus() } }

    fun replace(old: ChapterComment, new: ChapterComment?) {
        comments = comments.orEmpty().mapNotNull { if (it.id == old.id) new else it }
    }

    Column(Modifier.fillMaxSize()) {
        val shown = comments
        val threads = remember(shown) { SocialRepository.threads(shown.orEmpty()) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (header != null) item("header") { header() }
            when {
                shown == null -> item("loading") { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { Spinner() } }
                threads.isEmpty() -> item("empty") {
                    if (hasFailed) {
                        EmptyState(
                            "話",
                            stringResource(R.string.moku_comments_failed),
                            stringResource(R.string.moku_offline_text),
                            action = stringResource(R.string.moku_try_again),
                            onAction = { attempt++ },
                        )
                    } else {
                        EmptyState(
                            "話",
                            stringResource(R.string.moku_comments_empty_title),
                            stringResource(if (header == null) R.string.moku_comments_empty_text else R.string.moku_post_empty_text),
                        )
                    }
                }
            }
            items(threads, key = { it.id }) { comment ->
                CommentRow(
                    comment,
                    Modifier.animateItem(),
                    uid = user?.uid,
                    isMine = social.isMine(comment),
                    onPerson = navigator?.takeIf { comment.uid.isNotEmpty() && comment.uid != user?.uid }
                        ?.let { { it.push(FriendScreen(comment.uid)) } },
                    onLike = {
                        val liked = social.toggleLike(comment)
                        if (liked != null) replace(comment, liked) else navigator?.push(AccountScreen())
                    },
                    onReply = { answering = comment },
                    onDelete = {
                        social.deleteComment(comment)
                        replace(comment, null)
                    },
                    onReport = { social.report(comment, it) },
                    onBlock = {
                        social.block(Friend(comment.uid, comment.author))
                        comments = comments.orEmpty().filterNot { it.uid == comment.uid }
                    },
                )
            }
        }
        if (user == null && social.cloud.isAvailable) {
            Text(
                stringResource(R.string.moku_comments_local),
                Modifier.padding(horizontal = MokuGutter, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        answering?.let {
            Row(Modifier.fillMaxWidth().padding(start = MokuGutter, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.moku_replying_to, it.author.ifBlank { stringResource(R.string.moku_reader) }),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_cancel), { answering = null })
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            MokuTextField(
                draft,
                { draft = it },
                stringResource(if (answering == null) R.string.moku_comment_hint else R.string.moku_reply_hint),
                Modifier.weight(1f).heightIn(max = 160.dp).focusRequester(focus),
                singleLine = false,
                maxLength = 1000,
            )
            MokuIconButton(
                MokuIcons.Up,
                stringResource(R.string.moku_send),
                {
                    val sent = social.addComment(threadId, chapter, draft, work, answering, owner)
                    comments = comments.orEmpty() + sent
                    draft = ""
                    answering = null
                },
                style = IconStyle.Filled,
                enabled = draft.isNotBlank() && comments != null,
                size = 50.dp,
            )
        }
    }
}

@Composable
private fun CommentRow(
    comment: ChapterComment,
    modifier: Modifier,
    uid: String?,
    isMine: Boolean,
    onPerson: (() -> Unit)?,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onReport: (String) -> Unit,
    onBlock: () -> Unit,
) {
    val name = comment.author.ifBlank { stringResource(R.string.moku_reader) }
    // Waiting on the device for an account: nobody else can see it yet.
    val isPublished = comment.uid.isNotEmpty()
    Row(
        modifier.fillMaxWidth().padding(
            start = if (comment.replyTo != null) MokuGutter + 40.dp else MokuGutter,
            end = 12.dp,
            top = 11.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val open = if (onPerson != null) Modifier.clickable(role = Role.Button, onClick = onPerson) else Modifier
        Avatar(comment.uid, name, open, size = if (comment.replyTo != null) 30.dp else 36.dp)
        Column(Modifier.weight(1f)) {
            Row(open, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Tag(relativeTime(comment.createdAt))
            }
            Text(comment.text, Modifier.padding(top = 3.dp, end = 8.dp), style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
                if (isPublished) {
                    LikeButton(uid in comment.likedBy, comment.likedBy.size, onLike)
                    TextAction(stringResource(R.string.moku_reply), onReply)
                }
                Spacer(Modifier.weight(1f))
                if (isMine) {
                    TextAction(stringResource(R.string.moku_delete), onDelete)
                } else if (uid != null) {
                    PersonMenu(name, onReport, onBlock)
                }
            }
        }
    }
}
