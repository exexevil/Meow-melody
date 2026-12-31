package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartLocalSearchParserTest {

    private val nowMs = 1_750_000_000_000L
    private val nowSec = nowMs / 1000L

    private fun track(
        id: Long,
        title: String,
        artist: String = "Artist",
        genre: String = "Pop",
        year: Int = 2020,
        durationMs: Long = 180_000L,
        isFavorite: Boolean = false,
        playCount: Int = 0,
        lastPlayedMs: Long = 0L,
        dateAddedSec: Long = nowSec - (60L * 24 * 3600),
        rating: Int = 3,
        tags: String = ""
    ) = Track(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = title,
        artist = artist,
        album = "Album",
        albumId = id,
        genre = genre,
        year = year,
        durationMs = durationMs,
        dateAddedSec = dateAddedSec,
        isFavorite = isFavorite,
        playCount = playCount,
        lastPlayedMs = lastPlayedMs,
        rating = rating,
        personalTags = tags
    )

    @Test
    fun `parses favorites under 3 minutes query accurately`() {
        val tracks = listOf(
            track(1L, "Short Fav", isFavorite = true, durationMs = 120_000L),
            track(2L, "Long Fav", isFavorite = true, durationMs = 240_000L),
            track(3L, "Short Normal", isFavorite = false, durationMs = 110_000L)
        )

        val eval = SmartLocalSearchParser.evaluate("favorites under 3m", tracks, nowMs)
        assertTrue(eval.usedSmartFilters)
        assertEquals(listOf(1L), eval.matchedTracks.map { it.id })
        assertTrue(eval.parsed.chips.any { it.label == "Favorites" })
        assertTrue(eval.parsed.chips.any { it.label.contains("< 3m") })
    }

    @Test
    fun `parses decade plus genre keyword filter`() {
        val tracks = listOf(
            track(1L, "Neon Echo", genre = "Rock", year = 2014),
            track(2L, "Old Ballad", genre = "Rock", year = 1998),
            track(3L, "Modern Synth", genre = "Electronic", year = 2016)
        )

        val eval = SmartLocalSearchParser.evaluate("2010s rock", tracks, nowMs)
        assertEquals(listOf(1L), eval.matchedTracks.map { it.id })
        assertTrue(eval.parsed.chips.any { it.label == "2010s" })
    }

    @Test
    fun `parses unplayed and recently added filters`() {
        val tracks = listOf(
            track(1L, "Fresh Discovery", playCount = 0, dateAddedSec = nowSec - 86_400L),
            track(2L, "Fresh Played", playCount = 4, dateAddedSec = nowSec - 86_400L),
            track(3L, "Old Unplayed", playCount = 0, dateAddedSec = nowSec - (90L * 86_400L))
        )

        val eval = SmartLocalSearchParser.evaluate("recently added unplayed", tracks, nowMs)
        assertEquals(listOf(1L), eval.matchedTracks.map { it.id })
    }

    @Test
    fun `parses not played recently and long tracks`() {
        val tracks = listOf(
            track(1L, "Forgotten Epic", durationMs = 360_000L, lastPlayedMs = nowMs - (30L * 86_400_000L)),
            track(2L, "Just Played Epic", durationMs = 360_000L, lastPlayedMs = nowMs - 10_000L),
            track(3L, "Forgotten Short", durationMs = 120_000L, lastPlayedMs = nowMs - (30L * 86_400_000L))
        )

        val eval = SmartLocalSearchParser.evaluate("over 5 min not played recently", tracks, nowMs)
        assertEquals(listOf(1L), eval.matchedTracks.map { it.id })
    }
}
