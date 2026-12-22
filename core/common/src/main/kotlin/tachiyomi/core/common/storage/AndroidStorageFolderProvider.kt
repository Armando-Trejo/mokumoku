package tachiyomi.core.common.storage

import android.content.Context
import androidx.core.net.toUri
import java.io.File

class AndroidStorageFolderProvider(
    private val context: Context,
) : FolderProvider {

    /**
     * MOKU: the folder of the app, which can always be written without asking for anything.
     * The shared one needs a permission or a folder chosen by hand, and without it nothing was downloaded.
     */
    override fun directory(): File {
        val folder = File(context.getExternalFilesDir(null) ?: context.filesDir, "MokuMoku")
        folder.mkdirs()
        return folder
    }

    override fun path(): String {
        return directory().toUri().toString()
    }
}
