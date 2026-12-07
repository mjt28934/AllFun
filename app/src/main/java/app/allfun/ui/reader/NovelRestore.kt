package app.allfun.ui.reader

/**
 * What a novel chapter's layout should restore to, and when.
 *
 * A chapter document is laid out more than once. The first layout after the chapter is
 * opened wants the saved position (or the saved quote, which survives a provider
 * re-publishing the chapter with extra text at the top). Every later layout of the same
 * chapter is a reload - a rotation, or a WebView the system recreated - and wants where the
 * reader actually is now.
 *
 * Getting this wrong is not subtle: treating a reload as an opening scrolled the reader
 * back to the start of the chapter, and searching for the quote again fought the position
 * the reader had just been restored to. The rules are small enough to keep here, where a
 * unit test can pin them without a WebView.
 */
internal class NovelRestore {

    /** Set by [begin], consumed by the first [position] call. */
    private var openingTarget = 0f

    /** The passage a saved mark points at, searched for on the opening layout only. */
    private var openingQuote: String? = null

    /** True between [begin] and the first [position] call. */
    private var awaitingOpening = false

    /** True on the layout that [position] has just served as the opening one. */
    private var servingOpening = false

    /** Starts a chapter: the next layout is the opening one. */
    fun begin(target: Float, quote: String?) {
        openingTarget = target
        openingQuote = quote
        awaitingOpening = true
        servingOpening = false
    }

    /**
     * Where this layout should scroll to: the chapter's opening target on the first layout,
     * otherwise wherever the reader already is.
     */
    fun position(current: Float): Float {
        servingOpening = awaitingOpening
        awaitingOpening = false
        val value = if (servingOpening) openingTarget else current
        openingTarget = 0f
        return value
    }

    /**
     * The passage this layout should search for, or null when there is nothing to find.
     *
     * Only the opening layout searches. A reload has no selection to restore and would
     * otherwise jump away from the position [position] just returned.
     */
    fun quote(): String? {
        if (!servingOpening) return null
        servingOpening = false
        return openingQuote.also { openingQuote = null }
    }

    /**
     * Replaces the opening target once the loaded text has been used to resolve the saved
     * quote to a real position. Ignored after the opening layout, which has already read it.
     */
    fun refine(resolved: Float) {
        if (awaitingOpening) openingTarget = resolved
    }

    /** The quote an opening layout will look for; read before [refine] rewrites the target. */
    fun pendingQuote(): String? = openingQuote
}
