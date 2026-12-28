package app.mokumoku.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.mokumoku.data.FeedPost
import app.mokumoku.data.Friend
import app.mokumoku.data.MokuList
import app.mokumoku.data.MokuStore
import app.mokumoku.data.PanelCrop
import app.mokumoku.data.PublicProfile
import app.mokumoku.data.SocialRepository
import app.mokumoku.theme.BrushLine
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.GutterPadding
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuSwitch
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

// region Friends

class FriendsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val store = remember { Injekt.get<MokuStore>() }
        val user by social.user.collectAsState()
        val following by store.following.collectAsState()
        val profile by store.profile.collectAsState()
        val scope = rememberCoroutineScope()
        var query by rememberSaveable { mutableStateOf("") }
        var results by remember { mutableStateOf<List<PublicProfile>?>(null) }
        var isSearching by remember { mutableStateOf(false) }
        val matches = rememberMatches()
        val (alike, others) = remember(matches) { matches.orEmpty().partition { it.inCommon.weight > 0 } }
        val followers by produceState<List<Friend>?>(null, user?.uid) { value = social.followers() }

        fun search() {
            if (query.isBlank() || isSearching) return
            scope.launch {
                isSearching = true
                results = runCatching { social.findPeople(query) }.getOrDefault(emptyList())
                isSearching = false
            }
        }

        var isNaming by remember { mutableStateOf(false) }
        if (isNaming) HandleSheet { isNaming = false }

        MokuPage(stringResource(R.string.moku_friends), navigator::pop) {
            if (user == null) {
                EmptyState(
                    "友",
                    stringResource(R.string.moku_friends_guest_title),
                    stringResource(R.string.moku_friends_guest_text),
                    Modifier.align(Alignment.Center),
                    action = stringResource(R.string.moku_create_account),
                    onAction = { navigator.push(AccountScreen()) },
                )
                return@MokuPage
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item {
                    MokuTextField(
                        query,
                        {
                            query = it
                            results = null
                        },
                        stringResource(R.string.moku_find_people),
                        Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                        icon = MokuIcons.Search,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        trailing = {
                            if (query.isNotBlank()) {
                                MokuIconButton(MokuIcons.Chevron, stringResource(R.string.moku_search), ::search)
                            }
                        },
                    )
                    Row(
                        Modifier.padding(horizontal = MokuGutter, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (profile.handle.isBlank()) {
                                stringResource(R.string.moku_no_handle)
                            } else {
                                stringResource(R.string.moku_your_handle, "@" + profile.handle)
                            },
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        if (profile.handle.isBlank()) {
                            MokuPill(stringResource(R.string.moku_handle_create), { isNaming = true }, filled = false)
                        }
                    }
                }
                if (isSearching) item { Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { Spinner() } }
                results?.let { people ->
                    if (people.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.moku_nobody_found),
                                Modifier.padding(horizontal = MokuGutter, vertical = 18.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    items(people, key = { "r" + it.uid }) { person ->
                        Person(person)
                    }
                }
                if (results == null && (matches == null || alike.isNotEmpty())) {
                    item("alike") {
                        Spacer(Modifier.height(16.dp))
                        SectionTitle(stringResource(R.string.moku_alike), seal = "縁")
                        PeopleRow(alike.takeIf { matches != null }, Modifier.padding(top = 8.dp))
                    }
                }
                if (results == null && others.isNotEmpty()) {
                    item("others") {
                        Spacer(Modifier.height(16.dp))
                        SectionTitle(stringResource(R.string.moku_suggestions), seal = "縁".takeIf { alike.isEmpty() })
                    }
                    items(others.take(6), key = { "s" + it.person.uid }) { Person(it.person) }
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.moku_following), seal = "友")
                }
                if (following.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.moku_following_empty),
                            Modifier.padding(GutterPadding),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                items(following, key = { it.uid }) { friend ->
                    PersonRow(friend.uid, friend.name.ifBlank { stringResource(R.string.moku_reader) }, null, { navigator.push(FriendScreen(friend.uid)) })
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.moku_followers), seal = "人")
                    if (followers?.isEmpty() == true) {
                        Text(
                            stringResource(R.string.moku_followers_empty),
                            Modifier.padding(GutterPadding),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                items(followers.orEmpty(), key = { "f" + it.uid }) { person ->
                    val name = person.name.ifBlank { stringResource(R.string.moku_reader) }
                    PersonRow(person.uid, name, null, { navigator.push(FriendScreen(person.uid)) }) { FollowButton(person.uid, name) }
                }
            }
        }
    }
}

