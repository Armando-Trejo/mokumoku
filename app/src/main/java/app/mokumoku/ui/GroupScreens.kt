package app.mokumoku.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.GroupMember
import app.mokumoku.data.Groups
import app.mokumoku.data.MokuStore
import app.mokumoku.data.ReadingGroup
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.data.chapterLabel
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuDialog
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.ReadingProgress
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.Tag
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.colors
import app.mokumoku.theme.plural
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The groups this person reads with. */
class GroupsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val groups = remember { Injekt.get<Groups>() }
        val user by remember { Injekt.get<SocialRepository>() }.user.collectAsState()
        val all by groups.all.collectAsState()
        var isLoading by remember { mutableStateOf(true) }
        var isPicking by rememberSaveable { mutableStateOf(false) }
        var isEntering by rememberSaveable { mutableStateOf(false) }
        var chosen by rememberSaveable { mutableStateOf<WorkRef?>(null) }
        LaunchedEffect(user?.uid) {
            groups.refresh()
            isLoading = false
        }

        MokuPage(stringResource(R.string.moku_groups), navigator::pop) {
            when {
                user == null -> GroupsForGuests(Modifier.align(Alignment.Center))
                all.isEmpty() && isLoading -> Spinner(modifier = Modifier.align(Alignment.Center))
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    if (all.isEmpty()) {
                        item {
                            EmptyState(
                                "輪",
                                stringResource(R.string.moku_groups_empty_title),
                                stringResource(R.string.moku_groups_empty_text),
                                action = stringResource(R.string.moku_group_new),
                                onAction = { isPicking = true },
                            )
                        }
                    }
                    items(all, key = { it.id }) { group ->
                        GroupCard(group, groups.mine(group), Modifier.animateItem()) { navigator.push(GroupScreen(group.id)) }
                    }
                    item {
                        Column(Modifier.padding(top = 10.dp)) {
                            if (all.isNotEmpty()) {
                                MokuRow(stringResource(R.string.moku_group_new), icon = MokuIcons.Plus, onClick = { isPicking = true })
                            }
                            MokuRow(
                                stringResource(R.string.moku_group_have_invite),
                                icon = MokuIcons.Copy,
                                summary = stringResource(R.string.moku_group_have_invite_summary),
                                onClick = { isEntering = true },
                            )
                        }
                    }
                }
            }
        }
        if (isPicking) {
            WorkPickerSheet(stringResource(R.string.moku_group_pick_work), {
                chosen = it
                isPicking = false
            }) { isPicking = false }
        }
        chosen?.let { work ->
            NewGroupSheet(work, { chosen = null }) {
                chosen = null
                navigator.push(GroupScreen(it.id, isNew = true))
            }
        }
        if (isEntering) {
            InvitationSheet({ isEntering = false }) {
                isEntering = false
                navigator.push(GroupScreen(it))
            }
        }
    }
}

@Composable
private fun GroupsForGuests(modifier: Modifier) {
    val navigator = LocalNavigator.currentOrThrow
    EmptyState(
        "輪",
        stringResource(R.string.moku_groups_empty_title),
        stringResource(R.string.moku_groups_guest_text),
        modifier,
        action = stringResource(R.string.moku_create_account),
        onAction = { navigator.push(AccountScreen()) },
    )
}

