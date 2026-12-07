package app.allfun.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaEntity::class,
        EpisodeEntity::class,
        ProgressEntity::class,
        SourceEntity::class,
        DownloadEntity::class,
        ReadingMarkEntity::class,
        CollectionEntity::class,
        CollectionMediaEntity::class
    ],
    version = 10,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun progressDao(): ProgressDao
    abstract fun sourceDao(): SourceDao
    abstract fun downloadDao(): DownloadDao
    abstract fun readingMarkDao(): ReadingMarkDao
    abstract fun collectionDao(): CollectionDao

    companion object {
        /** v2 adds extension-private memo columns; existing rows keep working with NULL. */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN memo TEXT")
                db.execSQL("ALTER TABLE episodes ADD COLUMN memo TEXT")
            }
        }

        /** v3 adds favourites and repository metadata for installed sources. */
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sources ADD COLUMN repoUrl TEXT")
                db.execSQL("ALTER TABLE sources ADD COLUMN version TEXT")
            }
        }

        /** v4 stores creator/backdrop/cast only when a provider really supplied them. */
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN artist TEXT")
                db.execSQL("ALTER TABLE media ADD COLUMN backdropUrl TEXT")
                db.execSQL("ALTER TABLE media ADD COLUMN cast TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v5 adds the offline download queue; existing library and progress rows stay. */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `key` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `unitId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `mediaTitle` TEXT NOT NULL,
                        `unitTitle` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `path` TEXT,
                        `error` TEXT,
                        `note` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `completedAt` INTEGER,
                        PRIMARY KEY(`key`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_mediaId` ON `downloads` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
            }
        }

        /** v6 makes the download queue explicit: persisted order plus chapter numbers. */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN unitNumber REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN queueOrder INTEGER NOT NULL DEFAULT 0")
                // Existing rows keep the order they were created in, oldest first.
                db.execSQL("UPDATE downloads SET queueOrder = createdAt")
            }
        }

        /** v7 remembers which chapters were opened, so the detail list can mark them read. */
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN read INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8 adds novel reading marks and user collections without touching saved progress. */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_marks` (
                        `id` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `quote` TEXT,
                        `note` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_marks_mediaId` ON `reading_marks` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_marks_mediaId_episodeId` ON `reading_marks` (`mediaId`, `episodeId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collections` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collection_media` (
                        `collectionId` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`collectionId`, `mediaId`),
                        FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_media_mediaId` ON `collection_media` (`mediaId`)")
            }
        }

        /**
         * v9 remembers what the library check found: how many chapters are new for a title
         * and when it was last asked. Both default to "nothing new", so an upgraded library
         * does not gain a badge it never earned, and the first check reads every title.
         */
        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN newChapterCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media ADD COLUMN lastCheckedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v10 stores an episode's season on the download row so video files can be named
         * `S01E02`. Without it every episode of a series was named from its label alone, and
         * two labels that matched (or a blank one) made one download overwrite the other.
         *
         * Rows already on disk default to season 0, which the naming rule reads as "unknown",
         * so an existing download keeps the name it already has.
         */
        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN unitSeason INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Every step in order; tests walk the whole chain from v1. */
        internal fun migrations(): List<Migration> = listOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10
        )

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "allfun.db")
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10
                )
                .build()
    }
}
