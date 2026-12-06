package app.allfun.data.source

import java.net.URLEncoder
import app.allfun.data.net.ConnectionClass

/**
 * Pure helpers for the torrent half of the Stremio stream protocol.
 *
 * Addons describe a torrent in several shapes: a full `magnet` link, an `infoHash`
 * plus `sources` entries such as `tracker:udp://...` and `dht:<hash>`, and a
 * `behaviorHints.filename` that identifies the intended file. These functions only
 * translate that metadata; the torrent engine decides whether peers exist.
 */
internal object StremioTorrents {

    /** Trackers are the `sources` entries with a usable transport, without their prefix. */
    fun trackers(sources: List<String>): List<String> = sources.mapNotNull { source ->
        val value = source.trim()
            .removePrefix("tracker:")
            .takeIf { it.startsWith("udp://", true) ||
                it.startsWith("http://", true) ||
                it.startsWith("https://", true) }
            ?: return@mapNotNull null
        value
    }.distinct()

    /**
     * Builds a magnet from an info hash. [displayName] is only a suggestion to peers and
     * to the file list; the hash is the identity. Returns null for a malformed hash so a
     * bad addon entry is skipped instead of starting an empty session.
     */
    fun magnet(
        infoHash: String?,
        displayName: String?,
        trackers: List<String>
    ): String? {
        val hash = infoHash?.trim()?.lowercase() ?: return null
        val valid = hash.length == 40 && hash.all { it in '0'..'9' || it in 'a'..'f' } ||
            hash.length == 32 && hash.all { it in '2'..'7' || it in 'a'..'z' }
        if (!valid) return null

        return buildString {
            append("magnet:?xt=urn:btih:").append(hash)
            displayName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append("&dn=").append(encode(it))
            }
            val allTrackers = (trackers + PUBLIC_TRACKERS).distinct()
            allTrackers.forEach { tracker ->
                append("&tr=").append(encode(tracker))
            }
        }
    }

    /**
     * Adds the public trackers a supplied magnet is missing. Addons sometimes hand over
     * a bare `magnet:?xt=...` or one whose announce list is dead, and a larger announce
     * set lets libtorrent find peers sooner instead of waiting on DHT alone.
     */
    fun withFallbackTrackers(magnet: String): String {
        if (!magnet.startsWith("magnet:", ignoreCase = true)) return magnet
        val missing = PUBLIC_TRACKERS.filter { tracker ->
            encode(tracker) !in magnet && tracker !in magnet
        }
        if (missing.isEmpty()) return magnet
        return buildString {
            append(magnet)
            missing.forEach { tracker ->
                append("&tr=").append(encode(tracker))
            }
        }
    }

    /** The 40-character info hash inside a magnet, used to deduplicate releases. */
    fun identity(magnet: String): String =
        magnet.substringAfter("xt=urn:btih:", magnet)
            .substringBefore('&')
            .lowercase()

    /**
     * Resolution preference for the default torrent. A 1080p release buffers on a phone
     * far faster than a 50 GB 4K remux, while 720p is a reasonable fallback. The stream
     * picker still lists every resolution for people who want the largest file.
     */
    fun qualityRank(stream: app.allfun.data.model.StreamInfo): Int {
        val text = labels(stream)
        return when {
            "1080p" in text || "1080i" in text -> 5
            "720p" in text -> 4
            "2160p" in text || "4k" in text -> 3
            "480p" in text -> 2
            else -> 1
        }
    }

    /**
     * Resolution for a download, where bigger is better: unlike playback there is no
     * buffering cost once the file is on disk, so 4K beats 1080p rather than the reverse.
     */
    fun bestQualityRank(stream: app.allfun.data.model.StreamInfo): Int {
        val text = labels(stream)
        return when {
            "2160p" in text || "4k" in text || "uhd" in text -> 5
            "1080p" in text || "1080i" in text || "fhd" in text -> 4
            "720p" in text -> 3
            "480p" in text -> 2
            "360p" in text -> 1
            else -> 0
        }
    }

    /** The resolution as it appears in the quality menu, or "Other" when unlabelled. */
    fun quality(stream: app.allfun.data.model.StreamInfo): String {
        val text = labels(stream)
        return when {
            "2160p" in text || "4k" in text || "uhd" in text -> "4K"
            "1080p" in text || "1080i" in text || "fhd" in text -> "1080p"
            "720p" in text -> "720p"
            "480p" in text -> "480p"
            "360p" in text -> "360p"
            else -> "Other"
        }
    }

    /** Resolutions offered by [streams], default first, without duplicates. */
    fun qualities(streams: List<app.allfun.data.model.StreamInfo>): List<String> =
        streams.map(::quality)
            .distinct()
            .sortedBy(::qualityPriority)

    /**
     * The release to start without asking. Kept as a thin alias so card and screen callers
     * do not need to know about connection classes; [ConnectionAwareRanking.bestIndex] is
     * the one implementation, shared with the picker's ordering.
     */
    fun bestIndexFor(
        streams: List<app.allfun.data.model.StreamInfo>,
        connection: ConnectionClass,
        viewerQuality: String? = null
    ): Int = ConnectionAwareRanking.bestIndex(streams, connection, viewerQuality)

    /**
     * The release AllFun should start without asking. [preferredQuality] defaults to
     * 720p, which starts quickly on a phone; within that resolution a direct file wins
     * because it needs no swarm, then the best-seeded release, then the smallest file.
     *
     * This is the connection-unaware pick, kept for [selectQuality] where the viewer has
     * named a resolution and the link no longer matters.
     */
    fun bestStreamIndex(
        streams: List<app.allfun.data.model.StreamInfo>,
        preferredQuality: String? = null
    ): Int {
        if (streams.isEmpty()) return -1
        val target = preferredQuality ?: DEFAULT_QUALITY
        return streams.indices.minWithOrNull(
            compareBy<Int> { index ->
                val quality = quality(streams[index])
                if (quality == target) 0 else 1 + qualityPriority(quality)
            }
                .thenBy { index -> if (streams[index].torrent == null) 0 else 1 }
                .thenByDescending { index -> streams[index].torrent?.seeds ?: 0 }
                .thenBy { index -> sizeBytes(streams[index]) ?: Long.MAX_VALUE }
        ) ?: -1
    }

    /**
     * The release to keep for offline viewing. [bestStreamIndex] optimises for a quick
     * start, so it happily picks 720p; a download is watched repeatedly, so resolution
     * leads here. A torrent loses to a direct file of the same resolution because it has
     * to find peers first, and [savable] lets the caller drop segmented playlists that
     * have no single file behind them. Falls back to the whole list when nothing is savable
     * so the caller can still report the real reason.
     */
    fun bestDownloadIndex(
        streams: List<app.allfun.data.model.StreamInfo>,
        savable: (app.allfun.data.model.StreamInfo) -> Boolean = { true }
    ): Int {
        if (streams.isEmpty()) return -1
        val candidates = streams.indices.filter { savable(streams[it]) }
            .ifEmpty { streams.indices.toList() }
        return candidates.minWithOrNull(
            compareByDescending<Int> { index -> bestQualityRank(streams[index]) }
                .thenBy { index -> if (streams[index].torrent == null) 0 else 1 }
                .thenByDescending { index -> streams[index].torrent?.seeds ?: 0 }
                .thenBy { index -> sizeBytes(streams[index]) ?: Long.MAX_VALUE }
        ) ?: -1
    }

    /**
     * Parses the size addons advertise in the stream description ("?? 1.4 GB"). File
     * names are searched too because some addons only include the release name.
     */
    fun sizeBytes(stream: app.allfun.data.model.StreamInfo): Long? {
        val text = listOfNotNull(stream.detail, stream.name, stream.torrent?.fileName)
            .joinToString(" ")
        val match = SIZE.find(text) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val multiplier = when (match.groupValues[2].lowercase()) {
            "tb" -> 1024L * 1024L * 1024L * 1024L
            "gb" -> 1024L * 1024L * 1024L
            "mb" -> 1024L * 1024L
            else -> 1024L
        }
        return (value * multiplier).toLong().takeIf { it > 0L }
    }

    /** Human-readable size for the player's quality row, null when unavailable. */
    fun sizeLabel(stream: app.allfun.data.model.StreamInfo): String? {
        val bytes = sizeBytes(stream) ?: return null
        return when {
            bytes >= 1024L * 1024L * 1024L ->
                "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
            else -> "${bytes / 1024L} KB"
        }
    }

    private fun qualityPriority(quality: String): Int = when (quality) {
        DEFAULT_QUALITY -> 0
        "1080p" -> 1
        "480p" -> 2
        "4K" -> 3
        "360p" -> 4
        else -> 5
    }

    private fun labels(stream: app.allfun.data.model.StreamInfo): String =
        listOfNotNull(stream.name, stream.detail, stream.torrent?.fileName)
            .joinToString(" ")
            .lowercase()

    /** Default resolution: what a phone can start quickly without a huge initial buffer. */
    const val DEFAULT_QUALITY = "720p"

    /** The release a download keeps; unchanged by connection, since it is not streamed. */

    private val SIZE = Regex(
        """(\d+(?:[.,]\d+)?)\s*(tb|gb|mb|kb)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Used when an addon sends a bare info hash with no tracker hints. */
    private val PUBLIC_TRACKERS = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://explodie.org:6969/announce"
    )

    /**
     * Seed count as shown by addons (Torrentio uses "👤 450"). Zero means "not advertised",
     * which is still a candidate: DHT may find peers the addon did not report.
     */
    fun seeds(vararg text: String?): Int {
        val joined = text.filterNotNull().joinToString(" ")
        val after = SEEDS_AFTER.find(joined)?.groupValues?.getOrNull(1)
        val before = SEEDS_BEFORE.find(joined)?.groupValues?.getOrNull(1)
        return (after ?: before)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Torrentio and most addons put the label first: "👤 450" / "Seeds: 12". */
    private val SEEDS_AFTER = Regex(
        """(?:👤|seeds?|seeders?)\s*[:：]?\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )

    /** A few addons write the count first: "7 seeders". */
    private val SEEDS_BEFORE = Regex(
        """(\d+)\s*(?:seeds?|seeders?)""",
        RegexOption.IGNORE_CASE
    )
}
