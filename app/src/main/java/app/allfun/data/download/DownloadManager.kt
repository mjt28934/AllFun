package app.allfun.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.allfun.data.db.DownloadDao
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.model.MediaKind
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.SubtitleTrack
import app.allfun.data.net.Http
import app.allfun.data.net.NetworkState
import app.allfun.data.net.mayDownload
import app.allfun.data.net.userMessage
import app.allfun.data.settings.SettingsStore
import app.allfun.data.source.SourceHub
import app.allfun.data.torrent.TorrentDownloadEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Queue orderings offered by the Downloads screen. Like Komikku, choosing one really
 * rewrites the queue instead of only changing how this screen displays it.
 */
enum class QueueOrder(val label: String) {
    CHAPTER_DESC("Chapter number, newest first"),
    CHAPTER_ASC("Chapter number, oldest first"),
    ADDED_NEWEST("Recently added first"),
    ADDED_OLDEST("Added longest ago first")
}

/**
 * Real offline downloads for provider content and torrent-backed video files.
 *
 * Manga chapters are stored as an ordered folder of page images plus a `pages.json`
 * manifest; novel chapters as one HTML document; films and episodes as a single file.
 * A row is only marked COMPLETED after the bytes exist on disk and are non-empty, and
 * completed rows put the title into the Library. Browser-only streams are rejected with
 * the provider's real limitation instead of pretending to download.
 *
 * This class is the queue and the public API, and nothing else: like Komikku's
 * `DownloadManager`, it decides which rows run, holds the run tokens that make a pause
 * stick, and answers the screens. The actual work is split three ways, matching the same
 * seams Komikku uses - [DownloadLayout] for paths and names, [DownloadTransfer] for bytes,
 * and [Downloader] for one row's download. That split is what keeps a queue bug and a
 * download bug from hiding in the same 1,400-line file.
 */
