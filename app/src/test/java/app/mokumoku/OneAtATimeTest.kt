package app.mokumoku

import app.mokumoku.source.OneAtATime
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class OneAtATimeTest {
    private var inside = 0
    private var most = 0

    private suspend fun request(source: Long, url: String) = OneAtATime.ask(source, url) {
        inside++
        most = maxOf(most, inside)
        delay(100)
        inside--
    }

    @Test
    fun `the same title of a source is asked once at a time`() = runTest {
        List(5) { async { request(1, "/a") } }.forEach { it.await() }
        most shouldBe 1
    }

    @Test
    fun `other titles and other sources do not wait`() = runTest {
        listOf(1L to "/a", 1L to "/b", 2L to "/a").map { (source, url) -> async { request(source, url) } }.forEach { it.await() }
        most shouldBe 3
    }

    @Test
    fun `a request that fails or is left gives its turn to the next one`() = runTest {
        runCatching { OneAtATime.ask(1, "/a") { error("down") } }
        val left = launch { OneAtATime.ask(1, "/a") { CompletableDeferred<Unit>().await() } }
        val next = async { OneAtATime.ask(1, "/a") { "answer" } }
        runCurrent()
        next.isCompleted shouldBe false
        left.cancel()
        next.await() shouldBe "answer"
    }
}
