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
    fun `the link of an add button brings its address`() {
        val address = "https://example.org/repo/index.min.json"
        SourceSetup.addressIn("tachiyomi://add-repo?url=$address") shouldBe address
        SourceSetup.addressIn("mihon://add-store?url=https%3A%2F%2Fexample.org%2Frepo%2Findex.min.json") shouldBe address
    }

    @Test
    fun `only the link of a repository fills itself in`() {
        SourceSetup.isRepository("tachiyomi://add-repo?url=https://example.org/repo/index.min.json") shouldBe true
        SourceSetup.isRepository("https://example.org/index.pb") shouldBe true
        SourceSetup.isRepository("https://example.org/video?v=1") shouldBe false
        SourceSetup.isRepository("hola") shouldBe false
    }

    @Test
    fun `what a friend shares arrives whole`() {
        val one = "https://example.org/repo/index.min.json"
        val two = "https://raw.githubusercontent.com/someone/list/main/index.pb"
        val link = SourceSetup.linkFor(listOf(one, two))!!
        SourceSetup.isRepository("Toca aquí: $link") shouldBe true
        SourceSetup.addressesIn("Toca aquí: $link") shouldBe listOf(one, two)
        SourceSetup.addressesIn("mokumoku://sources?url=" + link.substringAfter('#')) shouldBe listOf(one, two)
        SourceSetup.addressesIn("$one $two") shouldBe listOf(one, two)
        SourceSetup.ownersOf(link) shouldBe "example.org, github.com/someone"
    }

    private fun readme(slot: String) = "# MokuMoku\n\n[Web](https://example.org/web)\n\n## Ampliar catálogo\n\n$slot\n\n## Créditos\n\nhttps://example.org/credits\n"

    @Test
    fun `the link of the project is read from its place in the README`() {
        val address = "https://example.org/repo/index.min.json"
        listOf(
            address,
            "Enlace: $address",
            "[Enlace]($address)",
            "[$address]($address)",
            "<$address>",
            "`$address`",
            "```\n$address\n```",
            "<!-- Pega el enlace aquí -->\n$address\nPor el momento no hay enlace.",
        ).forEach { slot -> SourceSetup.addressesIn(SourceSetup.catalogIn(readme(slot))!!) shouldBe listOf(address) }
        SourceSetup.addressesIn(SourceSetup.catalogIn(readme(address).replace("\n", "\r\n"))!!) shouldBe listOf(address)
        SourceSetup.addressesIn(SourceSetup.catalogIn("## ampliar catalogo\n$address")!!) shouldBe listOf(address)
    }

    @Test
    fun `without a link in its place there is nothing, whatever other links there are`() {
        SourceSetup.catalogIn(readme("Por el momento no hay enlace.")) shouldBe null
        SourceSetup.catalogIn(readme("<!-- Ejemplo: https://example.org/index.pb -->")) shouldBe null
        SourceSetup.catalogIn(readme("")) shouldBe null
        SourceSetup.catalogIn("# MokuMoku\n\nhttps://example.org/index.pb") shouldBe null
        SourceSetup.catalogIn("") shouldBe null
    }

    @Test
    fun `the reminder waits two weeks after being put away and ends with the first source`() {
        val day = 24 * 60 * 60 * 1000L
        val now = 1_000 * day
        SourceSetup.shouldRemind(installed = 0, hiddenAt = 0, now = now) shouldBe true
        SourceSetup.shouldRemind(installed = 0, hiddenAt = now, now = now) shouldBe false
        SourceSetup.shouldRemind(installed = 0, hiddenAt = now - 13 * day, now = now) shouldBe false
        SourceSetup.shouldRemind(installed = 0, hiddenAt = now - 14 * day, now = now) shouldBe true
        SourceSetup.shouldRemind(installed = 1, hiddenAt = 0, now = now) shouldBe false
    }

    @Test
    fun `a private address is never shared`() {
        SourceSetup.linkFor(emptyList()) shouldBe null
        SourceSetup.linkFor(listOf("https://example.org/index.pb?token=abc", "https://me:key@example.org/index.pb")) shouldBe null
    }

    @Test
    fun `what is not a safe address is left out`() {
        SourceSetup.addressIn("hola") shouldBe null
        SourceSetup.addressIn("http://example.org/index.pb") shouldBe null
    }
}
