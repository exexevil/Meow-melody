package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeowAiDjEngineTest {

    private fun track(
        id: Long,
        title: String = "Track $id",
        artist: String = "Artist $id",
        albumId: Long = id,
        genre: String = "Pop",
        year: Int = 2022,
        isFavorite: Boolean = false,
        rating: Int = 0,
        playCount: Int = 0,
        lastPlayedMs: Long = 0L,
        tags: String = ""
    ) = Track(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = title,
        artist = artist,
        album = "Album $albumId",
        albumId = albumId,
        genre = genre,
        year = year,
        durationMs = 200_000L,
        isFavorite = isFavorite,
        rating = rating,
        playCount = playCount,
        lastPlayedMs = lastPlayedMs,
        personalTags = tags
    )

    @Test
    fun `empty library returns empty plan safely`() {
        val plan = MeowAiDjEngine.buildSession(emptyList(), seedTrack = null, nowMs = 1_000_000L)
        assertTrue(plan.items.isEmpty())
    }

    @Test
    fun `single track library returns that track without crashing`() {
        val solo = track(1L, title = "Only Track", isFavorite = true)
        val plan = MeowAiDjEngine.buildSession(listOf(solo), seedTrack = solo, nowMs = 1_000_000L)
        assertEquals(1, plan.items.size)
        assertEquals(1L, plan.items.first().track.id)
    }

    @Test
    fun `seed genre affinity, favorites, and recency cooldown shape queue`() {
        val now = 20L * 24 * 60 * 60 * 1000L
        val seed = track(1L, artist = "Artist A", genre = "Lo-Fi", tags = "night")
        val matchingFav = track(2L, artist = "Artist B", genre = "Lo-Fi", isFavorite = true, rating = 5, tags = "night")
        val recentlyPlayedSame = track(3L, artist = "Artist C", genre = "Metal", playCount = 2, lastPlayedMs = now - 60_000L)
        val rediscovery = track(4L, artist = "Artist D", genre = "Lo-Fi", playCount = 6, lastPlayedMs = now - (16L * 24 * 60 * 60 * 1000L))

        val fillers = (5L..15L).map { idx ->
            track(idx, artist = "Filler $idx", genre = "Jazz", playCount = 1, lastPlayedMs = now - 30_000L)
        }

        val plan = MeowAiDjEngine.buildSession(
            tracks = listOf(seed, matchingFav, recentlyPlayedSame, rediscovery) + fillers,
            seedTrack = seed,
            nowMs = now,
            limit = 10
        )

        assertEquals(2L, plan.items.first().track.id)
        assertTrue(plan.items.first().reasons.isNotEmpty())
        val recentlyPlayedPos = plan.items.indexOfFirst { it.track.id == 3L }
        val rediscoveryPos = plan.items.indexOfFirst { it.track.id == 4L }
        assertTrue(rediscoveryPos >= 0)
        assertTrue(recentlyPlayedPos == -1 || rediscoveryPos < recentlyPlayedPos)
    }

    @Test
    fun `diversity spacing avoids consecutive tracks from same artist when alternatives exist`() {
        val now = 10_000_000L
        val library = listOf(
            track(1L, artist = "Same Artist", isFavorite = true, rating = 5),
            track(2L, artist = "Same Artist", isFavorite = true, rating = 5),
            track(3L, artist = "Same Artist", isFavorite = true, rating = 5),
            track(4L, artist = "Artist Two", isFavorite = true, rating = 4),
            track(5L, artist = "Artist Three", isFavorite = true, rating = 4),
            track(6L, artist = "Artist Four", isFavorite = true, rating = 4)
        )

        val plan = MeowAiDjEngine.buildSession(library, seedTrack = null, nowMs = now, limit = 6)
        assertEquals(6, plan.items.size)
        val firstTwoArtists = plan.items.take(2).map { it.track.artist }
        assertTrue(firstTwoArtists.distinct().size == 2)
    }
}
