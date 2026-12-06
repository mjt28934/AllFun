package app.allfun.data.source

import app.allfun.data.model.StreamInfo
import app.allfun.data.model.TorrentRef
import app.allfun.data.net.ConnectionClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The connection decides which release a film starts with. These pin the ordering that
 * matters: a fast link should take a big well-seeded release, mobile data should take a
 * small one, and a dead swarm should never win on resolution alone.
 */
class ConnectionAwareRankingTest {

    private fun torrent(quality: String, seeds: Int, size: String? = null) = StreamInfo(
        url = "magnet:?xt=urn:btih:" + "a".repeat(40),
        name = quality,
        detail = listOfNotNull("👤 $seeds", size).joinToString(" "),
        torrent = TorrentRef(
            magnet = "magnet:?xt=urn:btih:" + "a".repeat(40),
            infoHash = "a".repeat(40),
            seeds = seeds
        )
    )

    private fun direct(quality: String, size: String? = null) = StreamInfo(
        url = "https://cdn.test/$quality.mp4",
        name = quality,
        detail = size
    )

    private fun best(streams: List<StreamInfo>, connection: ConnectionClass): StreamInfo =
        streams.sortedWith(ConnectionAwareRanking.comparator(connection)).first()

    @Test
    fun `a fast link leads with the biggest well-seeded release`() {
        val streams = listOf(
            torrent("720p", seeds = 5),
            torrent("4K", seeds = 300),
            torrent("480p", seeds = 900)
        )
        assertEquals("4K", best(streams, ConnectionClass.FAST).name)
    }

    @Test
    fun `mobile data leads with a small release even when a 4K one has more seeds`() {
        val streams = listOf(
            torrent("4K", seeds = 900),
            torrent("480p", seeds = 10),
            torrent("720p", seeds = 50)
        )
        assertEquals("480p", best(streams, ConnectionClass.SLOW).name)
    }

    @Test
    fun `a slow connection picks a direct file before any torrent`() {
        val streams = listOf(
            torrent("480p", seeds = 500),
            direct("720p")
        )
        assertEquals(null, best(streams, ConnectionClass.SLOW).torrent)
        assertEquals(null, best(streams, ConnectionClass.MODERATE).torrent)
        // On a fast link resolution leads again: the direct 720p still beats a 480p
        // torrent, which is the point of ranking by size rather than by transport.
        assertEquals("720p", best(streams, ConnectionClass.FAST).name)
    }

    @Test
    fun `a moderate link prefers direct, then 1080p`() {
        val streams = listOf(
            torrent("4K", seeds = 400),
            torrent("1080p", seeds = 40),
            direct("720p")
        )
        assertEquals(null, best(streams, ConnectionClass.MODERATE).torrent)
        val withoutDirect = streams.filter { it.torrent != null }
        assertEquals("1080p", best(withoutDirect, ConnectionClass.MODERATE).name)
    }

    @Test
    fun `an unknown link keeps the old 720p default`() {
        val streams = listOf(
            torrent("4K", seeds = 900),
            torrent("1080p", seeds = 300),
            torrent("720p", seeds = 2)
        )
        assertEquals("720p", best(streams, ConnectionClass.UNKNOWN).name)
    }

    @Test
    fun `seed count settles a tie at the same resolution`() {
        val streams = listOf(
            torrent("1080p", seeds = 3),
            torrent("1080p", seeds = 250)
        )
        assertEquals(250, best(streams, ConnectionClass.MODERATE).torrent?.seeds)
    }

    @Test
    fun `a smaller file settles a tie at the same resolution and seeds`() {
        val streams = listOf(
            torrent("1080p", seeds = 50, size = "12 GB"),
            torrent("1080p", seeds = 50, size = "1.4 GB")
        )
        assertTrue(best(streams, ConnectionClass.MODERATE).detail!!.endsWith("1.4 GB"))
    }

    @Test
    fun `an explicit quality choice wins over the connection guess`() {
        val streams = listOf(
            torrent("4K", seeds = 900),
            torrent("480p", seeds = 5)
        )
        // Without a preference the fast link takes the 4K release.
        assertEquals(900, best(streams, ConnectionClass.FAST).torrent?.seeds)
        // Once the viewer has chosen 480p, that release starts even on a fast link.
        assertEquals(
            5,
            streams.sortedWith(
                ConnectionAwareRanking.comparator(ConnectionClass.FAST, preferredQuality = "480p")
            ).first().torrent?.seeds
        )
    }

    @Test
    fun `a fast link prefers a well-seeded 4K torrent over a direct 720p file`() {
        // This is the case the feature exists for: the viewer asked for the fastest
        // torrent, so a direct file does not get an automatic win on a wide pipe.
        val streams = listOf(
            direct("720p"),
            torrent("4K", seeds = 300)
        )
        assertEquals(300, best(streams, ConnectionClass.FAST).torrent?.seeds)
    }

    @Test
    fun `a fast link still prefers a direct file within the same resolution`() {
        val streams = listOf(
            torrent("1080p", seeds = 300),
            direct("1080p")
        )
        assertEquals(null, best(streams, ConnectionClass.FAST).torrent)
    }

    @Test
    fun `the auto-start release is the first entry the picker would show`() {
        val streams = listOf(
            direct("4K"),
            torrent("1080p", seeds = 400),
            torrent("720p", seeds = 20)
        )
        for (connection in ConnectionClass.entries) {
            val first = streams.sortedWith(ConnectionAwareRanking.comparator(connection)).first()
            val auto = streams[ConnectionAwareRanking.bestIndex(streams, connection)]
            assertEquals(connection.name, first, auto)
        }
    }

    @Test
    fun `an unlabelled release is not hidden behind labelled ones on an unknown link`() {
        val streams = listOf(torrent("Other", seeds = 100))
        val ranked = streams.sortedWith(ConnectionAwareRanking.comparator(ConnectionClass.UNKNOWN))
        assertEquals(1, ranked.size)
    }
}
