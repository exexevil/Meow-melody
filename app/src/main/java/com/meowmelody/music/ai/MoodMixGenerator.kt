package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import java.util.Locale

/**
 * Generates 7 honest local mood mixes using existing track metadata, genres,
 * personal tags, notes, release year, duration, and listening history.
 * Never claims audio DSP BPM/key/energy extraction.
 */
object MoodMixGenerator {

    private const val THIRTY_DAYS_MS = 30L * 24L * 60L * 60L * 1000L

    private val moodCueTokens: Map<MoodCategory, List<String>> = mapOf(
        MoodCategory.CHILL to listOf("chill", "lofi", "lo-fi", "ambient", "downtempo", "trip hop", "dream", "sunset", "chillout"),
        MoodCategory.FOCUS to listOf("focus", "instrumental", "soundtrack", "ost", "score", "classical", "piano", "ambient", "study", "synthwave"),
        MoodCategory.ENERGETIC to listOf("rock", "metal", "edm", "electronic", "dance", "punk", "pop", "anime", "hip hop", "rap", "j-rock", "j-pop", "upbeat", "workout"),
        MoodCategory.NOSTALGIC to listOf("nostalgic", "retro", "classic", "oldies", "80s", "90s", "2000s", "throwback", "vintage", "city pop"),
        MoodCategory.HAPPY to listOf("happy", "pop", "funk", "disco", "indie pop", "kawaii", "bright", "feel good", "summer"),
        MoodCategory.MELANCHOLIC to listOf("sad", "melancholic", "ballad", "blues", "emo", "acoustic", "folk", "slow", "rain", "night"),
        MoodCategory.RELAXED to listOf("relax", "relaxed", "jazz", "bossa", "acoustic", "folk", "soul", "sleep", "calm", "easy")
    )

    fun generateAllMixes(
        tracks: List<Track>,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 25
    ): List<MoodMixResult> {
        return MoodCategory.entries.map { mood ->
            generateMix(mood = mood, tracks = tracks, nowMs = nowMs, limit = limit)
        }
    }

    fun generateMix(
        mood: MoodCategory,
        tracks: List<Track>,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 25
    ): MoodMixResult {
        if (tracks.isEmpty()) {
            return MoodMixResult(
                mood = mood,
                items = emptyList(),
                strategyNote = mood.filterSummary
            )
        }

        val safeLimit = limit.coerceIn(0, tracks.size)
        if (safeLimit == 0) {
            return MoodMixResult(mood = mood, items = emptyList(), strategyNote = mood.filterSummary)
        }

        val cues = moodCueTokens[mood].orEmpty()
        val scored = mutableListOf<MoodMixItem>()

        for (track in tracks) {
            val reasons = mutableListOf<String>()
            var score = 0.0

            val genreLower = track.genre.lowercase(Locale.ROOT)
            val tagsLower = track.personalTags.lowercase(Locale.ROOT)
            val notesLower = track.notes.lowercase(Locale.ROOT)
            val titleAlbumLower = "${track.title} ${track.album}".lowercase(Locale.ROOT)

            for (cue in cues) {
                if (genreLower.contains(cue)) {
                    score += 18.0
                    reasons += "Genre matches \"$cue\""
                    break
                }
            }
            for (cue in cues) {
                if (tagsLower.contains(cue) || notesLower.contains(cue)) {
                    score += 16.0
                    reasons += "Personal tag/note matches \"$cue\""
                    break
                }
            }
            for (cue in cues) {
                if (titleAlbumLower.contains(cue)) {
                    score += 8.0
                    reasons += "Title/album cue \"$cue\""
                    break
                }
            }

            when (mood) {
                MoodCategory.CHILL, MoodCategory.RELAXED -> {
                    if (track.durationMs in 150_000L..360_000L) {
                        score += 4.5
                    }
                    if (track.rating >= 4) {
                        score += 4.0
                        reasons += "${track.rating}-star favorite fit"
                    }
                }
                MoodCategory.FOCUS -> {
                    if (track.durationMs >= 210_000L) {
                        score += 5.5
                        reasons += "Steady track length"
                    }
                    if (track.title.contains("instrumental", ignoreCase = true) ||
                        track.title.contains("inst.", ignoreCase = true)
                    ) {
                        score += 14.0
                        reasons += "Instrumental cue in title"
                    }
                }
                MoodCategory.ENERGETIC -> {
                    if (track.isFavorite) {
                        score += 6.0
                        reasons += "Saved favorite"
                    }
                    if (track.playCount >= 3) {
                        score += 5.0
                        reasons += "Frequent replay (${track.playCount}x)"
                    }
                }
                MoodCategory.NOSTALGIC -> {
                    if (track.year in 1950..2015) {
                        score += 14.0 + ((2016 - track.year).coerceAtMost(35) * 0.25)
                        reasons += "Released ${track.year}"
                    }
                    if (track.playCount > 0 && track.lastPlayedMs in 1L..(nowMs - THIRTY_DAYS_MS)) {
                        score += 9.5
                        reasons += "Not played in 30+ days"
                    }
                }
                MoodCategory.HAPPY -> {
                    if (track.isFavorite) {
                        score += 9.0
                        reasons += "Favorite track"
                    }
                    if (track.rating >= 4) {
                        score += 8.0
                        reasons += "${track.rating}-star rating"
                    }
                }
                MoodCategory.MELANCHOLIC -> {
                    if (track.durationMs >= 220_000L) {
                        score += 4.0
                    }
                    if (track.notes.isNotBlank()) {
                        score += 3.5
                    }
                }
            }

            if (score >= 8.0) {
                scored += MoodMixItem(
                    track = track,
                    matchScore = score,
                    factualReasons = reasons.distinct().take(2).ifEmpty { listOf("Metadata cue match") }
                )
            }
        }

        val sorted = scored.sortedWith(
            compareByDescending<MoodMixItem> { it.matchScore }.thenBy { it.track.id }
        )

        // Spread consecutive tracks across different artists where possible
        val remaining = sorted.toMutableList()
        val picked = ArrayList<MoodMixItem>(safeLimit.coerceAtMost(remaining.size))
        while (picked.size < safeLimit && remaining.isNotEmpty()) {
            val prevArtist = picked.lastOrNull()?.track?.artist?.lowercase(Locale.ROOT)
            val idx = if (prevArtist != null) {
                remaining.indexOfFirst { !it.track.artist.lowercase(Locale.ROOT).equals(prevArtist) }
                    .let { if (it in 0..4) it else 0 }
            } else 0
            picked += remaining.removeAt(idx)
        }

        return MoodMixResult(
            mood = mood,
            items = picked,
            strategyNote = mood.filterSummary
        )
    }
}
