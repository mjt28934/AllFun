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

    // ---- Resumable films ---------------------------------------------------------------

    private fun filmRow(
        key: String,
        status: DownloadStatus,
        path: String?
    ) = DownloadEntity(
        key = key,
        mediaId = "m1",
        unitId = key,
        kind = MediaKind.MOVIE,
        mediaTitle = "Title",
        unitTitle = key,
        status = status,
        path = path
    )

    @Test
    fun aPausedFilmsFragmentIsNotAnOrphan() {
        val root = temp.newFolder("downloads")
        val folder = File(root, "Movies/Title").apply { mkdirs() }
        val final = File(folder, "Film.mp4")
        val fragment = File(folder, DownloadStorage.partialName("Film.mp4"))
            .apply { writeBytes(ByteArray(40)) }

        val orphans = StorageInspector.orphanFiles(
            root,
            listOf(filmRow("film", DownloadStatus.QUEUED, final.path))
        )

        // A cleanup pass must not throw away the progress a resume depends on.
        assertEquals(emptyList<File>(), orphans)
        assertTrue(fragment.exists())
    }

    @Test
    fun aPausedFilmsFragmentCountsTowardWhatTheFolderHolds() {
        val root = temp.newFolder("downloads")
        val folder = File(root, "Movies/Title").apply { mkdirs() }
        val final = File(folder, "Film.mp4")
        File(folder, DownloadStorage.partialName("Film.mp4")).writeBytes(ByteArray(40))

        val report = StorageInspector.inspect(
            root,
            listOf(filmRow("film", DownloadStatus.QUEUED, final.path))
        )

        assertEquals(40L, report.entries.single().bytes)
        assertEquals(1, report.entries.single().files)
        assertEquals(0, report.orphanFiles)
        assertEquals(40L, report.partialBytes)
    }

    @Test
    fun aCompletedFilmsFragmentIsGarbage() {
        val root = temp.newFolder("downloads")
        val folder = File(root, "Movies/Title").apply { mkdirs() }
        val final = File(folder, "Film.mp4").apply { writeBytes(ByteArray(100)) }
        // The rename failed halfway in an earlier build and left the fragment behind.
        File(folder, DownloadStorage.partialName("Film.mp4")).writeBytes(ByteArray(40))

        val orphans = StorageInspector.orphanFiles(
            root,
            listOf(filmRow("film", DownloadStatus.COMPLETED, final.path))
        )

        assertEquals(1, orphans.size)
        assertEquals(DownloadStorage.partialName("Film.mp4"), orphans.single().name)
    }

    @Test
    fun aChapterFolderDoesNotClaimAFilmFragment() {
        // Page downloads never write a fragment, so a similarly named file in a chapter
        // folder is genuinely unowned.
        val root = temp.newFolder("downloads")
        val chapter = File(root, "Manga/Title/Ch1").apply { mkdirs() }
        val page = File(chapter, "1.jpg").apply { writeBytes(ByteArray(10)) }
        val stray = File(chapter, DownloadStorage.partialName("1.jpg"))
            .apply { writeBytes(ByteArray(4)) }

        val orphans = StorageInspector.orphanFiles(root, listOf(row("ch1", path = page.path)))

        assertEquals(listOf(stray.canonicalFile), orphans.map { it.canonicalFile })
    }

    // ---- Files written beside the row's own path ---------------------------------------

    @Test
    fun aCompletedFilmsSubtitlesAreNotOrphans() {
        val root = temp.newFolder("downloads")
        val folder = File(root, "Movies/Title").apply { mkdirs() }
        val film = File(folder, "Film.2021.mp4").apply { writeBytes(ByteArray(100)) }
        val english = File(folder, "Film.2021.en.vtt").apply { writeBytes(ByteArray(20)) }
        val arabic = File(folder, "Film.2021.ar.srt").apply { writeBytes(ByteArray(18)) }
        val otherFilm = File(folder, "Other.en.vtt").apply { writeBytes(ByteArray(9)) }

        val rows = listOf(filmRow("film", DownloadStatus.COMPLETED, film.path))
        val orphans = StorageInspector.orphanFiles(root, rows)
        val report = StorageInspector.inspect(root, rows)

        // The row points at the video, but the subtitles belong to that download.
        assertEquals(listOf(otherFilm.canonicalFile), orphans.map { it.canonicalFile })
        assertEquals(1, report.orphanFiles)
        assertEquals(9L, report.orphanBytes)
        assertTrue(english.exists() && arabic.exists())
        // The report counts them as part of the title, not as files nobody owns.
        assertEquals(138L, report.entries.single().bytes)
        assertEquals(3, report.entries.single().files)
    }

    @Test
    fun aGalleryMarkerIsNeverTreatedAsGarbage() {
        val root = temp.newFolder("downloads")
        val folder = File(root, "Manga/Title/Ch1").apply { mkdirs() }
        val page = File(folder, "1.jpg").apply { writeBytes(ByteArray(10)) }
        // The title folder gets a marker too, and no row points at either one.
        val unitMarker = File(folder, DownloadStorage.NO_MEDIA_FILE).apply { writeBytes(ByteArray(0)) }
        val titleMarker = File(root, "Manga/Title")
            .resolve(DownloadStorage.NO_MEDIA_FILE).apply { writeBytes(ByteArray(0)) }

        val rows = listOf(row("ch1", path = folder.path))
        val orphans = StorageInspector.orphanFiles(root, rows)

        // Deleting the marker would put the downloads back in the gallery for good: the
        // sweep that writes them only runs once per install.
        assertEquals(emptyList<File>(), orphans)
        assertTrue(unitMarker.exists() && titleMarker.exists())
        assertEquals(0, StorageInspector.inspect(root, rows).orphanFiles)
    }
}
