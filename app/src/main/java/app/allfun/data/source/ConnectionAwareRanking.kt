package app.allfun.data.source

import app.allfun.data.model.StreamInfo
import app.allfun.data.net.ConnectionClass

/**
 * Picks the release that is likely to start fastest on the connection the viewer is on.
 *
 * A torrent's start time is decided by three things: whether peers exist ([seeds]), how
 * many bytes have to arrive before playback can begin, and whether another option needs
 * no swarm at all (a direct file). Resolution is only a proxy for size, and it is a poor
 * one on its own: a 720p release with 3 seeds starts long after a 1080p release with 400.
 *
 * So the ordering is built from the connection first, then swarms, then size, and
 * resolution last:
 *
 * - Fast unmetered links lead with the highest resolution, and a well-seeded torrent beats
 *   a direct file of the same resolution: the pipe is wide, so a 4K release is fine when
 *   nobody is paying per byte.
 * - Mobile and slow links lead with small, well-seeded releases, and any direct file beats
 *   any torrent, because a swarm may never assemble over tethering.
 * - Unknown links keep the old default (720p first), so nothing changes on a device that
 *   cannot report its connection.
 *
 * Kept free of Android types so the rules are unit-testable.
 */
internal object ConnectionAwareRanking {

    /**
     * Sort key for one stream, lower is better. Use with `sortedBy`.
     *
     * @param connection what the link looks like right now.
     * @param preferredQuality the resolution the viewer chose for this title, if any. It
     *   still wins, because an explicit choice should not be second-guessed.
     */
    fun order(
        stream: StreamInfo,
        connection: ConnectionClass,
        preferredQuality: String? = null
    ): Int {
        val grade = qualityGrade(stream)
        val isTorrent = stream.torrent != null
        val quality = StremioTorrents.quality(stream)

        if (preferredQuality != null && quality == preferredQuality) return 0

        val start = when (connection) {
            ConnectionClass.FAST -> fastStart(grade, isTorrent)
            ConnectionClass.MODERATE -> moderateStart(grade, isTorrent)
            ConnectionClass.SLOW -> slowStart(grade, isTorrent)
            ConnectionClass.UNKNOWN -> unknownStart(grade, isTorrent)
        }
        return 10 + start
    }

    /**
     * The full ordering, ready for `sortedWith`. Ties on grade are broken by seed count
     * (more first) and then by size (smaller first), which is what actually decides
     * which of two same-resolution releases starts sooner.
     */
    fun comparator(
        connection: ConnectionClass,
        preferredQuality: String? = null
    ): Comparator<StreamInfo> = compareBy<StreamInfo> { order(it, connection, preferredQuality) }
        .thenByDescending { it.torrent?.seeds ?: 0 }
        .thenBy { StremioTorrents.sizeBytes(it) ?: Long.MAX_VALUE }

    /**
     * Index of the release to start automatically, or -1 for an empty list.
     *
     * [SourceHub] orders the picker with the same rule, so the release the player starts on
     * is always the first entry the viewer would see. [viewerQuality] is a resolution the
     * viewer chose earlier and still wins over the guess.
     */
    fun bestIndex(
        streams: List<StreamInfo>,
        connection: ConnectionClass,
        viewerQuality: String? = null
    ): Int {
        if (streams.isEmpty()) return -1
        val ranker = comparator(connection, viewerQuality)
        return streams.indices.minWithOrNull { a, b ->
            ranker.compare(streams[a], streams[b])
        } ?: -1
    }

    /**
     * Fast unmetered: resolution leads, because the pipe is wide enough to buffer a large
     * release. Within one resolution a direct file wins, since it needs no swarm. Note a
     * direct 720p still loses to a 1080p torrent, which is the point of ranking by size
     * rather than by transport alone.
     */
    private fun fastStart(grade: Int, isTorrent: Boolean): Int {
        val byQuality = when (grade) {
            5 -> 0      // 4K
            4 -> 3      // 1080p
            3 -> 6      // 720p
            2 -> 9      // 480p
            else -> 12  // unlabelled or other
        }
        return byQuality + if (isTorrent) 1 else 0
    }

    /**
     * Moderate: a direct file leads, because a link this size may take a while to assemble
     * a swarm. Then 1080p, 720p, and 4K last: not because 4K is unplayable, but because it
     * is the release most likely to stall on a middling link.
     */
    private fun moderateStart(grade: Int, isTorrent: Boolean): Int = when {
        !isTorrent -> 0
        grade == 4 -> 1      // 1080p
        grade == 3 -> 2      // 720p
        grade == 5 -> 3      // 4K
        grade == 2 -> 4      // 480p
        else -> 5
    }

    /**
     * Slow or metered: small first. Direct beats torrent (a swarm may never assemble on a
     * link this thin), then 480p/720p, and 4K last regardless of seed count.
     */
    private fun slowStart(grade: Int, isTorrent: Boolean): Int = when {
        !isTorrent -> 0
        grade == 2 -> 1      // 480p
        grade == 3 -> 2      // 720p
        grade == 4 -> 3      // 1080p
        grade == 5 -> 5      // 4K, worst
        else -> 4
    }

    /** Unknown: the previous default — 720p, then 1080p, 480p, 4K. */
    private fun unknownStart(grade: Int, isTorrent: Boolean): Int = when {
        grade == 3 -> 0      // 720p
        !isTorrent -> 1
        grade == 4 -> 2      // 1080p
        grade == 2 -> 3      // 480p
        grade == 5 -> 4      // 4K
        else -> 5
    }

    /**
     * Resolution grade, 2..5, matching [StremioTorrents.bestQualityRank]. Unlabelled
     * releases grade 3: they are usually a plain 720p/1080p encode and excluding them
     * would hide releases from addons that do not name their quality.
     */
    private fun qualityGrade(stream: StreamInfo): Int =
        when (val rank = StremioTorrents.bestQualityRank(stream)) {
            0 -> 3
            else -> rank
        }
}
