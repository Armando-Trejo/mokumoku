package app.mokumoku.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mokumoku.data.MokuStore
import app.mokumoku.data.ReadChapter
import app.mokumoku.data.ReadingLog
import app.mokumoku.data.YearInManga
import app.mokumoku.theme.AzeretMono
import app.mokumoku.theme.Cover
import app.mokumoku.theme.EmptyState
import app.mokumoku.theme.MokuChip
import app.mokumoku.theme.MokuGutter
import app.mokumoku.theme.MokuIcons
import app.mokumoku.theme.MokuMark
import app.mokumoku.theme.MokuPage
import app.mokumoku.theme.MokuPill
import app.mokumoku.theme.NightTheme
import app.mokumoku.theme.Spinner
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.Urbanist
import app.mokumoku.theme.halftone
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.request.ImageRequest
import coil3.request.allowHardware
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.storage.getUriCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.time.LocalDate
import java.time.Month
import java.util.Locale
import kotlin.math.roundToInt
import java.time.format.TextStyle as DateTextStyle

/** The year in a single picture, made to be shared. */
class YearScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val log = remember { Injekt.get<ReadingLog>() }
        val diary by remember { Injekt.get<MokuStore>() }.diary.collectAsState()
        var chapters by remember { mutableStateOf<List<ReadChapter>?>(null) }
        var year by rememberSaveable { mutableStateOf(LocalDate.now().year) }
        var summary by remember { mutableStateOf<YearInManga?>(null) }
        var isBusy by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { chapters = log.byWork() }
        LaunchedEffect(year, chapters, diary) { summary = chapters?.let { log.year(year, it, diary) } }
        val picture = rememberGraphicsLayer()

        MokuPage(stringResource(R.string.moku_year_title), navigator::pop) {
            val current = summary
            if (current == null) {
                Spinner(modifier = Modifier.align(Alignment.Center))
                return@MokuPage
            }
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                val years = remember(chapters, diary) { ReadingLog.years(chapters.orEmpty(), diary) }
                if (years.size > 1) {
                    LazyRow(
                        Modifier.padding(vertical = 8.dp),
                        contentPadding = PaddingValues(horizontal = MokuGutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) { items(years) { MokuChip(it.toString(), it == year, { year = it }) } }
                }
                if (current.isEmpty) {
                    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                        EmptyState("年", stringResource(R.string.moku_year_empty_title), stringResource(R.string.moku_year_empty_text))
                    }
                    return@Column
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 12.dp),
                ) { YearPicture(current, picture) }
                MokuPill(
                    stringResource(R.string.moku_year_share),
                    {
                        scope.launch {
                            isBusy = true
                            context.share(picture, current.year)
                            isBusy = false
                        }
                    },
                    Modifier.fillMaxWidth().padding(horizontal = MokuGutter, vertical = 14.dp),
                    icon = MokuIcons.Share,
                    enabled = !isBusy,
                    busy = isBusy,
                )
            }
        }
    }
}

private suspend fun Context.share(picture: GraphicsLayer, year: Int) {
    val bitmap = picture.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        File(cacheDir, "mokumoku-$year.png").apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val uri = file.getUriCompat(this)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}

private const val WIDTH = 1080
private const val HEIGHT = 1920

/** Always drawn at the size it is shared in, whatever the phone and its text size, and shown smaller. */
@Composable
private fun YearPicture(year: YearInManga, picture: GraphicsLayer) {
    val description = stringResource(R.string.moku_year_description, year.year, year.chapters, year.days)
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, Color.White.copy(alpha = .18f), shape)
            .clearAndSetSemantics { contentDescription = description }
            .layout { measurable, constraints ->
                val scale = constraints.maxWidth / WIDTH.toFloat()
                val placeable = measurable.measure(Constraints.fixed(WIDTH, HEIGHT))
                layout(constraints.maxWidth, (HEIGHT * scale).roundToInt()) {
                    placeable.placeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
            NightTheme {
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        picture.record { this@drawWithContent.drawContent() }
                        drawLayer(picture)
                    },
                ) { YearPage(year) }
            }
        }
    }
}

