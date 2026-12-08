package luzzr.muse.data.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MuseDatabaseMigrationUnitTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `migrates v7 through v14 with Room schema validation and ReadAlong indices`() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = temporaryFolder.newFile("muse_v7_to_v14.db")

        createRawDatabase(context, dbFile.absolutePath, version = 7) { db ->
            createBaseTablesUpToV7(db)
            db.execSQL(
                "INSERT INTO songs (id, title, artist, album, albumId, duration, uri, artworkUri, " +
                    "trackNumber, year, genre, dateAdded, dateModified, size, filePath) " +
                    "VALUES (1, 'T', 'A', 'Al', 1, 1000, 'u', NULL, 1, 2024, 'Pop', 1, 1, 10, '/m/1.mp3')"
            )
        }

        val migrated = Room.databaseBuilder(context, MuseDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                MuseDatabase.MIGRATION_1_2,
                MuseDatabase.MIGRATION_2_3,
                MuseDatabase.MIGRATION_3_4,
                MuseDatabase.MIGRATION_4_5,
                MuseDatabase.MIGRATION_5_6,
                MuseDatabase.MIGRATION_6_7,
                MuseDatabase.MIGRATION_7_8,
                MuseDatabase.MIGRATION_8_9,
                MuseDatabase.MIGRATION_9_10,
                MuseDatabase.MIGRATION_10_11,
                MuseDatabase.MIGRATION_11_12,
                MuseDatabase.MIGRATION_12_13,
                MuseDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        try {
            val writable = migrated.openHelper.writableDatabase
            writable.query(
                """
                SELECT name FROM sqlite_master
                WHERE type = 'index'
                  AND name IN ('index_readalong_annotations_book', 'index_readalong_bookmarks_book')
                """.trimIndent()
            ).use { cursor ->
                assertEquals(2, cursor.count)
            }
            writable.query("SELECT title FROM songs WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("T", cursor.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migrates buggy fresh v12 lacking ReadAlong indices to valid v14`() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = temporaryFolder.newFile("muse_v12_to_v14.db")

        createRawDatabase(context, dbFile.absolutePath, version = 12) { db ->
            createBaseTablesUpToV7(db)
            MuseDatabase.MIGRATION_7_8.migrate(db)
            MuseDatabase.MIGRATION_8_9.migrate(db)
            MuseDatabase.MIGRATION_9_10.migrate(db)
            MuseDatabase.MIGRATION_10_11.migrate(db)
            MuseDatabase.MIGRATION_11_12.migrate(db)
            // Simulate fresh v12 install created without @Entity(indices = ...) before v13 fix
            db.execSQL("DROP INDEX IF EXISTS index_readalong_annotations_book")
            db.execSQL("DROP INDEX IF EXISTS index_readalong_bookmarks_book")
        }

        val migrated = Room.databaseBuilder(context, MuseDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                MuseDatabase.MIGRATION_12_13,
                MuseDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        try {
            val writable = migrated.openHelper.writableDatabase
            writable.query(
                """
                SELECT name FROM sqlite_master
                WHERE type = 'index'
                  AND name IN ('index_readalong_annotations_book', 'index_readalong_bookmarks_book')
                """.trimIndent()
            ).use { cursor ->
                assertEquals(2, cursor.count)
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migrates legacy v13 database with pre-index identity hash to valid v14 preserving data`() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = temporaryFolder.newFile("muse_legacy_v13_to_v14.db")

        createRawDatabase(context, dbFile.absolutePath, version = 13) { db ->
            createBaseTablesUpToV7(db)
            MuseDatabase.MIGRATION_7_8.migrate(db)
            MuseDatabase.MIGRATION_8_9.migrate(db)
            MuseDatabase.MIGRATION_9_10.migrate(db)
            MuseDatabase.MIGRATION_10_11.migrate(db)
            MuseDatabase.MIGRATION_11_12.migrate(db)
            db.execSQL(
                "INSERT INTO songs (id, title, artist, album, albumId, duration, uri, artworkUri, " +
                    "trackNumber, year, genre, dateAdded, dateModified, size, filePath) " +
                    "VALUES (1, 'Preserved', 'A', 'Al', 1, 1000, 'u', NULL, 1, 2024, 'Pop', 1, 1, 10, '/m/1.mp3')"
            )
            db.execSQL("DROP INDEX IF EXISTS index_readalong_annotations_book")
            db.execSQL("DROP INDEX IF EXISTS index_readalong_bookmarks_book")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                    "VALUES (42, '372398fb9f113f489674ba4dcaed46ff')"
            )
        }

        val migrated = Room.databaseBuilder(context, MuseDatabase::class.java, dbFile.absolutePath)
            .addMigrations(MuseDatabase.MIGRATION_13_14)
            .allowMainThreadQueries()
            .build()

        try {
            val writable = migrated.openHelper.writableDatabase
            writable.query(
                """
                SELECT name FROM sqlite_master
                WHERE type = 'index'
                  AND name IN ('index_readalong_annotations_book', 'index_readalong_bookmarks_book')
                """.trimIndent()
            ).use { cursor ->
                assertEquals(2, cursor.count)
            }
            writable.query("SELECT title FROM songs WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Preserved", cursor.getString(0))
            }
            writable.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("85495f927143d0e91a1285ab649fc882", cursor.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    private fun createRawDatabase(context: Context, path: String, version: Int, populate: (SupportSQLiteDatabase) -> Unit) {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(path)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    populate(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            helper.writableDatabase.version
        }
    }

    private fun createBaseTablesUpToV7(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `songs` (
                `id` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL,
                `album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, `duration` INTEGER NOT NULL,
                `uri` TEXT NOT NULL, `artworkUri` TEXT, `trackNumber` INTEGER NOT NULL,
                `year` INTEGER, `genre` TEXT NOT NULL, `dateAdded` INTEGER NOT NULL,
                `dateModified` INTEGER NOT NULL, `albumArtist` TEXT, `bitrate` INTEGER,
                `sampleRate` INTEGER, `channels` INTEGER, `codec` TEXT,
                `size` INTEGER NOT NULL, `filePath` TEXT NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_album` ON `songs` (`album`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_artist` ON `songs` (`artist`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_filePath` ON `songs` (`filePath`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_albumId` ON `songs` (`albumId`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `albums` (
                `albumId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL,
                `artworkUri` TEXT, `songCount` INTEGER NOT NULL, `year` INTEGER, PRIMARY KEY(`albumId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_albums_artist` ON `albums` (`artist`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_albums_year` ON `albums` (`year`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `artists` (
                `artistName` TEXT NOT NULL, `songCount` INTEGER NOT NULL, `albumCount` INTEGER NOT NULL,
                PRIMARY KEY(`artistName`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `lyrics` (
                `songId` INTEGER NOT NULL, `syncedLyrics` TEXT, `plainText` TEXT,
                `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `lyrics_offset` (
                `songId` INTEGER NOT NULL, `offsetMs` INTEGER NOT NULL, PRIMARY KEY(`songId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `book_collections` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
                `author` TEXT NOT NULL, `artworkUri` TEXT, `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `book_collection_items` (
                `collectionId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`collectionId`, `songId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlists` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
                `description` TEXT NOT NULL, `artworkUri` TEXT,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `playlist_items` (
                `playlistId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`playlistId`, `songId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_items_songId` ON `playlist_items` (`songId`)")
    }
}