class DownloadManager(
    context: Context,
    http: Http,
    private val dao: DownloadDao,
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    sourceHub: SourceHub,
    private val torrentDownloads: TorrentDownloadEngine,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val storage: DownloadStorage,
    private val notifier: DownloadNotifier? = null
) {
    private val appContext = context.applicationContext

    /** App-private storage, kept for reads of rows written before a folder was chosen. */
    val root: File get() = storage.privateRoot

    private val network = NetworkState(appContext)

    val downloads: Flow<List<DownloadEntity>> = dao.observeAll()

    private val transfer = DownloadTransfer(http, storage, torrentDownloads)

    private val downloader = Downloader(
        sourceHub = sourceHub,
        mediaDao = mediaDao,
        episodeDao = episodeDao,
        settings = settings,
        storage = storage,
        transfer = transfer
    )

    /** Reads the page manifest written by the manga path. */
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    private val running = ConcurrentHashMap<String, Job>()
    private val pumpLock = Mutex()

    /** Removals still deleting files, so a re-queue can wait instead of racing the cleanup. */
    private val pendingDeletes = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    /** One-shot bookkeeping that does not belong in the user's settings or a backup. */
    private val localPrefs = appContext.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    /** Guards the launch-time check that a completed row's file still exists. */
    private val verifying = java.util.concurrent.atomic.AtomicBoolean(false)

    /** The kind of each running row, so the queue can honour a per-kind width. */
    private val runningKinds = ConcurrentHashMap<String, MediaKind>()

    /**
     * Each worker run owns a token. Pause/cancel removes the token before it touches the
     * row, so a worker blocked in a socket read cannot write "RUNNING" over the state the
     * user just asked for when its read finally returns.
     */
    private val runTokens = ConcurrentHashMap<String, Long>()
    private val tokenSeq = AtomicLong()
    private val stateLock = Mutex()

    /** Serialises queue reordering so two quick menu taps cannot interleave writes. */
    private val orderLock = Mutex()

    /**
     * The row writes a worker performs, gated on still owning its token.
     *
     * The queue owns the token, so the sink lives here rather than in [Downloader]: a pause
     * that lands mid-download must win over the worker that was paused.
     */
    private val sink = object : Downloader.DownloadSink {
        override suspend fun onStarted(row: DownloadEntity, token: Long) {
            writeIfCurrent(row.key, token) {
                dao.update(
                    key = row.key,
                    status = DownloadStatus.RUNNING,
                    progress = row.progress,
                    bytes = row.downloadedBytes,
                    total = row.totalBytes,
                    path = row.path,
                    error = null,
                    note = null,
                    completedAt = null
                )
            }
        }

        override suspend fun onProgress(
            row: DownloadEntity,
            token: Long,
            percent: Int,
            bytes: Long,
            path: String?,
            total: Long
        ) {
            writeIfCurrent(row.key, token) {
                dao.update(
                    key = row.key,
                    status = DownloadStatus.RUNNING,
                    progress = percent,
                    bytes = bytes,
                    total = total,
                    path = path,
                    error = null,
                    note = null,
                    completedAt = null
                )
            }
        }

        override suspend fun onComplete(
            row: DownloadEntity,
            token: Long,
            path: String,
            bytes: Long
        ) {
            val now = System.currentTimeMillis()
            writeIfCurrent(row.key, token) {
                dao.update(
                    key = row.key,
                    status = DownloadStatus.COMPLETED,
                    progress = 100,
                    bytes = bytes,
                    total = bytes,
                    path = path,
                    error = null,
                    note = null,
                    completedAt = now
                )
                // A completed download is part of the user's collection; the Library filter
                // reads the downloads table, and inLibrary keeps the title visible elsewhere.
                // A title the user has since removed from the shelf is left alone: finishing a
                // chapter they queued earlier must not quietly put the title back.
                val stillShelfed = mediaDao.byId(row.mediaId)?.inLibrary == true
                if (stillShelfed) mediaDao.setInLibrary(row.mediaId, true, now)
            }
            if (isCurrent(row.key, token) && settings.current().notifyDownloads) {
                notifier?.completed(row)
            }
        }
    }

    suspend fun restore() {
        val rows = dao.all()
        rows.forEach { row ->
            if (row.status == DownloadStatus.RUNNING) {
                dao.update(
                    key = row.key,
                    status = DownloadStatus.QUEUED,
                    progress = row.progress,
                    bytes = row.downloadedBytes,
                    total = row.totalBytes,
                    path = row.path,
                    error = null,
                    note = "Resuming after restart",
                    completedAt = null
                )
            }
        }
        if (!settings.current().downloadQueuePaused && dao.active().any { it.note != "Paused" }) {
            startDownloadService()
        }
        // Chapters saved before the gallery marker existed are still indexed. This used to
        // run on every launch, doing three content-provider queries per completed row; a
        // one-shot flag means an upgrade sweeps once and later launches go straight to the
        // queue. New downloads write their own marker in Downloader.
        if (!localPrefs.getBoolean(KEY_GALLERY_MARKERS_APPLIED, false)) {
            if (hideSavedDownloadsFromGallery()) {
                localPrefs.edit { putBoolean(KEY_GALLERY_MARKERS_APPLIED, true) }
            }
        }
        pump()
        // Asking the storage provider whether every finished download is still there costs
        // one query per completed row, and there is no answer the queue is waiting for. It
        // used to run before `pump()`, so a library of a few hundred rows held up the first
        // transfer behind a check nobody was watching. It now follows the queue, once.
        if (rows.any { it.status == DownloadStatus.COMPLETED } && verifying.compareAndSet(false, true)) {
            scope.launch {
                try {
                    verifyCompleted(rows)
                } finally {
                    verifying.set(false)
                }
            }
        }
    }

    /**
     * Marks completed rows whose file is gone, keeping the URI when only the folder grant
     * was revoked so a re-granted folder starts working again.
     *
     * The update is conditional on the row still being COMPLETED: this pass runs after the
     * queue starts, and a row re-downloaded in the meantime must not be failed by a stale
     * check.
     *
     * "Gone" is only claimed when the folder could actually be asked. A picked folder on a
     * card that is out answers nothing, and treating that as a missing file failed every
     * saved chapter on it and dropped the paths, so reinserting the card restored nothing.
     */
    private suspend fun verifyCompleted(rows: List<DownloadEntity>) {
        var unseen = 0
        for (row in rows) {
            if (row.status != DownloadStatus.COMPLETED) continue
            val path = storage.parse(row.path)
            if (storage.hasContent(path)) continue
            val shared = path?.scheme == "content"
            val verdict = DownloadVerify.absent(
                scheme = path?.scheme,
                grantHeld = shared && storage.owns(path),
                folderAnswered = !shared || storage.folderAnswers(path)
            )
            if (verdict == CompletedVerdict.Keep) {
                unseen++
                continue
            }
            // A revoked folder grant is not a lost file: keep the URI so the download
            // starts working again if the same folder is re-granted, and tell the user
            // what to do instead of making them re-download.
            val grantMissing = verdict == CompletedVerdict.GrantMissing
            dao.markCompletedMissing(
                key = row.key,
                status = if (grantMissing) DownloadStatus.COMPLETED else DownloadStatus.FAILED,
                path = if (grantMissing) row.path else null,
                error = if (grantMissing) null else
                    "The downloaded file is missing. Download it again.",
                note = if (grantMissing) "Choose the downloads folder again" else null
            )
        }
        // One line per launch while a folder stays unreachable, so a report of "my downloads
        // vanished" has an explanation in logcat instead of a silent pass.
        if (unseen > 0) Log.w(TAG, "$unseen completed rows left alone: their folder did not answer")
    }

    /** Rows for one title, so a detail screen can show real per-chapter state. */
    fun forMedia(mediaId: String): Flow<List<DownloadEntity>> = dao.observeForMedia(mediaId)

    suspend fun forMediaOnce(mediaId: String): List<DownloadEntity> = dao.forMedia(mediaId)

    /** Re-evaluates the queue; used after a setting or network change. */
    suspend fun kick() = pump()

    /**
     * Whether the provider that owns [mediaId] can save units to disk at all. The queue
     * cannot tell the difference between "nothing to add" and "this source has no
     * downloads", so callers ask this first and report the real reason.
     */
    suspend fun canDownload(mediaId: String): Boolean {
        val media = mediaDao.byId(mediaId) ?: return false
        return downloader.canDownload(media.sourceId)
    }

    suspend fun enqueue(mediaId: String, unitIds: List<String>): Int {
        val media = mediaDao.byId(mediaId) ?: return 0
        if (!downloader.canDownload(media.sourceId)) return 0
        val episodes = episodeDao.forMedia(mediaId).associateBy { it.id }
        // Komikku queues the newest chapters first (sortedByDescending sourceOrder); a
        // batch download therefore starts with what the user most likely wants to read.
        val wanted = unitIds.distinct()
            .mapNotNull { episodes[it] }
            .sortedByDescending { it.orderIndex }
        // A removal can still be deleting this chapter's old files. Let it finish first, or
        // the new download could write pages that the cleanup then deletes.
        wanted.forEach { episode -> pendingDeletes[key(mediaId, episode.id)]?.await() }
        val queued = orderLock.withLock {
            // Work out the whole batch before writing any of it: the number of rows decides
            // how far the queue below this title has to move.
            val pending = wanted.mapNotNull { episode ->
                val existing = dao.one(mediaId, episode.id)
                val alreadyThere = existing != null && (
                    existing.status == DownloadStatus.COMPLETED ||
                        existing.status == DownloadStatus.RUNNING ||
                        existing.status == DownloadStatus.QUEUED ||
                        existing.status == DownloadStatus.WAITING
                    )
                if (alreadyThere) null else episode
            }
            if (pending.isEmpty()) return@withLock 0
            // New chapters join their own title's block rather than the global end, so the
            // rows the screen draws in order are the rows that download in order.
            val plan = queueInsertion(dao.active(), mediaId, dao.maxQueueOrder(), pending.size)
            plan.shiftAfter?.let { dao.shiftQueueOrderAfter(it, plan.shiftBy) }
            pending.forEachIndexed { index, episode ->
                dao.upsert(
                    DownloadEntity(
                        key = key(mediaId, episode.id),
                        mediaId = mediaId,
                        unitId = episode.id,
                        kind = media.kind,
                        mediaTitle = media.title,
                        unitTitle = episode.title,
                        status = DownloadStatus.QUEUED,
                        progress = 0,
                        note = null,
                        unitNumber = episode.number,
                        unitSeason = episode.season,
                        queueOrder = plan.startAt + index + 1
                    )
                )
            }
            pending.size
        }
        if (queued > 0) {
            startDownloadService()
            pump()
        }
        return queued
    }

    // -------------------------------------------------------------- queue order

    /** Writes an explicit order for the active queue, keeping saved rows untouched. */
    suspend fun reorder(keys: List<String>) = orderLock.withLock {
        keys.distinct().forEachIndexed { index, key ->
            dao.setQueueOrder(key, (index + 1).toLong())
        }
    }

    suspend fun moveToTop(key: String) = moveOne(key, toTop = true)

    suspend fun moveToBottom(key: String) = moveOne(key, toTop = false)

    private suspend fun moveOne(key: String, toTop: Boolean) = orderLock.withLock {
        val active = dao.active()
        val item = active.firstOrNull { it.key == key } ?: return@withLock
        val reordered = active.filterNot { it.key == key }.toMutableList()
        if (toTop) reordered.add(0, item) else reordered.add(item)
        reordered.forEachIndexed { index, row ->
            dao.setQueueOrder(row.key, (index + 1).toLong())
        }
        pump()
    }

    /** Moves every active unit of one title together, like "move all for series". */
    suspend fun moveGroup(mediaId: String, toTop: Boolean) = orderLock.withLock {
        val active = dao.active()
        val group = active.filter { it.mediaId == mediaId }
        if (group.isEmpty()) return@withLock
        val others = active.filterNot { it.mediaId == mediaId }
        val reordered = if (toTop) group + others else others + group
        reordered.forEachIndexed { index, row ->
            dao.setQueueOrder(row.key, (index + 1).toLong())
        }
        pump()
    }

    suspend fun sortQueue(order: QueueOrder) = orderLock.withLock {
        val active = dao.active()
        val sorted = when (order) {
            QueueOrder.CHAPTER_DESC ->
                active.sortedWith(
                    compareByDescending<DownloadEntity> { it.unitNumber }
                        .thenByDescending { it.createdAt }
                )
            QueueOrder.CHAPTER_ASC ->
                active.sortedWith(
                    compareBy<DownloadEntity> { it.unitNumber }
                        .thenBy { it.createdAt }
                )
            QueueOrder.ADDED_NEWEST -> active.sortedByDescending { it.createdAt }
            QueueOrder.ADDED_OLDEST -> active.sortedBy { it.createdAt }
        }
        sorted.forEachIndexed { index, row ->
            dao.setQueueOrder(row.key, (index + 1).toLong())
        }
    }

    /** Stops the whole queue; queued rows keep their place and partial files. */
    suspend fun pauseAll() {
        settings.setDownloadQueuePaused(true)
        // Token removal and cancellation happen first and never wait for a socket read.
        // The row update is one statement, so the list changes in a single frame.
        stopRuns(dao.active().map { it.key })
        dao.pauseActive()
    }

    /** Resumes the queue and retries rows that failed, like Komikku's start action. */
    suspend fun startAll() {
        settings.setDownloadQueuePaused(false)
        dao.retryFailed()
        // Clear the paused marker so the rows stopped by the pause action really restart.
        dao.clearPausedNotes()
        if (dao.active().any { it.note != "Paused" }) startDownloadService()
        pump()
    }

    /**
     * Cancels everything still queued and deletes its partial files. Completed downloads
     * stay: they are real files on disk and the Library's offline filter depends on them.
     *
     * Rows change state before any file is touched. Deleting a title with hundreds of
     * pages used to block the action behind `cancelAndJoin`; now the queue empties at once
     * and the cleanup runs on the IO dispatcher.
     */
    suspend fun clearQueue(): Int {
        val active = dao.active()
        val stale = dao.all().filter {
            it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
        }
        if (active.isEmpty() && stale.isEmpty()) return 0
        if (active.isNotEmpty()) stopRuns(active.map { it.key })
        dao.cancelActive()
        dao.deleteFailedOrCanceled()
        // Failed and cancelled rows were cleared from the list too, so their leftover
        // partial files go with them instead of becoming orphans on disk.
        deleteFilesAsync(active + stale)
        return active.size
    }

    suspend fun cancel(key: String) = cancelAll(listOf(key))

    /** Cancels a whole title's active rows in one database write, then cleans up files. */
    suspend fun cancelAll(keys: List<String>) {
        if (keys.isEmpty()) return
        val rows = dao.byKeys(keys).filter { it.status.isActive }
        if (rows.isEmpty()) return
        stopRuns(rows.map { it.key })
        dao.cancelKeys(rows.map { it.key })
        deleteFilesAsync(rows)
        // The cancelled workers freed queue slots; hand them to waiting rows.
        pump()
    }

    suspend fun pause(key: String) = pauseKeys(listOf(key))

    /** Pauses a whole title's rows in one database write. */
    suspend fun pauseKeys(keys: List<String>) {
        if (keys.isEmpty()) return
        stopRuns(keys)
        dao.pauseKeys(keys)
        // Paused rows no longer hold a slot; let the rest of the queue use it.
        pump()
    }

    suspend fun resume(key: String) = resumeAll(listOf(key))

    /** Resumes a whole title's rows in one write. */
    suspend fun resumeAll(keys: List<String>) {
        if (keys.isEmpty()) return
        dao.resumeKeys(keys)
        startDownloadService()
        pump()
    }

    suspend fun retry(key: String) = resume(key)

    /**
     * Removes the row and any files it owns. Confirmation is the caller's job.
     *
     * [deleteFiles] exists for the shelf-removal path, where a row that is still downloading
     * is dropped from the queue but the user did not ask to delete anything: only the row and
     * its worker go away, and any file already written is left where it is.
     */
    suspend fun remove(key: String, deleteFiles: Boolean = true) {
        stopRuns(listOf(key))
        val row = dao.byKey(key) ?: return
        // Drop the row first so it leaves the screen immediately; file deletion follows.
        dao.delete(key)
        if (deleteFiles) deleteFilesAsync(listOf(row))
        pump()
    }

    /**
     * Stops every row belonging to [mediaId] without deleting the title or its finished
     * files. Called when a title leaves the shelf: an in-flight chapter would otherwise
     * finish, write itself into the library again, and reappear after the user removed it.
     *
     * Failed rows go too. They are not files, only queue entries that lost, and keeping them
     * would leave the removed title in the Downloads screen with nothing behind it.
     * Completed rows stay so an offline copy remains readable.
     */
    suspend fun stopForMedia(mediaId: String) {
        val rows = dao.forMedia(mediaId).filter {
            it.status.isActive || it.status == DownloadStatus.FAILED ||
                it.status == DownloadStatus.CANCELED
        }
        if (rows.isEmpty()) return
        val keys = rows.map { it.key }
        stopRuns(keys)
        dao.deleteKeys(keys)
        pump()
    }

    suspend fun clearFinished() {
        val finished = dao.all().filter { it.status == DownloadStatus.COMPLETED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELED }
        if (finished.isEmpty()) return
        dao.clearFinished()
        deleteFilesAsync(finished)
    }

    /**
     * Per-title usage plus orphan/partial detection, reconciled against the queue rows.
     *
     * [StorageReport.totalBytes] is every owned download byte, not just the app-storage
     * folder: picked-folder rows and staged torrent pieces are added here. Settings shows
     * the same number as "Downloads and partial files", and it used to get there with a
     * second full walk of the downloads folder, which this avoids.
     */
    suspend fun storageReport(): StorageReport {
        val rows = dao.all()
        // Orphan detection only walks app storage; a user's own folder is never pruned.
        val legacy = rows.filterNot { it.path?.startsWith("content://") == true }
        val report = StorageInspector.inspect(root, legacy)
        val shared = rows
            .filter { it.path?.startsWith("content://") == true }
            .groupBy { it.mediaId }
            .map { (mediaId, group) ->
                StorageEntry(
                    mediaId = mediaId,
                    title = group.first().mediaTitle,
                    bytes = group.sumOf { maxOf(it.totalBytes, it.downloadedBytes) },
                    files = group.count { it.status == DownloadStatus.COMPLETED },
                    partial = group.any { it.status != DownloadStatus.COMPLETED }
                )
            }
        // A title can have both app-storage and picked-folder chapters, so the two halves
        // are merged per title instead of being listed twice.
        val merged = (report.entries + shared)
            .groupBy { it.mediaId }
            .map { (mediaId, group) ->
                StorageEntry(
                    mediaId = mediaId,
                    title = group.first().title,
                    bytes = group.sumOf { it.bytes },
                    files = group.sumOf { it.files },
                    partial = group.any { it.partial }
                )
            }
            .sortedByDescending { it.bytes }
        val sharedBytes = shared.sumOf { it.bytes }
        return report.copy(
            entries = merged,
            // Staged torrent pieces live outside the downloads folder, so the root walk
            // cannot see them.
            totalBytes = report.totalBytes + sharedBytes + torrentDownloads.stagedBytes()
        )
    }

    /**
     * Deletes files under the app's downloads directory that no queue row references.
     * A folder the user picked is left alone: those files are theirs, not scratch space.
     * The caller confirms with the user first.
     */
    suspend fun cleanupOrphans(): Long {
        val orphans = StorageInspector.orphanFiles(root, dao.all())
        val freed = orphans.sumOf { it.length() }
        orphans.forEach { runCatching { it.delete() } }
        StorageInspector.pruneEmptyAncestors(root, orphans)
        return freed
    }

    /**
     * Drops failed/cancelled rows and their partial files, so a long queue cannot keep
     * half-downloaded chapters forever. Completed downloads are never touched.
     */
    suspend fun removeStalePartials(): Int {
        val stale = dao.all().filter {
            it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
        }
        // Remembered before the rows are deleted: these are the only folders a prune may
        // touch, which keeps it away from one a running download has just created.
        val removed = stale.mapNotNull { StorageInspector.ownedPath(root, it.path) }
        stale.forEach { row ->
            deleteFiles(row)
            if (row.kind.isVideo) transfer.discardTorrent(row.key)
            dao.delete(row.key)
        }
        StorageInspector.pruneEmptyAncestors(root, removed)
        return stale.size
    }

    // ------------------------------------------------------------------ offline reads

    /**
     * Pages of a chapter that is already on disk, or an empty list when there is no
     * complete download.
     *
     * This used to ask the storage provider about every page twice (`exists`, then
     * `size`) before the reader could show anything, which was the pause between tapping a
     * saved chapter and seeing it. The manifest is written only once every page has been
     * saved, so it is the real "this chapter is complete" signal; one folder listing then
     * refreshes the page URIs in a single query.
     */
    suspend fun localPages(mediaId: String, unitId: String): List<String> =
        // These are content-provider calls, not suspending ones, so they must not run on
        // the caller's thread; the reader calls this from the main dispatcher.
        withContext(Dispatchers.IO) {
            val row = dao.one(mediaId, unitId) ?: return@withContext emptyList()
            if (row.status != DownloadStatus.COMPLETED) return@withContext emptyList()
            val directory = storage.parse(row.path) ?: return@withContext emptyList()
            // One listing serves both the manifest lookup and the page check. Asking for
            // the manifest by name and then for each page is one provider query per call,
            // which is what made a saved chapter take a visible pause to open.
            val onDisk = storage.listing(directory)
            val byName = onDisk.associateBy { it.name }
            val manifest = byName[DownloadLayout.PAGES_MANIFEST]?.let { storage.parse(it.url) }
                ?: storage.child(directory, DownloadLayout.PAGES_MANIFEST)
                ?: return@withContext emptyList()
            val entries = runCatching {
                json.parseToJsonElement(storage.readText(manifest).orEmpty())
                    .let { element -> (element as? kotlinx.serialization.json.JsonArray) }
                    ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            }.getOrNull().orEmpty()
            if (entries.isEmpty()) return@withContext emptyList()
            // The listing answers for all pages at once. A page it does not mention is
            // either gone or filed under a different display name; one direct check then
            // decides, so the normal case never pays for a per-page query.
            val pages = entries.map { entry ->
                val uri = if (entry.contains("://")) {
                    storage.parse(entry)
                } else {
                    storage.child(directory, entry)
                } ?: return@withContext emptyList()
                val listed = onDisk.isNotEmpty() && byName.containsKey(entry.substringAfterLast('/'))
                uri.toString().takeIf { listed || storage.nonEmpty(uri) }
            }
            if (pages.all { it != null }) pages.map { it!! } else emptyList()
        }

    suspend fun localChapter(mediaId: String, unitId: String): String? =
        // Reading a saved chapter is a storage-provider call, not a suspending one, and the
        // reader asks for it on the main dispatcher; a large HTML chapter would block it.
        withContext(Dispatchers.IO) {
            val row = dao.one(mediaId, unitId) ?: return@withContext null
            if (row.status != DownloadStatus.COMPLETED) return@withContext null
            val file = storage.parse(row.path)?.takeIf { storage.nonEmpty(it) }
                ?: return@withContext null
            storage.readText(file)
        }

    /**
     * A downloaded film or episode with the subtitles saved beside it.
     *
     * Playback from Downloads used to build a bare local URL, so an offline film lost the
     * subtitles the stream had. The sidecars live next to the video as
     * `<video>.<lang>.vtt`; reading the folder finds them without a database column, which
     * also means files copied in by hand are picked up.
     */
    suspend fun localPlayback(mediaId: String, unitId: String): StreamInfo? =
        // Same reason as [localChapter]: this lists the video's folder, and the player calls
        // it from the main dispatcher before anything else can be shown.
        withContext(Dispatchers.IO) {
            val row = dao.one(mediaId, unitId) ?: return@withContext null
            if (row.status != DownloadStatus.COMPLETED) return@withContext null
            val file = storage.parse(row.path)?.takeIf { storage.nonEmpty(it) }
                ?: return@withContext null
            StreamInfo(url = file.toString(), subtitles = sidecarsFor(file))
        }

    private fun sidecarsFor(video: Uri): List<SubtitleTrack> {
        // `lastPathSegment` is the document id on a picked folder, not the file's name:
        // MediaStore ids look like `video:1234` and a Drive id is opaque, so the stem built
        // from it matched no sidecar and an offline film silently lost its subtitles.
        val name = storage.fileName(video) ?: return emptyList()
        // `<video>.en.vtt`, `<video>.pt-BR.srt` — anything that starts with the video's own
        // stem and ends in a subtitle extension belongs to it. Listing the folder instead
        // of probing fixed names means any language code works, and it covers both an
        // app-private directory and a user-picked `content://` folder.
        return DownloadLayout.sidecarTracks(name, storage.siblings(video))
    }

    // ---------------------------------------------------------------------- queue

    private suspend fun pump() {
        pumpLock.withLock {
            val settingsNow = settings.current()
            // A paused queue is explicit: nothing starts until the user taps Resume.
            if (settingsNow.downloadQueuePaused) return@withLock
            // No connection at all is not the same as an unmetered one. Starting here only
            // burns the retry budget and fails the row before the network is back.
            if (!network.isOnline()) {
                dao.markWaitingForNetwork("Waiting for network")
                return@withLock
            }
            // Wi-Fi only parks the queue on a metered connection instead of spending data.
            if (!mayDownload(settingsNow.wifiOnlyDownloads, network.isMetered())) {
                dao.markWaitingForWifi()
                return@withLock
            }
            // The connection is usable again: rows parked for Wi-Fi rejoin the queue.
            dao.requeueWifiRows()
            val capacity = (MAX_ACTIVE_DOWNLOADS - running.size).coerceAtLeast(0)
            if (capacity == 0) return
            val started = runningKinds.values.groupingBy { it }.eachCount()
            val next = chooseNextDownloads(
                candidates = dao.active().filter {
                    // A row the user paused individually stays parked even when others resume.
                    it.status == DownloadStatus.QUEUED &&
                        it.note != "Paused" &&
                        !running.containsKey(it.key)
                },
                running = started,
                capacity = capacity
            )
            next.forEach { row ->
                val token = tokenSeq.incrementAndGet()
                runTokens[row.key] = token
                // Start lazily so the job is in the map before it can possibly finish.
                // Without this, a fast failure could complete before the assignment and
                // leave a dead job counted against the concurrency limit forever.
                val job = scope.launch(start = CoroutineStart.LAZY) { run(row, token) }
                running[row.key] = job
                runningKinds[row.key] = row.kind
                job.invokeOnCompletion {
                    // Only the run that still owns the key may release it; a pause and
                    // an immediate resume can put a new job under the same key.
                    if (running.remove(row.key, job)) {
                        runTokens.remove(row.key, token)
                        runningKinds.remove(row.key)
                        // A finished worker frees a slot. Re-pumping here is what keeps
                        // a queue of more than `MAX_ACTIVE_DOWNLOADS` rows moving.
                        scope.launch {
                            pump()
                            // Nothing is queued any more, so the torrent session has no work
                            // left. It owns libtorrent threads and a DHT node; stopping it
                            // here is what keeps an idle app from seeding forever. The next
                            // torrent starts it again.
                            if (running.isEmpty() && dao.active().isEmpty()) {
                                torrentDownloads.stop()
                            }
                        }
                    }
                }
                job.start()
            }
        }
    }

    /**
     * Removes the run token and cancels the worker without joining it. Joining used to make
     * "pause all" wait for every blocked socket read; the token makes the worker's late
     * writes harmless instead.
     */
    private suspend fun stopRuns(keys: Collection<String>) {
        if (keys.isEmpty()) return
        stateLock.withLock {
            keys.forEach { key ->
                runTokens.remove(key)
                transfer.cancelCall(key)
                running.remove(key)?.cancel()
                runningKinds.remove(key)
            }
        }
    }

    /** Deletes a cancelled batch's files off the main thread, after its rows are gone. */
    private fun deleteFilesAsync(rows: List<DownloadEntity>) {
        if (rows.isEmpty()) return
        val gates = rows.associate { row ->
            val gate = CompletableDeferred<Unit>()
            pendingDeletes[row.key] = gate
            row.key to gate
        }
        scope.launch(Dispatchers.IO) {
            try {
                // The user can re-queue the same chapter before cleanup finishes. A live row
                // (or a worker holding its token) may already be writing that folder again,
                // so those paths are left alone instead of wiping fresh progress.
                val live = runCatching { dao.byKeys(rows.map { it.key }) }
                    .getOrDefault(emptyList())
                    .associateBy { it.key }
                rows.forEach { row ->
                    if (runTokens.containsKey(row.key)) return@forEach
                    if (live[row.key]?.status?.isActive == true) return@forEach
                    deleteFiles(row)
                    if (row.kind.isVideo) transfer.discardTorrent(row.key)
                }
            } finally {
                // Releasing the gate lets an enqueue that arrived mid-cleanup proceed with
                // its fresh write instead of losing the files to this delete.
                gates.forEach { (key, gate) ->
                    pendingDeletes.remove(key, gate)
                    gate.complete(Unit)
                }
            }
        }
    }

    /** Runs a row write only while this worker still owns the row. */
    private suspend fun writeIfCurrent(
        key: String,
        token: Long,
        write: suspend () -> Unit
    ) {
        stateLock.withLock {
            if (runTokens[key] == token) write()
        }
    }

    private fun startDownloadService() {
        runCatching {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, DownloadForegroundService::class.java)
            )
        }.onFailure {
            // Android 12+ can refuse a background start. Swallowing that left the queue
            // looking alive while nothing was running, so it is at least recorded.
            Log.w(TAG, "could not start the download service", it)
        }
    }

    private suspend fun run(row: DownloadEntity, token: Long) {
        // A pause can land between pump() choosing this row and the job starting.
        if (!isCurrent(row.key, token)) return
        if (settings.current().downloadQueuePaused) return
        try {
            downloader.run(row, token, sink)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            // The row only stores the sentence the user reads, so the cause is logged here.
            // Without it a failed chapter is indistinguishable from any other io failure.
            Log.w(TAG, "download failed for ${row.unitTitle}", error)
            if (DownloadRetry.shouldParkForNetwork(network.isOnline(), error)) {
                // The connection went away mid-run. Failing here spends the retries and
                // reports a network fault the user cannot act on; parking keeps the row,
                // its progress and the pages already written, and the connectivity
                // callback queues it again the moment there is a network to use.
                parkForNetwork(row, token)
            } else {
                fail(row, token, error.userMessage("this download"))
            }
        }
    }

    private fun isCurrent(key: String, token: Long): Boolean = runTokens[key] == token

    /**
     * Marks chapters saved before markers existed, once per launch.
     *
     * Without this the fix would only protect new downloads: pages already indexed stay in
     * the gallery for good (the gallery keeps its own copy of the row), so the folder is
     * marked and rescanned to drop them. A rescan costs one media query per saved chapter,
     * which is cheaper than walking every page again.
     */
    private suspend fun hideSavedDownloadsFromGallery(): Boolean {
        // The kind roots are written only where they already exist. Creating all three on
        // every launch would leave empty `Books` and `Movies` folders in a photo library
        // the user picked, which is a visible change nobody asked for. `currentBase` is
        // still needed first: a revoked grant must not stop the app from starting.
        if (currentBaseOrNull() == null) return false
        dao.all().filter { it.status == DownloadStatus.COMPLETED }.forEach { row ->
            val directory = storage.parse(row.path) ?: return@forEach
            // Mark the chapter folder, then the title and kind folders above it. A gallery
            // browses a title folder directly, and a marker written only by new downloads
            // would never appear for chapters saved before this existed.
            val created = storage.ensureNoMedia(directory)
            val title = storage.parent(directory)?.let { storage.ensureNoMedia(it) } ?: false
            // The kind folder is two levels up; it is never created here, only marked when
            // the chapter's own path proves it already exists.
            storage.parent(storage.parent(directory))?.let { storage.ensureNoMedia(it) }
            // Only a folder that had no marker a moment ago can have pages in the gallery.
            // One that already had it was never indexed, so a scanner call would be noise.
            if (created || title) storage.rescan(directory)
        }
        return true
    }

    /** The current destination, or null when the grant is gone; for best-effort work. */
    private suspend fun currentBaseOrNull(): DownloadBase? = runCatching {
        val now = settings.current()
        storage.base(now.downloadTreeUri, now.downloadTreeLabel)
    }.getOrNull()?.takeUnless { it is DownloadBase.Unavailable }

    /**
     * Parks a row whose connection disappeared mid-run.
     *
     * It keeps its progress, byte count and path, and gets the same note the offline
     * `pump()` writes, so one `requeueWifiRows()` puts both back in the queue when the
     * network returns. Anything already written is reused by the resumed run.
     */
    private suspend fun parkForNetwork(row: DownloadEntity, token: Long) {
        writeIfCurrent(row.key, token) {
            dao.update(
                key = row.key,
                status = DownloadStatus.WAITING,
                progress = row.progress,
                bytes = row.downloadedBytes,
                total = row.totalBytes,
                path = row.path,
                error = null,
                note = "Waiting for network",
                completedAt = null
            )
        }
    }

    private suspend fun fail(row: DownloadEntity, token: Long, message: String) {
        writeIfCurrent(row.key, token) {
            dao.update(
                key = row.key,
                status = DownloadStatus.FAILED,
                progress = row.progress,
                bytes = row.downloadedBytes,
                total = row.totalBytes,
                path = row.path,
                error = message,
                note = null,
                completedAt = null
            )
        }
    }

    /** Oneshot cleanup of this row, including any resumable video fragments beside it. */
    private fun deleteFiles(row: DownloadEntity) {
        // A row's path comes from the database, which is not a trust boundary. The storage
        // layer only deletes inside app storage or a folder this app still holds a grant
        // for, so a corrupted/imported path cannot become an arbitrary file delete.
        val path = storage.parse(row.path)
        // A video row names one file. Before 0.17.5 a torrent row pointed at its title
        // folder while it downloaded, and deleting that row took every other downloaded
        // episode with it. Refusing a directory here makes that class of row harmless even
        // when an old row is still on disk after an update: the orphan cleanup finds the
        // files afterwards instead of a single row silently owning a whole shelf.
        val film = path?.takeUnless { row.kind.isVideo && storage.isDirectory(it) }
        storage.delete(film)
        // A resumable film keeps its bytes in a sibling fragment. "Clean orphaned files"
        // treats that fragment as an orphan because the row points at the finished name,
        // so removing the row must remove both or the bytes are stranded.
        if (film == null || !row.kind.isVideo) return
        val parent = storage.parent(film) ?: return
        val name = storage.fileName(film) ?: return
        storage.child(parent, DownloadStorage.partialName(name))?.let(storage::delete)
    }

    private fun key(mediaId: String, unitId: String) = "$mediaId|$unitId"

    private companion object {
        private const val TAG = "DownloadManager"
        private const val KEY_GALLERY_MARKERS_APPLIED = "gallery_markers_applied_v1"
    }
}
