package app.mokumoku

import app.mokumoku.data.InCommon
import app.mokumoku.data.MokuProfile
import app.mokumoku.data.Taste
import app.mokumoku.data.WorkRef
import app.mokumoku.data.genresOf
import app.mokumoku.data.isCopyOf
import app.mokumoku.data.shownWorks
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.interactor.GetCustomMangaInfo
import tachiyomi.domain.manga.model.CustomMangaInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.CustomMangaRepository
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory

class TastesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun before() {
            // Manga reads custom info through Injekt
            Injekt.addSingletonFactory {
                GetCustomMangaInfo(
                    object : CustomMangaRepository {
                        override fun get(mangaId: Long) = null
                        override fun set(mangaInfo: CustomMangaInfo) = Unit
                        override fun keepOnly(mangaIds: Set<Long>) = Unit
                    },
                )
            }
        }
    }

    private fun work(id: String, title: String = id, source: Long = 1) = WorkRef(id, title, source = source, url = "/$id")
    private fun manga(title: String, genres: List<String>? = null, url: String = "/x") =
        Manga.create().copy(source = 9, url = url, ogTitle = title, ogGenre = genres)

    @Test
    fun `finds the same work under another id`() {
        val mine = Taste(listOf(work("a", "Pokémon Adventures")))
        val theirs = MokuProfile(favorites = listOf(work("b", "POKEMON  Adventures", source = 2)))
        mine.inCommonWith(theirs).works.map { it.canonicalId } shouldBe listOf("b")
    }

    @Test
    fun `counts a work once though it is a favourite and a recent read`() {
        val berserk = work("b", "Berserk")
        val profile = MokuProfile(favorites = listOf(berserk), reading = listOf(berserk, work("c", "Claymore")))
        profile.shownWorks().map { it.title } shouldBe listOf("Berserk", "Claymore")
        Taste(listOf(berserk)).inCommonWith(profile).works.size shouldBe 1
    }

    @Test
    fun `a title in common weighs more than two genres`() {
        val title = InCommon(works = listOf(work("a")))
        val genres = InCommon(genres = listOf("Action", "Drama"))
        (title.weight > genres.weight) shouldBe true
        InCommon().weight shouldBe 0
    }

    @Test
    fun `shares only the genres both like`() {
        val mine = Taste(emptyList(), setOf("Action", "Drama"))
        mine.inCommonWith(MokuProfile(genres = listOf("Drama", "Horror"))).genres shouldBe listOf("Drama")
        mine.inCommonWith(MokuProfile()).weight shouldBe 0
    }

    @Test
    fun `orders genres by how much they are read`() {
        val mangas = listOf(manga("a", listOf("Drama", "Action")), manga("b", listOf("Action")), manga("c", listOf("Unknown thing")))
        genresOf(mangas) shouldBe listOf("Action", "Drama")
    }

    @Test
    fun `recognizes a copy by source and address or by title`() {
        work("a", "Otro", source = 9).copy(url = "/x").isCopyOf(manga("Distinto")) shouldBe true
        work("a", "Vinland Saga").isCopyOf(manga("vinland saga", url = "/y")) shouldBe true
        work("a", "Vinland Saga").isCopyOf(manga("Blue Lock", url = "/y")) shouldBe false
    }
}
