package app.mokumoku.core

import android.content.Context
import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.activeNetworkState

enum class SaverImages(@StringRes val label: Int) {
    NEVER(R.string.moku_saver_never),
    MOBILE(R.string.moku_saver_mobile),
    ALWAYS(R.string.moku_saver_always),
}

/** What may be done with the connection of this moment. */
class DataUse(private val context: Context, private val preferences: MokuPreferences) {
    val isWifi get() = context.activeNetworkState().isWifi

    /** Pages of smaller size, as sent by the catalogue. */
    val smallPages: Boolean
        get() = when (preferences.saverImages.get()) {
            SaverImages.NEVER -> false
            SaverImages.MOBILE -> !isWifi
            SaverImages.ALWAYS -> true
        }

    /** Covers of full size and pages ahead are only fetched when they do not cost. */
    val isGenerous get() = isWifi && preferences.saverImages.get() != SaverImages.ALWAYS

    val chaptersAhead: Int
        get() = if (isWifi || preferences.preloadOnMobile.get()) preferences.preloadChapters.get() else 0

    fun pagesAhead(wanted: Int) = if (isWifi) wanted else wanted.coerceAtMost(MOBILE_PAGES)

    /** The queue waits for Wi-Fi when something in it was asked to do so. */
    fun needsWifi(queue: Collection<Long>, isWifiOnly: Boolean): Boolean {
        val ahead = preferences.preloaded.get()
        return queue.any { if (it.toString() in ahead) !preferences.preloadOnMobile.get() else isWifiOnly }
    }

    private companion object {
        const val MOBILE_PAGES = 4
    }
}
