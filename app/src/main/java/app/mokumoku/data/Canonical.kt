package app.mokumoku.data

import app.mokumoku.source.MangaDexNative
import app.mokumoku.source.MokuMemo
import com.aallam.similarity.NormalizedLevenshtein
import kotlinx.coroutines.CancellationException
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.text.Normalizer

/** One id per work, whatever source it is read from: AniList, then MangaDex, then its title. */
class CanonicalResolver(private val store: MokuStore, private val sourceManager: SourceManager) {

    private val similarity = NormalizedLevenshtein()

    /** Instant answer with what is already known. */
    fun peek(manga: Manga): String =
        MokuMemo.from(manga.memo).canonicalId ?: store.canonical.value[manga.key()] ?: titleId(manga.ogTitle)

    /** Asks MangaDex once when the source does not say which work it is. */
    suspend fun resolve(manga: Manga): String {
        MokuMemo.from(manga.memo).canonicalId?.let { return it }
        store.canonical.value[manga.key()]?.let { return it }
        val native = sourceManager.get(MangaDexNative.ID) as? MangaDexNative ?: return titleId(manga.ogTitle)
        return try {
            val wanted = normalize(manga.ogTitle)
            val match = native.findByTitle(manga.ogTitle)
                .map { (work, titles) -> work to titles.maxOf { similarity.similarity(wanted, normalize(it)) } }
                .filter { it.second >= THRESHOLD }
                .maxByOrNull { it.second }
                ?.first
            val id = match?.let { MokuMemo.from(it.memo).canonicalId } ?: titleId(manga.ogTitle)
            store.rememberCanonical(manga.key(), id)
            id
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            titleId(manga.ogTitle)
        }
    }

    private fun Manga.key() = "$source:$url"

    companion object {
        private const val THRESHOLD = 0.85

        private val ACCENTS = Regex("\\p{Mn}+")
        private val SIGNS = Regex("[^\\p{L}\\p{N}]+")

        fun normalize(title: String): String = plain(title) ?: Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
            .replace(ACCENTS, "")
            .replace(SIGNS, " ")
            .trim()

        /** The same for a title without accents or other alphabets, which are most, in a tenth of the time. */
        private fun plain(title: String): String? {
            val out = StringBuilder(title.length)
            for (char in title) {
                when (char) {
                    in 'a'..'z', in '0'..'9' -> out.append(char)
                    in 'A'..'Z' -> out.append(char + 32)
                    in '\u0000'..'\u007f' -> if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                    else -> return null
                }
            }
            return out.trimEnd().toString()
        }

        fun titleId(title: String): String = "t-" + normalize(title).replace(' ', '-').take(80).ifEmpty { "untitled" }
    }
}

fun Manga.toWorkRef(canonicalId: String) = WorkRef(
    canonicalId = canonicalId,
    title = title,
    coverUrl = thumbnailUrl,
    source = source,
    url = url,
)

/** The cover of a file on this device means nothing elsewhere, and its path is nobody's business. */
internal fun publicCover(url: String?) = url?.takeIf { it.startsWith("http") }
