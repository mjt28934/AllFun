package app.allfun.data.torrent

import android.content.Context
import android.util.Log
import app.allfun.data.model.TorrentRef
import com.github.se_bastiaan.torrentstream.StreamStatus
import com.github.se_bastiaan.torrentstream.Torrent
import com.github.se_bastiaan.torrentstream.TorrentOptions
import com.github.se_bastiaan.torrentstream.TorrentStream
import com.github.se_bastiaan.torrentstream.listeners.TorrentListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.libtorrent4j.AnnounceEntry
import java.io.File

/**
 * Owns the one libtorrent session used for playback.
 *
 * A Stremio addon can return dozens of torrents for one episode. Only one is streamed
 * at a time: starting a new file stops the previous torrent and removes its temporary
 * pieces, so leaving the player does not leave a seeder running or fill the cache.
 *
 * The engine is deliberately callback-based. libtorrent only reports readiness after
 * the first and last pieces of the selected file are on disk, which can take a while;
 * the player shows that progress instead of freezing on a spinner.
 */
class TorrentEngine(context: Context) {

    /**
     * What the player can say while a torrent is starting.
     *
     * [peers] and [connections] are the difference between "still looking" and "found
     * people who do not have the pieces", which look identical from a percentage alone.
     * [trackers] and [dhtNodes] show whether the swarm was ever reachable: a magnet with no
     * working tracker and no DHT nodes cannot improve no matter how long the viewer waits.
     */
    data class Status(
        val bufferPercent: Int,
        val torrentPercent: Int,
        val seeds: Int,
        val downloadSpeed: Int,
        /** Peers libtorrent is connected to, whether or not they are seeds. */
        val peers: Int = 0,
        /** Router-level connections, including peers still handshaking. */
        val connections: Int = 0,
        /** Announce URLs attached to this torrent. */
        val trackers: Int = 0,
        /** Nodes in the session's DHT routing table. */
        val dhtNodes: Int = 0,
        /** False while the file list is still being fetched from the swarm. */
        val metadataReady: Boolean = true
    )

    interface Callbacks {
        fun onStatus(status: Status)
        fun onReady()
        fun onError(message: String, technical: String?)
    }

    private val root = File(context.cacheDir, "torrent-stream")
    private val metadataRoot = File(context.cacheDir, "torrent-metadata")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Written on the main thread and read from libtorrent's listener thread, so the
    // fields that decide whether a callback is still wanted must be visible there.
    @Volatile
    private var session: TorrentStream? = null

    @Volatile
    private var client: Callbacks? = null

    @Volatile
    private var ref: TorrentRef? = null

    private var timeout: Job? = null

    @Volatile
    private var ready = false

    @Volatile
    private var activeTorrent: Torrent? = null

    @Volatile
    private var generation = 0

    /**
     * False until the warmed session has served a play. While false, the next play has to
     * use the directory that session was created with, because a session still booting
     * cannot be told about a new one.
     */
    @Volatile
    private var sessionServedPlay = false

    private val listener = object : TorrentListener {
        override fun onStreamPrepared(torrent: Torrent) {
            if (client == null) return
            val wanted = ref
            val index = chooseFile(torrent, wanted)
            Log.i(TAG, "prepared ${torrent.getFileNames()?.size ?: 0} file(s), using index $index")
            addMagnetTrackers(torrent, wanted)
            runCatching { torrent.setSelectedFileIndex(index) }
                .onFailure { Log.w(TAG, "file selection failed", it) }
            torrent.startDownload()
            // Cache after starting so the write never delays the first piece.
            rememberMetadata(torrent, wanted)
        }

        override fun onStreamStarted(torrent: Torrent) {
            // Progress arrives separately; the UI already says "connecting".
        }

        override fun onStreamReady(torrent: Torrent) {
            if (client == null) return
            Log.i(TAG, "ready: ${torrent.getVideoFile()?.name}")
            activeTorrent = torrent
            ready = true
            timeout?.cancel()
            timeout = null
            client?.onReady()
        }

        override fun onStreamProgress(torrent: Torrent, status: StreamStatus) {
            if (client == null) return
            // A cached .torrent reaches the file list immediately, so hasMetadata() is a
            // cheap way to tell "still fetching the file list" apart from "have the file
            // list, waiting for pieces". TorrentStream reports both as buffering.
            // One native status call per tick: this runs several times a second and each
            // call copies the whole native struct.
            val handle = torrent.getTorrentHandle()
            val native = runCatching { handle.status() }.getOrNull()
            client?.onStatus(
                Status(
                    bufferPercent = status.bufferProgress.coerceIn(0, 100),
                    torrentPercent = status.progress.coerceIn(0f, 100f).toInt(),
                    seeds = status.seeds.coerceAtLeast(0),
                    downloadSpeed = status.downloadSpeed.coerceAtLeast(0),
                    peers = native?.numPeers()?.coerceAtLeast(0) ?: 0,
                    connections = native?.numConnections()?.coerceAtLeast(0) ?: 0,
                    trackers = runCatching { handle.trackers().size }.getOrDefault(0),
                    dhtNodes = runCatching { session?.totalDhtNodes ?: 0 }.getOrDefault(0),
                    // If the native call fails, assume the file list is there: a wrong
                    // "including metadata" only costs a less specific sentence.
                    metadataReady = native?.hasMetadata() ?: true
                )
            )
        }

        override fun onStreamError(torrent: Torrent?, e: Exception?) {
            if (client == null) return
            Log.w(TAG, "torrent error", e)
            val message = e?.message?.takeIf { it.isNotBlank() }
                ?: "The torrent addon returned a file that could not be started."
            fail(
                "This torrent could not be started. It may have no peers, or the addon " +
                    "may have returned a stale info hash.",
                technical = e?.let { "${it.javaClass.simpleName}: ${it.message}" }
                    ?: message
            )
        }

        override fun onStreamStopped() {
            // stop() already clears the client; nothing to forward.
        }
    }

