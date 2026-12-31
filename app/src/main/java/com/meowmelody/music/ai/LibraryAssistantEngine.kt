package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure offline metadata & duplicate library assistant.
 * Generates non-destructive cleanup proposals with clear Before/After summaries,
 * explainable duplicate groups, and artist/genre/era playlist suggestions.
 */
object LibraryAssistantEngine {

    private val trackNumberPrefixRegex = Regex("""^\d{1,3}[\s._-]+""")
    private val copySuffixRegex = Regex("""\s*(\(\d+\)|\[\d+]|copy|duplicate)$""", RegexOption.IGNORE_CASE)
    private val yearParenRegex = Regex("""\b(19\d{2}|20[0-3]\d)\b""")
    private val extensionRegex = Regex("""\.[a-z0-9]{2,5}$""", RegexOption.IGNORE_CASE)

    fun auditLibrary(tracks: List<Track>): LibraryAssistantReport {
        var missingArtist = 0
        var missingAlbum = 0
        var missingGenre = 0
        var missingYear = 0
        var complete = 0

        val proposals = mutableListOf<TagCleanupProposal>()

        for (track in tracks) {
            val needsArtist = isMissingArtist(track.artist)
            val needsAlbum = isMissingAlbum(track.album)
            val needsGenre = isMissingGenre(track.genre)
            val needsYear = track.year <= 0

            if (needsArtist) missingArtist++
            if (needsAlbum) missingAlbum++
            if (needsGenre) missingGenre++
            if (needsYear) missingYear++
            if (!needsArtist && !needsAlbum && !needsGenre && !needsYear) complete++

            buildProposal(track, needsArtist, needsAlbum, needsGenre, needsYear)?.let {
                proposals += it
            }
        }

        val total = tracks.size
        val totalSlots = (total * 4).coerceAtLeast(1)
        val presentSlots = totalSlots - (missingArtist + missingAlbum + missingGenre + missingYear)
        val healthPercent = if (total == 0) 100 else ((presentSlots * 100) / totalSlots).coerceIn(0, 100)

        val health = MetadataHealthSummary(
            totalTracks = total,
            missingArtistCount = missingArtist,
            missingAlbumCount = missingAlbum,
            missingGenreCount = missingGenre,
            missingYearCount = missingYear,
            completeTagCount = complete,
            healthPercent = healthPercent
        )

        val duplicateGroups = detectExplainableDuplicates(tracks)
        val playlistSuggestions = buildPlaylistSuggestions(tracks)

        return LibraryAssistantReport(
            health = health,
            proposals = proposals.take(80),
            duplicateGroups = duplicateGroups,
            playlistSuggestions = playlistSuggestions
        )
    }

    private fun buildProposal(
        track: Track,
        needsArtist: Boolean,
        needsAlbum: Boolean,
        needsGenre: Boolean,
        needsYear: Boolean
    ): TagCleanupProposal? {
        if (!needsArtist && !needsAlbum && !needsGenre && !needsYear) return null

        val baseFileName = track.fileName
            .replace(extensionRegex, "")
            .replace(trackNumberPrefixRegex, "")
            .trim()
        val folderName = track.folderPath.trimEnd('/').substringAfterLast('/').trim()

        var suggestedArtist: String? = null
        var suggestedAlbum: String? = null
        var suggestedGenre: String? = null
        var suggestedYear: Int? = null
        val rationaleParts = mutableListOf<String>()

        if (needsArtist && baseFileName.contains(" - ")) {
            val candidate = baseFileName.substringBefore(" - ").trim()
            if (candidate.length in 2..60 && !candidate.equals("Unknown Artist", ignoreCase = true)) {
                suggestedArtist = candidate
                rationaleParts += "Artist parsed from filename"
            }
        } else if (needsArtist && folderName.contains(" - ")) {
            val candidate = folderName.substringBefore(" - ").trim()
            if (candidate.length in 2..60) {
                suggestedArtist = candidate
                rationaleParts += "Artist parsed from folder"
            }
        }

        if (needsAlbum && folderName.isNotBlank() &&
            !isGenericMusicFolder(folderName)
        ) {
            val cleanedFolder = folderName
                .replace(Regex("""^\[\d{4}]\s*"""), "")
                .trim()
            if (cleanedFolder.length in 2..70) {
                suggestedAlbum = if (cleanedFolder.contains(" - ")) {
                    cleanedFolder.substringAfter(" - ").trim()
                } else {
                    cleanedFolder
                }
                rationaleParts += "Album inferred from folder name"
            }
        }

        if (needsYear) {
            val yearSource = "${track.folderPath} ${track.album} ${track.fileName}"
            yearParenRegex.find(yearSource)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
                suggestedYear = y
                rationaleParts += "Year $y found in folder/title"
            }
        }

