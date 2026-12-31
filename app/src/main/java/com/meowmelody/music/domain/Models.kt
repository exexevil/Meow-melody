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
    val volumeName: String = "external_primary",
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
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val sourceLabel: String = "Library"
)

enum class VisualizerStatus(val displayLabel: String) {
    IDLE("Idle"),
    WAITING_FOR_AUDIO("Waiting for audio"),
    ACTIVE("Live PCM"),
    OFFLOADED("Audio Offload Active"),
    PAUSED("Paused"),
    ERROR("Unavailable")
}

data class VisualizerFrame(
    val magnitudes: FloatArray = FloatArray(DEFAULT_BAND_COUNT),
    val peaks: FloatArray = FloatArray(DEFAULT_BAND_COUNT),
    val waveform: FloatArray = FloatArray(DEFAULT_WAVEFORM_COUNT),
    val rms: Float = 0f,
    val status: VisualizerStatus = VisualizerStatus.IDLE,
    val errorDetail: String? = null,
    val frameTimestampMs: Long = 0L,
    val bandCount: Int = magnitudes.size
) {
    companion object {
        const val DEFAULT_BAND_COUNT = 32
        const val DEFAULT_WAVEFORM_COUNT = 64
        val EMPTY = VisualizerFrame()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VisualizerFrame) return false
        return frameTimestampMs == other.frameTimestampMs &&
            bandCount == other.bandCount &&
            status == other.status &&
            rms == other.rms &&
            magnitudes.contentEquals(other.magnitudes) &&
            peaks.contentEquals(other.peaks) &&
            waveform.contentEquals(other.waveform)
    }

    override fun hashCode(): Int {
        var result = magnitudes.contentHashCode()
        result = 31 * result + peaks.contentHashCode()
        result = 31 * result + waveform.contentHashCode()
        result = 31 * result + rms.hashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + frameTimestampMs.hashCode()
        result = 31 * result + bandCount
        return result
    }
}

/**
 * Low-frequency playback state: changes only on track/play/pause/queue/mode transitions.
 * Kept strictly separated from [PlaybackProgressState] so 250ms position ticks never
 * recompose library screens or root scaffolds.
 */
data class PlaybackMetadataState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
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
    val visualizerStatus: VisualizerStatus = VisualizerStatus.IDLE,
    val errorMessage: String? = null
) {
    companion object {
        const val DEFAULT_QUEUE_ID = "default_queue"
    }
}

/**
 * High-frequency playback progress state emitted only while playing and observed.
 */
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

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

@Serializable
data class SyncVolumeState(
    val volumeName: String,
    val mediaStoreVersion: String = "",
    val lastGeneration: Long = 0L,
    val lastSyncEpochMs: Long = 0L
)

data class LibraryScanState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val statusMessage: String = "",
    val lastSyncWasIncremental: Boolean = false
)
