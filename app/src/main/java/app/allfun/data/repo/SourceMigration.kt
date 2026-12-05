package app.allfun.data.repo

import app.allfun.data.Ids
import app.allfun.data.db.DownloadDao
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressDao
import app.allfun.data.db.ProgressEntity
import app.allfun.data.db.ReadingMarkDao
import app.allfun.data.model.UnitStub

/**
 * Moves a title from a dead source to a live one without losing the reader's data.
 *
 * Extensions break: a site changes its name, a repository is abandoned, an APK stops loading.
 * Without this, the only recovery is to delete the title and add it again, which throws away
 * every read marker, the saved page and every downloaded chapter. Komikku solves the same
 * problem with a background migration job and a wizard; this is the smaller version - one
 * title at a time, started by the user from the title's Sources sheet.
 *
 * The awkward part is the id scheme. `mediaId` is derived from `(sourceId, sourceKey)` and a
 * chapter id is derived from `(mediaId, unitId)`, so a new provider necessarily means new ids.
 * Keeping the old media id was the first design and it was wrong: the next refresh calls
 * `savePreview`, which derives the new id again, and the user would end up with the title
 * twice - one row that refreshes and one that still has their progress. So the row really does
 * move its id, and everything keyed to that id is re-pointed in the same pass: progress,
 * reading marks and download rows. The files on disk never move; only their rows do.
 *
 * Which chapter moves to which, and which downloads and marks survive, is decided by
 * [MigrationPlan] from rows already in memory. This class only applies that answer, so the
 * interesting part is unit tested without a database.
 */
class SourceMigration(
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    private val progressDao: ProgressDao,
    private val downloadDao: DownloadDao,
    private val readingMarkDao: ReadingMarkDao,
    private val library: LibraryRepository
) {

    /**
     * What a migration did, so the screen can report facts instead of a generic success.
     *
     * [droppedDownloads] names rows whose chapter no longer exists on the new source. They
     * are returned rather than deleted here: the caller owns the confirmation, and deleting
     * a user's file because a provider renamed a chapter is not something to do silently.
     */
    data class Report(
        val mediaId: String,
        val sourceName: String,
        val chaptersNow: Int,
        val chaptersStillRead: Int,
        val keptProgress: Boolean,
        val keptDownloads: Int,
        val droppedDownloads: List<String>
    )

    /**
     * Replaces [media]'s provider with the one that answered [newSourceId] for [newKey].
     *
     * [units] is the new provider's own chapter list, already fetched by the caller. Nothing
     * here does network work: a migration that failed halfway because a source went offline
     * would be worse than not starting, so the caller confirms the source first and this only
     * writes.
     */
    suspend fun migrate(
        media: MediaEntity,
        newSourceId: String,
        newSourceName: String,
        newKey: String,
        units: List<UnitStub>
    ): Report {
        val oldId = media.id
        val newId = Ids.media(newSourceId, newKey)
        if (newId == oldId) {
            // Same source and key: nothing to migrate. Reported as a no-op rather than
            // rewriting a row onto itself.
            return Report(newId, newSourceName, units.size, 0, false, 0, emptyList())
        }

        val oldEpisodes = episodeDao.forMedia(oldId)
        val oldDownloads = downloadDao.forMedia(oldId)
        val oldMarks = readingMarkDao.all().filter { it.mediaId == oldId }
        val plan = MigrationPlan.between(
            oldEpisodes = oldEpisodes,
            // Computed before the write, from the chapter ids the new units will produce.
            // Using the real rows afterwards would be the same list, but this way a unit
            // list that failed to save is caught by the plan instead of looking like a
            // migration that matched nothing.
            newEpisodes = units.mapIndexed { index, unit ->
                app.allfun.data.db.EpisodeEntity(
                    mediaId = newId,
                    id = Ids.episode(newId, unit.id),
                    orderIndex = index,
                    title = unit.title,
                    season = unit.season,
                    number = unit.number,
                    pageCount = unit.pageCount
                )
            },
            oldProgress = progressDao.get(oldId),
            oldDownloads = oldDownloads,
            oldMarks = oldMarks
        )

        // If the user already has this title from the new source, that row is the survivor;
        // otherwise the old row's facts carry over. Either way the row is written before the
        // old one is deleted, so an interruption leaves a complete title rather than none.
        val existing = mediaDao.byId(newId)
        val target = (existing ?: media).copy(
            id = newId,
            sourceId = newSourceId,
            sourceKey = newKey,
            totalUnits = units.size,
            inLibrary = media.inLibrary || existing?.inLibrary == true,
            favorite = media.favorite || existing?.favorite == true,
            addedAt = minOf(media.addedAt, existing?.addedAt ?: media.addedAt),
            updatedAt = System.currentTimeMillis(),
            // A different provider means a different chapter list, so the old badge no longer
            // describes anything real.
            newChapterCount = 0,
            lastCheckedAt = 0L
        )
        mediaDao.upsert(target)
        library.clearEpisodes(newId)
        library.replaceEpisodes(newId, units)

        for (id in plan.readEpisodeIds) episodeDao.setRead(newId, id, true)

        plan.progress?.let { moved ->
            progressDao.upsert(
                ProgressEntity(
                    mediaId = newId,
                    episodeId = moved.episodeId,
                    position = moved.position,
                    total = moved.total
                )
            )
        }
        for (row in plan.downloads) {
            downloadDao.remapUnit(
                oldKey = row.oldKey,
                mediaId = newId,
                key = downloadKey(newId, row.unitId),
                unitId = row.unitId,
                unitTitle = row.unitTitle
            )
        }
        // A mark names a chapter id that is about to stop existing, so it is re-pointed by the
        // same match. A mark whose chapter vanished keeps its quote but is still moved to the
        // new title, because the text is the user's and the old row is about to cascade away.
        val movedEpisode = plan.marks.associate { it.markId to it.episodeId }
        for (mark in oldMarks) {
            readingMarkDao.upsert(
                mark.copy(
                    mediaId = newId,
                    episodeId = movedEpisode[mark.id] ?: mark.episodeId
                )
            )
        }

        // Deleting the old row cascades its old episodes and old progress. Every row that
        // mattered was re-pointed above, so nothing the user can see is lost here.
        mediaDao.delete(oldId)

        return Report(
            mediaId = newId,
            sourceName = newSourceName,
            chaptersNow = units.size,
            chaptersStillRead = plan.readEpisodeIds.size,
            keptProgress = plan.progress != null,
            keptDownloads = plan.downloads.size,
            droppedDownloads = plan.droppedDownloads
        )
    }

    /**
     * Library titles whose source cannot be loaded.
     *
     * A title is stranded when its extension fails to load or was removed while rows still
     * point at it. Both leave a row that cannot be refreshed, which is exactly the set worth
     * offering a migration for. [isLoadable] is probed once per source, not once per title: a
     * dead extension with forty titles would otherwise be loaded forty times.
     */
    suspend fun strandedTitles(isLoadable: suspend (String) -> Boolean): List<MediaEntity> {
        val library = mediaDao.libraryForUpdate()
        val loadable = mutableMapOf<String, Boolean>()
        return library.filter { row ->
            val ok = loadable.getOrPut(row.sourceId) {
                runCatching { isLoadable(row.sourceId) }.getOrDefault(false)
            }
            !ok
        }
    }

    private fun downloadKey(mediaId: String, unitId: String) = "$mediaId|$unitId"
}