@Composable
private fun GroupCard(group: ReadingGroup, mine: GroupMember, modifier: Modifier, onClick: () -> Unit) {
    MokuCard(modifier.padding(horizontal = MokuGutter, vertical = 6.dp), onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(group.work.coverUrl, group.work.title, Modifier.width(56.dp), 10.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(group.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (group.name != group.work.title) {
                    Text(group.work.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Tag(
                    plural(R.string.moku_group_one_person, R.string.moku_group_people, group.members.size) + " · " +
                        placeLabel(mine),
                )
            }
        }
    }
}

@Composable
private fun placeLabel(member: GroupMember) =
    if (member.chapter < 0) stringResource(R.string.moku_group_not_started) else stringResource(R.string.moku_chapter_short, chapterLabel(member.chapter))

/** Names the group and creates it. */
@Composable
fun NewGroupSheet(work: WorkRef, onDismiss: () -> Unit, onCreated: (ReadingGroup) -> Unit) {
    val groups = remember { Injekt.get<Groups>() }
    val navigator = LocalNavigator.currentOrThrow
    val user by remember { Injekt.get<SocialRepository>() }.user.collectAsState()
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }
    MokuSheet(onDismiss, stringResource(R.string.moku_group_new)) {
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                stringResource(if (user == null) R.string.moku_groups_guest_text else R.string.moku_group_new_text, work.title),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (user == null) {
                MokuPill(stringResource(R.string.moku_create_account), {
                    onDismiss()
                    navigator.push(AccountScreen())
                }, Modifier.fillMaxWidth())
                return@Column
            }
            MokuTextField(name, { name = it }, stringResource(R.string.moku_group_name), maxLength = 60, isLabelled = true)
            if (hasFailed) Text(stringResource(R.string.moku_group_failed), style = MaterialTheme.typography.bodyMedium)
            MokuPill(
                stringResource(R.string.moku_group_create),
                {
                    scope.launch {
                        isBusy = true
                        val created = groups.create(work, name)
                        isBusy = false
                        hasFailed = created == null
                        created?.let(onCreated)
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = !isBusy,
                busy = isBusy,
            )
        }
    }
}

@Composable
private fun InvitationSheet(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val code = Groups.codeIn(text)
    MokuSheet(onDismiss, stringResource(R.string.moku_group_have_invite)) {
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            MokuTextField(
                text,
                { text = it },
                stringResource(R.string.moku_group_paste),
                maxLength = 400,
                isWrong = text.isNotBlank() && code == null,
            )
            MokuPill(
                stringResource(R.string.moku_group_open_invite),
                { code?.let(onOpen) },
                Modifier.fillMaxWidth(),
                enabled = code != null,
            )
        }
    }
}

/** A group, or its invitation for who is not in it yet. */
class GroupScreen(private val id: String, private val isNew: Boolean = false) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val groups = remember { Injekt.get<Groups>() }
        val user by remember { Injekt.get<SocialRepository>() }.user.collectAsState()
        val all by groups.all.collectAsState()
        val group = all.firstOrNull { it.id == id }
        var invitation by remember { mutableStateOf<Groups.Invitation?>(null) }
        var attempt by remember { mutableStateOf(0) }
        // Once inside, leaving it closes the screen instead of offering the invitation again.
        var wasMember by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(user?.uid, attempt) {
            if (user == null) return@LaunchedEffect
            if (group != null) {
                groups.refresh(isForced = !isNew)
            } else {
                invitation = null
                val found = groups.look(id)
                if (found is Groups.Invitation.Found && found.isMember) groups.refresh(isForced = true)
                invitation = found
            }
        }
        LaunchedEffect(group == null) {
            if (group != null) {
                wasMember = true
            } else if (wasMember) {
                navigator.pop()
            }
        }

        if (group != null) {
            Inside(group)
            return
        }
        MokuPage(stringResource(R.string.moku_group_invitation), navigator::pop) {
            val center = Modifier.align(Alignment.Center)
            if (user == null) {
                GroupsForGuests(center)
                return@MokuPage
            }
            when (val found = invitation) {
                null -> Spinner(modifier = center)
                is Groups.Invitation.Found -> Invited(found.group, center)
                Groups.Invitation.Gone -> EmptyState(
                    "輪",
                    stringResource(R.string.moku_group_gone_title),
                    stringResource(R.string.moku_group_gone_text),
                    center,
                )
                Groups.Invitation.Offline -> EmptyState(
                    "輪",
                    stringResource(R.string.moku_offline_title),
                    stringResource(R.string.moku_group_failed),
                    center,
                    action = stringResource(R.string.moku_try_again),
                    onAction = { attempt++ },
                )
            }
        }
    }

    @Composable
    private fun Invited(group: ReadingGroup, modifier: Modifier) {
        val groups = remember { Injekt.get<Groups>() }
        val scope = rememberCoroutineScope()
        var isBusy by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf<Int?>(null) }
        Column(
            modifier.fillMaxWidth().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Cover(group.work.coverUrl, group.work.title, Modifier.width(150.dp))
            Spacer(Modifier.height(4.dp))
            Text(group.name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(
                    R.string.moku_group_invited_by,
                    group.members[group.ownerUid]?.name.orEmpty().ifBlank { stringResource(R.string.moku_reader) },
                    group.work.title,
                ),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Tag(plural(R.string.moku_group_one_person, R.string.moku_group_people, group.members.size))
            Text(
                stringResource(R.string.moku_group_shares),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
            MokuPill(
                stringResource(R.string.moku_group_join),
                {
                    scope.launch {
                        isBusy = true
                        problem = when (groups.join(group)) {
                            Groups.Joined.Yes -> null
                            Groups.Joined.Refused -> R.string.moku_group_refused
                            Groups.Joined.Offline -> R.string.moku_group_failed
                        }
                        isBusy = false
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = !isBusy,
                busy = isBusy,
            )
        }
    }

    @Composable
    private fun Inside(group: ReadingGroup) {
        val navigator = LocalNavigator.currentOrThrow
        val groups = remember { Injekt.get<Groups>() }
        val openWork = rememberWorkNavigator()
        val mine = groups.mine(group)
        val chapters by produceState<List<Double>?>(null, group.talk.keys, mine.chapter) { value = groups.chapters(group) }
        var isInviting by rememberSaveable { mutableStateOf(isNew) }
        var showMenu by remember { mutableStateOf(false) }
        var isRenaming by rememberSaveable { mutableStateOf(false) }
        var isLeaving by remember { mutableStateOf(false) }
        var showAll by rememberSaveable { mutableStateOf(false) }
        var person by remember { mutableStateOf<String?>(null) }
        val people = remember(group.members) { group.members.entries.sortedByDescending { it.value.chapter } }
        val last = maxOf(chapters?.lastOrNull() ?: 0.0, people.firstOrNull()?.value?.chapter ?: 0.0)

        MokuPage(group.name, navigator::pop, actions = {
            MokuIconButton(MokuIcons.More, stringResource(R.string.moku_more), { showMenu = true })
        }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item("work") {
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { openWork(group.work) }
                            .padding(horizontal = MokuGutter, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(group.work.coverUrl, group.work.title, Modifier.width(76.dp), 12.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(group.work.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Tag(placeLabel(mine))
                            MokuPill(stringResource(R.string.moku_open_work), { openWork(group.work) }, icon = MokuIcons.Book)
                        }
                    }
                }
                item("people") {
                    SectionTitle(
                        stringResource(R.string.moku_group_who),
                        Modifier.padding(top = 10.dp),
                        seal = "輪",
                        action = stringResource(R.string.moku_group_invite),
                        onAction = { isInviting = true },
                    )
                }
                items(people, key = { it.key }) { (uid, member) ->
                    MemberRow(uid, member, last, isMe = uid == groups.me, Modifier.animateItem()) { person = uid }
                }
                item("talk") {
                    SectionTitle(stringResource(R.string.moku_group_talk), Modifier.padding(top = 20.dp), seal = "話")
                    Text(
                        stringResource(R.string.moku_group_talk_text),
                        Modifier.padding(horizontal = MokuGutter).padding(bottom = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                val known = chapters.orEmpty()
                val some = if (showAll) known else Groups.highlighted(group, known, mine.chapter)
                items(some, key = { "c$it" }) { chapter ->
                    val label = chapterLabel(chapter)
                    val isOpen = chapter <= mine.chapter
                    MokuRow(
                        stringResource(R.string.moku_chapter_short, label),
                        Modifier.animateItem(),
                        icon = if (isOpen) MokuIcons.Comment else MokuIcons.Lock,
                        summary = when {
                            label in group.talk && isOpen -> stringResource(R.string.moku_group_last_talk, relativeTime(group.talk.getValue(label)).replaceFirstChar(Char::lowercase))
                            label in group.talk -> stringResource(R.string.moku_group_waiting_talk)
                            isOpen -> stringResource(R.string.moku_group_no_talk)
                            else -> stringResource(R.string.moku_group_closed)
                        },
                        onClick = { navigator.push(GroupChapterScreen(group.id, chapter)) },
                    )
                }
                if (some.size < known.size) {
                    item("all") {
                        TextAction(stringResource(R.string.moku_group_all_chapters), { showAll = true }, Modifier.padding(horizontal = 12.dp))
                    }
                }
            }
        }
        if (isInviting) InviteSheet(group) { isInviting = false }
        if (showMenu) {
            MokuSheet({ showMenu = false }, group.name) {
                if (groups.isOwner(group)) {
                    MokuRow(stringResource(R.string.moku_group_rename), icon = MokuIcons.Edit, onClick = {
                        showMenu = false
                        isRenaming = true
                    })
                }
                MokuRow(
                    stringResource(if (groups.isOwner(group)) R.string.moku_group_close else R.string.moku_group_leave),
                    icon = MokuIcons.Close,
                    onClick = {
                        showMenu = false
                        isLeaving = true
                    },
                )
            }
        }
        if (isRenaming) {
            var name by rememberSaveable { mutableStateOf(group.name) }
            MokuSheet({ isRenaming = false }, stringResource(R.string.moku_group_rename)) {
                Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    MokuTextField(name, { name = it }, stringResource(R.string.moku_group_name), maxLength = 60)
                    MokuPill(stringResource(R.string.moku_save), {
                        groups.rename(group, name)
                        isRenaming = false
                    }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
                }
            }
        }
        if (isLeaving) {
            val isOwner = groups.isOwner(group)
            MokuDialog(
                stringResource(if (isOwner) R.string.moku_group_close else R.string.moku_group_leave),
                stringResource(if (isOwner) R.string.moku_group_close_text else R.string.moku_group_leave_text),
                stringResource(if (isOwner) R.string.moku_group_close else R.string.moku_group_leave),
                {
                    isLeaving = false
                    groups.leave(group)
                },
                { isLeaving = false },
            )
        }
        person?.let { uid ->
            val name = group.members[uid]?.name.orEmpty().ifBlank { stringResource(R.string.moku_reader) }
            when {
                uid == groups.me -> person = null
                !groups.isOwner(group) -> {
                    person = null
                    navigator.push(FriendScreen(uid))
                }
                else -> MokuSheet({ person = null }, name) {
                    MokuRow(stringResource(R.string.moku_group_see_profile), icon = MokuIcons.People, onClick = {
                        person = null
                        navigator.push(FriendScreen(uid))
                    })
                    MokuRow(
                        stringResource(R.string.moku_group_remove),
                        icon = MokuIcons.Close,
                        summary = stringResource(R.string.moku_group_remove_text),
                        onClick = {
                            person = null
                            groups.remove(group, uid)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberRow(uid: String, member: GroupMember, last: Double, isMe: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = member.name.ifBlank { stringResource(R.string.moku_reader) }
    Row(
        modifier.fillMaxWidth().then(if (isMe) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = MokuGutter, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(uid, name, size = 42.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isMe) stringResource(R.string.moku_group_you, name) else name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Tag(placeLabel(member))
            }
            ReadingProgress(if (last > 0) (member.chapter / last).toFloat() else 0f)
        }
    }
}

@Composable
private fun InviteSheet(group: ReadingGroup, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val groups = remember { Injekt.get<Groups>() }
    val following by remember { Injekt.get<MokuStore>() }.following.collectAsState()
    var invited by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val message = stringResource(R.string.moku_group_share_text, group.work.title, Groups.link(group))
    MokuSheet(onDismiss, stringResource(R.string.moku_group_invite)) {
        Column {
            Text(
                stringResource(R.string.moku_group_invite_text, Groups.MAX_MEMBERS),
                Modifier.padding(horizontal = MokuGutter).padding(bottom = 14.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            MokuPill(
                stringResource(R.string.moku_group_share_link),
                {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
                    context.startActivity(Intent.createChooser(send, null))
                },
                Modifier.fillMaxWidth().padding(horizontal = MokuGutter),
                icon = MokuIcons.Share,
            )
            val others = following.filter { it.uid !in group.members }
            if (others.isNotEmpty()) SectionTitle(stringResource(R.string.moku_following), Modifier.padding(top = 18.dp), seal = "友")
            others.take(30).forEach { friend ->
                PersonRow(friend.uid, friend.name.ifBlank { stringResource(R.string.moku_reader) }, null, null) {
                    val isDone = friend.uid in invited
                    MokuPill(
                        stringResource(if (isDone) R.string.moku_group_invited else R.string.moku_group_invite),
                        {
                            groups.invite(group, friend)
                            invited = invited + friend.uid
                        },
                        filled = !isDone,
                        enabled = !isDone,
                    )
                }
            }
        }
    }
}

/** What the group says about a chapter. Closed until this person gets there. */
class GroupChapterScreen(private val groupId: String, private val chapter: Double) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val groups = remember { Injekt.get<Groups>() }
        val all by groups.all.collectAsState()
        val group = all.firstOrNull { it.id == groupId }
        LaunchedEffect(group == null) { if (group == null) navigator.pop() }
        MokuPage(stringResource(R.string.moku_chapter_short, chapterLabel(chapter)), navigator::pop) {
            if (group == null) return@MokuPage
            Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
                if (groups.mine(group).chapter >= chapter) {
                    Conversation(group.work, SocialRepository.GROUP + group.id, chapterLabel(chapter))
                } else {
                    EmptyState(
                        "封",
                        stringResource(R.string.moku_locked_title),
                        stringResource(R.string.moku_group_locked_text),
                        Modifier.align(Alignment.Center),
                        action = stringResource(R.string.moku_already_read),
                        onAction = { groups.advance(group, chapter) },
                    )
                }
            }
        }
    }
}