        if (needsGenre) {
            inferGenreFromPathOrTags(track)?.let { g ->
                suggestedGenre = g
                rationaleParts += "Genre cue \"$g\" found in path/tags"
            }
        }

        if (suggestedArtist == null && suggestedAlbum == null && suggestedGenre == null && suggestedYear == null) {
            return null
        }

        val beforeParts = buildList {
            if (suggestedArtist != null) add("Artist: ${track.artist.ifBlank { "Missing" }}")
            if (suggestedAlbum != null) add("Album: ${track.album.ifBlank { "Missing" }}")
            if (suggestedGenre != null) add("Genre: ${track.genre.ifBlank { "Missing" }}")
            if (suggestedYear != null) add("Year: ${if (track.year > 0) track.year else "Missing"}")
        }
        val afterParts = buildList {
            if (suggestedArtist != null) add("Artist: $suggestedArtist")
            if (suggestedAlbum != null) add("Album: $suggestedAlbum")
            if (suggestedGenre != null) add("Genre: $suggestedGenre")
            if (suggestedYear != null) add("Year: $suggestedYear")
        }

        return TagCleanupProposal(
            trackId = track.id,
            originalTitle = track.title,
            beforeSummary = beforeParts.joinToString(" • "),
            afterSummary = afterParts.joinToString(" • "),
            suggestedArtist = suggestedArtist,
            suggestedAlbum = suggestedAlbum,
            suggestedGenre = suggestedGenre,
            suggestedYear = suggestedYear,
            rationale = rationaleParts.joinToString(" + ")
        )
    }

    fun detectExplainableDuplicates(tracks: List<Track>): List<DuplicateAuditGroup> {
        if (tracks.size < 2) return emptyList()
        val results = mutableListOf<DuplicateAuditGroup>()

        val bySignature = tracks.groupBy { track ->
            val normTitle = normalizeForDuplicate(track.title)
            val normArtist = normalizeForDuplicate(track.artist)
            val durationBucket = (track.durationMs / 2500L)
            "$normTitle|$normArtist|$durationBucket"
        }

        bySignature.forEach { (sig, list) ->
            if (list.size >= 2) {
                val sizes = list.map { it.sizeBytes }.filter { it > 0L }
                val sameSize = sizes.size >= 2 && (sizes.max() - sizes.min()) <= 4096L
                val confidence = if (sameSize) "High confidence" else "Metadata & duration match"
                val explanation = if (sameSize) {
                    "Same normalized title, artist, duration (~${list.first().durationMs / 1000}s) & nearly identical file size"
                } else {
                    "Same normalized title, artist & duration (~${list.first().durationMs / 1000}s); tap Deep Verify to hash audio bytes"
                }
                results += DuplicateAuditGroup(
                    groupId = sig,
                    matchKind = if (sameSize) "Exact size & tags" else "Tag & duration match",
                    confidenceLabel = confidence,
                    explanation = explanation,
                    tracks = list.sortedByDescending { it.sizeBytes },
                    hashedVerified = false
                )
            }
        }

        return results.sortedByDescending { it.tracks.size }
    }

    fun buildPlaylistSuggestions(tracks: List<Track>): List<PlaylistGroupingSuggestion> {
        if (tracks.size < 3) return emptyList()
        val suggestions = mutableListOf<PlaylistGroupingSuggestion>()

        // Top genre clusters (excluding unknown)
        tracks.flatMap { t -> t.splitGenres.map { g -> g to t } }
            .filter { (genre, _) -> !isMissingGenre(genre) }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinctBy { it.id } }
            .filterValues { it.size >= 4 }
            .entries
            .sortedByDescending { it.value.size }
            .take(3)
            .forEach { (genre, list) ->
                suggestions += PlaylistGroupingSuggestion(
                    title = "$genre Collection",
                    rationale = "${list.size} local tracks tagged with $genre",
                    tracks = list.take(30)
                )
            }

        // Top artist clusters
        tracks.filter { !isMissingArtist(it.artist) }
            .groupBy { it.splitArtists.first() }
            .filterValues { it.size >= 4 }
            .entries
            .sortedByDescending { it.value.size }
            .take(2)
            .forEach { (artist, list) ->
                suggestions += PlaylistGroupingSuggestion(
                    title = "$artist Spotlight",
                    rationale = "${list.size} tracks by $artist",
                    tracks = list.take(30)
                )
            }

        // Decade cluster
        tracks.filter { it.year in 1960..2029 }
            .groupBy { (it.year / 10) * 10 }
            .filterValues { it.size >= 4 }
            .entries
            .sortedByDescending { it.value.size }
            .take(2)
            .forEach { (decade, list) ->
                suggestions += PlaylistGroupingSuggestion(
                    title = "${decade}s Throwback",
                    rationale = "${list.size} tracks released in the ${decade}s",
                    tracks = list.take(30)
                )
            }

        return suggestions.distinctBy { it.title }
    }

    /**
     * Reads up to [maxBytes] from an [InputStream] and returns an uppercase hex SHA-256 prefix
     * for optional fast duplicate verification without reading entire multi-MB lossless files.
     */
    fun computePartialSha256Hex(stream: InputStream, maxBytes: Int = 131_072): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var remaining = maxBytes
        while (remaining > 0) {
            val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
            if (read <= 0) break
            digest.update(buffer, 0, read)
            remaining -= read
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun normalizeForDuplicate(value: String): String {
        return value
            .lowercase(Locale.ROOT)
            .replace(copySuffixRegex, "")
            .replace(Regex("""[^a-z0-9\p{L}]"""), "")
            .trim()
    }

    private fun isMissingArtist(artist: String): Boolean {
        val norm = artist.trim().lowercase(Locale.ROOT)
        return norm.isEmpty() || norm == "unknown artist" || norm == "<unknown>" || norm == "unknown"
    }

    private fun isMissingAlbum(album: String): Boolean {
        val norm = album.trim().lowercase(Locale.ROOT)
        return norm.isEmpty() || norm == "unknown album" || norm == "<unknown>" || norm == "unknown"
    }

    private fun isMissingGenre(genre: String): Boolean {
        val norm = genre.trim().lowercase(Locale.ROOT)
        return norm.isEmpty() || norm == "unknown genre" || norm == "unknown" || norm == "other"
    }

    private fun isGenericMusicFolder(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower in setOf("music", "audio", "downloads", "download", "songs", "media", "sdcard", "0")
    }

    private fun inferGenreFromPathOrTags(track: Track): String? {
        val hay = "${track.folderPath} ${track.personalTags} ${track.album}".lowercase(Locale.ROOT)
        val map = listOf(
            "lofi" to "Lo-Fi",
            "lo-fi" to "Lo-Fi",
            "soundtrack" to "Soundtrack",
            "ost" to "Soundtrack",
            "anime" to "Anime",
            "jazz" to "Jazz",
            "classical" to "Classical",
            "electronic" to "Electronic",
            "synthwave" to "Synthwave",
            "rock" to "Rock",
            "metal" to "Metal",
            "hip hop" to "Hip-Hop",
            "pop" to "Pop",
            "ambient" to "Ambient",
            "acoustic" to "Acoustic",
            "indie" to "Indie"
        )
        return map.firstOrNull { (token, _) -> hay.contains(token) }?.second
    }
}
