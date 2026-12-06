package app.allfun.ui.reader

/**
 * The shape a page placeholder should reserve before the image has decoded.
 *
 * A loaded page reports its own size, but nothing is known about the *next* page: a page
 * list is only ever URLs. Guessing 2:3 was badly wrong for webtoons, where a chapter is a
 * run of tall strips (around 1:18) behind a landscape title page, so every page that
 * scrolled into view shifted the list by thousands of pixels as it loaded.
 *
 * The fix is to learn from the pages that have already decoded. Webtoon chapters are
 * dominated by their tall strips, and the tall strips are the *smallest* width/height
 * ratio, so the chapter keeps the tallest ratio seen so far. A one-off banner page cannot
 * drag the estimate back to landscape once a strip has loaded.
 *
 * Kept apart from the screen so the arithmetic and the clamping are covered by a test
 * rather than only by scrolling: `Modifier.aspectRatio` throws on a non-positive ratio,
 * and a broken page size must never be able to do that.
 */
internal object PageAspect {

    /** Reserved before anything has loaded: an ordinary comic page. */
    const val DEFAULT = 2f / 3f

    /** A page twice as wide as it is tall; wider than any real page worth reserving for. */
    private const val WIDEST = 2f

    /** 48 screen-widths tall. Longer than any strip, short enough to keep the list sane. */
    private const val TALLEST = 1f / 48f

    /** The width/height ratio for a decoded page, or null when the size is unusable. */
    fun of(width: Int, height: Int): Float? =
        if (width > 0 && height > 0) {
            (width.toFloat() / height).coerceIn(TALLEST, WIDEST)
        } else {
            null
        }

    /**
     * Updates the chapter's estimate from one page that has just decoded.
     *
     * @param current the estimate so far, or 0 before any page has reported.
     */
    fun learn(current: Float, width: Int, height: Int): Float {
        val candidate = of(width, height) ?: return current
        if (current <= 0f) return candidate
        // Only a taller page moves the estimate, so a landscape banner cannot undo a
        // webtoon measurement and push the pages back into comic-shaped boxes.
        return minOf(current, candidate)
    }

    /** What a placeholder should reserve, falling back to [DEFAULT] when nothing is known. */
    fun resolve(learned: Float): Float = if (learned > 0f) learned else DEFAULT
}
