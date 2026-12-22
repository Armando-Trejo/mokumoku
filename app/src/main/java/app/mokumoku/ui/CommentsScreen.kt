package app.mokumoku.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.ChapterComment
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
            true -> Conversation(work, chapter)
        }
    }
}

@Composable
private fun Conversation(work: WorkRef, chapter: String) {
    val social = remember { Injekt.get<SocialRepository>() }
    val user by social.user.collectAsState()
    var comments by remember { mutableStateOf<List<ChapterComment>?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(work.canonicalId, chapter, user?.uid) { comments = social.comments(work.canonicalId, chapter) }

    Column(Modifier.fillMaxSize()) {
        val shown = comments
        when {
            shown == null -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Spinner() }
            shown.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                EmptyState("話", stringResource(R.string.moku_comments_empty_title), stringResource(R.string.moku_comments_empty_text))
            }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(shown, key = { it.id }) { comment ->
                    CommentRow(comment, Modifier.animateItem(), social.isMine(comment)) {
                        social.deleteComment(comment)
                        comments = shown - comment
                    }
                }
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
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            MokuTextField(
                draft,
                { draft = it },
                stringResource(R.string.moku_comment_hint),
                Modifier.weight(1f).heightIn(max = 160.dp),
                singleLine = false,
                maxLength = 1000,
            )
            MokuIconButton(
                MokuIcons.Up,
                stringResource(R.string.moku_send),
                {
                    val sent = social.addComment(work.canonicalId, chapter, draft.trim())
                    comments = comments.orEmpty() + sent
                    draft = ""
                },
                style = IconStyle.Filled,
                enabled = draft.isNotBlank(),
                size = 50.dp,
            )
        }
    }
}

@Composable
private fun CommentRow(comment: ChapterComment, modifier: Modifier, isMine: Boolean, onDelete: () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val name = comment.author.ifBlank { stringResource(R.string.moku_reader) }
        Seal(name.take(1).uppercase(), size = 36.dp)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Tag(relativeTime(comment.createdAt))
            }
            Text(comment.text, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyLarge)
            if (isMine) TextAction(stringResource(R.string.moku_delete), onDelete)
        }
    }
}
