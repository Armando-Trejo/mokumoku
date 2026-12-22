package app.mokumoku

import app.mokumoku.core.StartGuard
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class StartGuardTest {

    @Test
    fun `only closing on start several times in a row opens without the account`() {
        val once = StartGuard.failuresAfter(0, uptime = 900)
        StartGuard.shouldPause(once) shouldBe false
        StartGuard.shouldPause(StartGuard.failuresAfter(once, uptime = 900)) shouldBe true
    }

    @Test
    fun `an error after using the app for a while is not a failure to start`() {
        StartGuard.failuresAfter(1, uptime = 60_000) shouldBe 0
    }
}
