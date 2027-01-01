package com.meowmelody.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoomMigrationValidationTest {

    private fun resolveProjectRoot(): File {
        val candidates = listOf(File("."), File("app"), File(".."))
        for (dir in candidates) {
            val schemaDir = File(dir, "schemas/com.meowmelody.music.data.AppDatabase")
            if (schemaDir.exists()) return dir
            val appSchemaDir = File(dir, "app/schemas/com.meowmelody.music.data.AppDatabase")
            if (appSchemaDir.exists()) return File(dir, "app")
        }
        error("Could not locate schemas/com.meowmelody.music.data.AppDatabase directory")
    }

    @Test
    fun `exported Room v1 v2 v3 v4 schemas exist and define all 10 tables`() {
        val appDir = resolveProjectRoot()
        val schemaDir = File(appDir, "schemas/com.meowmelody.music.data.AppDatabase")

        val expectedTables = listOf(
            "tracks",
            "track_metadata_override",
            "playlists",
            "playlist_entries",
            "saved_queues",
            "lyrics_cache",
            "bookmarks",
            "excluded_folders",
            "search_history",
            "play_history"
        )

        listOf(1, 2, 3, 4).forEach { version ->
            val file = File(schemaDir, "$version.json")
            assertTrue("Missing exported schema ${file.path}", file.exists())
            val text = file.readText()
            assertTrue(text.contains("\"version\": $version"))
            expectedTables.forEach { table ->
                assertTrue("Schema v$version missing table $table", text.contains("\"tableName\": \"$table\""))
            }
        }

        val v1 = File(schemaDir, "1.json").readText()
        val v2 = File(schemaDir, "2.json").readText()
        val v3 = File(schemaDir, "3.json").readText()
        val v4 = File(schemaDir, "4.json").readText()

        assertTrue(v1.contains("replayGainDb"))
        assertTrue(v2.contains("index_tracks_albumId"))
        assertTrue(v2.contains("index_play_history_trackId"))
        assertFalse(v3.contains("replayGainDb"))
        assertTrue(v3.contains("\"columnName\": \"volumeName\""))
        assertTrue(v3.contains("\"columnName\": \"repeatMode\""))
        assertTrue(v4.contains("\"columnName\": \"cloudId\""))
        assertTrue(v4.contains("\"columnName\": \"remoteArtworkUrl\""))
    }

    @Test
    fun `AppDatabase defines non-destructive MIGRATION_1_2 and MIGRATION_2_3 without destructive fallback`() {
        val appDir = resolveProjectRoot()
        val dbFile = File(appDir, "src/main/java/com/meowmelody/music/data/AppDatabase.kt")
        assertTrue(dbFile.exists())
        val code = dbFile.readText()

        assertTrue(code.contains("version = 4"))
        assertTrue(code.contains("exportSchema = true"))
        assertTrue(code.contains("MIGRATION_1_2"))
        assertTrue(code.contains("MIGRATION_2_3"))
        assertTrue(code.contains("MIGRATION_3_4"))
        assertTrue(code.contains(".addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)"))
        assertFalse(code.contains("fallbackToDestructiveMigration"))
    }
}
