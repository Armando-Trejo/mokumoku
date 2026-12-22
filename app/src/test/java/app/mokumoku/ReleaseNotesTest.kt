package app.mokumoku

import app.mokumoku.ui.ReleaseNote
import app.mokumoku.ui.releaseNotes
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReleaseNotesTest {
    @Test
    fun `notes are read without their marks`() {
        releaseNotes("## 1.4.0\n\n- Lee **en grupo**\n- Mira [la guía](https://example.com)\n\n<!-->\n---\nInstala") shouldBe listOf(
            ReleaseNote("1.4.0", ReleaseNote.Kind.HEADING),
            ReleaseNote("Lee en grupo", ReleaseNote.Kind.BULLET),
            ReleaseNote("Mira la guía", ReleaseNote.Kind.BULLET),
            ReleaseNote("Instala", ReleaseNote.Kind.TEXT),
        )
    }
}
