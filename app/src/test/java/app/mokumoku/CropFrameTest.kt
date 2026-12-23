package app.mokumoku

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.mokumoku.reader.CropFrame
import app.mokumoku.reader.Grip
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CropFrameTest {

    private val page = Size(1000f, 2000f)
    private val area = Rect(200f, 400f, 600f, 1000f)

    private fun drag(from: Offset, by: Offset) = CropFrame.drag(area, CropFrame.grip(area, from, 60f), by, page, 80f)

    @Test
    fun `drawing works towards any side and stays on the page`() {
        assertEquals(Rect(0f, 100f, 300f, 500f), CropFrame.between(Offset(300f, 500f), Offset(-50f, 100f), page))
    }

    @Test
    fun `the middle moves it whole`() {
        assertTrue(CropFrame.grip(area, area.center, 60f).isMove)
        assertEquals(Rect(230f, 380f, 630f, 980f), drag(area.center, Offset(30f, -20f)))
        assertEquals(Rect(600f, 1400f, 1000f, 2000f), drag(area.center, Offset(9000f, 9000f)))
        assertEquals(Rect(0f, 0f, 400f, 600f), drag(area.center, Offset(-9000f, -9000f)))
    }

    @Test
    fun `a corner moves two sides and an edge only one`() {
        assertEquals(Grip(left = false, top = false, right = true, bottom = true), CropFrame.grip(area, Offset(595f, 990f), 60f))
        assertEquals(Rect(200f, 400f, 650f, 1100f), drag(Offset(595f, 990f), Offset(50f, 100f)))
        assertEquals(Rect(190f, 400f, 600f, 1000f), drag(Offset(205f, 700f), Offset(-10f, 70f)))
    }

    @Test
    fun `outside, the nearest side follows from a distance`() {
        assertEquals(Rect(200f, 400f, 600f, 990f), drag(Offset(400f, 1500f), Offset(40f, -10f)))
        assertEquals(Rect(195f, 390f, 600f, 1000f), drag(Offset(10f, 10f), Offset(-5f, -10f)))
    }

    @Test
    fun `it does not turn inside out nor leave the page`() {
        assertEquals(Rect(200f, 400f, 280f, 480f), drag(Offset(600f, 1000f), Offset(-5000f, -5000f)))
        assertEquals(Rect(0f, 0f, 600f, 1000f), drag(Offset(200f, 400f), Offset(-5000f, -5000f)))
    }

    @Test
    fun `a small one can still be moved`() {
        val small = Rect(100f, 100f, 180f, 180f)
        assertTrue(CropFrame.grip(small, small.center, 60f).isMove)
        assertEquals(small, CropFrame.drag(small, Grip(true, true, false, false), Offset(40f, 40f), page, 80f))
    }
}
