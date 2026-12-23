package app.mokumoku.data

/**
 * The cover somebody chose for a favourite: the address of an official one, or "slot-date" for an image of their own.
 * There are as many slots as favourites, so what an account can store has a ceiling.
 */
object CoverChoice {
    const val SLOTS = 4
    private const val OFFICIAL = "https://uploads.mangadex.org/covers/"
    private const val BANNER = "b-"
    private val OWN = Regex("[0-3]-\\d{10,16}")

    /** Anything else that came in a profile is ignored: an address of somebody else's would tell them who looks. */
    fun valid(choice: String?) = choice?.takeIf { it.length < 300 && (isOfficial(it) || OWN.matches(it)) }

    fun isOfficial(choice: String) = choice.startsWith(OFFICIAL)

    /** The banner of the profile is kept like one more cover. */
    fun banner(at: Long): String? = at.takeIf { it > 0 }?.let { BANNER + it }

    /** The name of the document that holds the image of [choice]. */
    fun place(choice: String): String? = if (choice.startsWith(BANNER)) "banner" else slot(choice)?.toString()

    fun slot(choice: String?): Int? = choice?.takeIf(OWN::matches)?.substringBefore('-')?.toInt()

    fun date(choice: String?): Long? = choice?.takeIf { OWN.matches(it) || it.startsWith(BANNER) }?.substringAfter('-')?.toLongOrNull()

    /** The favourites of the account, with the covers chosen here that it knows nothing about. */
    fun keepChosen(remote: List<WorkRef>, local: List<WorkRef>, isHere: (String) -> Boolean): List<WorkRef> {
        val chosen = local.associate { it.canonicalId to it.customCover }
        val taken = remote.mapNotNull { slot(it.customCover) }.toMutableSet()
        return remote.map { work ->
            val mine = chosen[work.canonicalId]?.takeIf { work.customCover == null } ?: return@map work
            val slot = slot(mine)
            if (slot != null && (!isHere(mine) || !taken.add(slot))) work else work.copy(customCover = mine)
        }
    }

    /** Puts [work] in [index] of the favourites. One that was already there changes places and keeps its cover. */
    fun withFavorite(favorites: List<WorkRef>, work: WorkRef, index: Int): List<WorkRef> {
        val from = favorites.indexOfFirst { it.canonicalId == work.canonicalId }
        val all = favorites.toMutableList()
        when {
            from >= 0 -> {
                val kept = work.copy(customCover = work.customCover ?: favorites[from].customCover)
                val to = index.coerceIn(0, favorites.lastIndex)
                all[from] = all[to]
                all[to] = kept
            }
            index in favorites.indices -> all[index] = work
            else -> all.add(work)
        }
        return all.take(SLOTS)
    }

    /** The slot that [replaced] leaves, or one that no favourite uses. */
    fun next(used: List<String?>, replaced: String?, now: Long): String {
        val taken = used.mapNotNull(::slot)
        val slot = slot(replaced) ?: (0 until SLOTS).firstOrNull { it !in taken } ?: 0
        return "$slot-$now"
    }
}
