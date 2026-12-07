package app.allfun.data.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Walks the real migration chain on an in-memory SQLite database. The starting schema is
 * the v1 shape the published app shipped; every step is then applied in order, so a
 * broken ALTER or CREATE fails here rather than on a user's upgrade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DatabaseMigrationChainTest {

    private fun database(): SupportSQLiteDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    V1_SCHEMA.forEach(db::execSQL)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    private fun columns(db: SupportSQLiteDatabase, table: String): Set<String> =
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(name))
            }
        }

    private fun tables(db: SupportSQLiteDatabase): Set<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    @Test
    fun everyMigrationRunsInOrderAndProducesTheV10Schema() {
        val db = database()
        AppDatabase.migrations().forEach { migration ->
            assertEquals(
                "Migration ${migration.startVersion}->${migration.endVersion} is out of order",
                migration.startVersion + 1,
                migration.endVersion
            )
            migration.migrate(db)
        }

        val tables = tables(db)
        assertTrue("reading_marks" in tables)
        assertTrue("collections" in tables)
        assertTrue("collection_media" in tables)
        assertTrue("downloads" in tables)

        assertTrue("memo" in columns(db, "media"))
        assertTrue("favorite" in columns(db, "media"))
        assertTrue("artist" in columns(db, "media"))
        assertTrue("backdropUrl" in columns(db, "media"))
        assertTrue("cast" in columns(db, "media"))
        assertTrue("newChapterCount" in columns(db, "media"))
        assertTrue("lastCheckedAt" in columns(db, "media"))

        assertTrue("memo" in columns(db, "episodes"))
        assertTrue("read" in columns(db, "episodes"))

        assertTrue("repoUrl" in columns(db, "sources"))
        assertTrue("version" in columns(db, "sources"))

        assertTrue("unitNumber" in columns(db, "downloads"))
        assertTrue("queueOrder" in columns(db, "downloads"))
        assertTrue("unitSeason" in columns(db, "downloads"))
    }

    @Test
    fun existingRowsSurviveTheWholeChain() {
        val db = database()
        db.execSQL(
            "INSERT INTO media (id, kind, sourceId, sourceKey, title) VALUES ('m1', 'NOVEL', 's', 'k', 'Book')"
        )
        db.execSQL(
            "INSERT INTO episodes (mediaId, id, orderIndex, title) VALUES ('m1', 'e1', 0, 'Chapter 1')"
        )
        db.execSQL(
            "INSERT INTO progress (mediaId, episodeId, position, total) VALUES ('m1', 'e1', 42, 100)"
        )

        AppDatabase.migrations().forEach { it.migrate(db) }

        db.query("SELECT title FROM media WHERE id = 'm1'").use {
            assertTrue(it.moveToFirst())
            assertEquals("Book", it.getString(0))
        }
        db.query("SELECT position FROM progress WHERE mediaId = 'm1'").use {
            assertTrue(it.moveToFirst())
            assertEquals(42L, it.getLong(0))
        }
    }

    private companion object {
        /** The v1 tables the published database actually had. */
        val V1_SCHEMA = listOf(
            """
            CREATE TABLE `media` (
                `id` TEXT NOT NULL, `kind` TEXT NOT NULL, `sourceId` TEXT NOT NULL,
                `sourceKey` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT,
                `description` TEXT, `coverUrl` TEXT, `status` TEXT, `year` INTEGER,
                `genres` TEXT NOT NULL DEFAULT '', `totalUnits` INTEGER NOT NULL DEFAULT 0,
                `unitLabel` TEXT NOT NULL DEFAULT 'Chapter',
                `inLibrary` INTEGER NOT NULL DEFAULT 0,
                `addedAt` INTEGER NOT NULL DEFAULT 0, `updatedAt` INTEGER NOT NULL DEFAULT 0,
                `lastOpenedAt` INTEGER, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            """
            CREATE TABLE `episodes` (
                `mediaId` TEXT NOT NULL, `id` TEXT NOT NULL,
                `orderIndex` INTEGER NOT NULL, `title` TEXT NOT NULL,
                `season` INTEGER NOT NULL DEFAULT 0, `number` REAL NOT NULL DEFAULT 0,
                `url` TEXT, `payload` TEXT, `durationMs` INTEGER, `pageCount` INTEGER,
                `sourceUnitId` TEXT, PRIMARY KEY(`mediaId`, `id`)
            )
            """.trimIndent(),
            """
            CREATE TABLE `progress` (
                `mediaId` TEXT NOT NULL, `episodeId` TEXT NOT NULL,
                `position` INTEGER NOT NULL, `total` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`mediaId`)
            )
            """.trimIndent(),
            """
            CREATE TABLE `sources` (
                `id` TEXT NOT NULL, `type` TEXT NOT NULL, `name` TEXT NOT NULL,
                `baseUrl` TEXT, `configJson` TEXT,
                `enabled` INTEGER NOT NULL DEFAULT 1,
                `builtIn` INTEGER NOT NULL DEFAULT 0,
                `addedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}
