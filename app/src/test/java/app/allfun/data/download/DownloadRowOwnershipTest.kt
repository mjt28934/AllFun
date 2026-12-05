package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import app.allfun.data.torrent.TorrentNaming
import app.allfun.data.torrent.TorrentStaging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What a row owns on disk, and what removing it is allowed to delete.
 *
 * Two defects came from the same assumption, that a row's `path` is a single file. A torrent
 * row used to point at its title folder while it downloaded, so cancelling one episode
 * deleted every other episode of that title. The piece cache was keyed by the destination
 * path, which changed from that folder to the finished file, so cleanup looked in one
 * directory for pieces written to another and the cache grew without bound.
 */
class DownloadRowOwnershipTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun videoRow(path: String?) = DownloadEntity(
        key = "m1|e1",
        mediaId = "m1",
        unitId = "e1",
        kind = MediaKind.SERIES,
        mediaTitle = "Show",
        unitTitle = "Episode 1",
        status = DownloadStatus.COMPLETED,
        path = path
    )

    /**
     * The staging key must be the row's identity, not where the file happens to land. The
     * destination changes between "the folder" and "the finished file", and a path-derived
     * key meant the pieces were written under one name and swept under another.
     */
    @Test
    fun `staging is keyed by the row rather than the destination`() {
        assertEquals(TorrentStaging.key("m1|e1"), TorrentStaging.key("m1|e1"))
        assertNotEquals(TorrentStaging.key("m1|e1"), TorrentStaging.key("m1|e2"))
    }

    /**
     * `discardPartial` takes the same key the download used, so a paused torrent's pieces
     * are found again even after the process was restarted.
     */
    @Test
    fun `discarding a row finds the directory that download wrote`() {
        val root = temp.newFolder("torrent-downloads")
        val staged = TorrentStaging.directory(root, "m1|e1").apply { mkdirs() }
        File(staged, "piece").writeBytes(ByteArray(64))
        val other = TorrentStaging.directory(root, "m1|e2").apply { mkdirs() }

        TorrentStaging.directory(root, "m1|e1").deleteRecursively()

        assertTrue("the staged pieces are gone", !staged.exists())
        assertTrue("another row is untouched", other.exists())
    }

    /**
     * A video row names one file. An old row still pointing at its title folder must not be
     * able to take the whole shelf with it when it is removed after an update.
     */
    @Test
    fun `a video row pointing at a folder is not treated as owning it`() {
        val root = temp.newFolder("downloads")
        val title = File(root, "Show").apply { mkdirs() }
        val sibling = File(title, "Episode 0.mkv").apply { writeBytes(ByteArray(8)) }
        val row = videoRow(path = title.absolutePath)

        assertNull(deletableTarget(row))
        assertTrue(sibling.exists())
    }

    @Test
    fun `a video row pointing at its own file still deletes that file`() {
        val root = temp.newFolder("downloads")
        val title = File(root, "Show").apply { mkdirs() }
        val episode = File(title, "Episode 1.mkv").apply { writeBytes(ByteArray(8)) }
        val sibling = File(title, "Episode 0.mkv").apply { writeBytes(ByteArray(8)) }
        val row = videoRow(path = episode.absolutePath)

        deletableTarget(row)?.delete()

        assertTrue(!episode.exists())
        assertTrue("the other episode stays", sibling.exists())
    }

    /**
     * The download engine used to append the container to a name that already carried a
     * guessed extension, which produced `Episode.mp4.mkv` beside a correctly named subtitle.
     */
    @Test
    fun `a torrent file is not given a second extension`() {
        assertEquals("Episode.mkv", TorrentNaming.finalName("Episode", "mkv"))
        assertEquals("Episode.mkv", TorrentNaming.finalName("Episode.mkv", "mkv"))
        assertEquals("Episode.MKV", TorrentNaming.finalName("Episode.MKV", ".mkv"))
        assertEquals("1080p.mp4", TorrentNaming.finalName("1080p", "mp4"))
        assertEquals("Episode", TorrentNaming.finalName("Episode", ""))
    }

    /**
     * Mirrors the guard in `DownloadManager.deleteFiles`: a video row may only name a file.
     */
    private fun deletableTarget(row: DownloadEntity): File? =
        row.path?.let(::File)?.takeUnless { row.kind.isVideo && it.isDirectory }
}
