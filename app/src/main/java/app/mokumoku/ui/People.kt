package app.mokumoku.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.InCommon
import app.mokumoku.data.MokuStore
import app.mokumoku.data.PublicProfile
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.Taste
import app.mokumoku.data.WorkRef
import app.mokumoku.data.genresOf
import app.mokumoku.data.shownWorks
import app.mokumoku.data.toWorkRef
import app.mokumoku.theme.Cover
import app.mokumoku.theme.GutterPadding
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.Tag
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import app.mokumoku.theme.plural
import app.mokumoku.theme.pressable
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.interactor.GetLibraryManga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private val Ink = Color(0xFF161616)

/** Someone to follow, and what they read that you read too. */
@Immutable
data class Match(val person: PublicProfile, val inCommon: InCommon)

/** People to follow, those with the most in common first; null while they load. */
@Composable
fun rememberMatches(): List<Match>? {
    val social = remember { Injekt.get<SocialRepository>() }
    val store = remember { Injekt.get<MokuStore>() }
    val user = social.user.collectAsStateFlow().value
    return produceState<List<Match>?>(null, user?.uid) {
        value = if (user == null) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                val people = social.suggestions()
                val mangas = Injekt.get<GetLibraryManga>().await().map { it.manga }
                val canonical = Injekt.get<CanonicalResolver>()
                val profile = store.profile.value
                val taste = Taste(
                    profile.shownWorks() + store.diary.value.map { it.work } + mangas.map { it.toWorkRef(canonical.peek(it)) },
                    profile.genres.orEmpty().ifEmpty { genresOf(mangas).take(SocialRepository.SHARED_GENRES) }.toSet(),
                )
                people.map { Match(it, taste.inCommonWith(it.profile)) }.sortedByDescending { it.inCommon.weight }
            }
        }
    }.value
}

/** Why this person is here, in a few words; null when nothing is known yet. */
@Composable
fun reasonFor(inCommon: InCommon): String? = when {
    inCommon.works.isNotEmpty() ->
        plural(R.string.moku_one_in_common, R.string.moku_many_in_common, inCommon.works.size)
    inCommon.genres.isNotEmpty() -> inCommon.genres.take(2).map { genreLabel(it) }.joinToString(" · ")
    else -> null
}

/** Cards of people, side by side. While they load, their places are kept so that nothing jumps. */
@Composable
fun PeopleRow(matches: List<Match>?, modifier: Modifier = Modifier) {
    LazyRow(modifier.fillMaxWidth(), contentPadding = GutterPadding, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (matches == null) {
            items(3) {
                Box(Modifier.width(200.dp).height(252.dp).clip(RoundedCornerShape(24.dp)).background(colors.surfaceContainerLow))
            }
        } else {
            items(matches, key = { it.person.uid }) { PersonCard(it) }
        }
    }
}

@Composable
private fun PersonCard(match: Match) {
    val navigator = LocalNavigator.currentOrThrow
    val person = match.person
    val handle = person.profile.handle.takeIf { it.isNotBlank() }?.let { "@$it" }
    val name = person.profile.name.ifBlank { handle.orEmpty() }
    val covers = remember(match) {
        (match.inCommon.works + person.profile.shownWorks()).distinctBy { it.canonicalId }.take(3)
    }
    MokuCard(Modifier.width(200.dp), { navigator.push(FriendScreen(person.uid)) }, PaddingValues(0.dp)) {
        Box {
            Row(Modifier.fillMaxWidth().background(Ink).halftone(ToneFrom.TopEnd, 1.2f, 8.dp, Color.White)) {
                repeat(3) { index ->
                    val work = covers.getOrNull(index)
                    if (work != null) {
                        Cover(work.coverUrl, work.title, Modifier.weight(1f), 0.dp)
                    } else {
                        Spacer(Modifier.weight(1f).aspectRatio(2f / 3f))
                    }
                }
            }
            Box(
                Modifier.align(Alignment.BottomStart).offset(12.dp, 26.dp)
                    .clip(RoundedCornerShape(17.5.dp)).background(colors.surfaceContainerLow).padding(3.dp),
            ) {
                Avatar(person.uid, name, size = 52.dp)
            }
        }
        Column(Modifier.padding(start = 14.dp, top = 32.dp, end = 14.dp, bottom = 14.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                reasonFor(match.inCommon) ?: handle.takeIf { it != name }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            FollowButton(person.uid, name, Modifier.fillMaxWidth())
        }
    }
}

/** The way to other readers: the most visible card of the page. */
@Composable
fun FriendsCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    FacesCard(stringResource(R.string.moku_find_friends), stringResource(R.string.moku_find_friends_text), onOpen, modifier)
}

/** For whoever looks at the community without an account. */
@Composable
fun JoinCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    FacesCard(stringResource(R.string.moku_join_title), stringResource(R.string.moku_join_card), onOpen, modifier)
}

