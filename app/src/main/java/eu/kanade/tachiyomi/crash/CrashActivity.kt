package eu.kanade.tachiyomi.crash

import android.content.Intent
import android.os.Bundle
import androidx.core.view.WindowCompat
import app.mokumoku.core.StartGuard
import app.mokumoku.ui.shareError
import eu.kanade.presentation.crash.CrashScreen
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.view.setComposeContent

class CrashActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        val exception = GlobalExceptionHandler.getThrowableFromIntent(intent)
        setComposeContent {
            CrashScreen(
                exception = exception,
                // MOKU -->
                onRestartClick = {
                    startActivity(
                        Intent(this@CrashActivity, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                    )
                    finish()
                },
                onShareClick = { shareError(StartGuard.lastError(this) ?: StartGuard.describe(exception)) },
                // MOKU <--
            )
        }
    }

    // MOKU -->
    /** Left behind, it would come back instead of the app each time the icon is touched. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }
    // MOKU <--
}
