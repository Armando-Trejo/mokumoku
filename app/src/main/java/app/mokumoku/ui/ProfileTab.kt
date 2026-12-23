package app.mokumoku.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mokumoku.data.DiaryEntry
import app.mokumoku.data.MokuList
import app.mokumoku.data.MokuProfile
import app.mokumoku.data.MokuStore
import app.mokumoku.data.PanelCrop
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.WorkRef
import app.mokumoku.theme.Cover
import app.mokumoku.theme.IconStyle
import app.mokumoku.theme.MokuCard
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIconButton
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMeta
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.MokuTextField
import app.mokumoku.theme.Seal
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Tag
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.grain
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.TabOptions
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import tachiyomi.domain.history.interactor.GetTotalReadDuration
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.concurrent.TimeUnit

val InkOnly: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

data object PerfilTab : Tab {
    private fun readResolve(): Any = PerfilTab

    private val toTop = Channel<Unit>(Channel.CONFLATED)

    override val options: TabOptions
        @Composable get() =
            TabOptions(3u, stringResource(R.string.moku_tab_profile), rememberVectorPainter(MokuIcons.Profile))

    override suspend fun onReselect(navigator: Navigator) {
        toTop.send(Unit)
    }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val store = remember { Injekt.get<MokuStore>() }
        val social = remember { Injekt.get<SocialRepository>() }
        val profile by store.profile.collectAsState()
        val diary by store.diary.collectAsState()
        val panels by store.panels.collectAsState()
        val lists by store.lists.collectAsState()
        val user by social.user.collectAsState()
        val hours by produceState(0L, profile.chaptersRead) {
            value = TimeUnit.MILLISECONDS.toHours(Injekt.get<GetTotalReadDuration>().await())
        }
        val list = rememberLazyListState()
        val open = rememberWorkNavigator()
        var isEditing by remember { mutableStateOf(false) }
        var favoriteSlot by remember { mutableStateOf<Int?>(null) }
        var isPickingBanner by remember { mutableStateOf(false) }
        var isPickingPhoto by remember { mutableStateOf(false) }
        val isPastHeader = isPastHeader(list)
        StatusBarArt.Effect(!isPastHeader)
        LaunchedEffect(Unit) { toTop.receiveAsFlow().collect { list.animateScrollToItem(0) } }

        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            LazyColumn(Modifier.fillMaxSize().grain(), list, contentPadding = PaddingValues(bottom = 36.dp)) {
                item("header") {
                    ProfileHeader(
                        profile,
                        name = profile.name.ifBlank { user?.name.orEmpty() }.ifBlank { stringResource(R.string.moku_reader) },
                        banner = profile.bannerPath?.let(::File) ?: profile.bannerUrl,
                        photo = profile.avatarPath?.let(::File),
                        onBanner = { isPickingBanner = true },
                        onPhoto = { isPickingPhoto = true },
                    ) {
                        MokuIconButton(MokuIcons.Edit, stringResource(R.string.moku_edit_profile), { isEditing = true }, style = IconStyle.OnImage)
                        MokuIconButton(
                            MokuIcons.Settings,
                            stringResource(R.string.moku_settings),
                            { navigator.push(MokuSettingsScreen()) },
                            style = IconStyle.OnImage,
                        )
                    }
                }
                if (social.cloud.isAvailable && user == null) {
                    item("guest") {
                        MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 12.dp)) {
                            Text(stringResource(R.string.moku_guest_title), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.moku_guest_text),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(14.dp))
                            MokuPill(stringResource(R.string.moku_create_account), { navigator.push(AccountScreen()) })
                        }
                    }
                }
                item("favourites") {
                    Column(Modifier.padding(top = 14.dp)) {
                        SectionTitle(stringResource(R.string.moku_favourites), seal = "✦")
                        FavoriteRow(profile.favorites, onOpen = { favoriteSlot = it }, onAdd = { favoriteSlot = it })
                    }
                }
                item("streak") {
                    Column(Modifier.padding(horizontal = MokuGutter).padding(top = 22.dp)) {
                        StreakCard(profile, rememberReadChapters(profile).orEmpty()) { navigator.push(ChallengesScreen()) }
                    }
                }
                item("stats") { Stats(profile, diary, hours) }
                item("year") {
                    MokuRow(
                        stringResource(R.string.moku_year_title),
                        icon = MokuIcons.Image,
                        summary = stringResource(R.string.moku_year_summary),
                        onClick = { navigator.push(YearScreen()) },
                    )
                    MokuRow(
                        stringResource(R.string.moku_history),
                        icon = MokuIcons.Clock,
                        summary = stringResource(R.string.moku_history_summary),
                        onClick = { navigator.push(HistoryScreen()) },
                    )
                    if (user != null) {
                        MokuRow(
                            stringResource(R.string.moku_visible),
                            icon = MokuIcons.Globe,
                            summary = stringResource(R.string.moku_visible_summary),
                            onClick = { navigator.push(VisibilityScreen()) },
                        )
                    }
                }
                item("panels") { PanelRail(panels) { navigator.push(PanelsScreen()) } }
                item("lists") {
                    Column(Modifier.padding(top = 24.dp)) {
                        SectionTitle(
                            stringResource(R.string.moku_lists),
                            seal = "巻",
                            action = stringResource(R.string.moku_see_all),
                            onAction = { navigator.push(ListsScreen()) },
                        )
                        if (lists.isEmpty()) {
                            MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter), { navigator.push(ListsScreen()) }) {
                                Text(stringResource(R.string.moku_lists_empty_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.moku_lists_empty_text),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        lists.take(3).forEach { ListRow(it) { navigator.push(ListScreen(it.id)) } }
                    }
                }
                if (social.cloud.isAvailable) {
                    item("friends") {
                        Column(Modifier.padding(top = 18.dp)) {
                            MokuRow(
                                stringResource(R.string.moku_community_title),
                                icon = MokuIcons.Comment,
                                summary = stringResource(R.string.moku_friends_summary),
                                onClick = { navigator.push(CommunityScreen()) },
                            )
                            MokuRow(
                                stringResource(R.string.moku_groups),
                                icon = MokuIcons.Book,
                                summary = stringResource(R.string.moku_groups_summary),
                                onClick = { navigator.push(GroupsScreen()) },
                            )
                            MokuRow(
                                stringResource(R.string.moku_friends),
                                icon = MokuIcons.People,
                                summary = stringResource(R.string.moku_friends_find),
                                onClick = { navigator.push(FriendsScreen()) },
                            )
                        }
                    }
                }
            }
        }

        if (isPastHeader) StatusBarBand()
        if (isEditing) EditProfileSheet(profile, { isPickingPhoto = true }, { isPickingBanner = true }) { isEditing = false }
        favoriteSlot?.let { slot ->
            val current = profile.favorites.getOrNull(slot)
            FavoriteSheet(
                current,
                onOpen = { current?.let(open) },
                onPick = { work ->
                    social.saveProfile { old ->
                        val favorites = old.favorites.filterNot { it.canonicalId == work.canonicalId }.toMutableList()
                        if (slot < favorites.size && current != null) favorites[slot] = work else favorites.add(work)
                        old.copy(favorites = favorites.take(4))
                    }
                },
                onRemove = {
                    social.saveProfile { old ->
                        old.copy(favorites = old.favorites.filterNot { it.canonicalId == current?.canonicalId })
                    }
                },
                onDismiss = { favoriteSlot = null },
            )
        }
        if (isPickingPhoto) PhotoSheet { isPickingPhoto = false }
        if (isPickingBanner) BannerSheet(panels, profile.bannerPath) { isPickingBanner = false }
    }
}