    /**
     * Starts [ref] and reports readiness through [callbacks]. Any previous session is
     * stopped first, including its temporary files.
     */
    @Synchronized
    fun play(ref: TorrentRef, callbacks: Callbacks) {
        stop()
        val token = ++generation
        this.ref = ref
        client = callbacks
        ready = false
        activeTorrent = null

        // Each play writes into its own directory because stop() deletes the previous save
        // location on one of TorrentStream's own threads. A shared directory would let that
        // deletion remove pieces the new stream had just written. The exception is the first
        // play after a warm-up: that session was initialised with the warm-up directory and
        // may still be booting, so it owns that directory until it has served one stream.
        val directory = if (session != null && !sessionServedPlay) {
            File(root, WARM_UP_DIRECTORY)
        } else {
            File(root, "session-$token")
        }
        runCatching { directory.mkdirs() }
        val options = options(directory)

        try {
            // TorrentStream.init() builds its libtorrent SessionManager on its own
            // handler thread and only then applies the options passed to init(). Calling
            // setOptions() right after init() would dereference a null session, so a session
            // that is still booting keeps the directory it was created with; the play above
            // picks that same directory rather than waiting for the boot to finish.
            val existing = session
            val stream = if (existing == null) {
                TorrentStream.init(options).also {
                    session = it
                    it.addListener(listener)
                }
            } else {
                if (existing.getSessionManager() != null) {
                    existing.setOptions(options)
                }
                existing
            }
            sessionServedPlay = true
            sweepScratch(keep = directory.name)
            stream.startStream(startUrl(ref))
        } catch (t: Throwable) {
            Log.e(TAG, "could not start torrent", t)
            fail(
                "The torrent engine could not start. Try another stream.",
                technical = "${t.javaClass.simpleName}: ${t.message}"
            )
            return
        }

        timeout = scope.launch {
            delay(TIMEOUT_MS)
            if (token == generation && !ready) {
                fail(
                    "No peers answered in time. The torrent may be old or unseeded; " +
                        "try another stream.",
                    technical = "Torrent metadata or pieces were not available after " +
                        "${TIMEOUT_MS / 1000} seconds."
                )
            }
        }
    }

    /**
     * Starts libtorrent and its DHT before the first play. Session startup and DHT
     * bootstrap take a few seconds; doing that while the viewer is still reading the
     * detail page lets the magnet look for peers as soon as they press play.
     */
    @Synchronized
    fun warmUp() {
        if (session != null) return
        val directory = File(root, WARM_UP_DIRECTORY)
        runCatching { directory.mkdirs() }
        sweepScratch(keep = WARM_UP_DIRECTORY)
        try {
            TorrentStream.init(options(directory)).also {
                session = it
                it.addListener(listener)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "could not warm the torrent session", t)
        }
    }

    /**
     * Removes directories left by a previous process that was killed mid-stream, and the
     * previous play's directory once library cleanup has had a chance to run. A directory
     * cannot be swept while it is the current one.
     */
    private fun sweepScratch(keep: String) {
        val stale = TorrentScratch.stale(root, keep = keep)
        if (stale.isEmpty()) return
        // Worth a line in logcat: a cache that keeps growing is otherwise only visible as a
        // number in Settings, with no way to tell which session left the files behind.
        val reclaimed = stale.sumOf { TorrentScratch.bytes(it) }
        stale.forEach { old ->
            runCatching { old.deleteRecursively() }
                .onFailure { Log.w(TAG, "could not remove stale torrent scratch", it) }
        }
        Log.i(TAG, "swept ${stale.size} stale torrent director(ies), $reclaimed bytes")
    }

