package app.mokumoku.data

import androidx.compose.runtime.Immutable
import app.mokumoku.source.GenreTags
import tachiyomi.domain.manga.model.Manga

/**
 * The works and genres somebody likes, to find who likes the same.
 * A work has another id in each source, so it is also known by its title.
 */
class Taste(works: Collection<WorkRef>, val genres: Set<String> = emptySet()) {
    private val keys = works.flatMapTo(HashSet()) { listOf(it.canonicalId, CanonicalResolver.normalize(it.title)) } - ""

    /** Of what [other] shows in the profile, what is here too. */
    fun inCommonWith(other: MokuProfile) = InCommon(
        works = other.shownWorks().filter { it.canonicalId in keys || CanonicalResolver.normalize(it.title) in keys },
        genres = other.genres.orEmpty().filter { it in genres },
    )
}

/** What two people like. */
@Immutable
data class InCommon(val works: List<WorkRef> = emptyList(), val genres: List<String> = emptyList()) {
    /** A work says more about somebody than a genre. */
    val weight: Int get() = works.size * 3 + genres.size
}

/** Favourites and the readings chosen to be seen, each work once. */
fun MokuProfile.shownWorks(): List<WorkRef> = (favorites + reading.orEmpty()).distinctBy { CanonicalResolver.normalize(it.title) }

/** The genres of these works, the most frequent first. */
fun genresOf(mangas: List<Manga>): List<String> = mangas
    .flatMap { manga -> manga.genre.orEmpty().mapNotNull { GenreTags.find(it)?.name }.distinct() }
    .groupingBy { it }.eachCount().entries
    .sortedByDescending { it.value }
    .map { it.key }

/** The same work, whether from this source or from another. */
fun WorkRef.isCopyOf(manga: Manga): Boolean = (source == manga.source && url == manga.url) ||
    CanonicalResolver.normalize(title) == CanonicalResolver.normalize(manga.title)
