package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewPropertyAnimator
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withTranslation
import androidx.core.view.isVisible
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import eu.kanade.tachiyomi.ui.reader.viewer.navigation.DisabledNavigation

class ReaderNavigationOverlayView(context: Context, attributeSet: AttributeSet) : View(context, attributeSet) {

    private var viewPropertyAnimator: ViewPropertyAnimator? = null

    private var navigation: ViewerNavigation? = null

    fun setNavigation(navigation: ViewerNavigation, showOnStart: Boolean) {
        val firstLaunch = this.navigation == null
        this.navigation = navigation
        invalidate()

        if (isVisible || (!showOnStart && firstLaunch) || navigation is DisabledNavigation) {
            return
        }

        viewPropertyAnimator = animate()
            .alpha(1f)
            .setDuration(FADE_DURATION)
            .withStartAction {
                isVisible = true
            }
            .withEndAction {
                viewPropertyAnimator = null
            }
        viewPropertyAnimator?.start()
    }

    // MOKU --> ink and paper, and each zone says what a touch there does
    /** In a manga read towards the left, the left side goes forward. */
    var isRightToLeft = false

    private val regionPaint = Paint()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 17 * resources.displayMetrics.scaledDensity
        typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.urbanist), Typeface.BOLD)
    }

    override fun onDraw(canvas: Canvas) {
        val navigation = navigation ?: return
        navigation.getRegions().forEach { region ->
            val rect = region.rectF
            val isMenu = region.type == NavigationRegion.MENU
            val isForward = when (region.type) {
                NavigationRegion.LEFT -> isRightToLeft
                NavigationRegion.RIGHT -> !isRightToLeft
                else -> region.type == NavigationRegion.NEXT
            }
            regionPaint.color = when {
                isMenu -> MENU
                isForward -> INK
                else -> PAPER
            }
            canvas.drawRect(rect.left * width, rect.top * height, rect.right * width, rect.bottom * height, regionPaint)
            val text = when {
                isMenu -> R.string.moku_zone_menu
                isForward -> R.string.moku_next_page
                else -> R.string.moku_previous_page
            }
            canvas.drawLabel(text, rect, if (isForward || isMenu) Color.WHITE else Color.BLACK)
        }
        if (navigation.getAction(PointF(.5f, .5f)) == NavigationRegion.MENU) {
            canvas.drawLabel(R.string.moku_zone_menu, RectF(.33f, .33f, .67f, .67f), Color.WHITE, isOnPage = true)
        }
    }

    private fun Canvas.drawLabel(@StringRes text: Int, rect: RectF, color: Int, isOnPage: Boolean = false) {
        val margin = 12 * resources.displayMetrics.density
        val space = (rect.width() * width - margin * 2).toInt().coerceAtLeast(1)
        textPaint.color = color
        val label = context.getString(text)
        val layout = StaticLayout.Builder.obtain(label, 0, label.length, textPaint, space)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        withTranslation(rect.left * width + margin, rect.centerY() * height - layout.height / 2f) {
            if (isOnPage) {
                regionPaint.color = MENU
                drawRoundRect(
                    -margin / 2,
                    -margin,
                    space + margin / 2,
                    layout.height + margin,
                    margin * 1.5f,
                    margin * 1.5f,
                    regionPaint,
                )
            }
            layout.draw(this)
        }
    }
    // MOKU <--

    override fun performClick(): Boolean {
        super.performClick()

        if (viewPropertyAnimator == null && isVisible) {
            viewPropertyAnimator = animate()
                .alpha(0f)
                .setDuration(FADE_DURATION)
                .withEndAction {
                    isVisible = false
                    viewPropertyAnimator = null
                }
            viewPropertyAnimator?.start()
        }

        return true
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        // Hide overlay if user start tapping or swiping
        performClick()
        return super.onTouchEvent(event)
    }
}

private const val FADE_DURATION = 1000L

// MOKU -->
private const val INK = 0xDE0A0A0A.toInt()
private const val PAPER = 0xE6FAF9F6.toInt()
private const val MENU = 0xCC3A3A3A.toInt()
// MOKU <--
