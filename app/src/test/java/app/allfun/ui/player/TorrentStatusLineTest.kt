package app.allfun.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The buffering line is the only thing on screen while a torrent starts, so it has to
 * distinguish the two ways it can stall: no swarm at all, or a swarm whose peers do not hold
 * the pieces yet. Both used to read "Finding peers", which made a dead magnet indistinguishable
 * from a slow one.
 */
class TorrentStatusLineTest {

    private fun line(
        buffer: Int = 0,
        seeds: Int = 0,
        speed: Int = 0,
        peers: Int = 0,
        connections: Int = 0,
        trackers: Int = 6,
        dhtNodes: Int = 300,
        metadata: Boolean = true
    ) = torrentStatusLine(
        bufferPercent = buffer,
        seeds = seeds,
        downloadSpeed = speed,
        peers = peers,
        connections = connections,
        trackers = trackers,
        dhtNodes = dhtNodes,
        metadataReady = metadata
    )

    @Test
    fun `before metadata it reports how the swarm was reached`() {
        val text = line(metadata = false, trackers = 6, dhtNodes = 300)
        assertTrue(text, text.startsWith("Finding peers"))
        assertTrue(text, text.contains("6 trackers"))
        assertTrue(text, text.contains("300 DHT nodes"))
    }

    /** The useful fact when nothing answers is that there is nothing to answer. */
    @Test
    fun `no trackers and no DHT is called out explicitly`() {
        val text = line(metadata = false, trackers = 0, dhtNodes = 0)
        assertTrue(text, text.contains("no trackers and no DHT nodes"))
    }

    @Test
    fun `a single reachability source is not padded with an empty second one`() {
        val onlyDht = line(metadata = false, trackers = 0, dhtNodes = 42)
        assertEquals("Finding peers · 42 DHT nodes", onlyDht)

        val onlyTrackers = line(metadata = false, trackers = 3, dhtNodes = 0)
        assertEquals("Finding peers · 3 trackers", onlyTrackers)
    }

    @Test
    fun `after metadata it reports peers and the buffer`() {
        val text = line(buffer = 42, seeds = 5)
        assertEquals("Buffering torrent 42% · 5 seeds", text)
    }

    /** Connected peers without a seed is a real state and should not be reported as success. */
    @Test
    fun `peers without seeds are named as such`() {
        val text = line(buffer = 10, peers = 3)
        assertTrue(text, text.contains("3 peers, no seeds"))
    }

    @Test
    fun `connections still handshaking are distinguished from peers`() {
        val text = line(buffer = 10, connections = 7)
        assertTrue(text, text.contains("7 connecting"))
    }

    @Test
    fun `an entirely silent swarm says so`() {
        assertTrue(line().contains("no peers yet"))
    }

    @Test
    fun `download speed is formatted in the unit that stays readable`() {
        assertTrue(line(speed = 512).endsWith(" · 512 B/s".replace(" · ", " · ")))
        assertTrue(line(speed = 1536).endsWith("1 KB/s"))
        assertTrue(line(speed = 2 * 1024 * 1024).endsWith("2.0 MB/s"))
        assertFalse(line(speed = 0).contains("/s"))
    }

    /** A progress value outside 0..100 comes from a library rounding artefact, not a real percent. */
    @Test
    fun `the buffer percent is clamped`() {
        assertTrue(line(buffer = 130).contains("100%"))
        assertTrue(line(buffer = -4).contains("0%"))
    }

    /** Speed alone must not imply progress: the state phrase still leads the line. */
    @Test
    fun `the line always starts with what is happening`() {
        assertTrue(line(metadata = true).startsWith("Buffering torrent"))
        assertTrue(line(metadata = false).startsWith("Finding peers"))
    }
}
