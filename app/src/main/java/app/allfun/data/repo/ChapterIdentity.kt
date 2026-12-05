package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.model.UnitStub

/**
 * What makes two chapters "the same chapter" when they come from different places.
 *
 * A chapter id embeds the media id, and the media id embeds the source id, so the same
 * chapter has a different id on every source. Chapter numbers are the one fact both sides
 * publish, so they identify a chapter when one exists. Sources disagree about the rest:
 * "Vol. 3 Ch. 12" against "Volume 3 Chapter 12", a trailing " - end", duplicated spacing.
 *
 * A numbered chapter also carries its season, because chapter 5 of season 2 is not chapter 5
 * of season 1. Number 0 is the convention for specials, one-shots and "Chapter 0", where the
 * number says nothing, so those fall back to the title.
 */
internal object ChapterIdentity {

    /** Spacing and punctuation differ between sources; only letters and digits are compared. */
    fun normaliseTitle(raw: String): String =
        raw.lowercase().filter { it.isLetterOrDigit() }

    /**
     * A stable key for one chapter, or null when neither the number nor the title can tell
     * it apart from another. Null entries are ignored by the callers rather than treated as
     * matches, so an unreadable chapter never hides a real one.
     *
     * Numbers are rounded to three decimals: sources publish "12.5" and "12.50", and a
     * floating-point comparison of the parsed forms must not disagree about that.
     */
    fun key(number: Double, season: Int, title: String): String? {
        if (number != 0.0) {
            val rounded = kotlin.math.round(number * 1000.0) / 1000.0
            return "n:$season:$rounded"
        }
        val normalised = normaliseTitle(title)
        // The season is part of the key here too: two shows can both have a special called
        // "Pilot", and treating them as one would hide a real new chapter.
        return if (normalised.isEmpty()) null else "t:$season:$normalised"
    }

    fun key(episode: EpisodeEntity): String? = key(episode.number, episode.season, episode.title)

    fun key(unit: UnitStub): String? = key(unit.number, unit.season, unit.title)
}