    /** The active torrent, once its first pieces are ready for the player. */
    fun currentTorrent(): Torrent? = activeTorrent.takeIf { ready }

    /**
     * Tells libtorrent which part of the file the player is about to read. Without this
     * a seek near the end would wait for ordinary sequential downloading to reach it.
     */
    fun seek(offset: Long) {
        val torrent = activeTorrent ?: return
        runCatching { torrent.setInterestedBytes(offset) }
    }

    /** Stops playback, removes temporary pieces and invalidates pending callbacks. */
    @Synchronized
    fun stop() {
        // A warmed session has no stream yet. Calling stopStream() then would remove the
        // queued libtorrent initialisation and leave the next startStream waiting on a
        // latch that never counts down.
        val hadStream = client != null || activeTorrent != null
        generation++
        timeout?.cancel()
        timeout = null
        client = null
        ref = null
        ready = false
        activeTorrent = null
        if (hadStream) runCatching { session?.stopStream() }
    }

    private fun options(directory: File): TorrentOptions =
        TorrentOptions.Builder()
            .saveLocation(directory)
            .removeFilesAfterStop(true)
            // The listener below selects the addon's file index before starting, so
            // automatic download must not race ahead with the largest file.
            .autoDownload(false)
            .maxConnections(MAX_CONNECTIONS)
            // Enough pieces around the play cursor to start without stalling, but small
            // enough that a slow swarm does not hold the player on 32 MB of padding.
            .prepareSize(PREPARE_SIZE)
            .build()

    /**
     * A .torrent saved from an earlier play starts without asking the swarm for
     * metadata again. The info hash is the identity, so the file cannot go stale.
     */
    private fun startUrl(ref: TorrentRef): String {
        val cached = TorrentMetadata.file(metadataRoot, ref.infoHash)
            ?.takeIf { it.isFile && it.length() > 0L }
            ?: return ref.magnet
        Log.i(TAG, "using cached metadata for ${ref.infoHash}")
        return "file://${cached.absolutePath}"
    }

    /**
     * Saves the torrent's own bencoded metadata. The next play of the same release
     * skips libtorrent's magnet metadata exchange entirely. Written after the stream
     * starts so the write never delays the first piece.
     */
    private fun rememberMetadata(torrent: Torrent, ref: TorrentRef?) {
        val bytes = runCatching {
            torrent.getTorrentHandle().torrentFile()?.bencode()
        }.getOrNull() ?: return
        TorrentMetadata.write(metadataRoot, ref?.infoHash, bytes)
    }

    /**
     * Adds the magnet's announce list to the torrent handle. Cached metadata carries
     * only the info dictionary, so without this a repeated play would fall back to DHT.
     */
    private fun addMagnetTrackers(torrent: Torrent, ref: TorrentRef?) {
        val magnet = ref?.magnet ?: return
        TorrentMetadata.trackersIn(magnet).forEach { tracker ->
            runCatching { torrent.getTorrentHandle().addTracker(AnnounceEntry(tracker)) }
        }
    }

    private fun chooseFile(torrent: Torrent, ref: TorrentRef?): Int {
        val names = torrent.getFileNames()?.toList().orEmpty()
        ref?.fileIndex?.takeIf { it in names.indices }?.let { return it }
        val wanted = ref?.fileName?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        if (wanted != null && names.isNotEmpty()) {
            val match = names.indexOfFirst {
                it.substringAfterLast('/').equals(wanted, ignoreCase = true)
            }
            if (match >= 0) return match
        }
        // -1 tells TorrentStream to pick the largest file, which is the right guess for a
        // movie torrent and for single-file episode torrents.
        return -1
    }

    private fun fail(message: String, technical: String?) {
        val callbacks = client ?: return
        client = null
        ready = false
        activeTorrent = null
        timeout?.cancel()
        timeout = null
        generation++
        runCatching { session?.stopStream() }
        callbacks.onError(message, technical)
    }

    companion object {
        private const val TAG = "TorrentEngine"
        private const val TIMEOUT_MS = 120_000L
        private const val MAX_CONNECTIONS = 80
        private const val PREPARE_SIZE = 8L * 1024L * 1024L

        /** Directory a warmed, not-yet-playing session owns. */
        private const val WARM_UP_DIRECTORY = "warm-up"

        /** Pseudo-URL consumed by [TorrentDataSource]; never opened by the OS. */
        const val PLAYBACK_URI = "torrent://allfun/stream"
        const val SCHEME = "torrent"
    }
}
