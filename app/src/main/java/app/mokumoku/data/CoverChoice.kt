package app.mokumoku.data

/**
 * The cover somebody chose for a favourite: the address of an official one, or "slot-date" for an image of their own.
 * There are as many slots as favourites, so what an account can store has a ceiling.
 */
object CoverChoice {
    const val SLOTS = 4
    private const val OFFICIAL = "https://uploads.mangadex.org/covers/"
    private val OWN = Regex("[0-3]-\\d{10,16}")

    /** Anything else that came in a profile is ignored: an address of somebody else's would tell them who looks. */
    fun valid(choice: String?) = choice?.takeIf { it.length < 300 && (isOfficial(it) || OWN.matches(it)) }

    fun isOfficial(choice: String) = choice.startsWith(OFFICIAL)

    fun slot(choice: String?): Int? = choice?.takeIf(OWN::matches)?.substringBefore('-')?.toInt()

    fun date(choice: String?): Long? = choice?.takeIf(OWN::matches)?.substringAfter('-')?.toLongOrNull()

    /** The slot that [replaced] leaves, or one that no favourite uses. */
    fun next(used: List<String?>, replaced: String?, now: Long): String {
        val taken = used.mapNotNull(::slot)
        val slot = slot(replaced) ?: (0 until SLOTS).firstOrNull { it !in taken } ?: 0
        return "$slot-$now"
    }
}