private val ink = Color(0xFF0A0A0A)
private val paper = Color(0xFFFAF9F6)
private val soft = Color(0xFFB9B7B1)

@Composable
private fun YearPage(year: YearInManga) {
    val context = LocalContext.current
    // The tone ends before the small text begins.
    Box(Modifier.fillMaxSize().background(ink)) {
        Box(Modifier.fillMaxWidth().height(330.dp).halftone(ToneFrom.TopEnd, 1.3f, 9.dp, Color.White))
    }
    Column(Modifier.fillMaxSize().padding(26.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Line("MokuMoku", 17, FontWeight.Bold)
            MokuMark(15.dp, color = paper)
        }
        Spacer(Modifier.height(16.dp))
        Line(stringResource(R.string.moku_year_mine), 22, FontWeight.SemiBold)
        Text(
            year.year.toString(),
            style = TextStyle(paper, 106.sp, FontWeight.ExtraBold, fontFamily = Urbanist, lineHeight = 94.sp, letterSpacing = (-5).sp),
            maxLines = 1,
        )
        Spacer(Modifier.height(14.dp))
        if (year.top.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
                year.top.forEachIndexed { index, (work, _) ->
                    val cover = remember(work.coverUrl) {
                        work.coverUrl?.let { ImageRequest.Builder(context).data(it).allowHardware(false).build() }
                    }
                    Cover(cover, work.title, Modifier.width(if (index == 0) 114.dp else 54.dp), if (index == 0) 14.dp else 8.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Line(year.top.first().work.title, 17, FontWeight.Bold)
            Line(stringResource(R.string.moku_year_most_read, year.top.first().chapters), 13, color = soft)
        } else {
            year.favorite?.let {
                Cover(it.work.coverUrl, it.work.title, Modifier.width(114.dp), 14.dp)
                Spacer(Modifier.height(12.dp))
                Line(it.work.title, 17, FontWeight.Bold)
                Line(stringResource(R.string.moku_year_best_rated), 13, color = soft)
            }
        }
        Spacer(Modifier.weight(1f))
        if (year.chapters > 0) Months(year.months)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val stats = if (year.chapters > 0) {
                listOf(
                    year.chapters to R.string.moku_year_chapters,
                    year.days to R.string.moku_year_days,
                    year.bestStreak to R.string.moku_year_streak,
                    if (year.hours > 0) year.hours to R.string.moku_year_hours else year.works to R.string.moku_year_works,
                )
            } else {
                listOf(year.entries to R.string.moku_year_entries)
            }
            stats.forEach { (value, label) ->
                Column(Modifier.weight(1f)) {
                    Line(value.toString(), if (value > 9999) 22 else 29, FontWeight.ExtraBold)
                    BasicText(
                        stringResource(label),
                        style = TextStyle(soft, 12.sp, FontWeight.Medium, fontFamily = Urbanist),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "armando-trejo.github.io/mokumoku",
            style = TextStyle(soft, 10.sp, FontWeight.Medium, fontFamily = AzeretMono),
        )
    }
}

@Composable
private fun Line(text: String, size: Int, weight: FontWeight = FontWeight.Medium, color: Color = paper) = Text(
    text,
    style = TextStyle(color, size.sp, weight, fontFamily = Urbanist, lineHeight = (size * 1.2f).sp),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Months(months: List<Int>) {
    val most = months.max().coerceAtLeast(1)
    val language = Locale.getDefault()
    Row(Modifier.fillMaxWidth().height(92.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        months.forEachIndexed { index, count ->
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height((3 + 68f * count / most).dp).clip(RoundedCornerShape(4.dp))
                        .background(if (count > 0) paper else paper.copy(alpha = .25f)),
                )
                Text(
                    Month.of(index + 1).getDisplayName(DateTextStyle.NARROW_STANDALONE, language),
                    style = TextStyle(soft, 10.sp, FontWeight.Medium, fontFamily = AzeretMono),
                )
            }
        }
    }
}
