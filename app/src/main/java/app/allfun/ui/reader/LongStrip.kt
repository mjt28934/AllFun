package app.allfun.ui.reader

/**
 * Which reader a chapter should open in, the way Komikku decides it.
 *
 * Komikku looks at a title's genres and gives manhwa, manhua and webtoon the long-strip
 * viewer without asking. AllFun defaulted everything to one vertical list, which is
 * right for a strip but wrong for a manga spread, and made the mode a decision the user
 * had to remember to make.
 *
 * The detection is deliberately narrow and safe to get wrong in one direction:
 *
 * - only a title with no reading-mode override of its own is affected, so a choice made
 *   in the reader is never overruled by a genre;
 * - a genre has to say webtoon, manhwa or manhua (any case) to count;
 * - when nothing matches, the user's global setting stands unchanged.
 *
 * Kept out of the screen so the rule is covered by a test rather than by opening titles
 * until one looks wrong.
 */
internal object LongStrip {

    /** Genres that mean "read this as a vertical scroll". */
    private val markers = listOf("webtoon", "manhwa", "manhua")

    fun isLongStrip(genres: List<String>): Boolean =
        genres.any { genre -> markers.any { marker -> genre.contains(marker, ignoreCase = true) } }

    /**
     * True when [genres] says long-strip *and* this title has no preference of its own.
     *
     * A title that carries its own reading mode is always obeyed: the override is the
     * more specific statement, and silently swapping a paged override for a scroll
     * because of a genre tag would undo a choice the user made on purpose.
     */
    fun shouldUseVertical(genres: List<String>, hasOwnMode: Boolean): Boolean =
        !hasOwnMode && isLongStrip(genres)
}
