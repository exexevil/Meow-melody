package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import java.util.Locale

/**
 * Pure offline natural-language local search parser & evaluator.
 * Translates human phrases like "favorites under 3 min", "2010s rock",
 * "unplayed tracks", or "chill songs not played recently" into structured
 * filters over MediaStore & Room metadata with zero internet access.
 */
object SmartLocalSearchParser {

    private const val THIRTY_DAYS_SEC = 30L * 24L * 60L * 60L
    private const val FOURTEEN_DAYS_MS = 14L * 24L * 60L * 60L * 1000L

    private val underDurationRegex = Regex("""(?:under|less than|shorter than|below|<)\s*(\d+(?:\.\d+)?)\s*(?::(\d{2}))?\s*(m|min|mins|minutes|s|sec|secs|seconds)?""", RegexOption.IGNORE_CASE)
    private val overDurationRegex = Regex("""(?:over|more than|longer than|above|>)\s*(\d+(?:\.\d+)?)\s*(?::(\d{2}))?\s*(m|min|mins|minutes|s|sec|secs|seconds)?""", RegexOption.IGNORE_CASE)
    private val fullDecadeRegex = Regex("""\b(19\d0|20\d0)s\b""", RegexOption.IGNORE_CASE)
    private val shortDecadeRegex = Regex("""\b(60|70|80|90|00|10|20)s\b""", RegexOption.IGNORE_CASE)
    private val explicitYearRegex = Regex("""\b(?:from|in|year)?\s*(19\d{2}|20[0-3]\d)\b""", RegexOption.IGNORE_CASE)

    private val stopWords = setOf(
        "song", "songs", "track", "tracks", "music", "audio", "file", "files",
        "by", "from", "with", "in", "of", "the", "a", "an", "and", "or",
        "me", "find", "show", "play", "give", "that", "are", "is", "to", "for"
    )

