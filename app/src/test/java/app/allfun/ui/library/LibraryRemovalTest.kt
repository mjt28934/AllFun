package app.allfun.ui.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.allfun.data.db.AppDatabase
import app.allfun.data.db.CollectionEntity
import app.allfun.data.db.CollectionMediaEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressEntity
import app.allfun.data.model.MediaKind
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

/**
 * "Remove from shelf" only clears the `inLibrary` flag. That is deliberate: the user can add
 * a title back without fetching it again, and its reading position survives. These tests pin
 * that the row and its dependants are left intact, because the alternative -- deleting the
 * media row -- used to be the obvious "remove" and silently took progress, chapters, marks
 * and collection membership with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryRemovalTest {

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

    private fun media(id: String, inLibrary: Boolean = true) = MediaEntity(
        id = id,
        sourceId = "src",
        sourceKey = id,
        kind = MediaKind.MANGA,
        title = "Title $id",
        inLibrary = inLibrary
    )

    @Test
    fun `removing from the shelf keeps the title and its progress`() = runBlocking {
        val dao = db.mediaDao()
        dao.upsert(media("m1"))
        db.progressDao().upsert(ProgressEntity("m1", "ch1", 5, 10))

        dao.setInLibrary("m1", false, System.currentTimeMillis())

        assertTrue("the row should still exist", dao.byId("m1") != null)
        assertTrue("progress should survive", db.progressDao().get("m1") != null)
        assertTrue("the row should be off the shelf", dao.byId("m1")?.inLibrary == false)
    }

    @Test
    fun `removing from the shelf keeps collection membership`() = runBlocking {
        val dao = db.mediaDao()
        dao.upsert(media("m2"))
        db.collectionDao().upsert(CollectionEntity("c1", "Favourites"))
        db.collectionDao().addMedia(CollectionMediaEntity("c1", "m2"))

        dao.setInLibrary("m2", false, System.currentTimeMillis())

        assertTrue(
            "the title should stay in its collection",
            db.collectionDao().members("c1").any { it.mediaId == "m2" }
        )
    }
}
