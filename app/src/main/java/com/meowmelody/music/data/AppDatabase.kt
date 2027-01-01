package com.meowmelody.music.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        TrackUserMetaEntity::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        SavedQueueEntity::class,
        LyricsCacheEntity::class,
        BookmarkEntity::class,
        ExcludedFolderEntity::class,
        SearchHistoryEntity::class,
        PlayHistoryEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun extrasDao(): ExtrasDao

    companion object {
        /**
         * Non-destructive migration adding performance indexes on tracks, bookmarks, and play_history.
         * Preserves all user playlists, favorites, ratings, notes, lyrics, queues, and overrides.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_albumId` ON `tracks` (`albumId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_dateAddedSec` ON `tracks` (`dateAddedSec`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_folderPath` ON `tracks` (`folderPath`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_artist` ON `tracks` (`artist`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_trackId` ON `bookmarks` (`trackId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_history_playedAtMs` ON `play_history` (`playedAtMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_history_trackId` ON `play_history` (`trackId`)")
            }
        }

        /**
         * Non-destructive migration removing replayGainDb and adding volumeName on tracks,
         * plus repeatMode on saved_queues. Preserves every track row and all user tables
         * (playlists, favorites, ratings, notes, overrides, lyrics, bookmarks, history, queues).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tracks_new` (
                        `id` INTEGER NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `albumId` INTEGER NOT NULL,
                        `albumArtist` TEXT NOT NULL,
                        `genre` TEXT NOT NULL,
                        `composer` TEXT NOT NULL,
                        `trackNumber` INTEGER NOT NULL,
                        `discNumber` INTEGER NOT NULL,
                        `year` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `folderPath` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `dateAddedSec` INTEGER NOT NULL,
                        `dateModifiedSec` INTEGER NOT NULL,
                        `artworkUri` TEXT,
                        `volumeName` TEXT NOT NULL DEFAULT 'external_primary',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `tracks_new` (
                        `id`, `contentUri`, `title`, `artist`, `album`, `albumId`, `albumArtist`,
                        `genre`, `composer`, `trackNumber`, `discNumber`, `year`, `durationMs`,
                        `sizeBytes`, `mimeType`, `folderPath`, `fileName`, `dateAddedSec`,
                        `dateModifiedSec`, `artworkUri`, `volumeName`
                    )
                    SELECT
                        `id`, `contentUri`, `title`, `artist`, `album`, `albumId`, `albumArtist`,
                        `genre`, `composer`, `trackNumber`, `discNumber`, `year`, `durationMs`,
                        `sizeBytes`, `mimeType`, `folderPath`, `fileName`, `dateAddedSec`,
                        `dateModifiedSec`, `artworkUri`, 'external_primary'
                    FROM `tracks`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `tracks`")
                db.execSQL("ALTER TABLE `tracks_new` RENAME TO `tracks`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_albumId` ON `tracks` (`albumId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_dateAddedSec` ON `tracks` (`dateAddedSec`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_folderPath` ON `tracks` (`folderPath`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_artist` ON `tracks` (`artist`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_volumeName` ON `tracks` (`volumeName`)")

                // Safely add repeatMode to saved_queues if missing
                var hasRepeatMode = false
                db.query("PRAGMA table_info(`saved_queues`)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0 && cursor.getString(nameIdx) == "repeatMode") {
                            hasRepeatMode = true
                            break
                        }
                    }
                }
                if (!hasRepeatMode) {
                    db.execSQL("ALTER TABLE `saved_queues` ADD COLUMN `repeatMode` TEXT NOT NULL DEFAULT 'OFF'")
                }
            }
        }


        /**
         * Historical v3-to-v4 migration. Its cloud identity and remote metadata columns
         * remain in the Room schema for existing installs, but current app code no longer
         * reads or writes them. Keeping the migration avoids destructive database upgrades.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `cloudId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `playlists` SET `cloudId` = 'legacy_' || `id` WHERE `cloudId` = ''")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_cloudId` ON `playlists` (`cloudId`)")
                db.execSQL("ALTER TABLE `track_metadata_override` ADD COLUMN `musicBrainzRecordingId` TEXT")
                db.execSQL("ALTER TABLE `track_metadata_override` ADD COLUMN `musicBrainzReleaseId` TEXT")
                db.execSQL("ALTER TABLE `track_metadata_override` ADD COLUMN `remoteArtworkUrl` TEXT")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "meow_melody.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
