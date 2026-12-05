package app.allfun.ui.reader

/**
 * When to warm the next chapter.
 *
 * Readers move forward, so the useful moment to fetch the next chapter's page list is
 * a little before this one ends - early enough that the request is done by the time the
 * footer is reached, late enough that a reader who stops halfway never spends bandwidth
 * on a chapter they did not open. Kept apart from the view model so the boundary is
 * covered by a test instead of only by reading the condition.
 */
internal object ChapterPreload {

    /** Warm the next chapter with this many pages (or fewer) left. */
    const val TRIGGER_PAGES = 2

    fun shouldPrefetch(page: Int, total: Int): Boolean {
        if (total <= 0) return false
        return page >= total - TRIGGER_PAGES
    }
}
