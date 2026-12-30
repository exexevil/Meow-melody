package com.meowmelody.music

import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.SmartPlaylistRule
import com.meowmelody.music.domain.SortField
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLogicTest {

    private val sampleTracks = listOf(
        Track(1, "content://audio/1", "Zephyr", "Nova, Echo", "Skyline", 10, genre = "Electronic, Ambient", durationMs = 210_000, dateAddedSec = 100, playCount = 5, folderPath = "/Music/Electronic", fileName = "zephyr.flac"),
        Track(2, "content://audio/2", "Aurora", "Echo", "Skyline", 10, genre = "Ambient", durationMs = 180_000, dateAddedSec = 200, playCount = 12, isFavorite = true, folderPath = "/Music/Ambient", fileName = "aurora.mp3"),
        Track(3, "content://audio/3", "aurora", "Echo", "Live Cuts", 20, genre = "Ambient", durationMs = 180_500, dateAddedSec = 150, playCount = 0, folderPath = "/Music/Live", fileName = "aurora_live.mp3")
    )

    @Test
    fun sortByTitleAscendingAndDescending() {
        val asc = LibraryLogic.sortTracks(sampleTracks, SortOrder(SortField.TITLE, ascending = true))
        assertEquals(listOf("Aurora", "aurora", "Zephyr"), asc.map { it.title })
        val desc = LibraryLogic.sortTracks(sampleTracks, SortOrder(SortField.DURATION, ascending = false))
        assertEquals(1L, desc.first().id)
    }

    @Test
    fun splitMultiArtistsAndGenres() {
        val artists = LibraryLogic.groupArtists(sampleTracks)
        assertTrue(artists.any { it.name == "Nova" })
        assertTrue(artists.any { it.name == "Echo" })
        val genres = LibraryLogic.groupGenres(sampleTracks)
        assertTrue(genres.any { it.name == "Electronic" })
        assertTrue(genres.any { it.name == "Ambient" })
    }

    @Test
    fun findDuplicatesMatchesNormalizedTitleArtistAndDurationBucket() {
        val dupes = LibraryLogic.findPotentialDuplicates(sampleTracks)
        assertEquals(1, dupes.size)
        assertEquals(2, dupes.first().tracks.size)
    }

    @Test
    fun smartPlaylistsFilterProperly() {
        val favs = LibraryLogic.computeSmartPlaylist(SmartPlaylistRule.FAVORITES, sampleTracks)
        assertEquals(listOf(2L), favs.map { it.id })
        val never = LibraryLogic.computeSmartPlaylist(SmartPlaylistRule.NEVER_PLAYED, sampleTracks)
        assertEquals(listOf(3L), never.map { it.id })
    }

    @Test
    fun parseSyncedAndWordLevelLyrics() {
        val lrc = """
            [offset:0]
            [00:05.00]First line here
            [00:10.50]<00:10.50>Hello <00:11.00>world
        """.trimIndent()
        val parsed = LibraryLogic.parseLyrics(1L, lrc)
        assertTrue(parsed.isSynced)
        assertTrue(parsed.hasWordTimestamps)
        assertEquals(2, parsed.lines.size)
        assertEquals(0, LibraryLogic.findActiveLyricIndex(parsed, 7_000L))
        assertEquals(1, LibraryLogic.findActiveLyricIndex(parsed, 12_000L))

        val plain = LibraryLogic.parseLyrics(1L, "Just plain lyrics\nSecond line")
        assertFalse(plain.isSynced)
        assertEquals(-1, LibraryLogic.findActiveLyricIndex(plain, 5_000L))
    }

    @Test
    fun exportAndParseM3u8() {
        val exported = LibraryLogic.exportM3u8("Night Drive", sampleTracks.take(2))
        assertTrue(exported.startsWith("#EXTM3U"))
        val entries = LibraryLogic.parseM3uEntries(exported)
        assertEquals(listOf("content://audio/1", "content://audio/2"), entries)
    }

    @Test
    fun buildFoldersProducesDirectChildrenWithoutGrandchildren() {
        val tracks = listOf(
            Track(10, "content://audio/10", "RootSong", "A", "Alb", 1, folderPath = "/Music", fileName = "r.mp3"),
            Track(11, "content://audio/11", "SubSong", "A", "Alb", 1, folderPath = "/Music/Pop", fileName = "s.mp3"),
            Track(12, "content://audio/12", "DeepSong", "A", "Alb", 1, folderPath = "/Music/Pop/2026", fileName = "d.mp3")
        )
        val folders = LibraryLogic.buildFolders(tracks)
        val root = folders.first { it.path == "/Music" }
        val pop = folders.first { it.path == "/Music/Pop" }
        assertEquals(listOf("/Music/Pop"), root.childFolders)
        assertEquals(listOf("/Music/Pop/2026"), pop.childFolders)
    }

    @Test
    fun searchIndexMatchesNormalizedFields() {
        val albums = LibraryLogic.groupAlbums(sampleTracks)
        val artists = LibraryLogic.groupArtists(sampleTracks)
        val genres = LibraryLogic.groupGenres(sampleTracks)
        val folders = LibraryLogic.buildFolders(sampleTracks)
        val index = LibraryLogic.SearchIndex(sampleTracks, albums, artists, genres, folders)

        val res = index.search("zEpHyR", emptyList())
        assertEquals(listOf(1L), res.songs.map { it.id })
        val empty = index.search("   ", emptyList())
        assertTrue(empty.isEmpty)
    }
}
