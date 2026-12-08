package app.allfun.ui.reader

/**
 * When a chapter counts as finished, and how far in that is.
 *
 * A chapter is finished when the reader has scrolled to the last of it, not when they have
 * merely arrived at the bottom of the text once: the page grows as images below the fold
 * decode, so a chapter whose end was reached on the first frame comes back a moment later.
 * Requiring the position to be at the very bottom *after* the document has settled is what
 * stops the "Next chapter" card appearing halfway through a long strip that had not loaded
 * yet.
 *
 * Kept apart from the screen, like [ChapterPreload], so the boundary is a test rather than
 * something discovered by scrolling.
 */
internal object ChapterEnd {

    /**
     * How close to the end counts as the end, in scroll mode. The page compares its own
     * position against this same number: the value is handed to the injected script, so
     * the rule here and the one in the document cannot drift apart.
     *
     * In scroll mode the last few percent contains the final paragraphs but also the bottom
     * padding under the chrome; treating 99% as "not finished yet" would leave a reader
     * pressing the card's Next with no card on screen. Zero is deliberately not enough: the
     * scroll handler rounds, and an idle page reports exactly 1.0 only once every scroll has
     * been delivered.
     */
    const val THRESHOLD = 0.998f

    /**
     * The same question for paged mode, where the page number is what is known.
     *
     * The last page is the end; an empty chapter has no end card worth showing.
     */
    fun reachedLastPage(page: Int, total: Int): Boolean = total > 0 && page >= total
}
