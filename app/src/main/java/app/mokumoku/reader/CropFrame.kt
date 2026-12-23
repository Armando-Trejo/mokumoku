package app.mokumoku.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/** The sides of a selection that follow the finger. With none of them, all of it moves. */
internal data class Grip(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
    val isMove get() = !left && !top && !right && !bottom
}

/** A selection over a page, in the pixels of the page. */
internal object CropFrame {

    /** From one corner to the opposite one, whichever comes first. */
    fun between(one: Offset, other: Offset, page: Size): Rect {
        val a = one.within(page)
        val b = other.within(page)
        return Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
    }

    /**
     * What a finger that lands on [at] takes hold of. Near a side or beyond it, that side: nobody has to hit a corner
     * exactly, and the finger does not cover what it adjusts. A small selection keeps a middle to move it from.
     */
    fun grip(area: Rect, at: Offset, reach: Float): Grip {
        val x = min(reach, area.width / 4)
        val y = min(reach, area.height / 4)
        return Grip(
            left = at.x < area.left + x,
            top = at.y < area.top + y,
            right = at.x > area.right - x,
            bottom = at.y > area.bottom - y,
        )
    }

    /** [area] as it was when the finger landed, after moving [by]. It never leaves the page nor gets under [least]. */
    fun drag(area: Rect, grip: Grip, by: Offset, page: Size, least: Float): Rect {
        if (grip.isMove) {
            return area.translate(
                by.x.coerceIn(-area.left, max(-area.left, page.width - area.right)),
                by.y.coerceIn(-area.top, max(-area.top, page.height - area.bottom)),
            )
        }
        val width = min(least, area.width)
        val height = min(least, area.height)
        return Rect(
            left = if (grip.left) (area.left + by.x).coerceIn(0f, area.right - width) else area.left,
            top = if (grip.top) (area.top + by.y).coerceIn(0f, area.bottom - height) else area.top,
            right = if (grip.right) (area.right + by.x).coerceIn(area.left + width, page.width) else area.right,
            bottom = if (grip.bottom) (area.bottom + by.y).coerceIn(area.top + height, page.height) else area.bottom,
        )
    }

    private fun Offset.within(page: Size) = Offset(x.coerceIn(0f, page.width), y.coerceIn(0f, page.height))
}
