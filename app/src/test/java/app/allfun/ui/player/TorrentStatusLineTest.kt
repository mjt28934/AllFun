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

    /**
     * A cached .torrent has its file list before any peer appears, so the metadata branch
     * never runs for it. Repeating the reachability counts here is what makes a dead
     * magnet explainable instead of a buffer stuck at 0%.
     */
    @Test
    fun `an entirely silent swarm reports how it tried to reach people`() {
        val text = line(trackers = 4, dhtNodes = 0)
        assertEquals("Waiting for peers · 4 trackers", text)
    }

    @Test
    fun `a silent swarm with neither source says so after metadata too`() {
        val text = line(trackers = 0, dhtNodes = 0)
        assertTrue(text, text.contains("no trackers and no DHT nodes"))
    }

    /** One connected peer is progress, so the line must stop saying it is waiting. */
    @Test
    fun `a single connection leaves the waiting phrasing`() {
        val text = line(connections = 1)
        assertTrue(text, text.startsWith("Buffering torrent"))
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
        assertTrue(line(buffer = 130, connections = 1).contains("100%"))
        assertTrue(line(buffer = -4, connections = 1).contains("0%"))
    }

    /** Speed alone must not imply progress: the state phrase still leads the line. */
    @Test
    fun `the line always starts with what is happening`() {
        assertTrue(line(metadata = true, seeds = 2).startsWith("Buffering torrent"))
        assertTrue(line(metadata = false).startsWith("Finding peers"))
        assertTrue(line().startsWith("Waiting for peers"))
    }
}