    fun parse(query: String): ParsedSearchQuery {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ParsedSearchQuery(rawQuery = "")

        var working = trimmed.lowercase(Locale.ROOT)
        val chips = mutableListOf<SearchFilterChip>()

        var minDurationMs: Long? = null
        var maxDurationMs: Long? = null
        var yearRange: IntRange? = null
        var requireFavorite = false
        var requireUnplayed = false
        var requireRecentlyAdded = false
        var requireNotPlayedRecently = false
        var sortByMostPlayed = false
        var sortByRating = false
        var moodHint: MoodCategory? = null

        underDurationRegex.find(working)?.let { m ->
            parseDurationMatchMs(m)?.let { ms ->
                maxDurationMs = ms
                chips += SearchFilterChip("< ${formatShortDuration(ms)}", "duration")
                working = working.replaceRange(m.range, " ")
            }
        }
        overDurationRegex.find(working)?.let { m ->
            parseDurationMatchMs(m)?.let { ms ->
                minDurationMs = ms
                chips += SearchFilterChip("> ${formatShortDuration(ms)}", "duration")
                working = working.replaceRange(m.range, " ")
            }
        }

        if (maxDurationMs == null && (working.contains("short songs") || working.contains("short tracks"))) {
            maxDurationMs = 150_000L
            chips += SearchFilterChip("Short (< 2m 30s)", "duration")
            working = working.replace("short songs", " ").replace("short tracks", " ")
        }
        if (minDurationMs == null && (working.contains("long songs") || working.contains("long tracks"))) {
            minDurationMs = 300_000L
            chips += SearchFilterChip("Long (> 5m)", "duration")
            working = working.replace("long songs", " ").replace("long tracks", " ")
        }

        // Decade / year
        fullDecadeRegex.find(working)?.let { m ->
            val start = m.groupValues[1].toIntOrNull()
            if (start != null) {
                yearRange = start..(start + 9)
                chips += SearchFilterChip("${start}s", "year")
                working = working.replaceRange(m.range, " ")
            }
        }
        if (yearRange == null) {
            shortDecadeRegex.find(working)?.let { m ->
                val twoDigit = m.groupValues[1].toIntOrNull()
                if (twoDigit != null) {
                    val start = if (twoDigit >= 50) 1900 + twoDigit else 2000 + twoDigit
                    yearRange = start..(start + 9)
                    chips += SearchFilterChip("${start}s", "year")
                    working = working.replaceRange(m.range, " ")
                }
            }
        }
        if (yearRange == null) {
            explicitYearRegex.find(working)?.let { m ->
                val year = m.groupValues[1].toIntOrNull()
                if (year != null) {
                    yearRange = year..year
                    chips += SearchFilterChip("Year $year", "year")
                    working = working.replaceRange(m.range, " ")
                }
            }
        }

        // Listening & status intents
        val notPlayedRecentlyPhrases = listOf("not played recently", "haven't played", "havent played", "forgotten", "rediscover")
        for (phrase in notPlayedRecentlyPhrases) {
            if (working.contains(phrase)) {
                requireNotPlayedRecently = true
                chips += SearchFilterChip("Not played recently", "history")
                working = working.replace(phrase, " ")
            }
        }

        val recentlyAddedPhrases = listOf("recently added", "newly added", "newest")
        for (phrase in recentlyAddedPhrases) {
            if (working.contains(phrase)) {
                requireRecentlyAdded = true
                chips += SearchFilterChip("Recently added", "recency")
                working = working.replace(phrase, " ")
            }
        }

        val mostPlayedPhrases = listOf("most played", "top played", "heavy rotation")
        for (phrase in mostPlayedPhrases) {
            if (working.contains(phrase)) {
                sortByMostPlayed = true
                chips += SearchFilterChip("Most played", "history")
                working = working.replace(phrase, " ")
            }
        }

        val highRatedPhrases = listOf("high rated", "highest rated", "top rated", "5 star", "5 stars")
        for (phrase in highRatedPhrases) {
            if (working.contains(phrase)) {
                sortByRating = true
                chips += SearchFilterChip("Top rated", "rating")
                working = working.replace(phrase, " ")
            }
        }

        val unplayedPhrases = listOf("never played", "unplayed")
        for (phrase in unplayedPhrases) {
            if (working.contains(phrase)) {
                requireUnplayed = true
                chips += SearchFilterChip("Unplayed", "history")
                working = working.replace(phrase, " ")
            }
        }

        val favoritePhrases = listOf("favorites", "favorite", "favourites", "favourite", "liked")
        for (phrase in favoritePhrases) {
            if (Regex("""\b${Regex.escape(phrase)}\b""").containsMatchIn(working)) {
                requireFavorite = true
                chips += SearchFilterChip("Favorites", "favorite")
                working = working.replace(Regex("""\b${Regex.escape(phrase)}\b"""), " ")
            }
        }

        // Mood intents (when explicitly phrased with intent or mood tag)
        val moodMappings = listOf(
            "chill" to MoodCategory.CHILL,
            "focus" to MoodCategory.FOCUS,
            "study" to MoodCategory.FOCUS,
            "energetic" to MoodCategory.ENERGETIC,
            "workout" to MoodCategory.ENERGETIC,
            "nostalgic" to MoodCategory.NOSTALGIC,
            "happy" to MoodCategory.HAPPY,
            "upbeat" to MoodCategory.HAPPY,
            "melancholic" to MoodCategory.MELANCHOLIC,
            "sad" to MoodCategory.MELANCHOLIC,
            "relaxed" to MoodCategory.RELAXED,
            "relaxing" to MoodCategory.RELAXED
        )
        for ((token, category) in moodMappings) {
            val regex = Regex("""\b${Regex.escape(token)}\b""")
            if (regex.containsMatchIn(working)) {
                moodHint = category
                chips += SearchFilterChip("Mood: ${category.displayName}", "mood")
                working = working.replace(regex, " ")
                break
            }
        }

        val keywords = working
            .split(Regex("""[\s,;]+"""))
            .map { it.trim() }
            .filter { token -> token.length >= 2 && token !in stopWords }
            .distinct()

        return ParsedSearchQuery(
            rawQuery = trimmed,
            minDurationMs = minDurationMs,
            maxDurationMs = maxDurationMs,
            yearRange = yearRange,
            requireFavorite = requireFavorite,
            requireUnplayed = requireUnplayed,
            requireRecentlyAdded = requireRecentlyAdded,
            requireNotPlayedRecently = requireNotPlayedRecently,
            sortByMostPlayed = sortByMostPlayed,
            sortByRating = sortByRating,
            moodHint = moodHint,
            keywords = keywords,
            chips = chips.distinctBy { it.label }
        )
    }

