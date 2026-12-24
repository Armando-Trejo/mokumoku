package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.core.graphics.ColorUtils
import com.google.android.material.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerViewer
import eu.kanade.tachiyomi.util.system.dpToPx

/**
 * A button class to be used by child views of the pager viewer. All tap gestures are handled by
 * the pager, but this class disables that behavior to allow clickable buttons.
 */
class ReaderButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = R.attr.materialButtonStyle,
) : MaterialButton(context, attrs, defStyleAttr) {

    var viewer: PagerViewer? = null

    // MOKU -->
    init {
        wearPlain()
    }
    // MOKU <--

    override fun onTouchEvent(event: MotionEvent): Boolean {
        viewer?.pager?.setGestureDetectorEnabled(false)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            viewer?.pager?.setGestureDetectorEnabled(true)
        }
        return super.onTouchEvent(event)
    }
}

// MOKU -->
/** The colour of the text around it and a thin edge: the ones of the library come out magenta over the reader. */
fun MaterialButton.wearPlain() {
    val ink = MaterialColors.getColor(this, R.attr.colorOnSurface)
    setTextColor(ink)
    backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
    rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 0x33))
    strokeColor = ColorStateList.valueOf(ink)
    strokeWidth = 1.dpToPx
    cornerRadius = 0
}
// MOKU <--
