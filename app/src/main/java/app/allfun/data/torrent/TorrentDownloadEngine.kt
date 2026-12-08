package app.allfun.data.torrent

import android.content.Context
import android.util.Log
import app.allfun.data.model.TorrentRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.IOException

/** A separate, serialized libtorrent session for files the user chose to keep offline. */
class TorrentDownloadEngine(context: Context) {
    data class Progress(val percent: Int, val bytes: Long, val total: Long, val peers: Int, val rate: Int)

    private val root = File(context.applicationContext.filesDir, "torrent-downloads")
    private val metadataRoot = File(context.applicationContext.filesDir, "torrent-metadata")
    private val session = SessionManager()
    private val lock = Mutex()
    @Volatile private var started = false

    suspend fun download(
        ref: TorrentRef,
        destination: File,
        stagingKey: String,
        onProgress: suspend (Progress) -> Unit
    ): File = lock.withLock {
        withContext(Dispatchers.IO) {
            val coroutine = currentCoroutineContext()
            root.mkdirs()
            destination.parentFile?.mkdirs()
            // Keyed by the queue row, not the destination: the row's path changes from the
            // folder to the finished file mid-download, and a path-derived key meant the
            // pieces were written under one name and swept under another.
            val work = TorrentStaging.directory(root, stagingKey).apply { mkdirs() }
            var handle: TorrentHandle? = null
            var keepPartial = false
            try {
                if (!started) {
                    session.start()
                    started = true
                }
                val params = AddTorrentParams.parseMagnetUri(ref.magnet)
                val infoHash = params.getInfoHashes().getV1()
                    ?: throw IOException("This magnet has no supported torrent hash.")
                // A release downloaded before already has its file list on disk. Handing
                // that to libtorrent skips the metadata exchange, which is the slow part of
                // resuming: without it a paused download starts again at "finding peers"
                // even though every piece it had verified is still in the staging folder.
                val cached = TorrentMetadata.read(metadataRoot, ref.infoHash)
                if (cached != null) {
                    runCatching {
                        // The two-arg overload takes a decoded file list straight into the
                        // staging folder, which is the point: libtorrent rechecks the pieces
                        // already there instead of waiting for metadata again.
                        session.download(TorrentInfo.bdecode(cached), work)
                    }.onFailure { Log.w(TAG, "cached metadata was unusable; using the magnet", it) }
                }
                if (session.find(infoHash) == null) {
                    // Added paused rather than auto-managed. libtorrent documents that pausing
                    // an auto-managed torrent "does not make sense", because its queue manager
                    // is free to resume it: that is what the pause below was fighting. Adding
                    // it paused means nothing is requested until the file list is read and the
                    // wanted file prioritised, and `handle.resume()` is the only thing that
                    // starts it. The two-argument add overload cannot carry flags, so the
                    // magnet path is the only one that needs this.
                    session.download(ref.magnet, work, TorrentFlags.PAUSED)
                }

                val metadataDeadline = System.currentTimeMillis() + METADATA_TIMEOUT_MS
                while (handle == null || !handle.isValid() || !handle.status().hasMetadata()) {
                    coroutine.ensureActive()
                    handle = session.find(infoHash)
                    if (System.currentTimeMillis() > metadataDeadline) {
                        throw IOException("The torrent metadata did not arrive. Try another release.")
                    }
                    delay(POLL_MS)
                }
                // Metadata can arrive before the file priorities are known, so libtorrent
                // would otherwise start pulling every file in a season pack. The magnet path
                // was added paused; clearing the auto-managed flag also covers a handle that
                // was already in the session (a resume) and a handle added from cached
                // metadata, which cannot be given flags at all.
                runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
                runCatching { handle.pause() }
                val files = handle.torrentFile()?.files()
                    ?: throw IOException("The torrent did not provide a file list.")
                if (files.numFiles() == 0) throw IOException("This torrent contains no files.")
                // Cache before the long download, not after: a user who cancels at 40% has
                // still paid for the metadata and should not pay again on retry.
                rememberMetadata(handle, ref)
                // Cached metadata carries only the info dictionary, so the magnet's announce
                // list has to be re-attached or the swarm is reachable by DHT alone.
                runCatching {
                    TorrentMetadata.trackersIn(ref.magnet).forEach { url ->
                        handle.addTracker(AnnounceEntry(url))
                    }
                }
                val selected = selectFile(ref, files.numFiles(), files::filePath, files::fileSize)
                val expectedSize = files.fileSize(selected)
                if (expectedSize <= 0L) throw IOException("The selected torrent file is empty.")
                if (destination.parentFile?.usableSpace?.let { it < expectedSize } == true) {
                    throw IOException("There is not enough storage space for this file.")
                }

                val priorities = Priority.array(Priority.IGNORE, files.numFiles())
                priorities[selected] = Priority.DEFAULT
                handle.prioritizeFiles(priorities)
                val firstPiece = files.pieceIndexAtFile(selected)
                val lastPiece = files.lastPieceIndexAtFile(selected)
                if (firstPiece >= 0 && lastPiece >= firstPiece) {
                    // Both arguments are piece indexes, and the second one is inclusive: the
                    // javadoc says "the first and last piece", and libtorrent asserts
                    // `last_piece >= first_piece`. Passing a count here gave `(0, numPieces)`
                    // for a single-file torrent, which fails that check and quietly leaves
                    // sequential mode off, so a download could arrive in random order.
                    handle.setSequentialRange(firstPiece, lastPiece)
                }
                handle.resume()

                var lastProgress = -1
                while (true) {
                    coroutine.ensureActive()
                    if (!handle.isValid()) throw IOException("The torrent stopped before the file finished.")
                    val status = handle.status()
                    val percent = (status.progress().coerceIn(0f, 1f) * 100).toInt()
                    val bytes = status.totalWantedDone().coerceAtLeast(0L).coerceAtMost(expectedSize)
                    if (percent != lastProgress) {
                        onProgress(Progress(percent, bytes, expectedSize, status.numPeers(), status.downloadRate()))
                        lastProgress = percent
                    }
                    if (status.isFinished() || percent >= 100) break
                    delay(POLL_MS)
                }

                val relative = files.filePath(selected).replace('\\', '/')
                val source = File(work, relative).canonicalFile
                if (!source.path.startsWith(work.canonicalPath + File.separator) || !source.isFile) {
                    throw IOException("The selected torrent file was not saved safely.")
                }
                if (source.length() < expectedSize) throw IOException("The torrent file is incomplete.")
                val extension = source.extension.takeIf { it.isNotBlank() } ?: "mp4"
                // The caller passes the title without an extension, because only libtorrent
                // knows the real container once the file list arrives.
                val finalDestination =
                    File(destination.parentFile, TorrentNaming.finalName(destination.name, extension))
                if (finalDestination.exists() && !finalDestination.delete()) {
                    throw IOException("Could not replace the previous offline file.")
                }
                if (!source.renameTo(finalDestination)) {
                    source.copyTo(finalDestination, overwrite = true)
                    if (!source.delete()) Log.w(TAG, "Could not remove staged torrent file")
                }
                onProgress(Progress(100, finalDestination.length(), finalDestination.length(), 0, 0))
                finalDestination
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // Pause and process shutdown keep verified pieces. The same queue item uses
                // the same staging folder and libtorrent rechecks them when it is resumed.
                keepPartial = true
                throw cancelled
            } catch (error: Throwable) {
                // A failure keeps them for the same reason a pause does: the row stays
                // retryable, and throwing away 900 MB because one peer dropped cost the
                // user the whole film. Only a staging folder with nothing in it is
                // dropped, so a magnet with bad metadata leaves nothing behind.
                keepPartial = work.walkTopDown().any { it.isFile && it.length() > 0L }
                throw error
            } finally {
                handle?.takeIf { it.isValid() }?.let { runCatching { session.remove(it) } }
                if (!keepPartial) work.deleteRecursively()
            }
        }
    }

