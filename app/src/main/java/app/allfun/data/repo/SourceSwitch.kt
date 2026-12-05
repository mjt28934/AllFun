package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ProgressEntity
import kotlin.math.roundToLong

/**
 * Carries a reader's place from one source to another.
 *
 * Two sources rarely agree on chapter ids: the id embeds the source, so the same chapter is
 * a different string on each side. Chapter numbers are the one thing both describe, and
 * they survive a switch, so the old chapter is matched to the new one by number first and
 * by title second (number is meaningless for one-shots and specials, which often carry a
 * bare `0`).
 *
 * The stored position is a page index, and two sources can disagree about a chapter's page
 * count, so the fraction read is what transfers. 60% of chapter 12 is 60% of chapter 12,
 * whether that is 12 of 20 pages or 18 of 30.
 */
object SourceSwitch {

    data class CarriedProgress(val episodeId: String, val position: Long, val total: Long)

    /** The chapter on the new source that corresponds to [old], or null if none does. */
    fun match(old: EpisodeEntity, candidates: List<EpisodeEntity>): EpisodeEntity? {
        val sameNumber = candidates.filter {
            it.season == old.season && it.number == old.number && old.number != 0.0
        }
        val numbered = sameNumber.chooseClosestTitle(old.title)
        if (numbered != null) return numbered
        // The title fallback still respects the season: two shows can both have an
        // "Episode 5", and carrying season 1's position into season 2 is worse than
        // starting the new chapter at the beginning.
        val titled = candidates.filter { it.season == old.season && sameTitle(it.title, old.title) }
        // Only trust a title when it is unique; a list of "Chapter 1" entries would
        // otherwise make the last one win.
        return titled.singleOrNull()
    }

    /**
     * Positions the reader in the matching chapter of [newEpisodes]. Null when the old
     * chapter has no counterpart, which leaves the new title at its normal start rather
     * than dropping the reader at a guessed page.
     */
    fun carryProgress(
        progress: ProgressEntity?,
        oldEpisodes: List<EpisodeEntity>,
        newEpisodes: List<EpisodeEntity>
    ): CarriedProgress? {
        progress ?: return null
        val old = oldEpisodes.firstOrNull { it.id == progress.episodeId } ?: return null
        val new = match(old, newEpisodes) ?: return null
        val total = new.pageCount?.toLong()?.takeIf { it > 0 } ?: progress.total
        val position = if (total > 0L) {
            ((progress.position.toDouble() / progress.total.coerceAtLeast(1L)) * total)
                .roundToLong()
                .coerceIn(0L, total)
        } else {
            0L
        }
        return CarriedProgress(episodeId = new.id, position = position, total = total)
    }

    /**
     * Chapters that were read on the old source and exist on the new one. Without this a
     * switch makes a finished title look untouched, because the read flag lives on the
     * chapter row and those rows are new.
     */
    fun readChapterIds(
        oldEpisodes: List<EpisodeEntity>,
        newEpisodes: List<EpisodeEntity>
    ): Set<String> {
        return oldEpisodes
            .filter { it.read }
            .mapNotNull { old -> match(old, newEpisodes)?.id }
            .toSet()
    }

    private fun List<EpisodeEntity>.chooseClosestTitle(title: String): EpisodeEntity? {
        if (isEmpty()) return null
        return firstOrNull { sameTitle(it.title, title) } ?: first()
    }

    /**
     * Titles differ in punctuation and spacing between sources ("Vol. 3 Ch. 12" against
     * "Volume 3 Chapter 12"), so only letters and digits are compared, lowercased.
     */
    private fun sameTitle(a: String, b: String): Boolean {
        val left = a.lowercase().filter { it.isLetterOrDigit() }
        val right = b.lowercase().filter { it.isLetterOrDigit() }
        return left.isNotEmpty() && left == right
    }
}
