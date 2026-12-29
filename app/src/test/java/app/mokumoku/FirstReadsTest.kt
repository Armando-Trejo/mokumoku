package app.mokumoku

import app.mokumoku.data.FirstReads
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore

class FirstReadsTest {
    private val reads = FirstReads(InMemoryPreferenceStore.InMemoryPreference("reads", null, emptySet()))

    @Test
    fun `the first time stays, whatever comes later`() {
        reads.keep(1, 10, 500)
        reads.keep(1, 10, 900)
        reads.keep(2, 20, 0)
        reads.all() shouldBe mapOf(10L to 500L)
    }

    @Test
    fun `forgetting a work takes only its own`() {
        reads.keep(1, 10, 500)
        reads.keep(2, 20, 700)
        reads.forget(listOf(1))
        reads.all() shouldBe mapOf(20L to 700L)
    }
}
