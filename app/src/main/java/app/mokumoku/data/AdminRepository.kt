package app.mokumoku.data

import app.mokumoku.core.StartGuard
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import eu.kanade.tachiyomi.data.updater.GITHUB_REPO
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The panel of the owner of the project: a moderator whose document, written by hand in the Firebase console, has
 * the role 'admin'. The rules of the server refuse everybody else.
 */
class AdminRepository(
    private val cloud: Cloud,
    private val social: SocialRepository,
    private val network: NetworkHelper,
    store: PreferenceStore,
) {
    /** The account that was the admin the last time, so its panel does not appear late each time. */
    private val known = store.getString(Preference.appStateKey("moku_admin"), "")

    /** See [PanelMath.remember]. */
    private val seenDownloads = store.getString(Preference.appStateKey("moku_panel_page_downloads"), "")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)

    private val _isAdmin = MutableStateFlow(isKnown(cloud.user.value?.uid))
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _state = MutableStateFlow(PanelState())
    val state: StateFlow<PanelState> = _state.asStateFlow()

    init {
        scope.launch {
            cloud.user.map { it?.uid }.distinctUntilChanged().collectLatest { uid ->
                _state.value = PanelState()
                _isAdmin.value = isKnown(uid)
                if (uid != null) confirm(uid)
            }
        }
    }

    private fun isKnown(uid: String?) = uid != null && uid == known.get()

    /** Only moderators are asked for, so nobody else spends a read. */
    private suspend fun confirm(uid: String) {
        if (!isKnown(uid)) social.isModerator.first { it }
        val role = attempt("role") { cloud.read("moderators/$uid")?.getString("role").orEmpty() } ?: return
        val isAdmin = role == "admin"
        if (isAdmin) {
            known.set(uid)
        } else if (isKnown(uid)) {
            known.delete()
        }
        _isAdmin.value = isAdmin
    }

    /** Asks again only after ten minutes, unless [isForced]. */
    fun load(isForced: Boolean = false) {
        val uid = cloud.user.value?.uid ?: return
        val current = _state.value
        if (current.isLoading || !_isAdmin.value) return
        val old = current.figures
        if (!isForced && old != null && System.currentTimeMillis() - old.loadedAt in 0 until FRESH) {
            scope.launch { recount(old) }
            return
        }
        _state.value = current.copy(isLoading = true)
        scope.launch {
            val figures = attempt("panel") { gather() }?.takeUnless { it.isEmpty() }
            _state.update { state ->
                when {
                    cloud.user.value?.uid != uid -> state
                    figures == null -> state.copy(isLoading = false, hasFailed = true)
                    else -> PanelState(figures)
                }
            }
        }
    }

    /** What is there to review changes as soon as a report is resolved. */
    private suspend fun recount(old: PanelFigures) {
        val reports = attempt("reports") { cloud.count("reports") } ?: return
        val suspended = attempt("banned") { cloud.count("banned") } ?: return
        _state.update { state ->
            if (state.figures !== old) state else state.copy(figures = old.copy(pendingReports = reports, suspended = suspended))
        }
    }

    private suspend fun gather(): PanelFigures = coroutineScope {
        val today = LocalDate.now().toEpochDay()
        val accounts = async { attempt("users") { cloud.count("users") } }
        val reports = async { attempt("reports") { cloud.count("reports") } }
        val suspended = async { attempt("banned") { cloud.count("banned") } }
        val posts = async { attempt("feed") { cloud.count("feed") } }
        val comments = async { attempt("comments") { cloud.countEverywhere("comments") } }
        val reviews = async { attempt("reviews") { cloud.countEverywhere("reviews") } }
        val lists = async { attempt("lists") { cloud.count("lists") { it.whereEqualTo("isPublic", true) } } }
        val groups = async { attempt("groups") { cloud.count("groups") } }
        val titles = async { attempt("titles") { topTitles() } }
        val downloads = async { attempt("downloads") { releases() } }
        val use = attempt("activity") { activity() }
        val total = downloads.await()?.sumOf { it.value }
        PanelFigures(
            loadedAt = System.currentTimeMillis(),
            today = today,
            accounts = accounts.await(),
            pendingReports = reports.await(),
            suspended = suspended.await(),
            posts = posts.await(),
            comments = comments.await(),
            reviews = reviews.await(),
            lists = lists.await(),
            groups = groups.await(),
            use = use,
            titles = titles.await(),
            downloads = downloads.await(),
            newDownloads = total?.let { newDownloads(today, it) },
            newcomers = newcomers(use.orEmpty()),
        )
    }

    private fun PanelFigures.isEmpty() = accounts == null && use == null && downloads == null

    private suspend fun activity(): List<PersonUse> {
        val zone = ZoneId.systemDefault()
        fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()
        return cloud.query("activity", Source.SERVER) { it.orderBy("updatedAt", Query.Direction.DESCENDING).limit(MOST_ACCOUNTS) }
            .map { document ->
                val joinedAt = document.number("joinedAt")
                PersonUse(
                    uid = document.id,
                    joinedAt = joinedAt,
                    joinedDay = dayOf(joinedAt),
                    version = document.get("version") as? String ?: "",
                    days = (document.get("days") as? Map<*, *>).orEmpty().entries.mapNotNull { (day, chapters) ->
                        val epochDay = (day as? String)?.toLongOrNull() ?: return@mapNotNull null
                        epochDay to ((chapters as? Number)?.toInt() ?: 0).coerceIn(0, MOST_CHAPTERS)
                    }.toMap(),
                    lastDay = dayOf(document.number("updatedAt")),
                )
            }
    }

    private suspend fun topTitles(): List<ReadTitle> =
        cloud.query("titles", Source.SERVER) { it.orderBy("readers", Query.Direction.DESCENDING).limit(TOP_TITLES) }.map {
            ReadTitle(it.id, it.get("title") as? String ?: "", it.get("coverUrl") as? String, it.number("readers").toInt())
        }

    /** The public page of the project says how many times each file was downloaded. */
    private suspend fun releases(): List<VersionFigure> = PanelMath.releasesIn(
        network.client.newCall(GET("https://api.github.com/repos/$GITHUB_REPO/releases?per_page=100")).awaitSuccess()
            .use { it.body.string() },
    )

    private fun newDownloads(today: Long, total: Int): Int? {
        val saved = seenDownloads.get()
        seenDownloads.set(PanelMath.remember(saved, today, total))
        return PanelMath.sinceLastWeek(saved, today, total)
    }

    private suspend fun newcomers(use: List<PersonUse>): List<Newcomer> = coroutineScope {
        use.filter { it.joinedAt > 0 }.sortedByDescending { it.joinedAt }.take(NEWCOMERS).map { person ->
            async {
                val name = attempt("name") { cloud.read("users/${person.uid}")?.get("name") as? String }
                Newcomer(person.uid, name.orEmpty(), person.joinedDay, person.lastDay)
            }
        }.awaitAll()
    }

    private fun DocumentSnapshot.number(field: String): Long = (get(field) as? Number)?.toLong() ?: 0L

    private companion object {
        const val FRESH = 10 * 60 * 1000L
        const val MOST_ACCOUNTS = 1000L
        const val TOP_TITLES = 10L
        const val NEWCOMERS = 8

        /** Nobody finishes more in a day; a figure out of place must not flatten the chart. */
        const val MOST_CHAPTERS = 500
    }
}
