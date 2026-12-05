package app.allfun.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import app.allfun.data.db.DownloadDao
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.download.DownloadForegroundService
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.model.MediaKind
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.SubtitleTrack
import app.allfun.data.net.Http
import app.allfun.data.net.ImageHeaders
import app.allfun.data.net.NetworkState
import app.allfun.data.net.userMessage
import app.allfun.data.settings.SettingsStore
import app.allfun.data.source.SourceHub
import app.allfun.data.source.StremioTorrents
import app.allfun.data.torrent.TorrentDownloadEngine
import eu.kanade.tachiyomi.HostServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
 */
class DownloadManager(
    context: Context,
    private val http: Http,
    private val dao: DownloadDao,
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    private val sourceHub: SourceHub,
    private val torrentDownloads: TorrentDownloadEngine,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val storage: DownloadStorage,
    private val notifier: DownloadNotifier? = null
) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    /** App-private storage, kept for reads of rows written before a folder was chosen. */
    val root: File get() = storage.privateRoot

    private val network = NetworkState(appContext)

    val downloads: Flow<List<DownloadEntity>> = dao.observeAll()

    private val running = ConcurrentHashMap<String, Job>()
    private val pumpLock = Mutex()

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

    /** Calls blocked on a video body, cancelled the moment the queue is paused. */
    private val activeCalls = ConcurrentHashMap<String, Call>()

    /** Bounded page fan-out: one chapter uses several connections, the queue stays polite. */
    private val pagePermits = Semaphore(MAX_PARALLEL_PAGE_FETCHES)

    /**
     * The shared client only allows five in-flight requests per host, which is fine for
     * feeds but turned page fan-out into a queue: twenty permits meant five sockets. Pages
     * are small and go to one image host, so they get their own dispatcher. Everything else
     * (interceptors, timeouts, connection pool) is inherited from the shared client.
     */
    private val pageClient = http.client.newBuilder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = MAX_PARALLEL_PAGE_FETCHES * 2
                maxRequestsPerHost = MAX_PARALLEL_PAGE_FETCHES
            }
        )
        .build()

    /** Serialises queue reordering so two quick menu taps cannot interleave writes. */
    private val orderLock = Mutex()

    suspend fun restore() {
        dao.all().forEach { row ->
            when (row.status) {
                DownloadStatus.RUNNING -> dao.update(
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
                DownloadStatus.COMPLETED -> {
                    val path = storage.parse(row.path)
                    // One listing, not a size walk over every page of every saved chapter.
                    val ok = storage.hasContent(path)
                    if (!ok) {
                        // A revoked folder grant is not a lost file: keep the URI so the
                        // download starts working again if the same folder is re-granted,
                        // and tell the user what to do instead of making them re-download.
                        val grantMissing = path?.scheme == "content" && !storage.owns(path)
                        dao.update(
                            key = row.key,
                            status = if (grantMissing) {
                                DownloadStatus.COMPLETED
                            } else {
                                DownloadStatus.FAILED
                            },
                            progress = row.progress,
                            bytes = row.downloadedBytes,
                            total = row.totalBytes,
                            path = if (grantMissing) row.path else null,
                            error = if (grantMissing) null else
                                "The downloaded file is missing. Download it again.",
                            note = if (grantMissing) "Choose the downloads folder again" else null,
                            completedAt = row.completedAt
                        )
                    }
                }
                else -> Unit
            }
        }
        if (!settings.current().downloadQueuePaused && dao.active().any { it.note != "Paused" }) {
            startDownloadService()
        }
        // Chapters saved before the gallery marker existed are still indexed. This runs on
        // the same startup path as restore(), after the rows are known, and only touches
        // folders that are actually missing the marker.
        hideSavedDownloadsFromGallery()
        pump()
    }

    /** Rows for one title, so a detail screen can show real per-chapter state. */
    fun forMedia(mediaId: String): Flow<List<DownloadEntity>> =
        dao.observeAll().map { rows -> rows.filter { it.mediaId == mediaId } }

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
        return sourceHub.sourceFor(media.sourceId)?.supportsDownloads == true
    }

    suspend fun enqueue(mediaId: String, unitIds: List<String>): Int {
        val media = mediaDao.byId(mediaId) ?: return 0
        val provider = sourceHub.sourceFor(media.sourceId)
        if (provider == null || !provider.supportsDownloads) return 0
        val episodes = episodeDao.forMedia(mediaId).associateBy { it.id }
        // Komikku queues the newest chapters first (sortedByDescending sourceOrder); a
        // batch download therefore starts with what the user most likely wants to read.
        val wanted = unitIds.distinct()
            .mapNotNull { episodes[it] }
            .sortedByDescending { it.orderIndex }
        var order = dao.maxQueueOrder()
        var queued = 0
        wanted.forEach { episode ->
            val key = key(mediaId, episode.id)
            val existing = dao.one(mediaId, episode.id)
            if (existing != null && (
                    existing.status == DownloadStatus.COMPLETED ||
                        existing.status == DownloadStatus.RUNNING ||
                        existing.status == DownloadStatus.QUEUED ||
                        existing.status == DownloadStatus.WAITING
                    )
            ) {
                return@forEach
            }
            order++
            dao.upsert(
                DownloadEntity(
                    key = key,
                    mediaId = mediaId,
                    unitId = episode.id,
                    kind = media.kind,
                    mediaTitle = media.title,
                    unitTitle = episode.title,
                    status = DownloadStatus.QUEUED,
                    progress = 0,
                    note = null,
                    unitNumber = episode.number,
                    queueOrder = order
                )
            )
            queued++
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
        rows.forEach { remove(it.key, deleteFiles = false) }
    }

    suspend fun clearFinished() {
        val finished = dao.all().filter { it.status == DownloadStatus.COMPLETED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELED }
        if (finished.isEmpty()) return
        dao.clearFinished()
        deleteFilesAsync(finished)
    }

    /** All owned download bytes on disk, including partial files and staged torrent pieces. */
    suspend fun usedBytes(): Long {
        val saved = root.takeIf { it.exists() }
            ?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        // App-storage rows are `file://` and already counted by the walk above; only a
        // picked folder (`content://`) lives outside it. Counting every URI row here made
        // private downloads appear twice in Settings.
        val shared = dao.all()
            .filter { it.path?.startsWith("content://") == true }
            .sumOf { maxOf(it.totalBytes, it.downloadedBytes) }
        return saved + shared + torrentDownloads.stagedBytes()
    }

    /** Per-title usage plus orphan/partial detection, reconciled against the queue rows. */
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
        return report.copy(entries = merged)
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
        pruneEmptyDirectories()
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
        stale.forEach { row ->
            deleteFiles(row)
            if (row.kind.isVideo) torrentDownloads.discardPartial(row.key)
            dao.delete(row.key)
        }
        pruneEmptyDirectories()
        return stale.size
    }

    private fun pruneEmptyDirectories() {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return
        runCatching {
            rootDir.walkBottomUp()
                .filter { it != rootDir && it.isDirectory && it.listFiles()?.isEmpty() == true }
                .forEach { it.delete() }
        }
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
            val manifest = byName[PAGES_MANIFEST]?.let { storage.parse(it.url) }
                ?: storage.child(directory, PAGES_MANIFEST)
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

    suspend fun localChapter(mediaId: String, unitId: String): String? {
        val row = dao.one(mediaId, unitId) ?: return null
        if (row.status != DownloadStatus.COMPLETED) return null
        val file = storage.parse(row.path)?.takeIf { storage.nonEmpty(it) } ?: return null
        return storage.readText(file)
    }

    /**
     * A downloaded film or episode with the subtitles saved beside it.
     *
     * Playback from Downloads used to build a bare local URL, so an offline film lost the
     * subtitles the stream had. The sidecars live next to the video as
     * `<video>.<lang>.vtt`; reading the folder finds them without a database column, which
     * also means files copied in by hand are picked up.
     */
    suspend fun localPlayback(mediaId: String, unitId: String): StreamInfo? {
        val row = dao.one(mediaId, unitId) ?: return null
        if (row.status != DownloadStatus.COMPLETED) return null
        val file = storage.parse(row.path)?.takeIf { storage.nonEmpty(it) } ?: return null
        return StreamInfo(url = file.toString(), subtitles = sidecarsFor(file))
    }

    private fun sidecarsFor(video: Uri): List<SubtitleTrack> {
        val name = video.lastPathSegment?.substringAfterLast('/') ?: return emptyList()
        // `<video>.en.vtt`, `<video>.pt-BR.srt` — anything that starts with the video's own
        // stem and ends in a subtitle extension belongs to it. Listing the folder instead
        // of probing fixed names means any language code works, and it covers both an
        // app-private directory and a user-picked `content://` folder.
        return sidecarTracks(name, storage.siblings(video))
    }

    // ---------------------------------------------------------------------- queue

    private suspend fun pump() {
        pumpLock.withLock {
            val settingsNow = settings.current()
            // A paused queue is explicit: nothing starts until the user taps Resume.
            if (settingsNow.downloadQueuePaused) return@withLock
            // Wi-Fi only parks the queue on a metered connection instead of spending data.
            if (settingsNow.wifiOnlyDownloads && network.isMetered()) {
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
                activeCalls.remove(key)?.cancel()
                running.remove(key)?.cancel()
                runningKinds.remove(key)
            }
        }
    }

    /** Deletes a cancelled batch's files off the main thread, after its rows are gone. */
    private fun deleteFilesAsync(rows: List<DownloadEntity>) {
        if (rows.isEmpty()) return
        scope.launch(Dispatchers.IO) {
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
                if (row.kind.isVideo) torrentDownloads.discardPartial(row.key)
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
        val media = mediaDao.byId(row.mediaId)
        if (media == null) {
            fail(row, token, "This title is no longer in the library.")
            return
        }
        val episode = episodeDao.one(row.mediaId, row.unitId)
        if (episode == null) {
            fail(row, token, "That chapter or episode no longer exists.")
            return
        }
        val source = sourceHub.sourceFor(media.sourceId)
        if (source == null) {
            fail(row, token, "Install the extension that provides this title to download it.")
            return
        }
        markRunning(row, token)
        try {
            when (row.kind) {
                MediaKind.MANGA -> downloadManga(row, media.sourceKey, episode, source, token)
                MediaKind.NOVEL -> downloadNovel(row, media.sourceKey, episode, source, token)
                MediaKind.MOVIE, MediaKind.SERIES ->
                    downloadVideo(row, media.sourceKey, episode, source, token)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            fail(row, token, error.userMessage("this download"))
        }
    }

    private fun isCurrent(key: String, token: Long): Boolean = runTokens[key] == token

    /**
     * Keeps a downloads folder out of the device gallery, like Komikku and Mihon do.
     *
     * A chapter is a folder of plain images, so Android's media indexer adds every page to
     * the user's photos unless it is told not to. The `.nomedia` marker is the documented
     * way to say so. It goes into the chapter folder itself, and the title and kind folders
     * above it are marked too: an indexer that already walked a parent must not pick up a
     * new chapter whose own marker arrived a moment later.
     *
     * [segments] are the same ones the chapter folder was created from, so no URI is ever
     * taken apart by hand: a picked folder's document ids are opaque and encoded.
     */
    private fun hideFromGallery(base: DownloadBase, segments: List<String>) {
        if (segments.isEmpty()) return
        storage.ensureNoMedia(storage.createDir(base, segments))
        if (segments.size > 1) storage.ensureNoMedia(storage.createDir(base, segments.dropLast(1)))
        if (segments.size > 2) {
            storage.ensureNoMedia(storage.createDir(base, segments.take(1)))
        }
    }

    /**
     * Marks chapters saved before markers existed, once per launch.
     *
     * Without this the fix would only protect new downloads: pages already indexed stay in
     * the gallery for good (the gallery keeps its own copy of the row), so the folder is
     * marked and rescanned to drop them. A rescan costs one media query per saved chapter,
     * which is cheaper than walking every page again.
     */
    private suspend fun hideSavedDownloadsFromGallery() {
        // The kind roots are written only where they already exist. Creating all three on
        // every launch would leave empty `Books` and `Movies` folders in a photo library
        // the user picked, which is a visible change nobody asked for. `currentBase` is
        // still needed first: a revoked grant must not stop the app from starting.
        if (currentBaseOrNull() == null) return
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
    }

    private suspend fun downloadManga(
        row: DownloadEntity,
        sourceKey: String,
        episode: app.allfun.data.db.EpisodeEntity,
        source: app.allfun.data.source.MediaSource,
        token: Long
    ) {
        val pages = source.pages(sourceKey, episode.sourceUnitId ?: episode.id)
        if (pages.isEmpty()) throw IOException("This provider returned no pages for that chapter.")
        val base = currentBase()
        val directory = storage.createDir(base, unitSegments(row))
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        // Mark the chapter folder before the first page is written. Android's media indexer
        // runs while files land, so a marker added after the last page would leave the pages
        // it had already seen in the gallery. An empty folder is also written before any
        // page, which is why this happens here rather than at completion.
        hideFromGallery(base, unitSegments(row))
        val uris = arrayOfNulls<String>(pages.size)
        val done = AtomicInteger(0)
        val bytes = AtomicLong(0L)
        // Sharing one pool between four chapters gave each chapter barely three sockets,
        // so every chapter crawled. This chapter gets its own fair share on top of the
        // global pool: a single chapter keeps several pages in flight, and a fourth
        // chapter cannot take the sockets away from the other three.
        val chapterPermits = Semaphore(MAX_PARALLEL_PAGES_PER_CHAPTER)
        // One listing up front replaces four provider queries per page (find, exists, size,
        // then size again after writing). On a picked folder that was the difference
        // between a chapter that finishes quickly and one that spends most of its time
        // asking the storage provider what it already wrote.
        val alreadySaved = storage.listing(directory).associateBy { it.name }
        // Pages are fetched in a bounded sliding window rather than all at once. Starting
        // every page of a 200-page chapter only puts the surplus on the permit queue, and
        // a big chapter then holds every byte in memory while the last pages wait.
        val publishEvery = (pages.size / 20).coerceAtLeast(1)
        coroutineScope {
            val window = minOf(MAX_PARALLEL_PAGES_PER_CHAPTER * 2, pages.size)
            // Workers share one cursor, so it must be safe across threads: each page index
            // is claimed exactly once even when the IO dispatcher runs them in parallel.
            val cursor = AtomicInteger(0)
            val workers = List(window) {
                async {
                    while (true) {
                        val index = cursor.getAndIncrement()
                        if (index >= pages.size) break
                        val url = pages[index]
                        val name = "page_%03d%s".format(index + 1, extensionFor(url, "jpg"))
                        // Reuse a page already written by an interrupted run; only fetch missing.
                        val existing = alreadySaved[name]?.takeIf { it.size > 0L }
                        val pageBytes = if (existing == null) {
                            val mime = if (name.endsWith(".png", true)) "image/png" else "image/jpeg"
                            val data = fetchBytes(url, chapterPermits)
                            val written = storage.writeStaged(directory, name, mime, data)
                                ?: throw IOException("Page ${index + 1} could not be saved.")
                            uris[index] = written.toString()
                            data.size.toLong()
                        } else {
                            uris[index] = existing.url
                            existing.size
                        }
                        val finished = done.incrementAndGet()
                        val total = bytes.addAndGet(pageBytes)
                        if (finished == pages.size || finished % publishEvery == 0) {
                            publish(
                                row,
                                token,
                                (finished * 100) / pages.size,
                                finished,
                                total,
                                directory.toString()
                            )
                        }
                    }
                }
            }
            workers.awaitAll()
        }
        val ordered = uris.mapIndexed { index, uri ->
            uri ?: throw IOException("Page ${index + 1} did not download.")
        }
        val manifest = storage.createFile(directory, PAGES_MANIFEST, "application/json")
            ?: throw IOException("The chapter manifest could not be written.")
        storage.writeText(manifest, buildJsonArray { ordered.forEach { add(it) } }.toString())
        complete(row, token, directory.toString(), bytes.get())
    }

    private suspend fun downloadNovel(
        row: DownloadEntity,
        sourceKey: String,
        episode: app.allfun.data.db.EpisodeEntity,
        source: app.allfun.data.source.MediaSource,
        token: Long
    ) {
        val body = source.chapterBody(sourceKey, episode.sourceUnitId ?: episode.id)
        val text = body ?: source.chapterText(sourceKey, episode.sourceUnitId ?: episode.id)
        if (text.isNullOrBlank()) {
            throw IOException("This provider returned no text for that chapter.")
        }
        val base = currentBase()
        val directory = storage.createDir(base, unitSegments(row))
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        val file = storage.createFile(directory, "chapter.html", "text/html")
            ?: throw IOException("The chapter could not be saved.")
        hideFromGallery(base, unitSegments(row))
        val html = if (body != null) text else text
            .split(Regex("\n\\s*\n"))
            .joinToString("\n") { "<p>" + it.replace("&", "&amp;").replace("<", "&lt;") + "</p>" }
        storage.writeText(file, html)
        complete(row, token, file.toString(), html.toByteArray().size.toLong())
    }

    private suspend fun downloadVideo(
        row: DownloadEntity,
        sourceKey: String,
        episode: app.allfun.data.db.EpisodeEntity,
        source: app.allfun.data.source.MediaSource,
        token: Long
    ) {
        val streams = sourceHub.streamsFor(
            originSourceId = source.id,
            key = sourceKey,
            unitId = episode.sourceUnitId ?: episode.id,
            payload = episode.payload
        )
        if (streams.isEmpty()) {
            throw IOException(
                "This provider offers no downloadable file. Browser-only streams cannot " +
                    "be saved by AllFun."
            )
        }
        // Pick something that can be saved whole: a direct file before a torrent, and a
        // torrent before a segmented HLS/DASH playlist that has no single file behind it.
        // Resolution decides first, because a download is kept and rewatched — unlike
        // playback, where the smallest release that starts fast is the better default.
        fun isSegmented(candidate: StreamInfo): Boolean {
            val lower = candidate.url.substringBefore('?').lowercase()
            return candidate.transcoded || lower.endsWith(".m3u8") || lower.endsWith(".mpd")
        }
        val stream = streams[StremioTorrents.bestDownloadIndex(streams) { !isSegmented(it) }]
        val base = currentBase()
        val segments = listOf(
            DownloadStorage.folderFor(row.kind),
            DownloadStorage.safeName(row.mediaTitle)
        )
        val directory = storage.createDir(base, segments)
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        // A downloaded film is media, so the gallery would index it next to the user's own
        // videos. The marker keeps the app's copies out of it; playback is unaffected.
        hideFromGallery(base, segments)
        if (stream.torrent != null) {
            // The name carries no extension: only libtorrent knows the container, and it
            // appends the real one once the file list arrives. `stream.url` is the magnet,
            // so asking it for an extension used to fall back to .mp4 and end up as
            // "Name.mp4.mkv" beside a correctly named subtitle.
            val name = DownloadStorage.safeName(row.unitTitle)
            if (base is DownloadBase.Private) {
                val finalDir = directory.path?.let(::File)
                    ?: throw IOException("The downloads folder is not available.")
                val finalFile = File(finalDir, name)
                // Persist the file this row will produce, not the folder holding every unit
                // of the title. Cancelling one episode used to delete `directory` with
                // `deleteRecursively`, taking the other downloaded episodes with it.
                publish(
                    row,
                    token,
                    row.progress,
                    100,
                    row.downloadedBytes,
                    Uri.fromFile(finalFile).toString()
                )
                val downloaded = torrentDownloads.download(
                    stream.torrent,
                    finalFile,
                    stagingKey = row.key
                ) { progress ->
                    publish(
                        row,
                        token,
                        progress.percent,
                        0,
                        progress.bytes,
                        Uri.fromFile(finalFile).toString(),
                        progress.total
                    )
                }
                // Only after the video is on disk: a failed torrent must not leave an
                // orphan subtitle that looks like a finished download.
                saveSubtitle(stream, directory, downloaded.name)
                complete(row, token, downloaded.path, downloaded.length())
                return
            }
            // A user folder cannot be written with libtorrent's random access, so the
            // torrent finishes in app staging and is copied into the folder once.
            val staging = File(appContext.filesDir, "torrent-staging/${row.key.hashCode()}")
                .apply { deleteRecursively(); mkdirs() }
            try {
                val downloaded = torrentDownloads.download(
                    stream.torrent,
                    File(staging, name),
                    stagingKey = row.key
                ) { progress ->
                    publish(
                        row,
                        token,
                        progress.percent,
                        0,
                        progress.bytes,
                        directory.toString(),
                        progress.total
                    )
                }
                val target = storage.importFile(
                    directory,
                    File(downloaded.path).name,
                    "video/*",
                    downloaded.path.let(::File)
                ) ?: throw IOException("The film could not be copied into the downloads folder.")
                saveSubtitle(stream, directory, File(downloaded.path).name)
                complete(row, token, target.toString(), downloaded.length())
            } finally {
                staging.deleteRecursively()
            }
            return
        }
        if (!stream.url.startsWith("http://", true) && !stream.url.startsWith("https://", true)) {
            throw IOException("This provider returned a link AllFun cannot download.")
        }
        val lowerUrl = stream.url.substringBefore('?').lowercase()
        if (lowerUrl.endsWith(".m3u8") || lowerUrl.endsWith(".mpd")) {
            throw IOException(
                "This provider streams in segments (HLS/DASH), so there is no single file to " +
                    "save. Stream it instead; AllFun will not store an unplayable playlist."
            )
        }
        val name = DownloadStorage.safeName(row.unitTitle) + extensionFor(stream.url, "mp4")
        val partial = storage.partialIn(storage.listing(directory), name)
        var onDisk = partial?.size ?: 0L
        val partialUri = partial?.url?.let { storage.parse(it) }
            ?: storage.createPartial(directory, name, "video/*")
            ?: throw IOException("The film could not be created in the downloads folder.")
        var written = 0L
        retryTransfer {
            // Everything already written by an earlier attempt is kept: the retry asks the
            // server for the rest of it rather than starting a 900 MB film over.
            onDisk = storage.sizeOf(partialUri)
            val builder = okhttp3.Request.Builder()
                .url(stream.url)
                .apply { stream.headers.forEach { (key, value) -> header(key, value) } }
            if (onDisk > 0L) builder.header("Range", "bytes=$onDisk-")
            val call = http.client.newCall(builder.build())
            // stopRuns() cancels this call, so a pause does not wait for the next read.
            activeCalls[row.key] = call
            try {
                withContext(Dispatchers.IO) {
                    call.execute().use { response ->
                        val plan = DownloadResume.plan(
                            alreadyOnDisk = onDisk,
                            status = response.code,
                            contentLength = response.body.contentLength(),
                            ranged = onDisk > 0L
                        )
                        when (plan) {
                            is DownloadResume.AlreadyComplete -> {
                                written = onDisk
                                return@use
                            }
                            is DownloadResume.Restart -> {
                                // A server that ignores Range sends the whole file. The
                                // partial copy is truncated in place rather than deleted:
                                // a picked folder's document URI stops working once deleted.
                                onDisk = 0L
                                if (!response.isSuccessful) {
                                    throw IOException("HTTP ${response.code} while downloading this file")
                                }
                                written = transfer(response, partialUri, 0L, plan.total, row, token)
                            }
                            is DownloadResume.Continue -> {
                                written = transfer(
                                    response, partialUri, plan.offset, plan.total, row, token
                                ) + plan.offset
                            }
                        }
                    }
                }
            } finally {
                activeCalls.remove(row.key, call)
            }
        }
        if (written <= 0) throw IOException("The downloaded file is empty")
        val target = storage.finishPartial(partialUri, directory, name, "video/*")
            ?: throw IOException("The film could not be moved into the downloads folder.")
        saveSubtitle(stream, directory, name)
        complete(row, token, target.toString(), written)
    }

    /**
     * Copies [response]'s body into [target], appending after [offset]. Progress is reported
     * against the whole file, so a resume starts at 60% rather than falling back to 0.
     *
     * @return the bytes this response contributed.
     */
    private suspend fun transfer(
        response: Response,
        target: Uri,
        offset: Long,
        total: Long,
        row: DownloadEntity,
        token: Long
    ): Long {
        val input = response.body.byteStream()
        var count = offset
        var lastPercent = if (total > 0L) ((offset * 100) / total).toInt() else -2
        var lastPublishAt = 0L
        val output = if (offset > 0L) storage.openAppend(target) else storage.openOutput(target)
        output.use {
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                it.write(buffer, 0, read)
                count += read
                val percent = if (total > 0L) ((count * 100) / total).toInt() else -1
                val now = System.currentTimeMillis()
                // A database write per 64 KB was itself slowing the file down; report when
                // the percentage moves, or twice a second when the server sent no length.
                val due = if (percent >= 0) {
                    percent != lastPercent
                } else {
                    now - lastPublishAt >= PROGRESS_INTERVAL_MS
                }
                if (due) {
                    publish(row, token, percent, 100, count, target.toString(), total)
                    lastPercent = percent
                    lastPublishAt = now
                }
            }
        }
        return count - offset
    }

    /** The folder new rows go into; a revoked grant fails the row instead of scattering files. */
    private suspend fun currentBase(): DownloadBase {
        val now = settings.current()
        val base = storage.base(now.downloadTreeUri, now.downloadTreeLabel)
        if (base is DownloadBase.Unavailable) {
            throw IOException(
                "The downloads folder is no longer accessible. Choose it again in " +
                    "Settings → Downloads."
            )
        }
        return base
    }

    private fun unitSegments(row: DownloadEntity): List<String> = listOf(
        DownloadStorage.folderFor(row.kind),
        DownloadStorage.safeName(row.mediaTitle),
        DownloadStorage.safeName(row.unitTitle)
    )

    /** The current destination, or null when the grant is gone; for best-effort work. */
    private suspend fun currentBaseOrNull(): DownloadBase? =
        runCatching { currentBase() }.getOrNull()

    /**
     * Saves the stream's primary subtitle next to the video as `<video>.<lang>.<ext>`.
     *
     * A download that kept only the picture lost subtitles for offline viewing, which made
     * a downloaded film strictly worse than streaming it. Only the first track is kept: it
     * is the language the viewer is already watching with, and storing every language would
     * multiply the network cost of a download for tracks nobody asked for.
     */
    private suspend fun saveSubtitle(stream: StreamInfo, directory: Uri, videoName: String) {
        val track = stream.subtitles.firstOrNull()
            ?: stream.subtitleUrl?.let { SubtitleTrack(lang = "und", url = it) }
            ?: return
        val extension = track.format
        // The language comes from an addon, so it is used as a file name only after the same
        // sanitising a title gets; "EN/Sub" must not try to create a folder called "EN".
        val language = DownloadStorage.safeName(track.lang).lowercase()
        val name = videoName.substringBeforeLast('.', videoName) + "." + language + "." + extension
        val target = storage.createFile(directory, name, subtitleMime(extension)) ?: return
        runCatching {
            withContext(Dispatchers.IO) {
                // Subtitle hosts sometimes reject a bare request the way the video host
                // does, so the stream's headers travel with the download.
                val request = okhttp3.Request.Builder()
                    .url(track.url)
                    .apply { stream.headers.forEach { (key, value) -> header(key, value) } }
                    .build()
                http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    storage.openOutput(target).use { output ->
                        response.body.byteStream().copyTo(output)
                    }
                }
            }
        }.onFailure { Log.w(TAG, "could not save the subtitle for $videoName", it) }
    }

    private fun subtitleMime(extension: String): String = when (extension) {
        "srt" -> "application/x-subrip"
        "ass", "ssa" -> "text/x-ssa"
        else -> "text/vtt"
    }

    // ------------------------------------------------------------------- helpers

    /**
     * Komikku retries a failed transfer three times, waiting 2, 4 and 8 seconds. Doing the
     * same here keeps a flaky host from failing a whole chapter on one bad response.
     */
    private suspend fun <T> retryTransfer(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (attempt >= MAX_RETRIES) throw error
                delay((2L shl attempt) * 1_000L)
                attempt++
            }
        }
    }

    /**
     * Fetches one page through OkHttp's asynchronous queue, so cancelling the coroutine
     * also aborts the socket instead of waiting for the body to finish.
     *
     * The chapter permit is taken first and the global permit second: a chapter that has
     * already used its own share cannot hold a global slot while it waits, which is what
     * kept the fair share of four chapters actually fair. Each permit is held per attempt,
     * not across the retry backoff, so a slow host cannot park the pool.
     */
    private suspend fun fetchBytes(url: String, chapterPermits: Semaphore): ByteArray =
        retryTransfer {
            chapterPermits.withPermit {
                pagePermits.withPermit { fetchPageOnce(url) }
            }
        }

    private suspend fun fetchPageOnce(url: String): ByteArray {
        val builder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", HostServices.userAgent)
        ImageHeaders.forUrl(url).forEach { (key, value) -> builder.header(key, value) }
        val call = pageClient.newCall(builder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            if (!it.isSuccessful) {
                                throw IOException("HTTP ${it.code} while downloading a page")
                            }
                            val bytes = it.body.bytes()
                            if (continuation.isActive) continuation.resume(bytes)
                        } catch (t: Throwable) {
                            if (continuation.isActive) continuation.resumeWithException(t)
                        }
                    }
                }
            })
        }
    }

    private suspend fun markRunning(row: DownloadEntity, token: Long) {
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

    private suspend fun publish(
        row: DownloadEntity,
        token: Long,
        progress: Int,
        @Suppress("UNUSED_PARAMETER") steps: Int,
        bytes: Long,
        path: String?,
        total: Long = 0
    ) {
        writeIfCurrent(row.key, token) {
            dao.update(
                key = row.key,
                status = DownloadStatus.RUNNING,
                progress = progress,
                bytes = bytes,
                total = total,
                path = path,
                error = null,
                note = null,
                completedAt = null
            )
        }
    }

    private suspend fun complete(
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

    private fun extensionFor(url: String, fallback: String): String {
        val ext = url.substringBefore('?').substringAfterLast('.', "")
            .lowercase()
            .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
        return "." + (ext ?: fallback)
    }

    private fun key(mediaId: String, unitId: String) = "$mediaId|$unitId"

    companion object {
        private const val PAGES_MANIFEST = "pages.json"

        /** One chapter uses a few connections; the pool caps the whole queue. */
        private const val MAX_PARALLEL_PAGE_FETCHES = 20

        /** A chapter's own share of the pool, so four chapters make progress together. */
        private const val MAX_PARALLEL_PAGES_PER_CHAPTER = 5

        /** How often a file with no Content-Length reports progress. */
        private const val PROGRESS_INTERVAL_MS = 500L

        /** Extra attempts after a transfer fails: Komikku waits 2, 4 then 8 seconds. */
        private const val MAX_RETRIES = 3

        /** Subtitle files saved next to a downloaded video. */
        private val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")

        /**
         * The subtitles saved beside [videoName], from a listing of its folder.
         *
         * A download writes `<video>.<lang>.<ext>` next to the video, so the language is in
         * the file name and no database column is needed. Matching on the video's own stem
         * keeps a film from picking up a neighbouring episode's subtitles, which share the
         * folder in a season download.
         */
        fun sidecarTracks(videoName: String, files: List<Sibling>): List<SubtitleTrack> {
            val stem = videoName.substringBeforeLast('.', videoName)
            return files
                .filter { it.size > 0L }
                .filter { file ->
                    file.name.startsWith("$stem.") &&
                        SUBTITLE_EXTENSIONS.any { file.name.endsWith(".$it", ignoreCase = true) }
                }
                .sortedBy { it.name }
                .map { file ->
                    val middle = file.name.removePrefix("$stem.").substringBeforeLast('.')
                    SubtitleTrack(lang = middle.ifBlank { "und" }, url = file.url)
                }
        }

        private const val TAG = "DownloadManager"
    }
}