    /** Drops a paused/failed torrent's retained pieces when the user removes its queue row. */
    fun discardPartial(stagingKey: String) {
        TorrentStaging.directory(root, stagingKey).deleteRecursively()
    }

    /**
     * Where a finished torrent waits while it is copied into a folder the user picked.
     *
     * Inside the same root as the pieces, so the storage report's [stagedBytes] counts it
     * and nothing has to know about a second app-private directory.
     */
    fun importDir(stagingKey: String): File =
        File(root, "import-" + TorrentStaging.key(stagingKey))

    fun stagedBytes(): Long = root.takeIf { it.exists() }
        ?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    /**
     * Stops the libtorrent session and releases its native threads.
     *
     * The engine lives for the whole process, and [SessionManager] keeps its network thread,
     * DHT thread and disk threads alive after the last torrent is removed. An idle queue would
     * therefore leave libtorrent running in the background until the process died. The next
     * [download] starts it again.
     */
    @Synchronized
    fun stop() {
        if (!started) return
        started = false
        runCatching { session.stop() }
            .onFailure { Log.w(TAG, "could not stop the download session", it) }
    }

    /**
     * Saves the file list so a later attempt starts without asking the swarm for it again.
     * The magnet's trackers are re-added here: the bencoded metadata holds the info
     * dictionary only, so without them a resumed download would fall back to DHT.
     */
    private fun rememberMetadata(handle: TorrentHandle, ref: TorrentRef) {
        val bytes = runCatching { handle.torrentFile()?.bencode() }.getOrNull() ?: return
        val target = TorrentMetadata.write(metadataRoot, ref.infoHash, bytes) ?: return
        Log.i(TAG, "cached metadata for ${ref.infoHash} at ${target.name}")
    }

    private fun selectFile(
        ref: TorrentRef,
        count: Int,
        pathAt: (Int) -> String,
        sizeAt: (Int) -> Long
    ): Int {
        ref.fileIndex?.takeIf { it in 0 until count }?.let { return it }
        ref.fileName?.let { wanted ->
            (0 until count).firstOrNull {
                pathAt(it).substringAfterLast('/').equals(wanted.substringAfterLast('/'), true)
            }?.let { return it }
        }
        return (0 until count)
            .filter { pathAt(it).substringAfterLast('/').substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS }
            .maxByOrNull(sizeAt)
            ?: throw IOException("This torrent has no video file.")
    }

    companion object {
        private const val TAG = "TorrentDownloadEngine"
        private const val POLL_MS = 750L
        private const val METADATA_TIMEOUT_MS = 120_000L
        private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "avi", "mov", "webm", "m4v", "ts")
    }
}