@Composable
private fun FacesCard(title: String, text: String, onClick: () -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().pressable(source).clip(RoundedCornerShape(24.dp)).background(colors.primary)
            .halftone(ToneFrom.BottomEnd, 1.2f, 8.dp, colors.onPrimary)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(start = 18.dp, top = 18.dp, end = 12.dp, bottom = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = colors.onPrimary)
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onPrimary.copy(alpha = .8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
            listOf(R.drawable.moku_tour_ana, R.drawable.moku_tour_leo, R.drawable.moku_tour_you).forEach { face ->
                Image(
                    painterResource(face),
                    null,
                    Modifier.clip(CircleShape).background(colors.primary).padding(2.dp).size(44.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Icon(MokuIcons.Chevron, null, Modifier.size(20.dp), tint = colors.onPrimary)
    }
}

/** Two places of the community, one next to the other. */
@Composable
fun CommunityTiles(onCommunity: () -> Unit, onGroups: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(stringResource(R.string.moku_community_title), MokuIcons.Comment, onCommunity, Modifier.weight(1f))
        Tile(stringResource(R.string.moku_groups), MokuIcons.Book, onGroups, Modifier.weight(1f))
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    MokuCard(modifier.fillMaxHeight(), onClick, PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = colors.onBackground)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
}

/** Genres with a dot between them, written like the facts of a title. */
@Composable
fun GenreTagRow(genres: List<String>, modifier: Modifier = Modifier) {
    Tag(genres.map { genreLabel(it) }.joinToString("  ·  "), modifier, colors.onBackground, maxLines = 2)
}

/** The titles someone chose to share, the last read first. */
@Composable
fun ReadingRow(works: List<WorkRef>, onOpen: (WorkRef) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(modifier.fillMaxWidth(), contentPadding = GutterPadding, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(works, key = { it.canonicalId }) { work ->
            Column(Modifier.width(98.dp)) {
                Cover(work.coverUrl, work.title, Modifier.fillMaxWidth(), 13.dp) { onOpen(work) }
                Text(
                    work.title,
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What the profile shows without an account: what there is to gain, and the way in. */
@Composable
fun JoinHeader(onCreate: () -> Unit, onSignIn: () -> Unit, actions: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().background(Ink)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 52.dp)) {
            if (maxWidth >= 600.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JoinScene(Modifier.weight(1f))
                    JoinText(onCreate, onSignIn, Modifier.weight(1f).statusBarsPadding().padding(top = 58.dp))
                }
            } else {
                Column {
                    JoinScene(Modifier.fillMaxWidth())
                    JoinText(onCreate, onSignIn, Modifier.padding(top = 8.dp))
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 10.dp, top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { actions() }
        InkEdge(Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun JoinText(onCreate: () -> Unit, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = MokuGutter)) {
        Text(stringResource(R.string.moku_join_title), style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.moku_join_text),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = .82f),
        )
        Spacer(Modifier.height(18.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InkPill(stringResource(R.string.moku_create_account), onCreate)
            InkPill(stringResource(R.string.moku_have_account), onSignIn, filled = false)
        }
    }
}

/** Two readers talk about a chapter. The bubbles are drawn; their words are written here, in the reader's language. */
@Composable
private fun JoinScene(modifier: Modifier) {
    BoxWithConstraints(modifier.aspectRatio(SCENE_WIDTH / SCENE_HEIGHT)) {
        Image(painterResource(R.drawable.moku_join), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(.34f).background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = .6f), Color.Transparent)),
            ),
        )
        Words(stringResource(R.string.moku_join_ask), 158f, 532f)
        Words(stringResource(R.string.moku_join_answer), 622f, 196f)
    }
}

/** Words at the centre of a bubble, as large as the drawing asks for whatever the size of the type. */
@Composable
private fun BoxWithConstraintsScope.Words(text: String, x: Float, y: Float) {
    val size = with(LocalDensity.current) { (maxWidth * .038f).toSp() }
    Box(
        Modifier.offset(maxWidth * ((x - BUBBLE_X) / SCENE_WIDTH), maxHeight * ((y - BUBBLE_Y) / SCENE_HEIGHT))
            .size(maxWidth * (BUBBLE_X * 2 / SCENE_WIDTH), maxHeight * (BUBBLE_Y * 2 / SCENE_HEIGHT)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Color.Black,
            fontSize = size,
            lineHeight = size * 1.12f,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

private const val SCENE_WIDTH = 1080f
private const val SCENE_HEIGHT = 690f
private const val BUBBLE_X = 142f
private const val BUBBLE_Y = 94f

/** A button on ink, where the one of the theme would vanish. */
@Composable
private fun InkPill(text: String, onClick: () -> Unit, filled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.pressable(source).heightIn(min = 48.dp).clip(CircleShape)
            .background(if (filled) Color.White else Color.Transparent)
            .then(if (filled) Modifier else Modifier.border(1.5.dp, Color.White.copy(alpha = .75f), CircleShape))
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (filled) Ink else Color.White)
    }
}

/** The curved line that closes a header in ink. */
@Composable
fun InkEdge(modifier: Modifier = Modifier) {
    val page = colors.background
    val line = moku.lineColor
    val width = moku.line
    Box(
        modifier.fillMaxWidth().height(30.dp).drawBehind {
            val curve = Path().apply {
                moveTo(0f, size.height * .15f)
                cubicTo(size.width * .3f, size.height * 1.15f, size.width * .62f, -size.height * .1f, size.width, size.height * .6f)
            }
            val fill = Path().apply {
                addPath(curve)
                lineTo(size.width, size.height + 1)
                lineTo(0f, size.height + 1)
                close()
            }
            drawPath(fill, page)
            drawPath(curve, line, style = Stroke(width.toPx()))
        },
    )
}