    fun evaluate(
        query: String,
        tracks: List<Track>,
        nowMs: Long = System.currentTimeMillis()
    ): SmartSearchEvaluation {
        val parsed = parse(query)
        if (parsed.rawQuery.isBlank()) {
            return SmartSearchEvaluation(parsed = parsed, matchedTracks = emptyList(), usedSmartFilters = false)
        }

        val nowSec = nowMs / 1000L
        val recentAddedCutoffSec = (nowSec - THIRTY_DAYS_SEC).coerceAtLeast(0L)
        val notPlayedCutoffMs = (nowMs - FOURTEEN_DAYS_MS).coerceAtLeast(0L)

        val moodMatches = parsed.moodHint?.let { mood ->
            MoodMixGenerator.generateMix(mood, tracks, nowMs = nowMs, limit = tracks.size)
                .items
                .associate { it.track.id to it.matchScore }
        }

        val filtered = tracks.filter { track ->
            if (parsed.minDurationMs != null && track.durationMs < parsed.minDurationMs) return@filter false
            if (parsed.maxDurationMs != null && track.durationMs > parsed.maxDurationMs) return@filter false
            if (parsed.yearRange != null && (track.year <= 0 || track.year !in parsed.yearRange)) return@filter false
            if (parsed.requireFavorite && !track.isFavorite) return@filter false
            if (parsed.requireUnplayed && track.playCount > 0) return@filter false
            if (parsed.requireRecentlyAdded && track.dateAddedSec < recentAddedCutoffSec) return@filter false
            if (parsed.requireNotPlayedRecently && track.lastPlayedMs > notPlayedCutoffMs) return@filter false

            if (moodMatches != null && track.id !in moodMatches) {
                return@filter false
            }

            if (parsed.keywords.isNotEmpty()) {
                val haystack = buildString(96) {
                    append(track.title.lowercase(Locale.ROOT)).append('\n')
                    append(track.artist.lowercase(Locale.ROOT)).append('\n')
                    append(track.album.lowercase(Locale.ROOT)).append('\n')
                    append(track.genre.lowercase(Locale.ROOT)).append('\n')
                    append(track.personalTags.lowercase(Locale.ROOT)).append('\n')
                    append(track.notes.lowercase(Locale.ROOT)).append('\n')
                    append(track.folderPath.lowercase(Locale.ROOT))
                }
                if (!parsed.keywords.all { haystack.contains(it) }) return@filter false
            }
            true
        }

        val ordered = when {
            parsed.sortByMostPlayed -> filtered.sortedByDescending { it.playCount }
            parsed.sortByRating -> filtered.sortedWith(compareByDescending<Track> { it.rating }.thenByDescending { it.playCount })
            moodMatches != null -> filtered.sortedByDescending { moodMatches[it.id] ?: 0.0 }
            parsed.requireRecentlyAdded -> filtered.sortedByDescending { it.dateAddedSec }
            else -> filtered
        }

        return SmartSearchEvaluation(
            parsed = parsed,
            matchedTracks = ordered,
            usedSmartFilters = parsed.hasStructuredFilters
        )
    }

    private fun parseDurationMatchMs(match: MatchResult): Long? {
        val major = match.groupValues[1].toDoubleOrNull() ?: return null
        val colonSec = match.groupValues[2].toLongOrNull()
        val unit = match.groupValues[3].lowercase(Locale.ROOT)
        return when {
            colonSec != null -> ((major.toLong() * 60L) + colonSec) * 1000L
            unit.startsWith("s") -> (major * 1000.0).toLong()
            else -> (major * 60_000.0).toLong()
        }
    }

    private fun formatShortDuration(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(1L)
        return if (sec >= 60L && sec % 60L == 0L) {
            "${sec / 60L}m"
        } else if (sec >= 60L) {
            "${sec / 60L}m ${sec % 60L}s"
        } else {
            "${sec}s"
        }
    }
}
