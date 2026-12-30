package com.meowmelody.music.domain

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val folderPath: String = "",
    val fileName: String = "",
    val dateAddedSec: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val artworkUri: String? = null,
    val replayGainDb: Float? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L,
    val personalTags: String = "",
    val notes: String = ""
) {
    val splitArtists: List<String>
        get() = artist.split(",", ";", "/", "&", " feat. ", " ft. ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("Unknown Artist") }

    val splitGenres: List<String>
        get() = genre.split(",", ";", "/")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("Unknown Genre") }
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkUri: String?,
    val tracks: List<Track>
)

data class Artist(
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkUri: String?,
    val albums: List<Album>,
    val tracks: List<Track>
)

data class GenreGroup(
    val name: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkUri: String?,
    val tracks: List<Track>
)

data class FolderNode(
    val path: String,
    val name: String,
    val parentPath: String?,
    val trackCount: Int,
    val totalDurationMs: Long,
    val artworkUri: String?,
    val tracks: List<Track>,
    val childFolders: List<String> = emptyList()
)

@Serializable
data class Playlist(
    val id: Long,
    val name: String,
    val description: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val trackIds: List<Long> = emptyList(),
    val isSmart: Boolean = false,
    val smartRule: SmartPlaylistRule? = null
)

@Serializable
enum class SmartPlaylistRule {
    RECENTLY_ADDED,
    RECENTLY_PLAYED,
    MOST_PLAYED,
    FAVORITES,
    NEVER_PLAYED,
    RECENTLY_MODIFIED
}

@Serializable
enum class SortField {
    TITLE,
    ARTIST,
    ALBUM,
    DURATION,
    YEAR,
    DATE_ADDED,
    DATE_MODIFIED,
    PLAY_COUNT,
    TRACK_NUMBER,
    FILE_SIZE
}

@Serializable
data class SortOrder(
    val field: SortField = SortField.TITLE,
    val ascending: Boolean = true
)

@Serializable
enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

@Serializable
data class NamedQueue(
    val id: String,
    val name: String,
    val trackIds: List<Long>,
    val originalTrackIds: List<Long> = trackIds,
    val currentIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val isShuffled: Boolean = false,
    val sourceLabel: String = "Library"
)

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isShuffled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val preservePitch: Boolean = true,
    val activeQueueId: String = DEFAULT_QUEUE_ID,
    val queue: List<Track> = emptyList(),
    val currentQueueIndex: Int = 0,
    val audioSessionId: Int = 0,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerTracksRemaining: Int = 0,
    val errorMessage: String? = null
) {
    companion object {
        const val DEFAULT_QUEUE_ID = "default_queue"
    }
}

@Serializable
enum class SleepTimerMode {
    OFF,
    DURATION,
    END_OF_TRACK,
    TRACK_COUNT
}

@Serializable
data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long? = null
)

@Serializable
data class LyricLine(
    val text: String,
    val timestampMs: Long? = null,
    val words: List<LyricWord> = emptyList()
)

@Serializable
data class TrackLyrics(
    val trackId: Long,
    val rawText: String,
    val isSynced: Boolean,
    val hasWordTimestamps: Boolean,
    val lines: List<LyricLine>,
    val offsetMs: Long = 0L,
    val sourceLabel: String = "Local"
)

@Serializable
data class TrackBookmark(
    val id: Long = 0L,
    val trackId: Long,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long
)

data class DuplicateGroup(
    val signature: String,
    val tracks: List<Track>
)

data class SearchResults(
    val query: String = "",
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val genres: List<GenreGroup> = emptyList(),
    val folders: List<FolderNode> = emptyList(),
    val playlists: List<Playlist> = emptyList()
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() &&
            genres.isEmpty() && folders.isEmpty() && playlists.isEmpty()
}

data class LibraryScanState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val statusMessage: String = ""
)
