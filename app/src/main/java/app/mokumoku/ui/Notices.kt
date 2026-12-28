package app.mokumoku.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.mokumoku.theme.MokuTheme
import app.mokumoku.theme.Seal
import app.mokumoku.theme.TextAction
import app.mokumoku.theme.ToneFrom
import app.mokumoku.theme.colors
import app.mokumoku.theme.halftone
import app.mokumoku.theme.moku
import eu.kanade.tachiyomi.data.notification.Notifications

/**
 * Short messages with the look of the app. Every message of the app goes through here, also those of the original
 * engine, over any screen or sheet.
 */
object Notices : Application.ActivityLifecycleCallbacks {
    private const val SHORT = 2_600L
    private const val LONG = 4_200L

    private class Notice(val text: String, val until: Long)

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var activity: Activity? = null
    private var current: Notice? = null
    private var dialog: ComponentDialog? = null
    private var visible: MutableTransitionState<Boolean>? = null

    /** False when the app is not on screen, so that the caller uses the message of the system. */
    fun show(text: String, isLong: Boolean = false): Boolean {
        if (text.isBlank()) return true
        if (activity == null) return false
        main.post {
            val time = if (isLong || text.length > 60) LONG else SHORT
            current = Notice(text, SystemClock.uptimeMillis() + time)
            present()
        }
        return true
    }

    private fun present() {
        close()
        val host = activity ?: return
        val notice = current ?: return
        val left = notice.until - SystemClock.uptimeMillis()
        if (left <= 0 || host.isFinishing || host.isDestroyed) return
        val state = MutableTransitionState(false).apply { targetState = true }
        val bars = ViewCompat.getRootWindowInsets(host.window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())?.top ?: 0
        val window = ComponentDialog(host, android.R.style.Theme_Translucent_NoTitleBar)
        window.setCancelable(false)
        window.window?.apply {
            setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            setGravity(Gravity.TOP)
        }
        window.setContentView(
            ComposeView(host).apply {
                setContent {
                    MokuTheme {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val top = remember { with(density) { bars.toDp() } }
                        Box(Modifier.fillMaxWidth().padding(top = top + 8.dp), Alignment.TopCenter) {
                            AnimatedVisibility(
                                state,
                                enter = slideInVertically { -it } + fadeIn(),
                                exit = slideOutVertically { -it } + fadeOut(),
                            ) { NoticeCard(notice.text) }
                        }
                    }
                }
            },
        )
        if (runCatching { window.show() }.isFailure) return
        window.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        dialog = window
        visible = state
        main.postDelayed(hide, left)
    }

    private val hide = Runnable {
        visible?.targetState = false
        main.postDelayed(end, 350)
    }

    private val end = Runnable { close() }

    private fun close() {
        main.removeCallbacks(hide)
        main.removeCallbacks(end)
        dialog?.let { runCatching { it.dismiss() } }
        dialog = null
        visible = null
    }

    override fun onActivityResumed(activity: Activity) {
        this.activity = activity
        // A screen that says "saved" and closes: the message continues on the one behind.
        if (dialog == null && current != null) present()
    }

    override fun onActivityPaused(activity: Activity) {
        if (this.activity !== activity) return
        this.activity = null
        close()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** A strip of paper with ink border. */
@Composable
fun NoticeCard(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 460.dp)
            .clip(shape).background(colors.surfaceContainerHigh).halftone(ToneFrom.End, alpha = .5f)
            .border(moku.line, moku.lineColor, shape)
            .padding(start = 12.dp, end = if (action == null) 18.dp else 4.dp, top = 10.dp, bottom = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Seal("目", size = 30.dp, filled = true)
        Text(
            text,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onBackground,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (action != null) TextAction(action, onAction)
    }
}

/** Asked when it starts to be useful: on saving or downloading something, not on opening the app. */
@Composable
fun rememberNoticePermission(): () -> Unit {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return {}
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) launcher.launch(permission)
    }
}

/** Neither the app nor the phone lets the new chapters be announced. */
fun Context.areChapterNoticesBlocked(): Boolean {
    val manager = NotificationManagerCompat.from(this)
    return !manager.areNotificationsEnabled() ||
        manager.getNotificationChannel(Notifications.CHANNEL_NEW_CHAPTERS)?.importance == NotificationManager.IMPORTANCE_NONE
}

/** Lets the notices through: with the question of the system or, when it no longer asks, in the settings of the phone. */
@Composable
fun rememberNoticeUnlock(): () -> Unit {
    val context = LocalContext.current
    var askedAt by remember { mutableLongStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        // After two refusals the system answers by itself, without showing anything.
        if (!isGranted && SystemClock.elapsedRealtime() - askedAt < NOT_SHOWN) context.openNoticeSettings()
    }
    return {
        val isAsked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (isAsked) {
            askedAt = SystemClock.elapsedRealtime()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.openNoticeSettings()
        }
    }
}

private fun Context.openNoticeSettings() =
    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

private const val NOT_SHOWN = 400L