@Composable
private fun Person(person: PublicProfile) {
    val navigator = LocalNavigator.currentOrThrow
    val handle = person.profile.handle.takeIf { it.isNotBlank() }?.let { "@$it" }
    val name = person.profile.name.ifBlank { handle.orEmpty() }
    PersonRow(person.uid, name, handle.takeIf { it != name }, { navigator.push(FriendScreen(person.uid)) }) {
        FollowButton(person.uid, name)
    }
}

class FriendScreen(private val uid: String) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val store = remember { Injekt.get<MokuStore>() }
        val mine by store.diary.collectAsState()
        val user by social.user.collectAsState()
        val open = rememberWorkNavigator()
        val loaded by produceState<Result<PublicProfile?>?>(null) { value = runCatching { social.profileOf(uid) } }
        val person = loaded?.getOrNull()

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            if (person == null) {
                Box(Modifier.fillMaxSize()) {
                    MokuIconButton(
                        MokuIcons.Back,
                        stringResource(R.string.moku_back),
                        navigator::pop,
                        Modifier.statusBarsPadding().padding(10.dp),
                    )
                    if (loaded == null) {
                        Spinner(modifier = Modifier.align(Alignment.Center).size(30.dp))
                    } else {
                        EmptyState(
                            "友",
                            stringResource(R.string.moku_profile_unavailable),
                            stringResource(R.string.moku_offline_text),
                            Modifier.align(Alignment.Center),
                        )
                    }
                }
                return@Surface
            }
            val name = person.profile.name.ifBlank { "@" + person.profile.handle }
            val match = remember(mine, person) { SocialRepository.tasteMatch(mine, person.diary) }
            var posts by remember(person) { mutableStateOf(person.diary.map { FeedPost(uid, name, it, isOpen = false) }) }
            LaunchedEffect(person) { posts = social.postsOf(person, name) }
            val list = rememberLazyListState()
            val isPastHeader = isPastHeader(list)
            StatusBarArt.Effect(!isPastHeader)
            LazyColumn(Modifier.fillMaxSize().grain(), list, contentPadding = PaddingValues(bottom = 40.dp)) {
                item {
                    Box {
                        ProfileHeader(person.profile, name, rememberBanner(uid, person.profile), rememberAvatar(uid, person.profile.avatarAt)) {}
                        MokuIconButton(
                            MokuIcons.Back,
                            stringResource(R.string.moku_back),
                            navigator::pop,
                            Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                            IconStyle.OnImage,
                        )
                    }
                    // On a narrow screen or with large type, the buttons go below the text.
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        val text = with(LocalDensity.current) { 150.sp.toDp() }
                        Column(Modifier.weight(1f).widthIn(min = text)) {
                            if (match != null) Text("$match %", style = MaterialTheme.typography.displaySmall)
                            if (!person.profile.isPrivate) {
                                Text(
                                    stringResource(if (match != null) R.string.moku_taste_match else R.string.moku_taste_unknown),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            person.followers?.takeIf { it > 0 }?.let {
                                Tag(plural(R.string.moku_one_follower, R.string.moku_many_followers, it), Modifier.padding(top = 4.dp))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FollowButton(uid, name)
                            if (user != null && user?.uid != uid) {
                                PersonMenu(name, { social.reportPerson(Friend(uid, name), it) }) {
                                    social.block(Friend(uid, name))
                                    navigator.pop()
                                }
                            }
                        }
                    }
                }
                if (person.profile.isPrivate) {
                    item {
                        EmptyState(
                            "秘",
                            stringResource(R.string.moku_private_profile),
                            stringResource(R.string.moku_private_profile_text),
                        )
                    }
                    return@LazyColumn
                }
                if (!person.profile.genres.isNullOrEmpty()) {
                    item("genres") {
                        GenreTagRow(person.profile.genres.orEmpty(), Modifier.padding(horizontal = MokuGutter).padding(top = 14.dp))
                    }
                }
                if (person.profile.favorites.isNotEmpty()) {
                    item {
                        Column(Modifier.padding(top = 14.dp)) {
                            SectionTitle(stringResource(R.string.moku_favourites), seal = "✦")
                            FavoriteRow(person.profile.favorites, { open(person.profile.favorites[it]) }, null, person.uid)
                        }
                    }
                }
                if (!person.profile.reading.isNullOrEmpty()) {
                    item("reading") {
                        Column(Modifier.padding(top = 14.dp)) {
                            SectionTitle(stringResource(R.string.moku_recent_reads), seal = "読")
                            ReadingRow(person.profile.reading.orEmpty(), open, Modifier.padding(top = 8.dp))
                        }
                    }
                }
                if (person.lists.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(18.dp))
                        SectionTitle(stringResource(R.string.moku_lists), seal = "巻")
                    }
                    items(person.lists, key = { "l" + it.id }) { list -> ListRow(list) { navigator.push(ListScreen(list.id, list)) } }
                }
                item {
                    Spacer(Modifier.height(18.dp))
                    SectionTitle(stringResource(R.string.moku_tab_diary), seal = "記")
                }
                if (person.diary.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.moku_friend_diary_empty),
                            Modifier.padding(GutterPadding),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                items(posts, key = { it.id }) { post ->
                    PostCard(post, onOpen = { navigator.push(PostScreen(post.id, post)) }) { changed ->
                        posts = posts.mapNotNull { if (it.id == post.id) changed else it }
                    }
                    BrushLine(Modifier.padding(horizontal = MokuGutter))
                }
            }
            Box(Modifier.fillMaxSize()) { if (isPastHeader) StatusBarBand() }
        }
    }
}

