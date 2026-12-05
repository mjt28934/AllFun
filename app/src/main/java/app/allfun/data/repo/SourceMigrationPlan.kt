package app.allfun.data.repo

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ProgressEntity
import app.allfun.data.db.ReadingMarkEntity

/**
 * The decisions a source migration makes, separated from the writes that carry them out.
 *
 * [SourceMigration] has to move a media row, its chapters, progress, reading marks and
 * downloads. Every one of those is a database write, which cannot be exercised by a plain
 * unit test, and a migration that silently drops a reader's place or a downloaded chapter is
 * exactly the kind of bug nobody notices until they need it. So the "what moves where"
 * question is answered here, from rows that are already in memory, and the migration only
 * applies the answer.
 *
 * The matching rule is [SourceSwitch]'s: a chapter is the same chapter when its number
 * agrees, or its title does when the number is meaningless (specials and one-shots carry
 * `0`). Reusing it means a migration and a manual switch cannot disagree about what
 * "chapter 12" means.
 */
data class MigrationPlan(
    /** New chapter ids that were already read on the old source. */
    val readEpisodeIds: List<String>,
    /** The saved page, pointed at the chapter it became, or null if it did not survive. */
    val progress: ProgressMove?,
    /** Downloads whose chapter exists on the new source. */
    val downloads: List<DownloadMove>,
    /**
     * Downloads whose chapter has no match. Returned rather than deleted: the file is the
     * user's, and a provider dropping a chapter is not permission to throw it away.
     */
    val droppedDownloads: List<String>,
    /** Marks whose chapter id changed; a mark whose chapter vanished is not listed. */
    val marks: List<MarkMove>
) {

    /** `total` is already scaled to the new chapter's page count, so the caller writes it as is. */
    data class ProgressMove(val episodeId: String, val position: Long, val total: Long)

    data class DownloadMove(val oldKey: String, val unitId: String, val unitTitle: String)

    data class MarkMove(val markId: String, val episodeId: String)

    val touchedAnything: Boolean
        get() = readEpisodeIds.isNotEmpty() || progress != null || downloads.isNotEmpty()

    companion object {

        /**
         * Works out what survives when [oldEpisodes] are replaced by [newEpisodes].
         *
         * Nothing here reads or writes storage: the caller passes the rows it already loaded,
         * which also makes the plan the same every time it is computed for the same input.
         */
        fun between(
            oldEpisodes: List<EpisodeEntity>,
            newEpisodes: List<EpisodeEntity>,
            oldProgress: ProgressEntity?,
            oldDownloads: List<DownloadEntity>,
            oldMarks: List<ReadingMarkEntity>
        ): MigrationPlan {
            val oldById = oldEpisodes.associateBy { it.id }
            fun match(old: EpisodeEntity?) =
                old?.let { SourceSwitch.match(it, newEpisodes) }

            val read = oldEpisodes
                .filter { it.read }
                .mapNotNull { match(it)?.id }

            val progress = oldProgress?.let { saved ->
                val matched = match(oldById[saved.episodeId]) ?: return@let null
                // The stored position is a page index, and two providers can disagree about
                // a chapter's page count, so the fraction read is what transfers: 60% of
                // chapter 12 is 60% of it on either side.
                val total = matched.pageCount?.toLong()?.takeIf { it > 0L } ?: saved.total
                val position = if (saved.total > 0L && total > 0L) {
                    ((saved.position.toDouble() / saved.total) * total).toLong().coerceIn(0L, total)
                } else {
                    saved.position
                }
                ProgressMove(matched.id, position, total)
            }

            val moves = mutableListOf<DownloadMove>()
            val dropped = mutableListOf<String>()
            for (row in oldDownloads) {
                val matched = match(oldById[row.unitId])
                if (matched == null) {
                    dropped += row.key
                } else {
                    moves += DownloadMove(row.key, matched.id, matched.title)
                }
            }

            val marks = oldMarks.mapNotNull { mark ->
                val matched = match(oldById[mark.episodeId]) ?: return@mapNotNull null
                // A mark on a chapter that kept its id needs no write at all.
                if (mark.episodeId == matched.id) null else MarkMove(mark.id, matched.id)
            }

            return MigrationPlan(
                readEpisodeIds = read,
                progress = progress,
                downloads = moves,
                droppedDownloads = dropped,
                marks = marks
            )
        }
    }
}
