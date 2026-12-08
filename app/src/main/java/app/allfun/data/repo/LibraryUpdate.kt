package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.UnitStub

/**
 * Works out which chapters a provider has published that the shelf has not seen yet.
 *
 * The rule is one-directional on purpose: a chapter counts as new only if it is not already
 * stored. A provider that drops or renames a chapter therefore removes nothing from the
 * user's list, which also means saved progress can never point at a chapter that vanished
 * because of a background job the user did not ask for.
 *
 * When a provider re-numbers its whole list (a scanlation group re-uploading as a batch),
 * every chapter looks new. Reporting "300 new chapters" for a title the reader has already
 * finished is worse than saying nothing, so a result that large is treated as a re-numbering
 * rather than an update and reports nothing.
 */
object LibraryUpdate {

    /**
     * Above this share of an existing list, a check is assumed to be a re-numbering rather
     * than new releases. Real publishing increments by a handful at a time; even a bulk
     * upload of a newly licensed title rarely replaces more than three quarters of it.
     */
    const val RENUMBERING_SHARE = 0.75

    data class Result(
        /** Chapters that were not stored before, in the provider's order. */
        val added: List<UnitStub>,
        /** True when the list changed too much to be believed, so [added] is empty. */
        val looksRenumbered: Boolean
    ) {
        val isEmpty: Boolean get() = added.isEmpty()
    }

    /**
     * @param stored chapters already in the database, used only to recognise duplicates.
     * @param fetched what the provider returned just now.
     */
    fun added(stored: List<EpisodeEntity>, fetched: List<UnitStub>): Result {
        if (fetched.isEmpty()) return Result(emptyList(), looksRenumbered = false)
        if (stored.isEmpty()) return Result(fetched, looksRenumbered = false)

        val known = stored.mapNotNullTo(mutableSetOf()) { ChapterIdentity.key(it) }
        val storedUnitIds = stored.mapNotNullTo(mutableSetOf()) { it.sourceUnitId }
        val fresh = fetched.filter { unit ->
            if (unit.id in storedUnitIds) return@filter false
            // A chapter with no key (no number, no usable title) cannot be compared, so it is
            // not counted as new. Reporting it would add the same phantom chapter on every
            // check because nothing could ever recognise it later.
            val key = ChapterIdentity.key(unit) ?: return@filter false
            key !in known
        }
        if (fresh.isEmpty()) return Result(emptyList(), looksRenumbered = false)

        // A title whose stored chapters cannot be identified (no numbers, identical titles)
        // yields an empty `known` set, and every fetched chapter then looks new. That is a
        // broken comparison, not a huge update, so the share test also requires that the
        // stored list was readable in the first place.
        val readable = known.isNotEmpty()
        val tooMuch = readable && fresh.size.toDouble() / stored.size >= RENUMBERING_SHARE
        return if (tooMuch) Result(emptyList(), looksRenumbered = true)
        else Result(fresh, looksRenumbered = false)
    }

    /**
     * The count to show on a card. The stored value keeps already-reported chapters visible
     * across app restarts, and a check that finds nothing new must not quietly clear it: the
     * badge goes away when the title is opened, not when the next check happens to be quiet.
     *
     * [added] is counted against the chapters actually stored in the database, and a check
     * deliberately does not store what it found. So anything an earlier check already
     * reported is still part of [added] on the next run; adding the two counted the same
     * three chapters again every twelve hours. The fresh count already includes the old
     * ones, and the larger of the two is the honest badge.
     */
    fun nextCount(previous: Int, added: Int): Int =
        if (added <= 0) previous else maxOf(previous, added)

    /** Reading the title is what clears the badge, including a jump straight into a chapter. */
    fun countAfterOpen(): Int = 0

    /**
     * A one-line summary for the Updates screen and the notification. Titles are named in
     * the body so a single notification can describe a whole check.
     */
    fun summary(updated: List<MediaEntity>): String {
        if (updated.isEmpty()) return "No new chapters"
        val chapters = updated.sumOf { it.newChapterCount }
        val titles = updated.size
        return buildString {
            append(chapters)
            append(if (chapters == 1) " new chapter" else " new chapters")
            append(" in ")
            append(titles)
            append(if (titles == 1) " title" else " titles")
        }
    }
}
