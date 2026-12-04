package app.allfun.data.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * A killed process leaves its piece directory behind. The sweep is what stops those from
 * accumulating in the cache, and it must never remove the directory the current stream is
 * writing into.
 */
class TorrentScratchTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `every directory except the current one is stale`() {
        File(temp.root, "stream").mkdirs()
        File(temp.root, "session-1").mkdirs()
        File(temp.root, "session-7").mkdirs()
        File(temp.root, "not-a-directory").writeText("x")

        val stale = TorrentScratch.stale(temp.root, keep = "stream")
            .map { it.name }
            .sorted()

        assertEquals(listOf("session-1", "session-7"), stale)
    }

    @Test
    fun `the current directory survives even when it is the only one`() {
        File(temp.root, "stream").mkdirs()
        assertTrue(TorrentScratch.stale(temp.root, keep = "stream").isEmpty())
    }

    @Test
    fun `a missing root has nothing to sweep`() {
        assertTrue(TorrentScratch.stale(File(temp.root, "absent"), keep = "stream").isEmpty())
    }

    @Test
    fun `bytes counts staged files including abandoned directories`() {
        File(temp.root, "stream").mkdirs()
        File(temp.root, "stream/piece").writeBytes(ByteArray(100))
        File(temp.root, "session-1").mkdirs()
        File(temp.root, "session-1/piece").writeBytes(ByteArray(50))

        assertEquals(150L, TorrentScratch.bytes(temp.root))
    }

    @Test
    fun `bytes is zero for a cache that was never created`() {
        assertEquals(0L, TorrentScratch.bytes(File(temp.root, "absent")))
    }
}
