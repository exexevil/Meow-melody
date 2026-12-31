package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class LibraryAssistantEngineTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "Unknown Artist",
        album: String = "Unknown Album",
        genre: String = "",
        year: Int = 0,
        durationMs: Long = 190_000L,
        sizeBytes: Long = 4_000_000L,
        folderPath: String = "/storage/emulated/0/Music/LoFi Vibes [2021]",
        fileName: String = "01 - Artist Name - Song Title.mp3"
    ) = Track(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = title,
        artist = artist,
        album = album,
        albumId = id,
        genre = genre,
        year = year,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        folderPath = folderPath,
        fileName = fileName
    )

    @Test
    fun `audit computes metadata health, proposals, duplicates, and playlist suggestions`() {
        val tracks = listOf(
            track(
                id = 1L,
                title = "Midnight Rain",
                artist = "Unknown Artist",
                album = "Unknown Album",
                genre = "",
                year = 0,
                folderPath = "/Music/LoFi [2021]",
                fileName = "01 - Neko Beats - Midnight Rain.mp3"
            ),
            track(
                id = 2L,
                title = "Duplicate Song",
                artist = "Sakura",
                album = "Spring",
                genre = "J-Pop",
                year = 2020,
                durationMs = 201_000L,
                sizeBytes = 5_100_000L
            ),
            track(
                id = 3L,
                title = "Duplicate Song (1)",
                artist = "Sakura",
                album = "Spring",
                genre = "J-Pop",
                year = 2020,
                durationMs = 201_400L,
                sizeBytes = 5_101_000L
            ),
            track(id = 4L, title = "Track A", artist = "Sakura", album = "Spring", genre = "J-Pop", year = 2020),
            track(id = 5L, title = "Track B", artist = "Sakura", album = "Spring", genre = "J-Pop", year = 2020),
            track(id = 6L, title = "Track C", artist = "Sakura", album = "Spring", genre = "J-Pop", year = 2020)
        )

        val report = LibraryAssistantEngine.auditLibrary(tracks)
        assertEquals(6, report.health.totalTracks)
        assertEquals(1, report.health.missingArtistCount)
        assertEquals(5, report.health.completeTagCount)

        val proposal = report.proposals.firstOrNull { it.trackId == 1L }
        assertTrue(proposal != null)
        assertEquals("Neko Beats", proposal?.suggestedArtist)
        assertEquals("LoFi [2021]", proposal?.suggestedAlbum)
        assertEquals(2021, proposal?.suggestedYear)
        assertEquals("Lo-Fi", proposal?.suggestedGenre)

        assertEquals(1, report.duplicateGroups.size)
        assertEquals("High confidence", report.duplicateGroups.first().confidenceLabel)

        assertTrue(report.playlistSuggestions.any { it.title.contains("J-Pop") })
        assertTrue(report.playlistSuggestions.any { it.title.contains("Sakura") })
    }

    @Test
    fun `partial SHA-256 hash matches identical bytes and distinguishes different payloads`() {
        val a = LibraryAssistantEngine.computePartialSha256Hex(ByteArrayInputStream(ByteArray(1024) { 7 }))
        val b = LibraryAssistantEngine.computePartialSha256Hex(ByteArrayInputStream(ByteArray(1024) { 7 }))
        val c = LibraryAssistantEngine.computePartialSha256Hex(ByteArrayInputStream(ByteArray(1024) { 9 }))

        assertEquals(a, b)
        assertNotEquals(a, c)
    }
}
