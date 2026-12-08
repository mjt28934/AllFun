package app.allfun.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import app.allfun.data.update.LibraryUpdateNotifier
import app.allfun.data.update.UpdateNotifier
import java.io.File

/**
 * Cleanup may only remove a folder it emptied itself.
 *
 * A manga download creates its chapter folder before the first page arrives. Cleanup used
 * to delete every empty directory under the downloads root, so running it in that window
 * removed a folder the transfer was about to write into and the next page failed. These
 * pin the narrower rule: pruning walks up from files that were actually deleted.
 */
class StoragePruneTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `a folder emptied by the removal is deleted up to the root`() {
        val chapter = File(temp.root, "Manga/Naruto/Chapter 1").apply { mkdirs() }
        val page = File(chapter, "page_001.jpg").apply { writeText("x") }
        page.delete()

        val removed = StorageInspector.pruneEmptyAncestors(temp.root, listOf(page))

        assertTrue(chapter.exists().not())
        // The title and kind folders are empty now, so they go too.
        assertTrue(File(temp.root, "Manga/Naruto").exists().not())
        assertTrue(File(temp.root, "Manga").exists().not())
        assertEquals(3, removed.size)
        assertTrue(temp.root.exists())
    }

    @Test
    fun `a folder that is still being written into is left alone`() {
        // The chapter folder exists but is empty, because the first page has not landed.
        // Nothing was deleted inside it, so it must not be a prune candidate.
        val chapter = File(temp.root, "Manga/Naruto/Chapter 1").apply { mkdirs() }
        File(temp.root, "Manga/Naruto/Chapter 2").apply { mkdirs() }
        val other = File(temp.root, "Manga/Naruto/Chapter 9").apply { mkdirs() }

        StorageInspector.pruneEmptyAncestors(temp.root, emptyList())

        assertTrue(chapter.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `a sibling chapter keeps its parent folder`() {
        val deleted = File(temp.root, "Manga/Naruto/Chapter 1/old.jpg").apply {
            parentFile.mkdirs()
            writeText("x")
        }
        val sibling = File(temp.root, "Manga/Naruto/Chapter 2/keep.jpg").apply {
            parentFile.mkdirs()
            writeText("keep")
        }
        deleted.delete()

        StorageInspector.pruneEmptyAncestors(temp.root, listOf(deleted))

        assertTrue(deleted.parentFile.exists().not())
        // Chapter 2 still has a file, so neither it nor the title folder may be removed.
        assertTrue(sibling.exists())
        assertTrue(File(temp.root, "Manga/Naruto").exists())
    }

    @Test
    fun `a missing root prunes nothing`() {
        val gone = File(temp.root, "absent/file.txt")
        assertTrue(StorageInspector.pruneEmptyAncestors(File(temp.root, "absent"), listOf(gone)).isEmpty())
    }

    @Test
    fun `a path outside the root is never walked`() {
        val root = temp.newFolder("root")
        val stray = File(temp.root, "stray.txt").apply { writeText("x") }

        assertTrue(StorageInspector.pruneEmptyAncestors(root, listOf(stray)).isEmpty())
        assertTrue(stray.exists())
    }

    @Test
    fun `a finished title notification never takes another notification's id`() {
        // The queue's foreground entry is the one a finished download used to replace.
        assertEquals(342, DoneNotificationIds.fromHash(DownloadForegroundService.NOTIFICATION_ID))
        // The library and update notices are reserved for the same reason. Both live next
        // to each other, so a title hashing to either is moved past the whole pair.
        val freeAfterPair = maxOf(LibraryUpdateNotifier.NOTIFICATION_ID, UpdateNotifier.NOTIFICATION_ID) + 1
        assertEquals(freeAfterPair, DoneNotificationIds.fromHash(LibraryUpdateNotifier.NOTIFICATION_ID))
        assertEquals(freeAfterPair, DoneNotificationIds.fromHash(UpdateNotifier.NOTIFICATION_ID))
    }

    @Test
    fun `an ordinary title keeps its stable id so a second save updates the same line`() {
        assertEquals(12345, DoneNotificationIds.fromHash(12345))
        // Stability across restarts is what makes the newest chapter replace the previous.
        assertEquals(DoneNotificationIds.forMedia("m-42"), DoneNotificationIds.forMedia("m-42"))
    }
}
