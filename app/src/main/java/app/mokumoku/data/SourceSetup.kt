package app.mokumoku.data

import app.mokumoku.core.MangaLanguage
import app.mokumoku.core.StartGuard
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.extension.interactor.AddExtensionStore
import mihon.domain.extension.interactor.GetExtensionStores
import tachiyomi.core.common.util.system.logcat

/**
 * From the address of a repository to everything in the reader's languages ready to use, in one step.
 * The address always comes from the person: the app brings none and suggests none.
 */
class SourceSetup(
    private val addStore: AddExtensionStore,
    private val stores: GetExtensionStores,
    private val extensions: ExtensionManager,
    private val sourcePreferences: SourcePreferences,
    private val basePreferences: BasePreferences,
) {
    sealed interface State {
        data object Idle : State
        data object Looking : State
        data class Adding(val done: Int, val total: Int) : State
        data class Ready(val added: Int, val failed: Int) : State
        data object WrongAddress : State

        /** It answered, but has nothing new in those languages. */
        data object Nothing : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + StartGuard.quiet)
    private val mutableState = MutableStateFlow<State>(State.Idle)
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun reset() {
        if (job?.isActive != true) mutableState.value = State.Idle
    }

    /** Goes on although the page is left. */
    fun activate(address: String, languages: Set<MangaLanguage>) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                mutableState.value = State.Looking
                mutableState.value = run(address, languages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Could not add the sources" }
                mutableState.value = State.WrongAddress
            }
        }
    }

    private suspend fun run(address: String, languages: Set<MangaLanguage>): State {
        val before = stores.get().map { it.indexUrl }.toSet()
        if (addStore(address).isFailure) return State.WrongAddress
        val new = stores.get().map { it.indexUrl }.filter { it !in before }.toSet()
        extensions.findAvailableExtensions()
        val installed = extensions.installedExtensionsFlow.value.map { it.pkgName }.toSet()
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
        private val ADDRESS = Regex("""https://[^\s"'<>]+""")

        fun isWanted(extension: Extension.Available, languages: Set<MangaLanguage>): Boolean =
            !extension.isNsfw &&
                (listOf(extension.lang) + extension.sources.map { it.lang }).any { code -> languages.any { it.matches(code) } }

        /** Understands the address alone, inside a message, or the page of the file instead of the file. */
        fun addressIn(text: String): String? {
            val found = ADDRESS.find(text)?.value?.trimEnd('.', ',', ')', ']', '/') ?: return null
            val file = found.replace(Regex("""^(https://github\.com/[^/]+/[^/]+)/blob/"""), "$1/raw/")
            val name = file.substringBefore('?').substringAfterLast('/')
            return if (name.endsWith(".json") || name.endsWith(".pb")) file else "$file/index.min.json"
        }
    }
}
