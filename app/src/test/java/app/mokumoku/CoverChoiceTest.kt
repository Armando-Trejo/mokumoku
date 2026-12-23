package app.mokumoku

import app.mokumoku.data.CoverChoice
import app.mokumoku.data.WorkRef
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

    @Test
    fun `the banner has its own place`() {
        assertEquals("b-50", CoverChoice.banner(50))
        assertNull(CoverChoice.banner(0))
        assertNull(CoverChoice.banner(-50))
        assertEquals("banner", CoverChoice.place("b-50"))
        assertEquals("2", CoverChoice.place("2-1766450000000"))
        assertEquals(50L, CoverChoice.date("b-50"))
        assertNull(CoverChoice.valid("b-50"))
    }

    @Test
    fun `a cover chosen here is kept when the account knows nothing about it`() {
        val local = listOf(work("a", "0-1766450000000"), work("b", "1-1766450000000"), work("c", "https://uploads.mangadex.org/covers/c.jpg"))
        val remote = listOf(work("a"), work("b", "2-1766450000001"), work("c"), work("d"))

        val kept = CoverChoice.keepChosen(remote, local) { true }

        assertEquals(listOf("0-1766450000000", "2-1766450000001", "https://uploads.mangadex.org/covers/c.jpg", null), kept.map { it.customCover })
        assertNull(CoverChoice.keepChosen(remote, local) { false }.first().customCover)
        // The place is in use by another work of the account.
        assertNull(CoverChoice.keepChosen(listOf(work("a"), work("b", "0-1766450000001")), local) { true }.first().customCover)
    }

    @Test
    fun `choosing a favourite again keeps its cover, and no other is lost`() {
        val favorites = listOf(work("a", "0-1766450000000"), work("b"), work("c"))

        assertEquals(favorites, CoverChoice.withFavorite(favorites, work("a"), 0))
        val moved = CoverChoice.withFavorite(favorites, work("a"), 1)
        assertEquals(listOf("b", "a", "c"), moved.map { it.canonicalId })
        assertEquals("0-1766450000000", moved[1].customCover)
        assertEquals(listOf("a", "d", "c"), CoverChoice.withFavorite(favorites, work("d"), 1).map { it.canonicalId })
        assertEquals(listOf("a", "b", "c", "d"), CoverChoice.withFavorite(favorites, work("d"), 3).map { it.canonicalId })
    }

    private fun work(id: String, cover: String? = null) = WorkRef(canonicalId = id, title = id, customCover = cover)
}
