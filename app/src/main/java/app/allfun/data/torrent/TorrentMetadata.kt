package app.allfun.data.torrent

import android.util.Log
import java.io.File
import java.net.URLDecoder

/**
 * The `.torrent` files both engines keep, keyed by info hash.
 *
 * A magnet is only an identity plus a few hints. Turning it into a file list means asking
 * the swarm for metadata, which is the slowest part of starting a torrent and the part that
 * stalls when a release is old. Once libtorrent has the metadata it can be written out as the
 * same bencoded bytes a `.torrent` download would contain, and the next start can skip that
 * handshake entirely.
 *
 * Everything here is file work and string parsing, with no libtorrent types, so the rules
 * that decide a cache path are unit-testable off-device.
 */
internal object TorrentMetadata {

    /**
     * How many releases to keep. Metadata is a few kilobytes each, so the ceiling exists to
     * stop an unbounded directory rather than to save space.
     */
    const val MAX_CACHED = 100

    /**
     * A v1 hash is 40 hex characters, a v2 hash 32 base32 characters. Anything else is
     * refused because the hash becomes a file name: a value containing `/` or `..` would
     * write outside the cache directory.
     */
    private val INFO_HASH = Regex("[0-9a-f]{40}|[2-7a-z]{32}")

    /** The cache key for [infoHash], or null when it is not a hash we can name a file after. */
    fun key(infoHash: String?): String? =
        infoHash?.trim()?.lowercase()?.takeIf { INFO_HASH.matches(it) }

    /** The `.torrent` path for [infoHash], or null when the hash is unusable. */
    fun file(root: File, infoHash: String?): File? =
        key(infoHash)?.let { File(root, "$it.torrent") }

    /** The cached metadata bytes, or null when absent, empty or unreadable. */
    fun read(root: File, infoHash: String?): ByteArray? {
        val file = file(root, infoHash) ?: return null
        return runCatching {
            file.takeIf { it.isFile && it.length() > 0L }?.readBytes()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Stores [bytes] for [infoHash] and trims the directory to [keep] entries.
     *
     * The write goes through a `.part` file and a rename so a process death mid-write cannot
     * leave a truncated `.torrent` that later fails to decode. A failed cache write is
     * logged and ignored: caching is an optimisation, never a reason to fail a playback.
     */
    fun write(root: File, infoHash: String?, bytes: ByteArray, keep: Int = MAX_CACHED): File? {
        val target = file(root, infoHash) ?: return null
        if (bytes.isEmpty()) return null
        return runCatching {
            if (!root.isDirectory && !root.mkdirs()) return@runCatching null
            val staging = File(root, "${target.name}.part")
            staging.writeBytes(bytes)
            if (!staging.renameTo(target)) {
                staging.copyTo(target, overwrite = true)
                staging.delete()
            }
            prune(root, keep)
            target
        }.onFailure { Log.w(TAG, "could not cache torrent metadata", it) }.getOrNull()
    }

    /** Deletes the oldest entries beyond [keep], plus any abandoned `.part` files. */
    fun prune(root: File, keep: Int = MAX_CACHED) {
        val entries = root.listFiles() ?: return
        entries.filter { it.name.endsWith(".part") }.forEach { runCatching { it.delete() } }
        entries
            .filter { it.isFile && it.name.endsWith(".torrent") }
            .sortedByDescending { it.lastModified() }
            .drop(keep)
            .forEach { runCatching { it.delete() } }
    }

    /**
     * The announce URLs carried by a magnet, decoded and de-duplicated. Cached metadata
     * contains only the info dictionary, so these have to be re-added on every start or a
     * repeated play would rely on DHT alone.
     */
    fun trackersIn(magnet: String): List<String> =
        magnet.substringAfter('?', "")
            .split('&')
            .mapNotNull { part ->
                if (!part.startsWith("tr=")) return@mapNotNull null
                runCatching {
                    URLDecoder.decode(part.removePrefix("tr="), "UTF-8")
                }.getOrNull()?.takeIf { it.isNotBlank() }
            }
            .distinct()

    private const val TAG = "TorrentMetadata"
}

/**
 * The scratch directories a playing torrent writes pieces into.
 *
 * Each play gets its own directory because TorrentStream deletes the save location on stop
 * from its own background thread; reusing one directory would let that deletion race the
 * next stream's writes. The cost is that a process kill leaves a directory behind, so the
 * engine sweeps everything except the current one whenever it starts.
 */
internal object TorrentScratch {

    /** Directory names to delete so only [keep] survives. */
    fun stale(root: File, keep: String?): List<File> {
        val entries = root.listFiles() ?: return emptyList()
        return entries.filter { it.isDirectory && it.name != keep }
    }

    /** Total bytes currently staged on disk, including directories left by a crash. */
    fun bytes(root: File): Long =
        root.takeIf { it.exists() }
            ?.walkTopDown()
            ?.filter { it.isFile }
            ?.sumOf { it.length() }
            ?: 0L
}

