package eu.kanade.tachiyomi.extension.api

import android.content.Context
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notify

class ExtensionUpdateNotifier(private val context: Context) {
    // MOKU: how many and what to do, instead of the names of all of them
    fun promptUpdates(count: Int) {
        context.notify(
            Notifications.ID_UPDATES_TO_EXTS,
            Notifications.CHANNEL_EXTENSIONS_UPDATE,
        ) {
            setContentTitle(
                if (count == 1) {
                    context.getString(R.string.moku_notice_one_source)
                } else {
                    context.getString(R.string.moku_notice_sources, count)
                },
            )
            setContentText(context.getString(R.string.moku_notice_sources_text))
            setContentIntent(NotificationReceiver.openExtensionsPendingActivity(context))
            setAutoCancel(true)
        }
    }

    fun dismiss() {
        context.cancelNotification(Notifications.ID_UPDATES_TO_EXTS)
    }
}
