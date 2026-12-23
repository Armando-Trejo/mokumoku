package app.mokumoku

import app.mokumoku.data.LibrarySync
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibrarySyncTest {

    @Test
    fun `the address of a title comes back from what was noted`() {
        assertEquals(42L to "/manga/a/b", LibrarySync.address("3/10/42//manga/a/b"))
        assertEquals(-42L to "https://a.test/x?y=1/2", LibrarySync.address("0/0/-42/https://a.test/x?y=1/2"))
        assertNull(LibrarySync.address("3/10"))
        assertNull(LibrarySync.address(""))
    }

    @Test
    fun `one that waits for its source keeps its address`() {
        val waiting = LibrarySync.waiting(42L to "/manga/a")

        assertTrue(LibrarySync.isWaiting(waiting))
        assertFalse(LibrarySync.isWaiting("3/10/42//manga/a"))
        assertEquals(42L to "/manga/a", LibrarySync.address(waiting))
    }
}
