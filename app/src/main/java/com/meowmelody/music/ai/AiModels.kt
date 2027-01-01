package com.meowmelody.music.ai

import com.meowmelody.music.domain.Track

data class DjSuggestionReason(
    val label: String
)

data class DjRecommendation(
    val track: Track,
    val score: Double,
    val reasons: List<DjSuggestionReason>
)

data class DjSessionPlan(
    val title: String,
    val subtitle: String,
    val items: List<DjRecommendation>,
    val seedTrackId: Long? = null,
    val generatedAtMs: Long = 0L
)

enum class MoodCategory(
    val displayName: String,
    val tagline: String,
    val filterSummary: String
) {
    CHILL(
        displayName = "Chill",
        tagline = "Laid-back ambient, acoustic, lo-fi & gentle tags",
        filterSummary = "Matched from genres, personal tags, notes & calm track cues"
    ),
    FOCUS(
        displayName = "Focus",
        tagline = "Instrumental, steady study & work-friendly tracks",
        filterSummary = "Matched from instrumental/OST/ambient tags & longer steady tracks"
    ),
    ENERGETIC(
        displayName = "Energetic",
        tagline = "Upbeat electronic, rock, anime openings & dance tags",
        filterSummary = "Matched from high-tempo genres, personal tags & favorites"
    ),
    NOSTALGIC(
        displayName = "Nostalgic",
        tagline = "Older release years & songs waiting for rediscovery",
        filterSummary = "Matched from earlier track years & long gaps since last play"
    ),
    HAPPY(
        displayName = "Happy",
        tagline = "Bright pop, favorites & high-rated upbeat picks",
        filterSummary = "Matched from user ratings, favorites & bright genre tags"
    ),
    MELANCHOLIC(
        displayName = "Melancholic",
        tagline = "Emotional ballads, acoustic & late-night mood cues",
        filterSummary = "Matched from ballad/sad/acoustic tags, notes & titles"
    ),
    RELAXED(
        displayName = "Relaxed",
        tagline = "Soft listening, jazz, acoustic & unwinding tracks",
        filterSummary = "Matched from soft/jazz/chill/sleep tags & familiar plays"
    )
}

data class MoodMixItem(
    val track: Track,
    val matchScore: Double,
    val factualReasons: List<String>
)

data class MoodMixResult(
    val mood: MoodCategory,
    val items: List<MoodMixItem>,
    val strategyNote: String
)

data class SearchFilterChip(
    val label: String,
    val kind: String
)

data class ParsedSearchQuery(
    val rawQuery: String,
    val minDurationMs: Long? = null,
    val maxDurationMs: Long? = null,
    val yearRange: IntRange? = null,
    val requireFavorite: Boolean = false,
    val requireUnplayed: Boolean = false,
    val requireRecentlyAdded: Boolean = false,
    val requireNotPlayedRecently: Boolean = false,
    val sortByMostPlayed: Boolean = false,
    val sortByRating: Boolean = false,
    val moodHint: MoodCategory? = null,
    val keywords: List<String> = emptyList(),
    val chips: List<SearchFilterChip> = emptyList()
) {
    val hasStructuredFilters: Boolean
        get() = minDurationMs != null ||
            maxDurationMs != null ||
            yearRange != null ||
            requireFavorite ||
            requireUnplayed ||
            requireRecentlyAdded ||
            requireNotPlayedRecently ||
            sortByMostPlayed ||
            sortByRating ||
            moodHint != null
}

data class SmartSearchEvaluation(
    val parsed: ParsedSearchQuery,
    val matchedTracks: List<Track>,
    val usedSmartFilters: Boolean
)

data class TagCleanupProposal(
    val trackId: Long,
    val originalTitle: String,
    val beforeSummary: String,
    val afterSummary: String,
    val suggestedArtist: String? = null,
    val suggestedAlbum: String? = null,
    val suggestedGenre: String? = null,
    val suggestedYear: Int? = null,
    val rationale: String
)

data class DuplicateAuditGroup(
    val groupId: String,
    val matchKind: String,
    val confidenceLabel: String,
    val explanation: String,
    val tracks: List<Track>,
    val hashedVerified: Boolean = false
)

data class PlaylistGroupingSuggestion(
    val title: String,
    val rationale: String,
    val tracks: List<Track>
)

data class MetadataHealthSummary(
    val totalTracks: Int,
    val missingArtistCount: Int,
    val missingAlbumCount: Int,
    val missingGenreCount: Int,
    val missingYearCount: Int,
    val completeTagCount: Int,
    val healthPercent: Int
)

data class LibraryAssistantReport(
    val health: MetadataHealthSummary,
    val proposals: List<TagCleanupProposal>,
    val duplicateGroups: List<DuplicateAuditGroup>,
    val playlistSuggestions: List<PlaylistGroupingSuggestion>
)

data class TrackOverrideSnapshotEntry(
    val trackId: Long,
    val hadRow: Boolean,
    val isFavorite: Boolean,
    val isHidden: Boolean,
    val rating: Int,
    val playCount: Int,
    val lastPlayedMs: Long,
    val personalTags: String,
    val notes: String,
    val customTitle: String?,
    val customArtist: String?,
    val customAlbum: String?,
    val customGenre: String?,
    val customYear: Int?,
    val musicBrainzRecordingId: String?,
    val musicBrainzReleaseId: String?,
    val remoteArtworkUrl: String?
)

data class LibraryAssistantUndoSnapshot(
    val appliedCount: Int,
    val createdAtMs: Long,
    val description: String,
    val entries: List<TrackOverrideSnapshotEntry>
)

data class GenAiCapabilityStatus(
    val tierLabel: String,
    val isTier2Capable: Boolean,
    val apiLevel: Int,
    val totalRamGb: Double,
    val summary: String,
    val details: String
)
