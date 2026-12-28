package app.mokumoku

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import app.mokumoku.theme.labelRoom
import app.mokumoku.theme.labelSpot
import app.mokumoku.theme.nextStep
import app.mokumoku.ui.Guides
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.min

class GuideTest {
    private val toChapters: suspend (() -> Unit) -> Unit = {}

    private fun keys(canDownload: Boolean, hasChapters: Boolean) =
        Guides.work(canDownload, hasChapters, toChapters).map { it.key }

    @Test
    fun `a title explains the buttons it has, five at most`() {
        assertEquals(
            listOf(Guides.READ, Guides.SAVE, Guides.RATE, Guides.DOWNLOAD, Guides.COMMENTS),
            keys(canDownload = true, hasChapters = true),
        )
        assertEquals(
            listOf(Guides.READ, Guides.SAVE, Guides.RATE, Guides.COMMENTS, Guides.MORE),
            keys(canDownload = false, hasChapters = true),
        )
        assertEquals(
            listOf(Guides.READ, Guides.SAVE, Guides.RATE, Guides.MORE),
            keys(canDownload = false, hasChapters = false),
        )
    }

    @Test
    fun `a button that is not there is passed over`() {
        val route = listOf("a", "b", "c")
        assertEquals("b", nextStep(route, "a") { true })
        assertEquals("c", nextStep(route, "a") { it != "b" })
        assertNull(nextStep(route, "b") { it != "c" })
        assertNull(nextStep(route, "c") { true })
        assertNull(nextStep(route, "gone") { true })
    }

    @Test
    fun `the label fits on every screen and never covers its button`() {
        // A phone, the outer screen of a foldable, the inner one, and a phone lying down.
        listOf(411 to 891, 344 to 882, 707 to 823, 891 to 411).forEach { (width, height) ->
            val area = IntRect(12, 36, width - 12, height - 36)
            val labelWidth = min(320, area.width)
            val hero = height * 6 / 10
            val buttons = listOf(
                IntRect(width - 64, 40, width - 12, 92),
                IntRect(20, hero - 70, width - 140, hero - 14),
                IntRect(width - 130, hero - 70, width - 74, hero - 14),
                IntRect(width - 70, height / 2 - 26, width - 18, height / 2 + 26),
                IntRect(14, height - 90, 80, height - 26),
                IntRect(width - 80, height - 90, width - 14, height - 26),
            )
            // The second one is the text at the largest size.
            buttons.forEach { button ->
                listOf(130, 420).forEach { textHeight ->
                    val label = IntSize(labelWidth, min(textHeight, labelRoom(button, labelWidth, area, 10)))
                    val place = IntRect(labelSpot(button, label, area, 10), label)
                    val case = "$width x $height, $button, $textHeight: $place"
                    assertTrue(place.left >= area.left && place.right <= area.right, case)
                    assertTrue(place.top >= area.top && place.bottom <= area.bottom, case)
                    assertFalse(place.overlaps(button), case)
                }
            }
        }
    }
}
