package app.mokumoku.source

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Asks a source for a title one at a time. Many refuse a second request for the same title while the first one goes on,
 * and its page, the search and whoever borrows its chapters can all need it at once.
 */
object OneAtATime {
    private class Turn(val mutex: Mutex = Mutex(), var users: Int = 0)

    private val turns = HashMap<String, Turn>()

    suspend fun <T> ask(source: Long, url: String, block: suspend () -> T): T {
        val key = "$source:$url"
        val turn = synchronized(turns) { turns.getOrPut(key) { Turn() }.also { it.users++ } }
        return try {
            turn.mutex.withLock { block() }
        } finally {
            synchronized(turns) { if (--turn.users == 0) turns.remove(key) }
        }
    }
}
