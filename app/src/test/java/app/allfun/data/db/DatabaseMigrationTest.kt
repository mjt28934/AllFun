package app.allfun.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class DatabaseMigrationTest {
    @Test
    fun v9ToV10AddsDownloadSeasonWithAZeroDefault() {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
            InvocationHandler { _, method, args ->
                if (method.name == "execSQL") statements += args?.get(0).toString()
                null
            }
        ) as SupportSQLiteDatabase

        AppDatabase.MIGRATION_9_10.migrate(database)

        // Season 0 means "unknown", which the naming rule reads as "keep the name this
        // file already has": an existing download must not be renamed out from under its
        // own row by the upgrade.
        assertTrue(
            statements.any {
                it.contains("ALTER TABLE downloads ADD COLUMN unitSeason") &&
                    it.contains("NOT NULL DEFAULT 0")
            }
        )
        assertTrue(statements.none { it.contains("DROP TABLE") || it.contains("DELETE FROM") })
    }

    @Test
    fun v7ToV8CreatesReadingMarksAndCollectionTablesWithoutRebuildingMedia() {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
            InvocationHandler { _, method, args ->
                if (method.name == "execSQL") statements += args?.get(0).toString()
                null
            }
        ) as SupportSQLiteDatabase

        AppDatabase.MIGRATION_7_8.migrate(database)

        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `reading_marks`") })
        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `collections`") })
        assertTrue(statements.any { it.contains("CREATE TABLE IF NOT EXISTS `collection_media`") })
        assertTrue(statements.any { it.contains("FOREIGN KEY(`mediaId`)") })
        assertTrue(statements.none { it.contains("DROP TABLE") || it.contains("DELETE FROM") })
    }

    @Test
    fun v8ToV9AddsLibraryUpdateColumnsWithZeroDefaults() {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
            InvocationHandler { _, method, args ->
                if (method.name == "execSQL") statements += args?.get(0).toString()
                null
            }
        ) as SupportSQLiteDatabase

        AppDatabase.MIGRATION_8_9.migrate(database)

        // Both columns are NOT NULL with default 0: an upgraded library must start with no
        // badge and no check time, so the first run reads every title instead of skipping
        // ones that look recently checked.
        assertTrue(
            statements.any {
                it.contains("ALTER TABLE media ADD COLUMN newChapterCount") &&
                    it.contains("NOT NULL DEFAULT 0")
            }
        )
        assertTrue(
            statements.any {
                it.contains("ALTER TABLE media ADD COLUMN lastCheckedAt") &&
                    it.contains("NOT NULL DEFAULT 0")
            }
        )
        assertTrue(statements.none { it.contains("DROP TABLE") || it.contains("DELETE FROM") })
    }
}
