package app.allfun.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import app.allfun.data.model.MediaKind
import kotlinx.coroutines.flow.Flow

/** Media joined with its most recent progress entry. */
data class ContinueRow(
    @Embedded val media: MediaEntity,
    val progressEpisodeId: String,
    val progressPosition: Long,
    val progressTotal: Long,
    val progressUpdatedAt: Long
) {
    val fraction: Float
        get() = if (progressTotal <= 0L) 0f
        else (progressPosition.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
}

/** Library row with optional progress; media without progress have null fields. */
data class LibraryRow(
    @Embedded val media: MediaEntity,
    val progressEpisodeId: String?,
    val progressPosition: Long?,
    val progressTotal: Long?
) {
    val fraction: Float?
        get() {
            val total = progressTotal ?: return null
            val position = progressPosition ?: return null
            return if (total <= 0L) null
            else (position.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

/** A chapter the user actually opened, newest first, for the reading activity surface. */
data class RecentChapterRow(
    val mediaId: String,
    val mediaTitle: String,
    val mediaKind: MediaKind,
    val episodeId: String,
    val episodeTitle: String?,
    val position: Long,
    val total: Long,
    val updatedAt: Long
) {
    val fraction: Float
        get() = if (total <= 0L) 0f
        else (position.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

/** A saved passage or note joined with the title and chapter it belongs to. */
data class ReadingMarkRow(
    @Embedded val mark: ReadingMarkEntity,
    val mediaTitle: String,
    val mediaKind: MediaKind,
    val chapterTitle: String?
)

@Dao
interface MediaDao {
    @Upsert
    suspend fun upsert(media: MediaEntity)

    @Upsert
    suspend fun upsertAll(items: List<MediaEntity>)

    @Query("SELECT * FROM media WHERE inLibrary = 1 ORDER BY updatedAt DESC")
    fun observeLibrary(): Flow<List<MediaEntity>>

    /**
     * One snapshot of the shelf for the background check. Ordered by when each title was
     * last checked, so a capped run rotates through the whole library instead of asking the
     * same first fifty every time.
     */
    @Query(
        "SELECT * FROM media WHERE inLibrary = 1 AND kind IN ('MANGA', 'NOVEL') " +
            "ORDER BY lastCheckedAt, addedAt"
    )
    suspend fun libraryForUpdate(): List<MediaEntity>

    @Query("UPDATE media SET newChapterCount = :count WHERE id = :id")
    suspend fun setNewChapterCount(id: String, count: Int)

    @Query("UPDATE media SET lastCheckedAt = :now WHERE id = :id")
    suspend fun setLastCheckedAt(id: String, now: Long)

    /** Moves a title to the top of "Recently updated" once it really gained chapters. */
    @Query("UPDATE media SET updatedAt = :now WHERE id = :id")
    suspend fun touchUpdated(id: String, now: Long)

    @Query("SELECT * FROM media WHERE inLibrary = 1 AND newChapterCount > 0 ORDER BY updatedAt DESC")
    fun observeNewChapters(): Flow<List<MediaEntity>>

    @Query(
        """
        SELECT m.*, p.episodeId AS progressEpisodeId, p.position AS progressPosition,
               p.total AS progressTotal
        FROM media m LEFT JOIN progress p ON p.mediaId = m.id
        WHERE m.inLibrary = 1
        ORDER BY m.updatedAt DESC
        """
    )
    fun observeLibraryWithProgress(): Flow<List<LibraryRow>>

    @Query("SELECT * FROM media WHERE id = :id")
    fun observeById(id: String): Flow<MediaEntity?>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun byId(id: String): MediaEntity?

    @Query("SELECT * FROM media WHERE sourceId = :sourceId ORDER BY title COLLATE NOCASE")
    suspend fun bySource(sourceId: String): List<MediaEntity>

    @Query("SELECT * FROM media WHERE inLibrary = 1 AND title LIKE '%' || :q || '%' ORDER BY title COLLATE NOCASE LIMIT 60")
    suspend fun searchLibrary(q: String): List<MediaEntity>

    @Query("UPDATE media SET inLibrary = :value, updatedAt = :now WHERE id = :id")
    suspend fun setInLibrary(id: String, value: Boolean, now: Long)

    @Query("UPDATE media SET favorite = :value, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: String, value: Boolean, now: Long)

    @Query("UPDATE media SET lastOpenedAt = :time WHERE id = :id")
    suspend fun touchOpened(id: String, time: Long)

    @Query("UPDATE media SET coverUrl = :cover WHERE id = :id")
    suspend fun setCover(id: String, cover: String?)

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM media WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: String)

    @Query("SELECT id FROM media WHERE sourceId = :sourceId AND title = :title AND author = :author")
    suspend fun idsMatching(sourceId: String, title: String, author: String): List<String>

    @Query("SELECT COUNT(*) FROM media WHERE inLibrary = 1")
    suspend fun libraryCount(): Int

    @Query("SELECT * FROM media")
    suspend fun all(): List<MediaEntity>

    @Query(
        """
        SELECT m.*, p.episodeId AS progressEpisodeId, p.position AS progressPosition,
               p.total AS progressTotal, p.updatedAt AS progressUpdatedAt
        FROM media m INNER JOIN progress p ON p.mediaId = m.id
        INNER JOIN sources s ON s.id = m.sourceId AND s.enabled = 1
        WHERE NOT (m.kind = 'MOVIE' AND p.total > 0 AND p.position >= p.total)
        ORDER BY p.updatedAt DESC LIMIT 30
        """
    )
    fun observeContinue(): Flow<List<ContinueRow>>

    /**
     * In-progress titles without the enabled-source join. Imported EPUBs have no
     * `sources` row, so [observeContinue] would hide the book the user is reading.
     */
    @Query(
        """
        SELECT m.*, p.episodeId AS progressEpisodeId, p.position AS progressPosition,
               p.total AS progressTotal, p.updatedAt AS progressUpdatedAt
        FROM media m INNER JOIN progress p ON p.mediaId = m.id
        WHERE NOT (m.kind = 'MOVIE' AND p.total > 0 AND p.position >= p.total)
        ORDER BY p.updatedAt DESC LIMIT 30
        """
    )
    fun observeInProgress(): Flow<List<ContinueRow>>

    /**
     * Chapters the user has actually started, newest first, with the title and chapter
     * names already joined. Used by the library's reading activity surface.
     */
    @Query(
        """
        SELECT p.mediaId AS mediaId, m.title AS mediaTitle, m.kind AS mediaKind,
               p.episodeId AS episodeId, e.title AS episodeTitle,
               p.position AS position, p.total AS total, p.updatedAt AS updatedAt
        FROM progress p
        INNER JOIN media m ON m.id = p.mediaId
        LEFT JOIN episodes e ON e.mediaId = p.mediaId AND e.id = p.episodeId
        WHERE m.inLibrary = 1 AND p.position > 0
        ORDER BY p.updatedAt DESC LIMIT :limit
        """
    )
    fun observeRecentChapters(limit: Int = 8): Flow<List<RecentChapterRow>>
}

@Dao
interface EpisodeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<EpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: EpisodeEntity)

    @Query("SELECT * FROM episodes WHERE mediaId = :mediaId ORDER BY season, orderIndex")
    fun observeForMedia(mediaId: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE mediaId = :mediaId ORDER BY season, orderIndex")
    suspend fun forMedia(mediaId: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE mediaId = :mediaId AND id = :episodeId")
    suspend fun one(mediaId: String, episodeId: String): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE mediaId = :mediaId AND sourceUnitId = :unitId LIMIT 1")
    suspend fun bySourceUnit(mediaId: String, unitId: String): EpisodeEntity?

    @Query("UPDATE episodes SET read = :read WHERE mediaId = :mediaId AND id = :episodeId")
    suspend fun setRead(mediaId: String, episodeId: String, read: Boolean)

    @Query("UPDATE episodes SET read = :read WHERE mediaId = :mediaId")
    suspend fun setAllRead(mediaId: String, read: Boolean)

    @Query("DELETE FROM episodes WHERE mediaId = :mediaId")
    suspend fun deleteForMedia(mediaId: String)

    @Query("DELETE FROM episodes WHERE mediaId = :mediaId AND id IN (:ids)")
    suspend fun deleteByIds(mediaId: String, ids: List<String>)

    @Query("SELECT * FROM episodes")
    suspend fun all(): List<EpisodeEntity>
}

@Dao
interface ProgressDao {
    @Upsert
    suspend fun upsert(progress: ProgressEntity)

    @Query("SELECT * FROM progress WHERE mediaId = :mediaId")
    suspend fun get(mediaId: String): ProgressEntity?

    @Query("SELECT * FROM progress WHERE mediaId = :mediaId")
    fun observe(mediaId: String): Flow<ProgressEntity?>

    @Query("DELETE FROM progress WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: String)

    @Query("SELECT COUNT(*) FROM progress")
    suspend fun count(): Int

    @Query("SELECT * FROM progress")
    suspend fun all(): List<ProgressEntity>
}

@Dao
interface ReadingMarkDao {
    @Upsert
    suspend fun upsert(mark: ReadingMarkEntity)

    @Query("SELECT * FROM reading_marks WHERE mediaId = :mediaId ORDER BY createdAt DESC")
    fun observeForMedia(mediaId: String): Flow<List<ReadingMarkEntity>>

    @Query("SELECT * FROM reading_marks WHERE mediaId = :mediaId AND episodeId = :episodeId ORDER BY position")
    suspend fun forChapter(mediaId: String, episodeId: String): List<ReadingMarkEntity>

    @Query("SELECT * FROM reading_marks")
    suspend fun all(): List<ReadingMarkEntity>

    /** Saved passages and notes across the whole library, newest first. */
    @Query(
        """
        SELECT rm.*, m.title AS mediaTitle, m.kind AS mediaKind, e.title AS chapterTitle
        FROM reading_marks rm
        INNER JOIN media m ON m.id = rm.mediaId
        LEFT JOIN episodes e ON e.mediaId = rm.mediaId AND e.id = rm.episodeId
        WHERE m.inLibrary = 1
        ORDER BY rm.createdAt DESC LIMIT :limit
        """
    )
    fun observeRecent(limit: Int = 50): Flow<List<ReadingMarkRow>>

    @Upsert
    suspend fun upsertAll(marks: List<ReadingMarkEntity>)

    @Query("DELETE FROM reading_marks WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CollectionDao {
    @Upsert
    suspend fun upsert(collection: CollectionEntity)

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun one(id: String): CollectionEntity?

    @Query("SELECT * FROM collections")
    suspend fun all(): List<CollectionEntity>

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: String)

    @Upsert
    suspend fun addMedia(membership: CollectionMediaEntity)

    @Query("DELETE FROM collection_media WHERE collectionId = :collectionId AND mediaId = :mediaId")
    suspend fun removeMedia(collectionId: String, mediaId: String)

    @Query("SELECT mediaId FROM collection_media WHERE collectionId = :collectionId ORDER BY addedAt DESC")
    fun observeMediaIds(collectionId: String): Flow<List<String>>

    @Query("SELECT collectionId FROM collection_media WHERE mediaId = :mediaId")
    fun observeCollectionsForMedia(mediaId: String): Flow<List<String>>

    @Query("SELECT * FROM collection_media WHERE collectionId = :collectionId")
    suspend fun members(collectionId: String): List<CollectionMediaEntity>

    @Query("SELECT * FROM collection_media")
    suspend fun allMembers(): List<CollectionMediaEntity>

    @Upsert
    suspend fun upsertMembers(members: List<CollectionMediaEntity>)

    @Upsert
    suspend fun upsertAll(collections: List<CollectionEntity>)
}

@Dao
interface SourceDao {
    @Upsert
    suspend fun upsert(source: SourceEntity)

    @Query("SELECT * FROM sources ORDER BY builtIn DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY builtIn DESC, name COLLATE NOCASE")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun byId(id: String): SourceEntity?

    @Query("UPDATE sources SET enabled = :value WHERE id = :id")
    suspend fun setEnabled(id: String, value: Boolean)

    @Query("UPDATE sources SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("SELECT COUNT(*) FROM sources")
    suspend fun count(): Int

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(source: SourceEntity)
}

@Dao
interface DownloadDao {
    @Upsert
    suspend fun upsert(download: DownloadEntity)

    @Query("SELECT * FROM downloads ORDER BY queueOrder, createdAt")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY queueOrder, createdAt")
    suspend fun all(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE mediaId = :mediaId ORDER BY queueOrder, createdAt")
    fun observeForMedia(mediaId: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE mediaId = :mediaId")
    suspend fun forMedia(mediaId: String): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE mediaId = :mediaId AND unitId = :unitId")
    suspend fun one(mediaId: String, unitId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE key = :key")
    suspend fun byKey(key: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE key IN (:keys)")
    suspend fun byKeys(keys: List<String>): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'WAITING', 'RUNNING') ORDER BY queueOrder, createdAt")
    suspend fun active(): List<DownloadEntity>

    @Query("SELECT COALESCE(MAX(queueOrder), 0) FROM downloads")
    suspend fun maxQueueOrder(): Long

    /**
     * Opens a gap in the queue order by moving everything after [after] down by [delta].
     *
     * Used when a chapter is queued for a title that already sits in the middle of the
     * queue: its new row has to land inside that title's block, so the rows below it make
     * room instead of the new row being appended at the very end.
     */
    @Query("UPDATE downloads SET queueOrder = queueOrder + :delta WHERE queueOrder > :after")
    suspend fun shiftQueueOrderAfter(after: Long, delta: Long)

    @Query("UPDATE downloads SET queueOrder = :order WHERE key = :key")
    suspend fun setQueueOrder(key: String, order: Long)

    @Query("UPDATE downloads SET status = :status, progress = :progress, downloadedBytes = :bytes, totalBytes = :total, path = :path, error = :error, note = :note, completedAt = :completedAt WHERE key = :key")
    suspend fun update(
        key: String,
        status: DownloadStatus,
        progress: Int,
        bytes: Long,
        total: Long,
        path: String?,
        error: String?,
        note: String?,
        completedAt: Long?
    )

    @Query("UPDATE downloads SET status = :status, path = :path, error = :error, note = :note WHERE key = :key AND status = 'COMPLETED'")
    suspend fun markCompletedMissing(
        key: String,
        status: DownloadStatus,
        path: String?,
        error: String?,
        note: String?
    )

    @Query("DELETE FROM downloads WHERE key = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM downloads WHERE key IN (:keys)")
    suspend fun deleteKeys(keys: List<String>)

    /**
     * Re-points a saved chapter at the chapter row it became after a source migration.
     *
     * The media row itself changes id (its id is derived from the source), and the `key` is
     * `mediaId|unitId`, so all three columns move together. The file on disk is untouched.
     */
    @Query(
        "UPDATE downloads SET mediaId = :mediaId, key = :key, unitId = :unitId, " +
            "unitTitle = :unitTitle WHERE key = :oldKey"
    )
    suspend fun remapUnit(
        oldKey: String,
        mediaId: String,
        key: String,
        unitId: String,
        unitTitle: String
    )

    @Query("DELETE FROM downloads WHERE status IN ('COMPLETED', 'FAILED', 'CANCELED')")
    suspend fun clearFinished()

    @Query("DELETE FROM downloads WHERE status IN ('FAILED', 'CANCELED')")
    suspend fun deleteFailedOrCanceled()

    /** Parks freshly queued rows while Wi-Fi only is on and the connection is metered. */
    @Query(
        "UPDATE downloads SET status = 'WAITING', note = 'Waiting for Wi-Fi' " +
            "WHERE status = 'QUEUED' AND (note IS NULL OR note != 'Paused')"
    )
    suspend fun markWaitingForWifi()

    /** Parks queued rows while the device has no usable connection. */
    @Query(
        "UPDATE downloads SET status = 'WAITING', note = :note " +
            "WHERE status = 'QUEUED' AND (note IS NULL OR note != 'Paused')"
    )
    suspend fun markWaitingForNetwork(note: String)

    /** Returns rows parked for Wi-Fi or connectivity to the queue once a network is back. */
    @Query(
        "UPDATE downloads SET status = 'QUEUED', note = NULL " +
            "WHERE status = 'WAITING' AND note IN ('Waiting for Wi-Fi', 'Waiting for network')"
    )
    suspend fun requeueWifiRows()

    // Whole-queue and whole-title actions are single statements so the queue visibly
    // changes in one frame instead of row by row.
    // Individually paused rows stay WAITING with their own marker, so resuming the whole
    // queue does not quietly restart something the user parked on purpose.
    @Query(
        "UPDATE downloads SET status = 'QUEUED', note = 'Paused', error = NULL, " +
            "completedAt = NULL WHERE status IN ('QUEUED', 'RUNNING')"
    )
    suspend fun pauseActive()

    @Query(
        "UPDATE downloads SET status = 'WAITING', note = 'Paused', error = NULL, " +
            "completedAt = NULL WHERE key IN (:keys) " +
            "AND status IN ('QUEUED', 'WAITING', 'RUNNING')"
    )
    suspend fun pauseKeys(keys: List<String>)

    @Query(
        "UPDATE downloads SET status = 'CANCELED', progress = 0, downloadedBytes = 0, " +
            "totalBytes = 0, path = NULL, error = NULL, note = 'Cancelled', " +
            "completedAt = NULL WHERE key IN (:keys)"
    )
    suspend fun cancelKeys(keys: List<String>)

    @Query(
        "UPDATE downloads SET status = 'CANCELED', progress = 0, downloadedBytes = 0, " +
            "totalBytes = 0, path = NULL, error = NULL, note = 'Cancelled', " +
            "completedAt = NULL WHERE status IN ('QUEUED', 'WAITING', 'RUNNING')"
    )
    suspend fun cancelActive()

    @Query(
        "UPDATE downloads SET status = 'QUEUED', error = NULL, note = NULL, " +
            "completedAt = NULL WHERE key IN (:keys) AND status != 'COMPLETED'"
    )
    suspend fun resumeKeys(keys: List<String>)

    @Query(
        "UPDATE downloads SET status = 'QUEUED', error = NULL, note = NULL, " +
            "completedAt = NULL WHERE status = 'FAILED'"
    )
    suspend fun retryFailed()

    @Query("UPDATE downloads SET note = NULL WHERE status = 'QUEUED' AND note = 'Paused'")
    suspend fun clearPausedNotes()

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN ('QUEUED', 'WAITING', 'RUNNING')")
    suspend fun activeCount(): Int
}
