package com.meowmelody.music

import com.meowmelody.music.data.BackupLyricsLogic
import com.meowmelody.music.data.BackupNameLogic
import com.meowmelody.music.domain.LyricsBackupEntry
import org.junit.Assert.assertEquals
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupNameLogicTest {

    private val backupJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun v3LyricsBackupRoundTripsOffsetSourceAndUpdateTime() {
        val entry = LyricsBackupEntry(
            rawText = "[offset:-125]\\n[00:01.00]Line",
            offsetMs = -125L,
            sourceLabel = "Imported LRC",
            updatedAtMs = 1_700_000_000_000L
        )
        val backup = com.meowmelody.music.domain.MeowMelodyBackup(
            version = 3,
            lyricsCache = mapOf(42L to entry)
        )

        val decoded = backupJson.decodeFromString<com.meowmelody.music.domain.MeowMelodyBackup>(
            backupJson.encodeToString(backup)
        )

        assertEquals(entry, decoded.lyricsCache[42L])
        assertTrue(decoded.lyricsOverrides.isEmpty())
    }

    @Test
    fun version2BackupJsonDecodesAndKeepsLegacyLyrics() {
        val legacy = backupJson.decodeFromString<com.meowmelody.music.domain.MeowMelodyBackup>(
            """{"version":2,"lyricsOverrides":{"7":"[00:02.00]Legacy line"}}"""
        )

        val restored = BackupLyricsLogic.entriesForRestore(legacy.lyricsCache, legacy.lyricsOverrides)
        assertEquals("[00:02.00]Legacy line", restored[7L]?.rawText)
        assertEquals(0L, restored[7L]?.offsetMs)
    }

    @Test
    fun legacyV1V2LyricsOverridesRestoreWithSafeDefaults() {
        val restored = BackupLyricsLogic.entriesForRestore(
            lyricsCache = emptyMap(),
            legacyOverrides = mapOf(7L to "[00:02.00]Legacy line")
        )

        assertEquals(
            LyricsBackupEntry(
                rawText = "[00:02.00]Legacy line",
                offsetMs = 0L,
                sourceLabel = "Restored",
                updatedAtMs = 0L
            ),
            restored[7L]
        )
    }

    @Test
    fun v3LyricsCacheTakesPrecedenceOverLegacyRawText() {
        val detailed = LyricsBackupEntry(
            rawText = "[00:02.00]Detailed line",
            offsetMs = 250L,
            sourceLabel = "Manual",
            updatedAtMs = 123L
        )
        val restored = BackupLyricsLogic.entriesForRestore(
            lyricsCache = mapOf(7L to detailed),
            legacyOverrides = mapOf(7L to "Legacy raw text", 8L to "Legacy-only line")
        )

        assertEquals(detailed, restored[7L])
        assertEquals("Legacy-only line", restored[8L]?.rawText)
    }

    @Test
    fun keepsPlaylistNameWhenItIsAvailable() {
        assertEquals(
            "Study Mix",
            BackupNameLogic.uniqueRestoredPlaylistName("Study Mix", setOf("Favorites"))
        )
    }

    @Test
    fun addsRestoredSuffixWhenNameAlreadyExists() {
        assertEquals(
            "Study Mix (Restored)",
            BackupNameLogic.uniqueRestoredPlaylistName("Study Mix", setOf("Study Mix"))
        )
    }

    @Test
    fun incrementsSuffixUntilNameIsUniqueWithinSameBackup() {
        assertEquals(
            "Study Mix (Restored 2)",
            BackupNameLogic.uniqueRestoredPlaylistName(
                "Study Mix",
                setOf("Study Mix", "Study Mix (Restored)")
            )
        )
    }

    @Test
    fun blankPlaylistNameUsesRestoredPlaylistFallback() {
        assertEquals(
            "Restored Playlist (Restored)",
            BackupNameLogic.uniqueRestoredPlaylistName(
                " ",
                setOf("Restored Playlist")
            )
        )
    }
}
