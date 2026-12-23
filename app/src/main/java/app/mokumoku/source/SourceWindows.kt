package app.mokumoku.source

import android.app.Application
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import kotlinx.coroutines.flow.first
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/**
 * Some sources put a window of their own over whatever is open, such as a check that a person is there. Asked along
 * with dozens of others they cover a search nobody meant for them, so they are only used when opened by the reader.
 */
class SourceWindows(
    private val app: Application,
    private val extensionManager: ExtensionManager,
) {
    private val known = ConcurrentHashMap<String, Boolean>()

    /** The ids of the sources that would open a window by themselves. Reads files: never on the main thread. */
    suspend fun sources(): Set<Long> = extensionManager.loadedExtensionsFlow.first()
        .filter(::opensThem)
        .flatMapTo(mutableSetOf()) { extension -> extension.sources.map { it.id } }

    /** The ids of the sources whose extension has nothing in a language that [isRead]: somebody chose them on purpose. */
    suspend fun foreign(isRead: (String) -> Boolean): Set<Long> = extensionManager.loadedExtensionsFlow.first()
        .filter { extension -> extension.sources.none { isRead(it.lang) } }
        .flatMapTo(mutableSetOf()) { extension -> extension.sources.map { it.id } }

    private fun opensThem(extension: Extension.Installed) =
        known.getOrPut("${extension.pkgName}·${extension.versionCode}") {
            try {
                ExtensionLoader.getExtensionPackageInfoFromPkgName(app, extension.pkgName)
                    ?.applicationInfo?.sourceDir?.let { opensWindows(File(it)) } ?: false
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Could not look inside ${extension.pkgName}" }
                false
            }
        }

    companion object {
        /** Ways of finding the screen that is open, which no source is given. */
        private val SCREEN = listOf("android.app.ActivityThread", "Landroid/app/Application\$ActivityLifecycleCallbacks;")
        private val WINDOW = listOf("Landroid/app/Dialog;", "Landroid/app/AlertDialog", "Landroid/view/WindowManager;", "addContentView")

        /** Needs both: many mention a window or a screen for something else. */
        internal fun opensWindows(apk: File): Boolean = ZipFile(apk).use { zip ->
            val code = zip.entries().asSequence().filter { it.name.endsWith(".dex") }
                .map { entry -> zip.getInputStream(entry).use { String(it.readBytes(), Charsets.ISO_8859_1) } }
                .toList()
            fun has(names: List<String>) = names.any { name -> code.any { name in it } }
            has(SCREEN) && has(WINDOW)
        }
    }
}
