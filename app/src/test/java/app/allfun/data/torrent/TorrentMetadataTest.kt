package app.allfun.data.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The metadata cache decides whether a second attempt at a torrent has to ask the swarm for
 * its file list again, so its rules are: the hash must be safe to use as a file name, a
 * half-written cache entry must never be read, and the directory must not grow forever.
 */
class TorrentMetadataTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val v1 = "d1c2b3a4958f7e6d5c4b3a29187a6f5e4d3c2b1a"
    private val v2 = "abcdefghijklmnopqrstuvwxyz234567"

    @Test
    fun `a valid hash names a torrent file`() {
        assertEquals("$v1.torrent", TorrentMetadata.key(v1)?.plus(".torrent"))
        assertNotNull(TorrentMetadata.file(temp.root, v1))
        assertNotNull(TorrentMetadata.file(temp.root, v2))
    }

    /**
     * The hash becomes a path component, so anything that is not exactly 40 hex or 32
     * base32 characters could escape the cache directory or collide with another entry.
     */
    @Test
    fun `hashes that cannot be a file name are refused`() {
        val bad = listOf(
            null,
            "",
            "   ",
            "../../etc/passwd",
            "d1c2b3a4/958f7e6d5c4b3a29187a6f5e4d3c2b1a",
            "d1c2b3a4958f7e6d5c4b3a29187a6f5e4d3c2b1",     // 39 chars
            "d1c2b3a4958f7e6d5c4b3a29187a6f5e4d3c2b1a0",   // 41 chars
            "zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz",    // not hex
            "abcdefghijklmnopqrstuvwxyz012345",             // base32 cannot contain 0 or 1
            "abcdefghijklmnopqrstuvwxyz23456!"              // punctuation has no place in a name
        )
        bad.forEach { hash ->
            assertNull("should refuse $hash", TorrentMetadata.file(temp.root, hash))
        }
    }

    @Test
    fun `an upper case hash is normalised to the cached lower case name`() {
        assertEquals(v1, TorrentMetadata.key(v1.uppercase()))
    }

    @Test
    fun `written metadata reads back and is keyed by hash`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val file = TorrentMetadata.write(temp.root, v1, bytes)
        assertNotNull(file)
        assertTrue(file!!.isFile)
        assertArrayEquals(bytes, TorrentMetadata.read(temp.root, v1))
        // A different release must not see it.
        assertNull(TorrentMetadata.read(temp.root, v2))
    }

    /**
     * A stream interrupted while writing leaves a `.part` file. Reading it would hand
     * libtorrent a truncated bencode dictionary, which fails with a decode error rather
     * than falling back to the magnet.
     */
    @Test
    fun `a partial write is never returned as metadata`() {
        File(temp.root, "$v1.torrent.part").writeBytes(byteArrayOf(9, 9, 9))
        assertNull(TorrentMetadata.read(temp.root, v1))
        TorrentMetadata.prune(temp.root)
        assertFalse(File(temp.root, "$v1.torrent.part").exists())
    }

    @Test
    fun `an empty cache file is treated as absent`() {
        File(temp.root, "$v1.torrent").writeBytes(ByteArray(0))
        assertNull(TorrentMetadata.read(temp.root, v1))
    }

    @Test
    fun `writing nothing is not cached`() {
        assertNull(TorrentMetadata.write(temp.root, v1, ByteArray(0)))
        assertNull(TorrentMetadata.read(temp.root, v1))
    }

    @Test
    fun `an unusable hash is not written`() {
        assertNull(TorrentMetadata.write(temp.root, "not-a-hash", byteArrayOf(1)))
        assertEquals(0, temp.root.listFiles()?.size ?: 0)
    }

    /** The oldest entries go first so a frequently played release is not evicted before one touched once. */
    @Test
    fun `pruning keeps the newest entries up to the limit`() {
        val hashes = (0 until 6).map { index ->
            "%040x".format(index + 1)
        }
        hashes.forEachIndexed { index, hash ->
            val file = TorrentMetadata.write(temp.root, hash, byteArrayOf(index.toByte()))
            file?.setLastModified(1_000L + index)
        }
        TorrentMetadata.prune(temp.root, keep = 2)
        val left = temp.root.listFiles()?.map { it.name }?.sorted().orEmpty()
        assertEquals(2, left.size)
        assertTrue(left.contains("${hashes[4]}.torrent"))
        assertTrue(left.contains("${hashes[5]}.torrent"))
    }

    @Test
    fun `trackers are decoded, de-duplicated and ignored when not announce entries`() {
        val magnet = "magnet:?xt=urn:btih:$v1" +
            "&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce" +
            "&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce" +
            "&tr=udp%3A%2F%2Fopen.stealth.si%3A80%2Fannounce" +
            "&dn=Some.Release.1080p"
        val trackers = TorrentMetadata.trackersIn(magnet)
        assertEquals(
            listOf(
                "udp://tracker.opentrackr.org:1337/announce",
                "udp://open.stealth.si:80/announce"
            ),
            trackers
        )
    }

    @Test
    fun `a magnet without trackers yields none`() {
        assertTrue(TorrentMetadata.trackersIn("magnet:?xt=urn:btih:$v1").isEmpty())
        assertTrue(TorrentMetadata.trackersIn("not a magnet").isEmpty())
    }

    private fun assertArrayEquals(expected: ByteArray, actual: ByteArray?) {
        assertNotNull(actual)
        assertEquals(expected.toList(), actual!!.toList())
    }
}
