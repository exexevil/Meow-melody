package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodMixGeneratorTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "Artist $id",
        genre: String = "",
        tags: String = "",
        year: Int = 2022,
        durationMs: Long = 200_000L,
        isFavorite: Boolean = false,
        rating: Int = 0,
        playCount: Int = 0,
        lastPlayedMs: Long = 0L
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
        isFavorite = isFavorite,
        rating = rating,
        playCount = playCount,
        lastPlayedMs = lastPlayedMs,
        personalTags = tags
    )

    @Test
    fun `generates all 7 mood mixes and attributes factual reasons without fake DSP claims`() {
        val now = 1_750_000_000_000L
        val library = listOf(
            track(1L, "Rainy Study", genre = "Lo-Fi", tags = "chill"),
            track(2L, "Focus Piano (Instrumental)", genre = "Classical", durationMs = 260_000L),
            track(3L, "Opening Hyper", genre = "Anime Rock", isFavorite = true, playCount = 7),
            track(4L, "City Memory", genre = "City Pop", year = 1986, playCount = 4, lastPlayedMs = now - (45L * 86_400_000L)),
            track(5L, "Sunshine Pop", genre = "Pop", isFavorite = true, rating = 5),
            track(6L, "Midnight Blue", genre = "Ballad", tags = "melancholic"),
            track(7L, "Evening Bossa", genre = "Jazz", tags = "relaxed")
        )

        val mixes = MoodMixGenerator.generateAllMixes(library, nowMs = now)
        assertEquals(7, mixes.size)

        for (mix in mixes) {
            assertTrue("${mix.mood} should have items", mix.items.isNotEmpty())
            assertFalse(mix.strategyNote.contains("BPM", ignoreCase = true))
            assertFalse(mix.strategyNote.contains("key detection", ignoreCase = true))
            assertTrue(mix.items.all { it.factualReasons.isNotEmpty() })
        }
    }

    @Test
    fun `negative mix limit safely returns an empty result`() {
        val result = MoodMixGenerator.generateMix(
            mood = MoodCategory.CHILL,
            tracks = listOf(track(1L, "Rainy Study", genre = "Lo-Fi")),
            limit = -1
        )

        assertTrue(result.items.isEmpty())
    }

    @Test
    fun `mix limit never exceeds available tracks`() {
        val library = listOf(
            track(1L, "Rainy Study", genre = "Lo-Fi"),
            track(2L, "Soft Chill", genre = "Ambient")
        )
        val result = MoodMixGenerator.generateMix(
            mood = MoodCategory.CHILL,
            tracks = library,
            limit = Int.MAX_VALUE
        )

        assertTrue(result.items.size <= library.size)
    }

    @Test
    fun `empty library produces empty mood mixes safely`() {
        val mixes = MoodMixGenerator.generateAllMixes(emptyList())
        assertEquals(7, mixes.size)
        assertTrue(mixes.all { it.items.isEmpty() })
    }
}
