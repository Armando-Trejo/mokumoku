package app.mokumoku

import app.mokumoku.data.CoverChoice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CoverChoiceTest {

    @Test
    fun `only official covers and images of one's own are accepted`() {
        assertNotNull(CoverChoice.valid("https://uploads.mangadex.org/covers/a/b.jpg.512.jpg"))
        assertNotNull(CoverChoice.valid("2-1766450000000"))
        assertNull(CoverChoice.valid("https://uploads.mangadex.org.evil.test/covers/a.jpg"))
        assertNull(CoverChoice.valid("https://evil.test/pixel.gif"))
        assertNull(CoverChoice.valid("7-1766450000000"))
        assertNull(CoverChoice.valid("../../0-1766450000000"))
        assertNull(CoverChoice.valid(null))
    }

    @Test
    fun `a new image takes the place of the one it replaces, or a free one`() {
        val official = "https://uploads.mangadex.org/covers/a/b.jpg"
        assertEquals("1-1766450000009", CoverChoice.next(listOf("0-1766450000000", "1-1766450000001"), "1-1766450000001", 1766450000009))
        assertEquals("1-1766450000009", CoverChoice.next(listOf("0-1766450000000", "2-1766450000001", official, null), official, 1766450000009))
        assertEquals("0-1766450000009", CoverChoice.next(emptyList(), null, 1766450000009))
    }

    @Test
    fun `slot and date come back from the choice`() {
        assertEquals(3, CoverChoice.slot("3-1766450000000"))
        assertEquals(1766450000000, CoverChoice.date("3-1766450000000"))
        assertNull(CoverChoice.slot("https://uploads.mangadex.org/covers/a/b.jpg"))
    }
}
