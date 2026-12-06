package app.allfun.data.repo

import app.allfun.data.Ids
import app.allfun.data.db.DownloadDao
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaDao
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressDao
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaKind
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.model.UnitStub
import kotlinx.coroutines.flow.Flow

/**
 * Single write path for everything that ends up on the shelf, whichever source it came from.
 */
class LibraryRepository(
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    private val progressDao: ProgressDao? = null,
    private val downloadDao: DownloadDao? = null
) {
    fun observeLibrary(): Flow<List<MediaEntity>> = mediaDao.observeLibrary()

    /** Titles the background check found new chapters for, newest first. */
    fun observeNewChapters(): Flow<List<MediaEntity>> = mediaDao.observeNewChapters()

    /** Snapshot of the shelf in check order: least recently checked first. */
    suspend fun libraryForUpdate(): List<MediaEntity> = mediaDao.libraryForUpdate()
    fun observeLibraryWithProgress() = mediaDao.observeLibraryWithProgress()
    fun observeContinue() = mediaDao.observeContinue()
    fun observeMedia(id: String): Flow<MediaEntity?> = mediaDao.observeById(id)
    fun observeEpisodes(mediaId: String): Flow<List<EpisodeEntity>> =
        episodeDao.observeForMedia(mediaId)

    suspend fun media(id: String): MediaEntity? = mediaDao.byId(id)
    suspend fun episodes(mediaId: String): List<EpisodeEntity> = episodeDao.forMedia(mediaId)
    suspend fun episode(mediaId: String, episodeId: String): EpisodeEntity? =
        episodeDao.one(mediaId, episodeId)

    suspend fun searchInLibrary(query: String): List<MediaEntity> =
        mediaDao.searchLibrary(query)

    suspend fun libraryCount(): Int = mediaDao.libraryCount()

    suspend fun hasItemsFrom(sourceId: String): Boolean = mediaDao.bySource(sourceId).isNotEmpty()

    suspend fun setInLibrary(id: String, value: Boolean) =
        mediaDao.setInLibrary(id, value, System.currentTimeMillis())

    suspend fun setFavorite(id: String, value: Boolean) =
        mediaDao.setFavorite(id, value, System.currentTimeMillis())

    suspend fun toggleFavorite(id: String) {
        val current = mediaDao.byId(id) ?: return
        mediaDao.setFavorite(id, !current.favorite, System.currentTimeMillis())
    }

    suspend fun toggleLibrary(id: String) {
        val current = mediaDao.byId(id) ?: return
        mediaDao.setInLibrary(id, !current.inLibrary, System.currentTimeMillis())
    }

    suspend fun touchOpened(id: String) = mediaDao.touchOpened(id, System.currentTimeMillis())

    suspend fun delete(id: String) = mediaDao.delete(id)

    suspend fun setCover(id: String, cover: String?) = mediaDao.setCover(id, cover)

    /**
     * Stores a detail page (and its chapter/episode list) before navigation, so every
     * screen downstream can work from the database instead of holding source objects.
     * Returns the media id to navigate to.
     */
    suspend fun savePreview(
        sourceId: String,
        sourceType: SourceType,
        details: MediaDetails,
        units: List<UnitStub>
    ): String {
        val mediaId = Ids.media(sourceId, details.key)
        val existing = mediaDao.byId(mediaId)
        val kind = details.kind ?: when (sourceType) {
            SourceType.MANGA -> MediaKind.MANGA
            SourceType.NOVEL -> MediaKind.NOVEL
            SourceType.VIDEO -> MediaKind.MOVIE
        }

        // Catalogue-only addons declare `catalog` but not `meta`, so a film opened from
        // their card arrives with no unit. A movie is playable from its own id, so keep
        // one unit instead of leaving the detail page with a disabled Play button.
        val playableUnits = if (units.isEmpty() && kind == MediaKind.MOVIE) {
            listOfNotNull(fallbackMovieUnit(details))
        } else {
            units
        }

        val media = MediaEntity(
            id = mediaId,
            kind = kind,
            sourceId = sourceId,
            sourceKey = details.key,
            title = details.title,
            author = details.author ?: existing?.author,
            artist = details.artist ?: existing?.artist,
            description = details.description ?: existing?.description,
            coverUrl = details.coverUrl ?: existing?.coverUrl,
            backdropUrl = details.backdropUrl ?: existing?.backdropUrl,
            status = details.status ?: existing?.status,
            year = details.year ?: existing?.year,
            genres = details.genres.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: existing?.genres.orEmpty(),
            cast = details.cast.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: existing?.cast.orEmpty(),
            totalUnits = playableUnits.size
                .takeIf { it > 0 }
                ?: (details.totalUnits ?: existing?.totalUnits ?: 0),
            unitLabel = details.unitLabel ?: kind.unit,
            inLibrary = existing?.inLibrary ?: false,
            favorite = existing?.favorite ?: false,
            addedAt = existing?.addedAt ?: System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            lastOpenedAt = existing?.lastOpenedAt,
            memo = details.sourceMemo ?: existing?.memo,
            // Both belong to the background check, not to the metadata just fetched. A
            // detail-page refresh would otherwise reset the badge and the rotation order on
            // every open, and the badge is cleared deliberately by the screen instead.
            newChapterCount = existing?.newChapterCount ?: 0,
            lastCheckedAt = existing?.lastCheckedAt ?: 0L
        )
        mediaDao.upsert(media)
        saveEpisodes(mediaId, playableUnits)
        return mediaId
    }

    /**
     * Guarantees a playable unit for a film whose catalogue addon cannot answer `meta`.
     * Returns false for anything else, so series still need a real episode list.
     */
    suspend fun ensurePlayableUnit(mediaId: String): Boolean {        val media = mediaDao.byId(mediaId) ?: return false
        if (media.kind != MediaKind.MOVIE) return false
        if (episodeDao.forMedia(mediaId).isNotEmpty()) return false
        val unit = fallbackMovieUnit(
            MediaDetails(key = media.sourceKey, title = media.title)
        ) ?: return false
        saveEpisodes(mediaId, listOf(unit))
        mediaDao.upsert(
            media.copy(totalUnits = 1, unitLabel = media.kind.unit)
        )
        return true
    }

    /** The catalogue id is also the stream id for a film (`movie|tt…` → `tt…`). */
    private fun fallbackMovieUnit(details: MediaDetails): UnitStub? {
        val streamId = details.key.substringAfter('|', details.key).trim()
        if (streamId.isBlank()) return null
        return UnitStub(
            id = streamId,
            index = 0,
            title = details.title.ifBlank { "Feature" },
            url = streamId
        )
    }

    suspend fun saveEpisodes(mediaId: String, units: List<UnitStub>) {
        replaceEpisodes(mediaId, units)
    }

    /**
     * Replaces the unit list of [mediaId] from [units], carrying the read markers over.
     *
     * This is the same write a refresh uses, exposed by name because a source migration also
     * needs it: the chapter ids are derived from [mediaId] plus the unit id, so as long as the
     * media row is kept the downloads keyed by those ids keep pointing at the right chapters.
     */
    suspend fun replaceEpisodes(mediaId: String, units: List<UnitStub>) {
        if (units.isEmpty()) return
        val existing = episodeDao.forMedia(mediaId)
        // Refreshes replace rows, so carry the read marker over or every update would
        // make the whole chapter list unread again.
        val readIds = existing
            .filter { it.read }
            .mapTo(mutableSetOf()) { it.id }
        val keep = units.mapTo(mutableSetOf()) { unit -> Ids.episode(mediaId, unit.id) }
        // A chapter the provider no longer lists can still be the reader's current place or
        // a saved download. Keeping those rows avoids orphaning progress and files; every
        // other stale row is removed so a provider that re-ids its chapters does not leave
        // a duplicate list behind.
        keep += readIds
        progressDao?.get(mediaId)?.episodeId?.let { keep += it }
        downloadDao?.forMedia(mediaId)?.forEach { keep += it.unitId }
        episodeDao.upsertAll(
            units.map { unit ->
                val episodeId = Ids.episode(mediaId, unit.id)
                EpisodeEntity(
                    mediaId = mediaId,
                    id = episodeId,
                    orderIndex = unit.index,
                    title = unit.title,
                    season = unit.season,
                    number = unit.number,
                    url = unit.url,
                    payload = unit.payload,
                    durationMs = unit.durationMs,
                    pageCount = unit.pageCount,
                    sourceUnitId = unit.id,
                    memo = unit.memo,
                    read = episodeId in readIds
                )
            }
        )
        val stale = existing.map { it.id }.filterNot { it in keep }
        // Chunked because a very long series can exceed SQLite's bind-variable limit.
        stale.chunked(500).forEach { episodeDao.deleteByIds(mediaId, it) }
    }

    /** Moves a title to the back of the update rotation after a skipped or failed check. */
    suspend fun markChecked(mediaId: String, now: Long = System.currentTimeMillis()) =
        mediaDao.setLastCheckedAt(mediaId, now)

    /**
     * Deletes a chapter list without touching the title or its reader data.
     *
     * A migrated source publishes a different chapter url for every unit, so the old rows
     * are stale and would double the list. Progress and downloads point at the chapters that
     * were migrated, so they are re-pointed separately; this only removes the rows.
     */
    suspend fun clearEpisodes(mediaId: String) = episodeDao.deleteForMedia(mediaId)

    suspend fun setEpisodeRead(mediaId: String, episodeId: String, read: Boolean) =
        episodeDao.setRead(mediaId, episodeId, read)

    /**
     * Counts how many chapters a provider has published that are not stored yet. The rows
     * themselves are not written: a check that ran in the background must not re-order the
     * user's chapter list, and the detail page fetches and saves the authoritative list the
     * moment the title is opened.
     *
     * @return the number of new chapters, or 0 when nothing is new.
     */
    suspend fun recordUpdate(mediaId: String, fetched: List<UnitStub>, now: Long): Int {
        val stored = episodeDao.forMedia(mediaId)
        val result = LibraryUpdate.added(stored, fetched)
        val previous = mediaDao.byId(mediaId)?.newChapterCount ?: 0
        val count = LibraryUpdate.nextCount(previous, result.added.size)
        if (result.added.isNotEmpty()) {
            mediaDao.setNewChapterCount(mediaId, count)
            mediaDao.touchUpdated(mediaId, now)
        }
        mediaDao.setLastCheckedAt(mediaId, now)
        return result.added.size
    }

    /** Clears the new-chapter badge; called when the title's detail page is opened. */
    suspend fun clearNewChapters(mediaId: String) {
        val current = mediaDao.byId(mediaId) ?: return
        if (current.newChapterCount == 0) return
        mediaDao.setNewChapterCount(mediaId, LibraryUpdate.countAfterOpen())
    }

    /**
     * Marks the chapters [episodeIds] read for [mediaId]. Used when carrying progress to a
     * new source, where several rows change at once and a per-row write would be a burst
     * of small transactions.
     */
    suspend fun markEpisodesRead(mediaId: String, episodeIds: Set<String>) {
        episodeIds.forEach { id -> episodeDao.setRead(mediaId, id, true) }
    }

    suspend fun setAllEpisodesRead(mediaId: String, read: Boolean) =
        episodeDao.setAllRead(mediaId, read)

    suspend fun stubFor(media: MediaEntity) = MediaStub(
        key = media.sourceKey,
        title = media.title,
        coverUrl = media.coverUrl,
        subtitle = media.author
    )
}
