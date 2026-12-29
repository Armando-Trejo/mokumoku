package app.mokumoku.core

import androidx.annotation.StringRes
import app.mokumoku.source.WorkFormat
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.setAppCompatDelegateThemeMode
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.domain.manga.model.Manga

/** What goes first in the library. */
enum class LibraryOrder(@StringRes val label: Int) {
    RECENT(R.string.moku_order_recent),
    NEW(R.string.moku_order_new_chapter),
    TITLE(R.string.moku_order_title),
}

/** Languages a person can read manga in. [code] is the one MangaDex uses. */
enum class MangaLanguage(val code: String, val short: String, @StringRes val label: Int) {
    SPANISH_LATAM("es-la", "ES-LA", R.string.moku_lang_es_la),
    SPANISH_SPAIN("es", "ES", R.string.moku_lang_es),
    ENGLISH("en", "EN", R.string.moku_lang_en),
    JAPANESE("ja", "JA", R.string.moku_lang_ja),
    ;

    /** Codes that other catalogues use for the same language. */
    fun matches(sourceLang: String): Boolean = when (this) {
        SPANISH_LATAM -> sourceLang == "es" || (sourceLang.startsWith("es-") && !sourceLang.equals("es-ES", true))
        SPANISH_SPAIN -> sourceLang == "es" || sourceLang.equals("es-ES", true)
        else -> sourceLang == code
    }

    companion object {
        fun fromCode(code: String) = entries.firstOrNull { it.code == code }
    }
}

