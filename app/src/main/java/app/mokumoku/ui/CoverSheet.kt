package app.mokumoku.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.CoverChoice
import app.mokumoku.data.Covers
import app.mokumoku.data.MokuStore
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.WorkRef
import app.mokumoku.data.toWorkRef
import app.mokumoku.source.MangaCover
import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import app.mokumoku.theme.Cover
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuRow
import app.mokumoku.theme.MokuSheet
import app.mokumoku.theme.SectionTitle
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.colors
import app.mokumoku.theme.moku
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

/** What to show as the cover of a favourite: the one its owner chose, or that of the work. [uid] is null for one's own. */
@Composable
fun rememberFavoriteCover(uid: String?, work: WorkRef): Any? {
    val choice = work.customCover ?: return work.coverUrl
    if (CoverChoice.isOfficial(choice)) return choice
    val covers = remember { Injekt.get<Covers>() }
    val arrived by covers.arrived.collectAsState()
    LaunchedEffect(uid, choice) { covers.load(uid, choice) }
    return remember(uid, choice, arrived) { covers.file(uid, choice) } ?: work.coverUrl
}

/**
 * A cover from the phone, from the volumes of the work or from a saved panel. [onSave] gets the image already framed;
 * [onOfficial], when there is one, gets the address of a cover that was left as it came.
 */
@Composable
fun CoverSheet(
    work: WorkRef,
    width: Int,
    onSave: suspend (Bitmap) -> Unit,
    onReset: (() -> Unit)?,
    onDismiss: () -> Unit,
    onOfficial: ((String) -> Unit)? = null,
) {
    val store = remember { Injekt.get<MokuStore>() }
    val panels by store.panels.collectAsState()
    var chosen by remember { mutableStateOf<Any?>(null) }
    val covers by produceState<List<MangaCover>?>(null, work.canonicalId) { value = officialCovers(work) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) chosen = uri
    }
    chosen?.let { source ->
        PhotoCropper(
            source,
            { chosen = null },
            onDismiss,
            CropShape.Cover,
            width,
            onUntouched = (source as? String)?.let { url -> onOfficial?.let { save -> { save(url) } } },
            onSave = onSave,
        )
        return
    }
    MokuSheet(onDismiss, stringResource(R.string.moku_change_cover)) {
        MokuRow(
            stringResource(R.string.moku_photo_phone),
            icon = MokuIcons.Image,
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        )
        if (onReset != null) {
            MokuRow(stringResource(R.string.moku_cover_reset), icon = MokuIcons.Reread, onClick = {
                onReset()
                onDismiss()
            }, trailing = {})
        }
        val official = covers
        // Works that are not in the catalogue have none to offer.
        if (official == null || official.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp)) { SectionTitle(stringResource(R.string.moku_cover_volumes), seal = "表") }
            if (official == null) {
                Box(Modifier.fillMaxWidth().height(COVER_ROW), contentAlignment = Alignment.Center) { Spinner() }
            } else {
                LazyRow(
                    Modifier.padding(vertical = 10.dp).height(COVER_ROW),
                    contentPadding = PaddingValues(horizontal = MokuGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(official, key = { it.url }) { cover ->
                        val label = cover.volume?.let { stringResource(R.string.moku_volume_n, it) }
                        Column(Modifier.width(100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Cover(cover.small, label ?: work.title, Modifier.fillMaxWidth(), 13.dp) { chosen = cover.url }
                            Text(
                                label ?: "—",
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(top = 10.dp)) { SectionTitle(stringResource(R.string.moku_photo_panel), seal = "絵") }
        if (panels.isEmpty()) {
            Text(
                stringResource(R.string.moku_panels_empty),
                Modifier.padding(horizontal = MokuGutter, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        } else {
            // Those of this work go first.
            val sorted = remember(panels, work.canonicalId) { panels.sortedByDescending { it.work.canonicalId == work.canonicalId } }
            LazyRow(
                Modifier.padding(vertical = 10.dp),
                contentPadding = PaddingValues(horizontal = MokuGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(sorted, key = { it.id }) { panel ->
                    val shape = RoundedCornerShape(20.dp)
                    AsyncImage(
                        File(panel.path),
                        stringResource(R.string.moku_panel_of, panel.work.title, panel.chapter),
                        Modifier.size(120.dp).clip(shape).border(moku.line, colors.outlineVariant, shape)
                            .clickable(role = Role.Button) { chosen = File(panel.path) },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}

private suspend fun officialCovers(work: WorkRef): List<MangaCover> = try {
    val native = Injekt.get<SourceManager>().get(MangaDexNative.ID) as? MangaDexNative
    val id = work.url.takeIf { work.source == MangaDexNative.ID }?.substringAfterLast('/')
        ?: work.canonicalId.takeIf { it.startsWith("md-") }?.removePrefix("md-")
        ?: Injekt.get<TitleIndex>().names().byName(work.title)?.mangaDexId
    if (native == null || id == null) emptyList() else native.getCovers(id)
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    emptyList()
}

private val COVER_ROW = 178.dp

/** The same choices for a work of the library, whose cover is a file on this device. */
@Composable
fun LibraryCoverSheet(manga: Manga, onSave: (Uri) -> Unit, onReset: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val work = remember(manga.id) {
        // MangaDex knows it by its own id when the source is another one.
        val known = MokuMemo.from(manga.memo).mangaDexId
        manga.toWorkRef(Injekt.get<CanonicalResolver>().peek(manga))
            .let { if (known != null) it.copy(source = MangaDexNative.ID, url = "/manga/$known") else it }
    }
    CoverSheet(
        work,
        LIBRARY_COVER,
        onSave = { image ->
            val file = File(context.cacheDir, "chosen-cover.jpg")
            withContext(Dispatchers.IO) { file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            onSave(Uri.fromFile(file))
        },
        onReset = onReset,
        onDismiss = onDismiss,
    )
}

private const val LIBRARY_COVER = 640
