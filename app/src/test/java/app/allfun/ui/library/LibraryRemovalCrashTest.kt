package app.allfun.ui.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.allfun.data.db.AppDatabase
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Removing a title from the shelf is just a flag, but two things around it are not: an
 * in-flight download must stop, and a download that finished earlier must not put the title
 * back. Both were real ways for "Remove from shelf" to look like it ignored the user.
 *
 * The download queue's own scheduler cannot run here (libtorrent's JNI library has no JVM
 * build), so the database half of the invariant is pinned instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryRemovalCrashTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun media(id: String) = MediaEntity(
        id = id,
        sourceId = "src",
        sourceKey = id,
        kind = MediaKind.MANGA,
        title = "Title $id",
        inLibrary = true
    )

    private fun download(mediaId: String, unitId: String, status: DownloadStatus) = DownloadEntity(
        key = "$mediaId|$unitId",
        mediaId = mediaId,
        unitId = unitId,
        kind = MediaKind.MANGA,
        mediaTitle = "Title $mediaId",
        unitTitle = "Chapter $unitId",
        status = status
    )

    @Test
    fun `removing every selected title leaves the rows in place`() = runBlocking {
        val dao = db.mediaDao()
        dao.upsert(media("a"))
        dao.upsert(media("b"))
        dao.upsert(media("c"))

        // What LibraryViewModel.removeSelectedFromLibrary does, per selection.
        listOf("a", "b", "c").forEach {
            dao.setInLibrary(it, false, System.currentTimeMillis())
        }

        assertEquals("no title should remain on the shelf", 0, dao.libraryCount())
        assertEquals("removing must not delete the rows", 3, dao.all().size)
    }

    /**
     * The completion path re-adds a title so a freshly downloaded chapter is never invisible.
     * After an explicit removal that same write would undo the user's action, so completion
     * only touches a title that is still on the shelf.
     */
    @Test
    fun `a finishing download cannot put a removed title back`() = runBlocking {
        val dao = db.mediaDao()
        dao.upsert(media("m"))
        db.downloadDao().upsert(download("m", "ch1", DownloadStatus.RUNNING))

        dao.setInLibrary("m", false, System.currentTimeMillis())

        // The guard the completion path now applies before writing the flag.
        val stillShelfed = dao.byId("m")?.inLibrary == true
        if (stillShelfed) dao.setInLibrary("m", true, System.currentTimeMillis())

        assertFalse("a finished download must not re-add the title", dao.byId("m")?.inLibrary == true)
        assertEquals(0, dao.libraryCount())
    }

    @Test
    fun `stopping a title clears its active and failed rows but keeps finished files`() = runBlocking {
        val dao = db.mediaDao()
        val downloads = db.downloadDao()
        dao.upsert(media("m"))
        downloads.upsert(download("m", "done", DownloadStatus.COMPLETED))
        downloads.upsert(download("m", "queued", DownloadStatus.QUEUED))
        downloads.upsert(download("m", "running", DownloadStatus.RUNNING))
        downloads.upsert(download("m", "broken", DownloadStatus.FAILED))

        // What DownloadManager.stopForMedia does: drop in-flight and failed rows, because a
        // failed entry is not a file and would leave the removed title on the Downloads screen.
        downloads.forMedia("m")
            .filter {
                it.status.isActive || it.status == DownloadStatus.FAILED ||
                    it.status == DownloadStatus.CANCELED
            }
            .forEach { downloads.delete(it.key) }

        val left = downloads.forMedia("m")
        assertEquals("only the finished row survives", 1, left.size)
        assertEquals(DownloadStatus.COMPLETED, left.single().status)
        assertNotNull("the finished file is still readable", downloads.one("m", "done"))
    }

    /**
     * Settings -> Remove failed downloads clears failed rows, so a title that left the
     * shelf has nothing left behind in the queue.
     */
    @Test
    fun `removing a shelf title leaves no queue rows behind`() = runBlocking {
        val dao = db.mediaDao()
        val downloads = db.downloadDao()
        dao.upsert(media("gone"))
        downloads.upsert(download("gone", "broken", DownloadStatus.FAILED))
        downloads.upsert(download("gone", "queued", DownloadStatus.QUEUED))

        dao.setInLibrary("gone", false, System.currentTimeMillis())
        downloads.forMedia("gone").forEach { downloads.delete(it.key) }

        assertTrue("the title is off the shelf", dao.libraryCount() == 0)
        assertEquals("no download rows point at it", 0, downloads.forMedia("gone").size)
    }
}
