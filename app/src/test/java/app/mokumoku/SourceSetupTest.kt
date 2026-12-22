package app.mokumoku

import app.mokumoku.data.SourceSetup
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SourceSetupTest {
    @Test
    fun `the address is found however it was copied`() {
        val address = "https://example.org/repo/index.min.json"
        SourceSetup.addressIn(address) shouldBe address
        SourceSetup.addressIn("Mira: $address.") shouldBe address
        SourceSetup.addressIn("https://example.org/repo/") shouldBe address
        SourceSetup.addressIn("https://github.com/a/b/blob/main/index.pb") shouldBe "https://github.com/a/b/raw/main/index.pb"
    }

    @Test
    fun `what is not a safe address is left out`() {
        SourceSetup.addressIn("hola") shouldBe null
        SourceSetup.addressIn("http://example.org/index.pb") shouldBe null
    }
}
