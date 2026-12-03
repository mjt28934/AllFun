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

    /**
     * Rows are written as `Uri.fromFile(dir).toString()`, which is `file:///...`.
     * Reading that string as a plain path made every stored download look orphaned, so
     * "Clean orphaned files" deleted completed downloads while promising not to.
     */
    @Test
    fun aRowStoredAsAFileUriStillOwnsItsFiles() {
        val root = temp.newFolder("downloads")
        val chapter = File(root, "Manga/Title/Ch1").apply { mkdirs() }
        File(chapter, "page_001.jpg").writeBytes(ByteArray(10))
        val orphan = File(root, "stray.bin").apply { writeBytes(ByteArray(7)) }
        val stored = "file:///" + chapter.absolutePath.replace('\\', '/').trimStart('/')

        val report = StorageInspector.inspect(root, listOf(row("ch1", path = stored)))

        assertEquals(1, report.entries.size)
        assertEquals(10L, report.entries.single().bytes)
        // The chapter is owned; only the file that no row references is an orphan.
        assertEquals(1, report.orphanFiles)
        assertEquals(7L, report.orphanBytes)
        assertEquals(
            listOf(orphan.canonicalFile),
            StorageInspector.orphanFiles(root, listOf(row("ch1", path = stored)))
                .map { it.canonicalFile }
        )
        assertEquals(chapter.canonicalFile, StorageInspector.ownedPath(root, stored))
    }

    @Test
    fun percentEncodedFileNamesResolveToTheRealPath() {
        val root = temp.newFolder("downloads")
        val chapter = File(root, "Manga/Title/Chapter 1").apply { mkdirs() }
        File(chapter, "page_001.jpg").writeBytes(ByteArray(4))
        val stored = "file:///" + chapter.absolutePath.replace('\\', '/').trimStart('/')
            .replace(" ", "%20")

        assertEquals(0, StorageInspector.inspect(root, listOf(row("ch1", path = stored)))
            .orphanFiles)
        assertEquals(chapter.canonicalFile, StorageInspector.ownedPath(root, stored))
    }

    /** A folder the user picked is never pruned, so its rows must not claim files here. */
    @Test
    fun contentRowsAreNotInspectedAgainstAppStorage() {
        val root = temp.newFolder("downloads")
        File(root, "kept.bin").writeBytes(ByteArray(5))
        val stored = "content://com.android.externalstorage.documents/tree/primary%3AAllFun"

        val report = StorageInspector.inspect(root, listOf(row("shared", path = stored)))

        assertEquals(0, report.entries.size)
        assertEquals(1, report.orphanFiles)
        assertNull(StorageInspector.ownedPath(root, stored))
    }
}
