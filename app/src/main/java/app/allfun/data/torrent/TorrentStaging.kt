package app.allfun.data.torrent

import java.io.File
import java.security.MessageDigest

/**
 * Where one download row keeps its pieces, and what the finished file is called.
 *
 * Both rules were wrong in ways that only showed up on a real device, so they live here as
 * plain functions with no libtorrent types: the rules can then be pinned in a unit test
 * instead of being discovered by losing a user's downloads.
 */
internal object TorrentStaging {

    /**
     * The cache key for a queue row.
     *
     * Keyed by the row, never by the destination. A row's path changes from the title folder
     * to the finished file while it runs, so hashing the path wrote pieces under one name and
     * looked for them under another: `discardPartial` deleted an empty directory while the
     * real pieces stayed on disk forever.
     */
    fun key(rowKey: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(rowKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** The staging directory for [rowKey] under [root], whether or not it exists yet. */
    fun directory(root: File, rowKey: String): File = File(root, key(rowKey))
}

internal object TorrentNaming {

    /**
     * The file name a torrent's selected file is saved under.
     *
     * The download starts before the file list is known, so the caller names the file after
     * the episode and the engine appends the real container once it finds it. Appending to a
     * name that already carried a guessed extension produced `Episode.mp4.mkv`, which plays
     * but reads as a broken file and no longer matches the subtitle saved beside it.
     */
    fun finalName(destinationName: String, extension: String): String {
        val suffix = extension.removePrefix(".")
        if (suffix.isBlank()) return destinationName
        return if (destinationName.endsWith(".$suffix", ignoreCase = true)) {
            destinationName
        } else {
            "$destinationName.$suffix"
        }
    }
}