class MokuPreferences(
    private val preferenceStore: PreferenceStore,
    private val uiPreferences: UiPreferences,
    private val readerPreferences: ReaderPreferences,
) {
    val mode: Preference<MokuMode> = preferenceStore.getEnum("moku_mode", MokuMode.OLED)

    /** 0 = cream, 100 = warm sepia. Only used by [MokuMode.KINDLE]. */
    val warmth: Preference<Int> = preferenceStore.getInt("moku_warmth", 20)

    /** ARGB of the accent, 0 for ink. Any colour is valid: [Contrast] keeps it legible. */
    val accent: Preference<Int> = preferenceStore.getInt("moku_accent", 0)

    val halftone: Preference<Halftone> = preferenceStore.getEnum("moku_halftone", Halftone.DOTS)

    /** Something was being read the last time, so Inicio keeps its place while it loads. */
    val isReading: Preference<Boolean> = preferenceStore.getBoolean(Preference.appStateKey("moku_is_reading"), false)

    /** Whoever reads for the first time already knows which way the pages are turned. */
    val knowsDirection: Preference<Boolean> = preferenceStore.getBoolean(Preference.appStateKey("moku_knows_direction"), false)

    val libraryOrder: Preference<LibraryOrder> = preferenceStore.getEnum("moku_library_order", LibraryOrder.RECENT)

    /** 0 to 100. */
    val halftoneStrength: Preference<Int> = preferenceStore.getInt("moku_halftone_strength", 55)

    /** The version opened last, to say once that the app was updated. */
    private val openedVersion: Preference<Int> = preferenceStore.getInt("moku_opened_version", 0)

    fun isFirstOpenOf(version: Int): Boolean {
        val isNew = openedVersion.get() < version
        if (isNew) openedVersion.set(version)
        return isNew
    }

    /** Chapters to read this year, 0 without a goal. */
    val yearGoal: Preference<Int> = preferenceStore.getInt("moku_year_goal", 0)

    val texture: Preference<Boolean> = preferenceStore.getBoolean("moku_texture", true)

    private val languageCodes: Preference<String> = preferenceStore.getString("moku_languages", SPANISH)

    val saverImages: Preference<SaverImages> = preferenceStore.getEnum("moku_saver_images", SaverImages.MOBILE)

    /** The permission to announce chapters was already asked to who was reading. */
    val askedNotices: Preference<Boolean> = preferenceStore.getBoolean("moku_asked_notices", false)

    /** The reminder to let the notices through was put away. The settings of the app still say it. */
    val hidNoticeReminder: Preference<Boolean> = preferenceStore.getBoolean("moku_hid_notice_reminder", false)

    /** When the reminder to finish setting up was put away, 0 if never. */
    val setupHiddenAt: Preference<Long> = preferenceStore.getLong("moku_setup_hidden_at", 0L)

    /** Also gets the next chapters ready with mobile data. */
    val preloadOnMobile: Preference<Boolean> = preferenceStore.getBoolean("moku_preload_mobile", false)

    /** What the home page showed last, to open with it. */
    fun home(kind: WorkFormat?): Preference<String> = preferenceStore.getString("moku_home" + suffix(kind), "")

    /** The famous works of the home page and when they were asked for, see [app.mokumoku.data.FamousWorks]. */
    fun famous(kind: WorkFormat?): Preference<String> = preferenceStore.getString("moku_famous" + suffix(kind), "")

    private fun suffix(kind: WorkFormat?) = kind?.let { "_${it.name}" }.orEmpty()

    private val kindName: Preference<String> = preferenceStore.getString("moku_kind", "")

    /** The only kind of works that the home page shows, null for all of them. */
    var kind: WorkFormat?
        get() = WorkFormat.KINDS.firstOrNull { it.name == kindName.get() }
        set(value) = kindName.set(value?.name.orEmpty())

    /** What was searched lately, the newest first, one per line. It never leaves the phone. */
    private val searchHistory: Preference<String> = preferenceStore.getString("moku_searches", "")
    val searches: Flow<List<String>> = searchHistory.changes().map { it.lines().filter(String::isNotBlank) }

    fun rememberSearch(query: String) {
        val text = query.trim().replace('\n', ' ')
        if (text.length > 1) searchHistory.set((listOf(text) + searchesExcept(text)).take(MAX_SEARCHES).joinToString("\n"))
    }

    fun forgetSearch(query: String) = searchHistory.set(searchesExcept(query).joinToString("\n"))

    /** For each source, how many times it answered and how many it did not, both fading with time. */
    private val answered: Preference<String> = preferenceStore.getString("moku_source_answers", "")

    class SourceRecord(private val counts: Map<Long, Pair<Int, Int>>) {
        /** 0 to 1, .5 for one never asked. */
        fun trust(source: Long): Float = counts[source]?.let { (good, bad) -> (good + 1f) / (good + bad + 2f) } ?: .5f
    }

    private val answers by lazy {
        answered.get().lines().mapNotNull { line ->
            val parts = line.split(':')
            val source = parts[0].toLongOrNull() ?: return@mapNotNull null
            source to ((parts.getOrNull(1)?.toIntOrNull() ?: 0) to (parts.getOrNull(2)?.toIntOrNull() ?: 0))
        }.toMap(mutableMapOf())
    }

    fun sourceRecord() = synchronized(answers) { SourceRecord(answers.toMap()) }

    fun recordAnswer(source: Long, isGood: Boolean) = synchronized(answers) {
        var (good, bad) = answers[source] ?: (0 to 0)
        if (good + bad >= 16) {
            good /= 2
            bad /= 2
        }
        answers[source] = if (isGood) good + 1 to bad else good to bad + 1
        answered.set(answers.entries.joinToString("\n") { (id, count) -> "$id:${count.first}:${count.second}" })
    }

    /** Whether there were sources to read the last time, to open the first page without waiting for them. */
    val hadSources: Preference<Boolean> = preferenceStore.getBoolean("moku_had_sources", false)

    /** Sources with more works than fit in one page: for them there is no point in looking at the whole list. */
    val bigSources: Preference<Set<String>> = preferenceStore.getStringSet("moku_big_sources", emptySet())

    /** Works for which no better edition was found, so the sources are not asked at every visit. */
    private val lookedFor: Preference<String> = preferenceStore.getString("moku_looked_for", "")

    fun wasLookedFor(mangaId: Long, signature: Int): Boolean = lookedFor.get().lines().any { line ->
        val parts = line.split(':')
        parts.size == 3 && parts[0] == "$mangaId" && parts[1] == "$signature" &&
            System.currentTimeMillis() / DAY - (parts[2].toLongOrNull() ?: 0) < 3
    }

    fun rememberLookedFor(mangaId: Long, signature: Int) = synchronized(lookedFor) {
        val others = lookedFor.get().lines().filter { it.isNotBlank() && !it.startsWith("$mangaId:") }
        lookedFor.set((listOf("$mangaId:$signature:${System.currentTimeMillis() / DAY}") + others).take(300).joinToString("\n"))
    }

    /** When each work last took what was read of it in other sources, the latest first. */
    private val followed: Preference<String> = preferenceStore.getString(Preference.appStateKey("moku_followed"), "")

    fun followedAt(mangaId: Long): Long =
        followed.get().lines().firstOrNull { it.startsWith("$mangaId:") }?.substringAfter(':')?.toLongOrNull() ?: 0

    fun rememberFollowed(mangaId: Long) = synchronized(followed) {
        val others = followed.get().lines().filter { it.isNotBlank() && !it.startsWith("$mangaId:") }
        followed.set((listOf("$mangaId:${System.currentTimeMillis()}") + others).take(300).joinToString("\n"))
    }

    /** The numbers of the works that were deleted go to others, which are not to inherit anything. */
    fun keepOnly(mangaIds: Set<Long>) = listOf(lookedFor, followed).forEach { saved ->
        synchronized(saved) {
            saved.set(saved.get().lines().filter { it.substringBefore(':').toLongOrNull() in mangaIds }.joinToString("\n"))
        }
    }

    fun forgetSearches() = searchHistory.set("")

    private fun searchesExcept(query: String) =
        searchHistory.get().lines().filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }

    /** Chapters prepared ahead. 0 turns it off. */
    val preloadChapters: Preference<Int> = preferenceStore.getInt("moku_preload_chapters", 3)

    /** Chapters fetched ahead by the reader. They are removed once read; the ones the reader downloads are kept. */
    val preloaded: Preference<Set<String>> = preferenceStore.getStringSet("moku_preloaded", emptySet())

    /** What was checked today: which works have chapters to read in the chosen languages. */
    val readable: Preference<String> = preferenceStore.getString("moku_readable", "")

    /** Works saved before chapters were listed from the first one still had the previous order. */
    val firstChapterFirst: Preference<Boolean> = preferenceStore.getBoolean("moku_first_chapter_first", false)

    /** The diary also appears in the community feed. */
    val shareDiary: Preference<Boolean> = preferenceStore.getBoolean("moku_share_diary", true)

    /** When this device last exchanged its data with the account, and when it last compared everything. */
    val syncedAt: Preference<Long> = preferenceStore.getLong("moku_synced_at", 0)
    val fullSyncAt: Preference<Long> = preferenceStore.getLong("moku_full_sync_at", 0)

    /** When the community and the people one follows were last asked for. */
    val feedAt: Preference<Long> = preferenceStore.getLong("moku_feed_at", 0)
    val feedFullAt: Preference<Long> = preferenceStore.getLong("moku_feed_full_at", 0)
    val activityAt: Preference<Long> = preferenceStore.getLong("moku_activity_at", 0)
    val activityFullAt: Preference<Long> = preferenceStore.getLong("moku_activity_full_at", 0)

    /** Account whose deletion started and has not finished: nothing of it may be uploaded again. */
    val deletingAccount: Preference<String> = preferenceStore.getString("moku_deleting_account", "")

    /** Images of one's own that were seen in the account: one that is missing later was removed by a moderator. */
    val confirmedImages: Preference<Set<String>> = preferenceStore.getStringSet("moku_confirmed_images", emptySet())

    /** Account whose whole library was already compared with the one on this device. */
    val libraryCompared: Preference<String> = preferenceStore.getString("moku_library_compared", "")

    fun forgetSync() {
        listOf(syncedAt, fullSyncAt, activityAt, activityFullAt).forEach { it.set(0) }
        confirmedImages.set(emptySet())
        libraryCompared.set("")
    }

    /** Time of the latest notice already seen. */
    val noticesSeen: Preference<Long> = preferenceStore.getLong("moku_notices_seen", 0)

    /** Shows the review sheet when a volume or the whole series ends. */
    val askForReview: Preference<Boolean> = preferenceStore.getBoolean("moku_ask_review", true)

    /** Works that are read without leaving a trace, as "source:url". */
    val traceless: Preference<Set<String>> = preferenceStore.getStringSet("moku_traceless", emptySet())

    fun isTraceless(manga: Manga) = manga.traceKey in traceless.get()

    fun setTraceless(manga: Manga, isTraceless: Boolean) =
        traceless.set(if (isTraceless) traceless.get() + manga.traceKey else traceless.get() - manga.traceKey)

    /** The same work from another source is still the same secret. */
    fun carryTraceless(from: Manga, to: Manga) {
        if (isTraceless(from)) setTraceless(to, true)
    }

    private val Manga.traceKey get() = "$source:$url"

    /** Chapters were taken out of the count, and the account may still have the old number. */
    val countLowered: Preference<Boolean> = preferenceStore.getBoolean("moku_count_lowered", false)

    /** Highest priority first, never empty. */
    var languages: List<MangaLanguage>
        get() = parse(languageCodes.get())
        set(value) = languageCodes.set(value.distinct().joinToString(",") { it.code })

    val languagesFlow: Flow<List<MangaLanguage>> = languageCodes.changes().map(::parse)

    private fun parse(raw: String) = raw.split(',').mapNotNull(MangaLanguage::fromCode)
        .ifEmpty { listOf(MangaLanguage.SPANISH_LATAM, MangaLanguage.SPANISH_SPAIN) }

    /** 1.0 also listed works in English unless told otherwise; whoever never touched the list reads in Spanish now. */
    fun onlySpanishByDefault() {
        if (languageCodes.get() == "es-la,es,en") languageCodes.set(SPANISH)
    }

    fun selectMode(value: MokuMode) {
        mode.set(value)
        applyMode()
    }

    fun selectWarmth(value: Int) {
        warmth.set(value.coerceIn(0, 100))
        applyMode()
    }

    /**
     * Keeps the settings of the original engine in line with the chosen look, so that the views that are not
     * Compose (reader, dialogs, widgets) follow it too.
     */
    fun applyMode() {
        val current = mode.get()
        val night = if (current.isDark) ThemeMode.DARK else ThemeMode.LIGHT
        uiPreferences.appTheme.set(AppTheme.MONOCHROME)
        uiPreferences.themeDarkAmoled.set(true)
        uiPreferences.themeCoverBased.set(false)
        if (uiPreferences.themeMode.get() != night) uiPreferences.themeMode.set(night)
        setAppCompatDelegateThemeMode(night)

        readerPreferences.readerTheme.set(if (current.isDark) READER_BLACK else READER_WHITE)
        if (!current.isDark && current != MokuMode.PAPER) {
            readerPreferences.colorFilterMode.set(FILTER_MULTIPLY)
            readerPreferences.colorFilterValue.set(current.paper(warmth.get()))
            readerPreferences.colorFilter.set(true)
        } else {
            readerPreferences.colorFilter.set(false)
            readerPreferences.colorFilterMode.set(FILTER_DEFAULT)
        }
    }

    private companion object {
        const val MAX_SEARCHES = 12
        const val DAY = 24 * 60 * 60 * 1000L
        const val SPANISH = "es-la,es"
        const val READER_WHITE = 0
        const val READER_BLACK = 1
        const val FILTER_DEFAULT = 0
        const val FILTER_MULTIPLY = 1
    }
}

object MokuPaper {
    /** Cream #F5F2EB at 0, warm sepia #EAD9B5 at 100. */
    fun paperArgb(warmth: Int): Int {
        val t = warmth.coerceIn(0, 100) / 100f
        fun mix(from: Int, to: Int) = (from + (to - from) * t).toInt()
        return (0xFF shl 24) or (mix(0xF5, 0xEA) shl 16) or (mix(0xF2, 0xD9) shl 8) or mix(0xEB, 0xB5)
    }
}
