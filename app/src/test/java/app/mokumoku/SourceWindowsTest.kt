package app.mokumoku

import app.mokumoku.source.SourceWindows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SourceWindowsTest {
    @TempDir lateinit var folder: File

    private fun opens(vararg code: String): Boolean {
        val apk = File(folder, "source.ext")
        ZipOutputStream(apk.outputStream()).use { zip ->
            code.forEachIndexed { index, text ->
                zip.putNextEntry(ZipEntry("classes${if (index == 0) "" else index + 1}.dex"))
                zip.write(text.toByteArray())
            }
        }
        return SourceWindows.opensWindows(apk)
    }

    @Test
    fun `a source that looks for the open screen and has a window is kept apart`() {
        assertEquals(true, opens("x\u0000android.app.ActivityThread\u0000Landroid/app/Dialog;\u0000"))
        assertEquals(true, opens("android.app.ActivityThread", "Landroid/app/AlertDialog\$Builder;"))
    }

    @Test
    fun `only one of the two is not enough`() {
        assertEquals(false, opens("Landroid/app/Dialog;"))
        assertEquals(false, opens("android.app.ActivityThread"))
        assertEquals(false, opens("Landroid/webkit/WebView;"))
    }
}
