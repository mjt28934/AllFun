package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageInspectorTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun row(
        key: String,
        mediaId: String = "m1",
        title: String = "Title",
        status: DownloadStatus = DownloadStatus.COMPLETED,
        path: String?
    ) = DownloadEntity(
        key = key,
        mediaId = mediaId,
        unitId = key,
        kind = MediaKind.MANGA,
        mediaTitle = title,
        unitTitle = key,
        status = status,
        path = path
    )

    @Test
    fun reportsPerTitleUsageAndSeparatesOrphansAndPartials() {
        val root = temp.newFolder("downloads")
        val complete = File(root, "Title/ch1").apply { mkdirs() }
        File(complete, "1.jpg").writeBytes(ByteArray(10))
        File(complete, "2.jpg").writeBytes(ByteArray(20))
        val partial = File(root, "Title/ch2").apply { mkdirs() }
        File(partial, "1.jpg").writeBytes(ByteArray(5))
        File(root, "stray.bin").writeBytes(ByteArray(7))

        val report = StorageInspector.inspect(
            root,
            listOf(
                row("ch1", path = complete.path),
                row("ch2", status = DownloadStatus.FAILED, path = partial.path)
            )
        )

        assertEquals(1, report.entries.size)
        assertEquals(35L, report.entries.single().bytes)
        assertEquals(3, report.entries.single().files)
        assertTrue(report.entries.single().partial)
        assertEquals(7L, report.orphanBytes)
        assertEquals(1, report.orphanFiles)
        assertEquals(5L, report.partialBytes)
        assertEquals(1, report.partialFiles)
        assertEquals(42L, report.totalBytes)
    }

    @Test
    fun onlyFilesUnderTheDownloadsRootAreEverOwned() {
        val root = temp.newFolder("downloads")
        val outside = temp.newFile("secret.txt")
        assertNull(StorageInspector.ownedPath(root, outside.path))
        assertNull(StorageInspector.ownedPath(root, "../secret.txt"))

        val inside = File(root, "ok.bin").apply { writeBytes(ByteArray(1)) }
        assertEquals(inside.canonicalFile, StorageInspector.ownedPath(root, inside.path))
    }

    @Test
    fun orphanFilesExcludeEverythingARowOwns() {
        val root = temp.newFolder("downloads")
        val owned = File(root, "owned").apply { mkdirs() }
        val kept = File(owned, "page.jpg").apply { writeBytes(ByteArray(3)) }
        val orphan = File(root, "orphan.jpg").apply { writeBytes(ByteArray(4)) }

        val orphans = StorageInspector.orphanFiles(root, listOf(row("ch1", path = owned.path)))

        assertEquals(listOf(orphan.canonicalFile), orphans.map { it.canonicalFile })
        assertTrue(kept.exists())
    }
}
