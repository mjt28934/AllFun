package app.allfun.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class DatabaseMigrationTest {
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
}
