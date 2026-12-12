package app.allfun.data.model

/**
 * What kind of delivery a stream URL points at.
 *
 * Peers are the slow part of a torrent: the first frames wait for someone to upload them.
 * A segmented playlist is fetched from an ordinary web server instead, so it starts in
 * roughly one round trip and seeks by segment rather than by waiting on a swarm. Those
 * playlists need a different player source than a plain file, and the choice is decided
 * from the URL alone, which keeps this testable without Android or ExoPlayer types.
 */
enum class StreamDelivery {
    /** One file behind one URL: MP4, MKV, and the web seed of a torrent. */
    FILE,

    /** An `.m3u8` playlist with `.ts` or `.m4s` segments. */
    HLS,

    /** An `.mpd` manifest with fragmented-MP4 or WebM segments. */
    DASH,

    /**
     * A magnet or info hash. Bytes come from peers, so it is the slow path this enum
     * exists to route around when a source also offers something delivered over HTTP.
     */
    TORRENT
}

/**
 * Rules for reading a stream URL, with no network and no player involved.
 *
 * Addons label streams inconsistently: some put the playlist behind a query string,
 * some hide it behind an extension-less path, and Stremio's own manifest names HLS and
 * DASH with a `behaviorHints`/`name` hint that does not survive download. Detection
 * therefore looks at the path and, failing that, at query values that name a format.
 */
object StreamFormats {

    /** File extensions that mean a segmented playlist rather than a single file. */
    private val HLS_EXTENSIONS = listOf("m3u8", "m3u")
    private val DASH_EXTENSIONS = listOf("mpd")

    /**
     * Query keys whose value sometimes carries the format when the path does not,
     * for example `?format=m3u8` on a signed CDN link.
     */
    private val FORMAT_KEYS = listOf("format", "type", "container", "fmt", "ext")

    /** The path part of [url], without query or fragment, lowercased. */
    private fun pathOf(url: String): String =
        url.substringBefore('#').substringBefore('?').lowercase()

    /** The query values of [url], keyed and lowercased, for format hints only. */
    private fun queryFormat(url: String): String? {
        val query = url.substringBefore('#').substringAfter('?', "")
        if (query.isEmpty()) return null
        return query
            .split('&')
            .mapNotNull { part ->
                val key = part.substringBefore('=', "").lowercase()
                if (key !in FORMAT_KEYS) null else part.substringAfter('=', "").lowercase()
            }
            .firstOrNull { it.isNotBlank() }
    }

    /**
     * The delivery behind [url], or [StreamDelivery.FILE] when nothing marks it as
     * segmented. A null [magnet] stays a file: a torrent is only a torrent when the
     * caller says so, because a magnet string is never an HTTP URL.
     */
    fun deliveryOf(url: String, torrent: Boolean = false): StreamDelivery {
        if (torrent) return StreamDelivery.TORRENT
        val lower = url.trim().lowercase()
        if (lower.startsWith("magnet:")) return StreamDelivery.TORRENT
        val path = pathOf(lower)
        if (HLS_EXTENSIONS.any { path.endsWith(".$it") }) return StreamDelivery.HLS
        if (DASH_EXTENSIONS.any { path.endsWith(".$it") }) return StreamDelivery.DASH
        return when (queryFormat(lower)) {
            "hls", "m3u8", "m3u", "applehttp" -> StreamDelivery.HLS
            "dash", "mpd" -> StreamDelivery.DASH
            else -> StreamDelivery.FILE
        }
    }

    /** The delivery of [stream], using its torrent marker when it has one. */
    fun deliveryOf(stream: StreamInfo): StreamDelivery =
        deliveryOf(stream.url, torrent = stream.torrent != null)

    /**
     * True when the stream is a playlist with no single file behind it, so it can be
     * watched but never saved as one file.
     */
    fun isSegmented(stream: StreamInfo): Boolean =
        when (deliveryOf(stream)) {
            StreamDelivery.HLS, StreamDelivery.DASH -> true
            StreamDelivery.FILE, StreamDelivery.TORRENT -> false
        }

    /**
     * A short word for the sources list, so two entries from the same addon are
     * distinguishable before either is played.
     */
    fun label(delivery: StreamDelivery): String? = when (delivery) {
        StreamDelivery.HLS -> "HLS"
        StreamDelivery.DASH -> "DASH"
        StreamDelivery.FILE -> null
        StreamDelivery.TORRENT -> "Torrent"
    }
}