// endregion

// region Lists

class ListsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val lists by remember { Injekt.get<MokuStore>() }.lists.collectAsState()
        val user by social.user.collectAsState()
        var showPublic by rememberSaveable { mutableStateOf(false) }
        var isCreating by remember { mutableStateOf(false) }
        val public by produceState<List<MokuList>?>(null, showPublic, user) {
            if (showPublic) value = social.publicLists()
        }

        MokuPage(
            stringResource(R.string.moku_lists),
            navigator::pop,
            actions = {
                MokuIconButton(MokuIcons.Plus, stringResource(R.string.moku_new_list), { isCreating = true }, style = IconStyle.Outlined)
                Spacer(Modifier.width(10.dp))
            },
        ) {
            Column {
                if (social.cloud.isAvailable) {
                    Row(Modifier.padding(horizontal = MokuGutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MokuChip(stringResource(R.string.moku_my_lists), !showPublic, { showPublic = false })
                        MokuChip(stringResource(R.string.moku_community), showPublic, { showPublic = true })
                    }
                }
                val shown = if (showPublic) public else lists
                when {
                    showPublic && user == null -> EmptyState(
                        "友",
                        stringResource(R.string.moku_community_guest_title),
                        stringResource(R.string.moku_community_guest_text),
                        action = stringResource(R.string.moku_create_account),
                        onAction = { navigator.push(AccountScreen()) },
                    )
                    shown == null -> Box(Modifier.fillMaxWidth().padding(60.dp), Alignment.Center) { Spinner() }
                    shown.isEmpty() -> EmptyState(
                        "巻",
                        stringResource(if (showPublic) R.string.moku_community_empty else R.string.moku_lists_empty_title),
                        stringResource(R.string.moku_lists_empty_text),
                        action = stringResource(R.string.moku_new_list),
                        onAction = { isCreating = true },
                    )
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                        items(shown, key = { it.id }) { list ->
                            ListRow(list, showOwner = showPublic) { navigator.push(ListScreen(list.id, list.takeIf { showPublic })) }
                        }
                    }
                }
            }
        }
        if (isCreating) {
            ListEditor(null, onDismiss = { isCreating = false }) {
                social.saveList(it)
                navigator.push(ListScreen(it.id))
            }
        }
    }
}

