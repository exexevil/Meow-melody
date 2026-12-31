package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import java.util.Locale
import kotlin.math.abs

/**
 * Deterministic, fast, 100% offline DJ queue engine.
 * Combines user ratings, favorites, listening history, recency cooldowns,
 * artist/genre continuity with an optional seed track, and diversity spacing.
 */
object MeowAiDjEngine {

    private const val TWO_HOURS_MS = 2L * 60L * 60L * 1000L
    private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L
    private const val FOURTEEN_DAYS_MS = 14L * ONE_DAY_MS

    fun buildSession(
        tracks: List<Track>,
        seedTrack: Track? = null,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 25,
        variationSeed: Int = 0
    ): DjSessionPlan {
        if (tracks.isEmpty()) {
            return DjSessionPlan(
                title = "Meow AI DJ Session",
                subtitle = "Add local tracks to unlock offline DJ mixes",
                items = emptyList(),
                seedTrackId = seedTrack?.id,
                generatedAtMs = nowMs
            )
        }

        val targetLimit = limit.coerceIn(1, tracks.size)
        val seedArtists = seedTrack?.splitArtists
            ?.map { it.lowercase(Locale.ROOT) }
            ?.filter { it != "unknown artist" }
            ?.toSet()
            .orEmpty()
        val seedGenres = seedTrack?.splitGenres
            ?.map { it.lowercase(Locale.ROOT) }
            ?.filter { it != "unknown genre" }
            ?.toSet()
            .orEmpty()
        val seedTags = seedTrack?.personalTags
            ?.split(',', ';', ' ')
            ?.map { it.trim().lowercase(Locale.ROOT) }
            ?.filter { it.length >= 2 }
            ?.toSet()
            .orEmpty()

        val scoredCandidates = tracks
            .filter { seedTrack == null || it.id != seedTrack.id || tracks.size == 1 }
            .map { track ->
                val reasons = mutableListOf<DjSuggestionReason>()
                var score = 10.0

                if (track.isFavorite) {
                    score += 18.0
                    reasons += DjSuggestionReason("Favorite track")
                }

                if (track.rating >= 4) {
                    score += track.rating * 3.2
                    reasons += DjSuggestionReason("${track.rating}-star rating")
                } else if (track.rating in 1..2) {
                    score -= 6.0
                }

                val trackArtists = track.splitArtists.map { it.lowercase(Locale.ROOT) }
                val trackGenres = track.splitGenres.map { it.lowercase(Locale.ROOT) }

                if (seedTrack != null) {
                    val sharedGenre = trackGenres.any { it in seedGenres }
                    if (sharedGenre) {
                        score += 16.0
                        reasons += DjSuggestionReason("Matches genre (${track.genre.ifBlank { seedTrack.genre }})")
                    }
                    val sharedArtist = trackArtists.any { it in seedArtists }
                    if (sharedArtist) {
                        score += 9.0
                        reasons += DjSuggestionReason("Related artist")
                    }
                    if (seedTrack.year > 0 && track.year > 0 && abs(track.year - seedTrack.year) <= 4) {
                        score += 7.0
                        reasons += DjSuggestionReason("Similar era (${track.year})")
                    }
                    val trackTags = track.personalTags.split(',', ';', ' ')
                        .map { it.trim().lowercase(Locale.ROOT) }
                        .filter { it.length >= 2 }
                    if (seedTags.isNotEmpty() && trackTags.any { it in seedTags }) {
                        score += 10.0
                        reasons += DjSuggestionReason("Matching personal tag")
                    }
                }

                // Listening history & recency cooldown
                val sincePlayedMs = if (track.lastPlayedMs > 0L) (nowMs - track.lastPlayedMs).coerceAtLeast(0L) else Long.MAX_VALUE
                when {
                    track.playCount == 0 -> {
                        score += 8.5
                        reasons += DjSuggestionReason("Unplayed discovery")
                    }
                    sincePlayedMs < TWO_HOURS_MS && tracks.size > 8 -> {
                        score -= 18.0
                    }
                    sincePlayedMs >= FOURTEEN_DAYS_MS -> {
                        score += 11.0 + (track.playCount.coerceAtMost(10) * 0.6)
                        reasons += DjSuggestionReason("Ready for rediscovery")
                    }
                    track.playCount >= 3 -> {
                        score += (track.playCount.coerceAtMost(15) * 0.9)
                        reasons += DjSuggestionReason("Played ${track.playCount} times")
                    }
                }

                // Deterministic variation offset so tapping Refresh rotates order cleanly
                if (variationSeed != 0) {
                    val jitter = (((track.id * 2654435761L) xor (variationSeed * 1103515245L)) and 0x7FFL).toDouble() / 2048.0
                    score += jitter * 12.0
                }

                if (reasons.isEmpty()) {
                    reasons += DjSuggestionReason("Balanced library pick")
                }

                DjRecommendation(
                    track = track,
                    score = score,
                    reasons = reasons.distinctBy { it.label }.take(2)
                )
            }
            .sortedWith(compareByDescending<DjRecommendation> { it.score }.thenBy { it.track.id })

        // Diversity-aware greedy selection: avoid consecutive same-artist or same-album runs when possible
        val remaining = scoredCandidates.toMutableList()
        val chosen = ArrayList<DjRecommendation>(targetLimit)
        val artistCounts = HashMap<String, Int>()
        val albumCounts = HashMap<Long, Int>()

        while (chosen.size < targetLimit && remaining.isNotEmpty()) {
            val prevArtist = chosen.lastOrNull()?.track?.artist?.lowercase(Locale.ROOT)
            val prevAlbumId = chosen.lastOrNull()?.track?.albumId
            val windowLimit = remaining.size.coerceAtMost(12)

            var bestIdx = 0
            var bestAdjusted = Double.NEGATIVE_INFINITY
            for (i in 0 until windowLimit) {
                val cand = remaining[i]
                val artistKey = cand.track.artist.lowercase(Locale.ROOT)
                var adjusted = cand.score
                if (prevArtist != null && artistKey == prevArtist && remaining.size > 1) {
                    adjusted -= 22.0
                }
                if (prevAlbumId != null && cand.track.albumId == prevAlbumId && remaining.size > 1) {
                    adjusted -= 14.0
                }
                adjusted -= (artistCounts[artistKey] ?: 0) * 6.5
                adjusted -= (albumCounts[cand.track.albumId] ?: 0) * 4.0

                if (adjusted > bestAdjusted) {
                    bestAdjusted = adjusted
                    bestIdx = i
                }
            }

            val picked = remaining.removeAt(bestIdx)
            val key = picked.track.artist.lowercase(Locale.ROOT)
            artistCounts[key] = (artistCounts[key] ?: 0) + 1
            albumCounts[picked.track.albumId] = (albumCounts[picked.track.albumId] ?: 0) + 1
            chosen.add(picked)
        }

        val subtitle = if (seedTrack != null) {
            "Inspired by \"${seedTrack.title}\" • Artist-spaced offline queue"
        } else {
            "Ranked from your favorites, ratings & listening history"
        }

        return DjSessionPlan(
            title = if (seedTrack != null) "DJ Mix from ${seedTrack.artist}" else "Meow AI DJ Mix",
            subtitle = subtitle,
            items = chosen,
            seedTrackId = seedTrack?.id,
            generatedAtMs = nowMs
        )
    }
}
