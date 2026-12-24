package app.mokumoku.data

import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.MokuPreferences
import app.mokumoku.core.StartGuard
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.extension.interactor.AddExtensionStore
import mihon.domain.extension.interactor.GetExtensionStores
import okhttp3.CacheControl
import okio.IOException
import tachiyomi.core.common.util.system.logcat
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * From the address of a repository to everything in the reader's languages ready to use, in one step.
 * The app brings no address: it comes from the person, or from the one the project keeps (or not) in its README.
 */
class SourceSetup(
    private val addStore: AddExtensionStore,
    private val stores: GetExtensionStores,
    private val extensions: ExtensionManager,
    private val sourcePreferences: SourcePreferences,
    private val basePreferences: BasePreferences,
    private val network: NetworkHelper,
    private val preferences: MokuPreferences,
) {
    sealed interface State {
        data object Idle : State
        data object Looking : State
        data class Adding(val done: Int, val total: Int) : State
        data class Ready(val added: Int, val failed: Int) : State
        data object WrongAddress : State

        /** It answered, but has nothing new in those languages. */
        data object Nothing : State

        /** The README has no address for now, or it does not work. */
        data object Unavailable : State
        data object Offline : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val mutableState = MutableStateFlow<State>(State.Idle)
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun reset() {
        if (job?.isActive != true) mutableState.value = State.Idle
    }

    /** What a friend needs to get the same sources by touching a link, or null while there is nothing to share. */
    val shareLink = stores.subscribe().map { list -> linkFor(list.map { it.indexUrl }) }

    fun activate(address: String, languages: Set<MangaLanguage>) = start(State.WrongAddress) { run(address, languages) }

    /** Nobody has added a source yet, and the reminder has not been put away. */
    val isPending = combine(extensions.loadedExtensionsFlow, preferences.setupHiddenAt.changes()) { installed, hiddenAt ->
        shouldRemind(installed.size, hiddenAt, System.currentTimeMillis())
    }

    fun remindLater() = preferences.setupHiddenAt.set(System.currentTimeMillis())

    /** «Ampliar catálogo»: nobody has to know what a source is, the project says where they are. */
    fun expand(languages: Set<MangaLanguage>) = start(State.Unavailable) {
        val readme = try {
            withTimeoutOrNull(README_WAIT) {
                network.client.newCall(GET(README, cache = CacheControl.FORCE_NETWORK)).awaitSuccess().use { it.body.string() }
            }
        } catch (e: IOException) {
            logcat(LogPriority.INFO, e) { "The README did not arrive" }
            null
        } ?: return@start State.Offline
        val result = catalogIn(readme)?.let { run(it, languages) } ?: State.Unavailable
        if (result is State.Unavailable || result is State.WrongAddress) {
            // The reminder would only lead to a closed door.
            remindLater()
            State.Unavailable
        } else {
            result
        }
    }

    /** Goes on although the page is left. */
    private fun start(failure: State, work: suspend () -> State) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                mutableState.value = State.Looking
                mutableState.value = work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Could not add the sources" }
                mutableState.value = failure
            }
        }
    }

    private suspend fun run(address: String, languages: Set<MangaLanguage>): State {
        val before = stores.get().map { it.indexUrl }.toSet()
        if (addressesIn(address).map { addStore(it) }.none { it.isSuccess }) return State.WrongAddress
        val new = stores.get().map { it.indexUrl }.filter { it !in before }.toSet()
        extensions.findAvailableExtensions()
        val installed = extensions.loadedExtensionsFlow.first().map { it.pkgName }.toSet()
        val wanted = withTimeoutOrNull(LIST_WAIT) {
            extensions.availableExtensionsFlow.first { list -> new.isEmpty() || list.any { it.store.indexUrl in new } }
        }.orEmpty()
            .filter { new.isEmpty() || it.store.indexUrl in new }
            .filter { it.pkgName !in installed && isWanted(it, languages) }
            .distinctBy { it.pkgName }
        if (wanted.isEmpty()) return State.Nothing

        // Kept inside the app, Android does not ask once for each of them.
        if (!basePreferences.extensionInstaller.isSet()) {
            basePreferences.extensionInstaller.set(BasePreferences.ExtensionInstaller.PRIVATE)
        }
        val codes = wanted.flatMap { it.sources }.map { it.lang }.filter { code -> languages.any { it.matches(code) } }
        sourcePreferences.enabledLanguages.set(sourcePreferences.enabledLanguages.get() + codes)

        mutableState.value = State.Adding(0, wanted.size)
        val permits = Semaphore(4)
        val failed = MutableStateFlow(0)
        coroutineScope {
            wanted.forEach { extension ->
                launch {
                    permits.withPermit {
                        val step = withTimeoutOrNull(INSTALL_WAIT) { extensions.installExtension(extension).first { it.isCompleted() } }
                        if (step != InstallStep.Installed) failed.update { it + 1 }
                        mutableState.update { if (it is State.Adding) it.copy(done = it.done + 1) else it }
                    }
                }
            }
        }
        return State.Ready(wanted.size - failed.value, failed.value)
    }

    companion object {
        private const val LIST_WAIT = 10_000L
        private const val INSTALL_WAIT = 90_000L
        private const val README_WAIT = 15_000L
        private const val README = "https://raw.githubusercontent.com/Armando-Trejo/mokumoku/main/README.md"
        private const val MAX_SHARED = 5
        private const val REMIND_AGAIN = 14 * 24 * 60 * 60 * 1000L
        private const val SHARE_PAGE = "https://armando-trejo.github.io/mokumoku/f/#"
        private val ADDRESS = Regex("""https://[^\s"'<>\[\]()`|]+""")
        private val COMMENT = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
        private val CATALOG = Regex(
            """^#{1,6}[ \t]*Ampliar cat[aá]logo[ \t]*$(.*?)(?=^#{1,6}[ \t]|\z)""",
            setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )

        fun shouldRemind(installed: Int, hiddenAt: Long, now: Long): Boolean =
            installed == 0 && (hiddenAt == 0L || now - hiddenAt >= REMIND_AGAIN)

        /** What is written under the heading «Ampliar catálogo» of the README, if there is a link there. */
        fun catalogIn(readme: String): String? =
            CATALOG.find(readme.replace("\r\n", "\n").replace(COMMENT, ""))?.groupValues?.get(1)?.takeIf { addressesIn(it).isNotEmpty() }

        fun isWanted(extension: Extension.Available, languages: Set<MangaLanguage>): Boolean =
            !extension.isNsfw &&
                (listOf(extension.lang) + extension.sources.map { it.lang }).any { code -> languages.any { it.matches(code) } }

        private fun plain(text: String) =
            if (text.contains("%3A%2F%2F", ignoreCase = true)) runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text) else text

        private fun links(text: String) =
            ADDRESS.findAll(plain(text).replace(SHARE_PAGE, " ")).map { it.value.trimEnd('.', ',', ')', ']') }.distinct().take(MAX_SHARED)

        private fun isIndex(link: String) = link.substringBefore('?').let { it.endsWith(".json") || it.endsWith(".pb") }

        /** What was copied is a repository without doubt, and not any other link: it can be filled in without asking. */
        fun isRepository(text: String): Boolean = links(text).any(::isIndex)

        /** All of them when a friend shares several; from any other text, only the first link. */
        fun addressesIn(text: String): List<String> {
            val all = links(text).filter(::isIndex).toList().ifEmpty { links(text).take(1).toList() }
            return all.mapNotNull(::addressIn).distinct()
        }

        /** After the #, so what is shared never reaches the server of the page. Links with a key inside stay private. */
        fun linkFor(addresses: List<String>): String? = addresses
            .filter { it.startsWith("https://") && isIndex(it) && '?' !in it && '@' !in it }
            .take(MAX_SHARED)
            .takeIf { it.isNotEmpty() }
            ?.let { SHARE_PAGE + URLEncoder.encode(it.joinToString(" "), "UTF-8").replace("+", "%20") }

        /** Who is behind each address, in the words a person can check: the site, and on GitHub also the account. */
        fun ownersOf(text: String): String = addressesIn(text).mapNotNull { address ->
            val uri = runCatching { URI(address) }.getOrNull() ?: return@mapNotNull null
            val isGitHub = uri.host == "github.com" || uri.host == "raw.githubusercontent.com"
            if (isGitHub) "github.com/" + uri.path.trim('/').substringBefore('/') else uri.host
        }.distinct().joinToString(", ")

        /** Understands the address alone, inside a message, in an "add" link, or the page of the file instead of the file. */
        fun addressIn(text: String): String? {
            val found = links(text).firstOrNull()?.trimEnd('/') ?: return null
            val file = found.replace(Regex("""^(https://github\.com/[^/]+/[^/]+)/blob/"""), "$1/raw/")
            val name = file.substringBefore('?').substringAfterLast('/')
            return if (name.endsWith(".json") || name.endsWith(".pb")) file else "$file/index.min.json"
        }
    }
}
