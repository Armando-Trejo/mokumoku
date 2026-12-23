package eu.kanade.tachiyomi.ui.more

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.mokumoku.ui.WelcomeContent
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.base.BasePreferences
import eu.kanade.presentation.util.Screen
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// MOKU: the tour of MokuMoku instead of the setup guide
class OnboardingScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val basePreferences = remember { Injekt.get<BasePreferences>() }
        val shownOnboardingFlow by basePreferences.shownOnboardingFlow.collectAsState()

        BackHandler(enabled = !shownOnboardingFlow) {
            // Prevent exiting if onboarding hasn't been completed
        }

        WelcomeContent(isFirstTime = true) {
            basePreferences.shownOnboardingFlow.set(true)
            navigator.pop()
            // MOKU: the link that opened the app
            next?.let(navigator::push)
            next = null
        }
    }

    // MOKU
    companion object {
        var next: cafe.adriel.voyager.core.screen.Screen? = null
    }
}
