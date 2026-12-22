package app.mokumoku.core

import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import eu.kanade.tachiyomi.R

/** Backgrounds. Colours are ARGB so that the reader and the widgets, which are not Compose, can use them too. */
enum class MokuMode(
    @StringRes val label: Int,
    @StringRes val summary: Int,
    val isDark: Boolean,
    val paper: Int,
    val ink: Int,
) {
    OLED(R.string.moku_mode_oled, R.string.moku_mode_oled_summary, true, 0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
    PAPER(R.string.moku_mode_paper, R.string.moku_mode_paper_summary, false, 0xFFFAF9F6.toInt(), 0xFF0A0A0A.toInt()),
    KINDLE(R.string.moku_mode_kindle, R.string.moku_mode_kindle_summary, false, 0xFFF5F2EB.toInt(), 0xFF1A1A1A.toInt()),
    SUMI(R.string.moku_mode_sumi, R.string.moku_mode_sumi_summary, true, 0xFF16171A.toInt(), 0xFFF1F0EC.toInt()),
    MIDNIGHT(R.string.moku_mode_midnight, R.string.moku_mode_midnight_summary, true, 0xFF0A1120.toInt(), 0xFFEAF0FB.toInt()),
    FOREST(R.string.moku_mode_forest, R.string.moku_mode_forest_summary, true, 0xFF0B1510.toInt(), 0xFFEAF3EC.toInt()),
    WINE(R.string.moku_mode_wine, R.string.moku_mode_wine_summary, true, 0xFF1A0B11.toInt(), 0xFFFBECEF.toInt()),
    PULP(R.string.moku_mode_pulp, R.string.moku_mode_pulp_summary, false, 0xFFE4E1DA.toInt(), 0xFF141414.toInt()),
    SAKURA(R.string.moku_mode_sakura, R.string.moku_mode_sakura_summary, false, 0xFFFBEDEF.toInt(), 0xFF2A1218.toInt()),
    MATCHA(R.string.moku_mode_matcha, R.string.moku_mode_matcha_summary, false, 0xFFEBF0E2.toInt(), 0xFF141C10.toInt()),
    SKY(R.string.moku_mode_sky, R.string.moku_mode_sky_summary, false, 0xFFE9F0F7.toInt(), 0xFF0E1826.toInt()),
    ;

    fun paper(warmth: Int): Int = if (this == KINDLE) MokuPaper.paperArgb(warmth) else paper
}

/** Colour of buttons, selections and halftone. [INK] keeps the app in black and white. */
enum class MokuAccent(@StringRes val label: Int, val argb: Int) {
    INK(R.string.moku_accent_ink, 0),
    SHU(R.string.moku_accent_shu, 0xFFE8432E.toInt()),
    MOMO(R.string.moku_accent_momo, 0xFFF0719B.toInt()),
    YAMABUKI(R.string.moku_accent_yamabuki, 0xFFF2A900.toInt()),
    WAKABA(R.string.moku_accent_wakaba, 0xFF5DAE4B.toInt()),
    ASAGI(R.string.moku_accent_asagi, 0xFF17A5A5.toInt()),
    AI(R.string.moku_accent_ai, 0xFF3D73E0.toInt()),
    FUJI(R.string.moku_accent_fuji, 0xFF8E6BE0.toInt()),
}

enum class Halftone(@StringRes val label: Int) {
    DOTS(R.string.moku_halftone_dots),
    LINES(R.string.moku_halftone_lines),
    CROSS(R.string.moku_halftone_cross),
    WAVES(R.string.moku_halftone_waves),
    NONE(R.string.moku_off),
}

object Contrast {
    const val TEXT = 4.5
    private const val STEPS = 40

    /**
     * The chosen colour, darkened or lightened towards the ink only as far as needed to be read over the paper.
     * Whatever the person mixes, buttons and texts stay legible.
     */
    fun legible(accent: Int, paper: Int, ink: Int, atLeast: Double = TEXT): Int {
        for (step in 0..STEPS) {
            val candidate = ColorUtils.blendARGB(accent, ink, step / STEPS.toFloat())
            if (ColorUtils.calculateContrast(candidate, paper) >= atLeast) return candidate
        }
        return ink
    }

    /** Black or white, whichever reads better over [color]. */
    fun over(color: Int): Int {
        val white = ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), color)
        val black = ColorUtils.calculateContrast(0xFF000000.toInt(), color)
        return if (white >= black) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }
}