/** [shared] carries somebody else's list; own ones are read from the device. */
class ListScreen(private val listId: String, private val shared: MokuList? = null) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val social = remember { Injekt.get<SocialRepository>() }
        val lists by remember { Injekt.get<MokuStore>() }.lists.collectAsState()
        val user by social.user.collectAsState()
        val own = lists.firstOrNull { it.id == listId }
        val list = own ?: shared
        val open = rememberWorkNavigator()
        val context = LocalContext.current
        var isAdding by remember { mutableStateOf(false) }
        var isEditing by remember { mutableStateOf(false) }
        var isArranging by rememberSaveable { mutableStateOf(false) }
        var askDelete by remember { mutableStateOf(false) }

        if (list == null) {
            LaunchedEffect(Unit) { navigator.pop() }
            return
        }
        MokuPage(
            "",
            navigator::pop,
            actions = {
                if (own != null) {
                    if (own.items.isNotEmpty()) {
                        MokuIconButton(
                            if (isArranging) MokuIcons.Check else MokuIcons.ListIcon,
                            stringResource(if (isArranging) R.string.moku_done else R.string.moku_arrange),
                            { isArranging = !isArranging },
                        )
                    }
                    MokuIconButton(MokuIcons.Edit, stringResource(R.string.moku_edit_list), { isEditing = true })
                    MokuIconButton(MokuIcons.Trash, stringResource(R.string.moku_delete), { askDelete = true })
                } else if (user != null) {
                    PersonMenu(list.ownerName.ifBlank { stringResource(R.string.moku_reader) }, { social.report(list, it) }) {
                        social.block(Friend(list.ownerUid, list.ownerName))
                        navigator.pop()
                    }
                }
            },
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item("head") {
                    Column(Modifier.padding(horizontal = MokuGutter)) {
                        Text(list.title, style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.height(6.dp))
                        Tag(
                            listOfNotNull(
                                list.ownerName.ifBlank { null }.takeIf { own == null },
                                app.mokumoku.theme.plural(R.string.moku_one_work, R.string.moku_many_works, list.items.size),
                                stringResource(if (list.isPublic) R.string.moku_public else R.string.moku_private),
                            ).joinToString("  ·  "),
                        )
                        if (list.description.isNotBlank()) {
                            Text(
                                list.description,
                                Modifier.padding(top = 10.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        if (own != null) {
                            MokuPill(stringResource(R.string.moku_add_work), { isAdding = true }, icon = MokuIcons.Plus, filled = own.items.isEmpty())
                        } else {
                            val done = stringResource(R.string.moku_list_cloned)
                            MokuPill(
                                stringResource(R.string.moku_clone_list),
                                {
                                    val copy = social.cloneList(list)
                                    context.toast(done)
                                    navigator.replace(ListScreen(copy.id))
                                },
                                icon = MokuIcons.Copy,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                itemsIndexed(list.items, key = { _, it -> it.canonicalId }) { index, work ->
                    Row(
                        Modifier.animateItem().fillMaxWidth().clickable(enabled = !isArranging, role = Role.Button) { open(work) }
                            .padding(start = MokuGutter, end = 10.dp, top = 9.dp, bottom = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Tag("%02d".format(index + 1), Modifier.width(24.dp))
                        Cover(work.coverUrl, work.title, Modifier.width(54.dp), 11.dp)
                        Text(
                            work.title,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isArranging && own != null) {
                            fun move(to: Int) = social.saveList(
                                own.copy(items = own.items.toMutableList().apply { add(to, removeAt(index)) }),
                            )
                            MokuIconButton(MokuIcons.Up, stringResource(R.string.moku_move_up), { move(index - 1) }, enabled = index > 0, size = 44.dp)
                            MokuIconButton(
                                MokuIcons.Down,
                                stringResource(R.string.moku_move_down),
                                { move(index + 1) },
                                enabled = index < own.items.lastIndex,
                                size = 44.dp,
                            )
                            MokuIconButton(
                                MokuIcons.Close,
                                stringResource(R.string.moku_remove),
                                { social.saveList(own.copy(items = own.items - work)) },
                                size = 44.dp,
                            )
                        }
                    }
                }
            }
        }
        if (isAdding && own != null) {
            WorkPickerSheet(
                stringResource(R.string.moku_add_work),
                { work ->
                    if (own.items.none { it.canonicalId == work.canonicalId }) social.saveList(own.copy(items = own.items + work))
                    isAdding = false
                },
                { isAdding = false },
            )
        }
        if (isEditing && own != null) ListEditor(own, { isEditing = false }, social::saveList)
        if (askDelete && own != null) {
            MokuDialog(
                stringResource(R.string.moku_delete_list_title),
                stringResource(R.string.moku_delete_list_text),
                stringResource(R.string.moku_delete),
                {
                    askDelete = false
                    social.deleteList(own)
                    if (shared == null) navigator.pop()
                },
                { askDelete = false },
            )
        }
    }
}

@Composable
fun ListEditor(list: MokuList?, onDismiss: () -> Unit, onSave: (MokuList) -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    val user by social.user.collectAsState()
    var title by rememberSaveable { mutableStateOf(list?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(list?.description.orEmpty()) }
    var isPublic by rememberSaveable { mutableStateOf(list?.isPublic ?: false) }
    MokuSheet(onDismiss, stringResource(if (list == null) R.string.moku_new_list else R.string.moku_edit_list)) {
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MokuTextField(title, { title = it }, stringResource(R.string.moku_list_title), maxLength = 80, isLabelled = true)
            MokuTextField(
                description,
                { description = it },
                stringResource(R.string.moku_list_description),
                isLabelled = true,
                singleLine = false,
                minLines = 2,
                maxLength = 500,
            )
        }
        if (user != null) {
            MokuRow(
                stringResource(R.string.moku_list_public),
                summary = stringResource(R.string.moku_list_public_text),
                trailing = { MokuSwitch(isPublic, { isPublic = it }) },
            )
        }
        Spacer(Modifier.height(12.dp))
        MokuPill(
            stringResource(R.string.moku_save),
            {
                onSave((list ?: MokuList(title = "")).copy(title = title.trim(), description = description.trim(), isPublic = isPublic))
                onDismiss()
            },
            Modifier.fillMaxWidth().padding(horizontal = MokuGutter),
            enabled = title.isNotBlank(),
        )
    }
}

// endregion

// region Panels

class PanelsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val panels by remember { Injekt.get<MokuStore>() }.panels.collectAsState()
        var openId by rememberSaveable { mutableStateOf<String?>(null) }
        MokuPage(stringResource(R.string.moku_panels), navigator::pop) {
            if (panels.isEmpty()) {
                EmptyState(
                    "絵",
                    stringResource(R.string.moku_panels_empty_title),
                    stringResource(R.string.moku_panels_empty),
                    Modifier.align(Alignment.Center),
                )
            }
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(MokuGutter, 8.dp, MokuGutter, 40.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(panels, key = { it.id }) { panel ->
                    Column(Modifier.animateItem()) {
                        AsyncImage(
                            File(panel.path),
                            stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter),
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                                .background(colors.surfaceContainerHighest).clickable(role = Role.Button) { openId = panel.id },
                            contentScale = ContentScale.Crop,
                        )
                        Text(
                            panel.work.title,
                            Modifier.padding(top = 7.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Tag(stringResource(R.string.moku_chapter_short, panel.chapter))
                    }
                }
            }
        }
        panels.firstOrNull { it.id == openId }?.let { PanelViewer(it) { openId = null } }
    }

    @Composable
    private fun PanelViewer(panel: PanelCrop, onDismiss: () -> Unit) {
        val social = remember { Injekt.get<SocialRepository>() }
        val user = social.user.collectAsStateFlow().value
        val context = LocalContext.current
        val open = rememberWorkNavigator()
        var askDelete by remember { mutableStateOf(false) }
        var isCropping by remember { mutableStateOf(false) }
        val photoSet = stringResource(R.string.moku_photo_set)
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    MokuIconButton(MokuIcons.Close, stringResource(R.string.moku_close), onDismiss, style = IconStyle.OnImage)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) {
                            onDismiss()
                            open(panel.work)
                        }.padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            panel.work.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Tag(stringResource(R.string.moku_chapter_short, panel.chapter), color = Color.White.copy(alpha = .75f))
                    }
                }
                AsyncImage(
                    File(panel.path),
                    stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter),
                    Modifier.weight(1f).fillMaxWidth(),
                    contentScale = ContentScale.Fit,
                )
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    val style = IconStyle.OnImage
                    // Dressing up a profile takes an account.
                    if (user != null || !social.cloud.isAvailable) {
                        val done = stringResource(R.string.moku_banner_set)
                        MokuIconButton(MokuIcons.Image, stringResource(R.string.moku_use_as_banner), {
                            social.setBanner(panel)
                            context.toast(done)
                        }, Modifier.background(Color.White.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape), style, size = 52.dp)
                        MokuIconButton(
                            MokuIcons.Profile,
                            stringResource(R.string.moku_use_as_photo),
                            { isCropping = true },
                            Modifier.background(Color.White.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape),
                            style,
                            size = 52.dp,
                        )
                    }
                    MokuIconButton(MokuIcons.Share, stringResource(R.string.moku_share), {
                        val uri = FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".provider", File(panel.path))
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                null,
                            ),
                        )
                    }, Modifier.background(Color.White.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape), style, size = 52.dp)
                    MokuIconButton(
                        MokuIcons.Trash,
                        stringResource(R.string.moku_delete),
                        { askDelete = true },
                        Modifier.background(Color.White.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape),
                        style,
                        size = 52.dp,
                    )
                }
            }
            if (isCropping) {
                PhotoCropper(File(panel.path), { isCropping = false }) {
                    isCropping = false
                    context.toast(photoSet)
                }
            }
            if (askDelete) {
                MokuDialog(
                    stringResource(R.string.moku_delete_panel_title),
                    stringResource(R.string.moku_delete_panel_text),
                    stringResource(R.string.moku_delete),
                    {
                        social.deletePanel(panel)
                        onDismiss()
                    },
                    { askDelete = false },
                )
            }
        }
    }
}

// endregion