/** The wavy edge of the header hands over to the solid band before it reaches the clock. */
@Composable
fun isPastHeader(list: LazyListState): Boolean {
    val clock = WindowInsets.statusBars.getTop(LocalDensity.current)
    val isPast by remember(clock, list) {
        derivedStateOf {
            val header = list.layoutInfo.visibleItemsInfo.firstOrNull()
            list.firstVisibleItemIndex > 0 ||
                (header != null && header.index == 0 && header.offset + header.size < clock * 5 / 2)
        }
    }
    return isPast
}

/** Panel in ink, closed by a curved line. */
@Composable
fun ProfileHeader(
    profile: MokuProfile,
    name: String,
    banner: Any?,
    photo: File? = null,
    onBanner: (() -> Unit)? = null,
    onPhoto: (() -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    val page = colors.background
    val line = moku.lineColor
    val width = moku.line
    Box(Modifier.fillMaxWidth().height(if (banner != null) 330.dp else 270.dp)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF161616)).then(
                if (onBanner != null) {
                    val label = stringResource(R.string.moku_change_banner)
                    Modifier.clickable(role = Role.Button, onClick = onBanner).semantics { contentDescription = label }
                } else {
                    Modifier
                },
            ),
        ) {
            if (banner != null) {
                AsyncImage(banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = InkOnly)
            } else {
                // An open brush circle, cut by the edge, until there is a panel of your own.
                Canvas(Modifier.fillMaxSize().halftone(ToneFrom.TopEnd, 1.4f, 10.dp, Color.White)) {
                    val radius = size.height * .52f
                    val center = Offset(size.width * .8f, size.height * .4f)
                    listOf(0f to 9f, 7f to 3.5f, 13f to 1.5f).forEachIndexed { index, (gap, stroke) ->
                        val r = radius - gap.dp.toPx()
                        drawArc(
                            Color.White.copy(alpha = .3f - index * .07f),
                            128f + index * 9,
                            318f - index * 26,
                            false,
                            Offset(center.x - r, center.y - r),
                            Size(r * 2, r * 2),
                            style = Stroke(stroke.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = .5f),
                        .35f to Color.Transparent,
                        .55f to Color.Black.copy(alpha = .25f),
                        1f to Color.Black.copy(alpha = .85f),
                    ),
                ),
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 10.dp, top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { actions() }
        Column(Modifier.align(Alignment.BottomStart).padding(start = MokuGutter, end = MokuGutter, bottom = 50.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderAvatar(photo, onPhoto)
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.handle.isNotBlank()) {
                        Text("@${profile.handle}", style = MokuMeta, color = Color.White.copy(alpha = .8f), maxLines = 1)
                    }
                }
            }
            if (profile.bio.isNotBlank()) {
                Text(
                    profile.bio,
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = .88f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(30.dp).drawBehind {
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
}

@Composable
fun FavoriteRow(favorites: List<WorkRef>, onOpen: (Int) -> Unit, onAdd: ((Int) -> Unit)?, uid: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(4) { index ->
            val work = favorites.getOrNull(index)
            when {
                work != null -> Box(Modifier.weight(1f)) {
                    Cover(rememberFavoriteCover(uid, work), work.title, Modifier.fillMaxWidth(), 13.dp) { onOpen(index) }
                    // Says that it can be changed.
                    if (onAdd != null) {
                        Icon(
                            MokuIcons.Edit,
                            null,
                            Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp)
                                .background(Color.Black.copy(alpha = .78f), CircleShape).padding(6.dp),
                            Color.White,
                        )
                    }
                }
                onAdd != null -> {
                    val label = stringResource(R.string.moku_add_favourite)
                    val shape = RoundedCornerShape(13.dp)
                    Box(
                        Modifier.weight(1f).aspectRatio(2f / 3f).clip(shape).border(moku.line, colors.outlineVariant, shape)
                            .clickable(role = Role.Button) { onAdd(index) }.semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) { Icon(MokuIcons.Plus, null, Modifier.size(20.dp), colors.onSurfaceVariant) }
                }
                else -> Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stats(profile: MokuProfile, diary: List<DiaryEntry>, hours: Long) {
    val rated = diary.filter { it.rating > 0 }
    val stats = buildList {
        add(profile.chaptersRead.toString() to R.string.moku_stat_chapters)
        add(diary.size.toString() to R.string.moku_stat_entries)
        add((if (hours > 0) "$hours h" else "0 h") to R.string.moku_stat_time)
        add((if (rated.isEmpty()) "—" else "%.1f".format(rated.map { it.rating }.average())) to R.string.moku_stat_average)
        add(profile.bestStreak.toString() to R.string.moku_stat_best)
    }
    Column(Modifier.padding(top = 22.dp)) {
        SectionTitle(stringResource(R.string.moku_stats), seal = "数")
        Column(
            Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            stats.chunked(3).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (value, label) ->
                        val shape = RoundedCornerShape(26.dp)
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(shape).background(colors.surfaceContainerLow)
                                .border(moku.line, colors.outlineVariant, shape).padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Text(value, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelRail(panels: List<PanelCrop>, onOpen: () -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionTitle(
            stringResource(R.string.moku_panels),
            seal = "絵",
            action = if (panels.isEmpty()) null else stringResource(R.string.moku_see_all),
            onAction = onOpen,
        )
        if (panels.isEmpty()) {
            MokuCard(Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(MokuIcons.Crop, null, Modifier.size(24.dp))
                    Text(
                        stringResource(R.string.moku_panels_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyRow(
                Modifier.padding(top = 8.dp),
                contentPadding = PaddingValues(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(panels.take(12), key = { it.id }) { panel ->
                    val label = stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter)
                    AsyncImage(
                        File(panel.path),
                        label,
                        Modifier.size(150.dp).clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHighest)
                            .clickable(role = Role.Button, onClick = onOpen),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileSheet(profile: MokuProfile, onPhoto: () -> Unit, onBanner: () -> Unit, onDismiss: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var handle by rememberSaveable { mutableStateOf(profile.handle) }
    var bio by rememberSaveable { mutableStateOf(profile.bio) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun save() {
        if (handle != profile.handle && handle.isNotBlank()) {
            problem = if (handle.length < 3) {
                R.string.moku_handle_short
            } else {
                when (social.claimHandle(handle)) {
                    SocialRepository.HandleResult.Saved -> null
                    SocialRepository.HandleResult.Taken -> R.string.moku_handle_taken
                    SocialRepository.HandleResult.Offline -> R.string.moku_handle_offline
                }
            }
            if (problem != null) return
        }
        social.saveProfile { it.copy(name = name.trim(), handle = handle, bio = bio.trim()) }
        if (handle != profile.handle) social.releaseHandle(profile.handle)
        onDismiss()
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_edit_profile)) {
        Column(Modifier.padding(horizontal = MokuGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MokuTextField(name, { name = it }, stringResource(R.string.moku_name), maxLength = 40, isLabelled = true)
            if (social.cloud.isAvailable) {
                MokuTextField(
                    handle,
                    { value ->
                        problem = null
                        handle = value.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }
                    },
                    stringResource(R.string.moku_handle),
                    maxLength = 24,
                    isLabelled = true,
                    isWrong = problem != null,
                )
                Text(
                    stringResource(problem ?: R.string.moku_handle_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) colors.error else colors.onSurfaceVariant,
                )
            }
            MokuTextField(bio, { bio = it }, stringResource(R.string.moku_bio), singleLine = false, minLines = 2, maxLength = 280, isLabelled = true)
            MokuPill(stringResource(R.string.moku_change_photo), onPhoto, Modifier.fillMaxWidth(), filled = false)
            MokuPill(stringResource(R.string.moku_change_banner), onBanner, Modifier.fillMaxWidth(), filled = false)
            MokuPill(
                stringResource(R.string.moku_save),
                {
                    scope.launch {
                        isSaving = true
                        save()
                        isSaving = false
                    }
                },
                Modifier.fillMaxWidth(),
                busy = isSaving,
                enabled = !isSaving,
            )
        }
    }
}

/** Pixels across: sharp in the profile, and light enough for the free plan. */
private const val FAVORITE_COVER = 360

@Composable
private fun FavoriteSheet(
    current: WorkRef?,
    onOpen: () -> Unit,
    onPick: (WorkRef) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var isPicking by remember { mutableStateOf(current == null) }
    var isChangingCover by remember { mutableStateOf(false) }
    if (isChangingCover && current != null) {
        val social = remember { Injekt.get<SocialRepository>() }
        CoverSheet(
            current,
            FAVORITE_COVER,
            onSave = { social.setFavoriteCover(current.canonicalId, it) },
            onReset = { social.setFavoriteCover(current.canonicalId, null) }.takeIf { current.customCover != null },
            onDismiss = onDismiss,
            onOfficial = { social.setFavoriteCover(current.canonicalId, it) },
        )
    } else if (isPicking) {
        WorkPickerSheet(
            stringResource(R.string.moku_add_favourite),
            {
                onPick(it)
                onDismiss()
            },
            onDismiss,
        )
    } else {
        MokuSheet(onDismiss, current?.title) {
            MokuRow(stringResource(R.string.moku_open_work), icon = MokuIcons.Book, onClick = {
                onOpen()
                onDismiss()
            })
            MokuRow(stringResource(R.string.moku_change_cover), icon = MokuIcons.Image, onClick = { isChangingCover = true })
            MokuRow(stringResource(R.string.moku_change_favourite), icon = MokuIcons.Swap, onClick = { isPicking = true })
            MokuRow(stringResource(R.string.moku_remove), icon = MokuIcons.Trash, onClick = {
                onRemove()
                onDismiss()
            })
        }
    }
}

@Composable
private fun BannerSheet(panels: List<PanelCrop>, current: String?, onDismiss: () -> Unit) {
    val social = remember { Injekt.get<SocialRepository>() }
    MokuSheet(onDismiss, stringResource(R.string.moku_change_banner)) {
        if (panels.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Seal("絵", size = 54.dp)
                Text(
                    stringResource(R.string.moku_banner_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        } else {
            Text(
                stringResource(R.string.moku_banner_hint),
                Modifier.padding(horizontal = MokuGutter),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            LazyRow(
                Modifier.padding(vertical = 16.dp),
                contentPadding = PaddingValues(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(panels, key = { it.id }) { panel ->
                    val shape = RoundedCornerShape(18.dp)
                    AsyncImage(
                        File(panel.path),
                        stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter),
                        Modifier.size(170.dp, 120.dp).clip(shape)
                            .border(if (panel.path == current) 3.dp else 1.dp, if (panel.path == current) colors.onBackground else colors.outlineVariant, shape)
                            .clickable(role = Role.Button) {
                                social.setBanner(panel)
                                onDismiss()
                            },
                        contentScale = ContentScale.Crop,
                        colorFilter = InkOnly,
                    )
                }
            }
            if (current != null) {
                MokuPill(
                    stringResource(R.string.moku_remove_banner),
                    {
                        social.setBanner(null)
                        onDismiss()
                    },
                    Modifier.fillMaxWidth().padding(horizontal = MokuGutter),
                    filled = false,
                )
            }
        }
    }
}

@Composable
fun ListRow(list: MokuList, showOwner: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MokuGutter, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.size(104.dp, 66.dp), horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
            if (list.items.isEmpty()) Seal("巻", size = 44.dp)
            list.items.take(3).forEach { Cover(it.coverUrl, it.title, Modifier.height(66.dp), 9.dp) }
        }
        Column(Modifier.weight(1f)) {
            Text(list.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val count = app.mokumoku.theme.plural(R.string.moku_one_work, R.string.moku_many_works, list.items.size)
            val extra = when {
                showOwner -> list.ownerName.ifBlank { null }
                list.isPublic -> stringResource(R.string.moku_public)
                else -> stringResource(R.string.moku_private)
            }
            Tag(listOfNotNull(count, extra).joinToString("  ·  "))
        }
        Icon(MokuIcons.Chevron, null, Modifier.size(18.dp), colors.onSurfaceVariant)
    }
}
