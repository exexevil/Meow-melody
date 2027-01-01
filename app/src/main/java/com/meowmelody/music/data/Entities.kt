package com.meowmelody.music.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.meowmelody.music.domain.Track

@Entity(
    tableName = "tracks",
    indices = [
        Index("albumId"),
        Index("dateAddedSec"),
        Index("folderPath"),
        Index("artist"),
        Index("volumeName")
    ]
)
data class TrackEntity(
    @PrimaryKey val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String,
    val genre: String,
    val composer: String,
    val trackNumber: Int,
    val discNumber: Int,
    val year: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val folderPath: String,
    val fileName: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val artworkUri: String?,
    val volumeName: String = "external_primary"
)

@Entity(tableName = "track_metadata_override")
data class TrackUserMetaEntity(
    @PrimaryKey val trackId: Long,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L,
    val personalTags: String = "",
    val notes: String = "",
    val customTitle: String? = null,
    val customArtist: String? = null,
    val customAlbum: String? = null,
    val customGenre: String? = null,
    val customYear: Int? = null,
    val musicBrainzRecordingId: String? = null,
    val musicBrainzReleaseId: String? = null,
    val remoteArtworkUrl: String? = null
)

@Entity(tableName = "playlists", indices = [Index(value = ["cloudId"], unique = true)])
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val cloudId: String = java.util.UUID.randomUUID().toString()
)

@Entity(
    tableName = "playlist_entries",
    primaryKeys = ["playlistId", "position"],
    indices = [Index("trackId")]
)
data class PlaylistEntryEntity(
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

@Entity(tableName = "saved_queues")
data class SavedQueueEntity(
    @PrimaryKey val id: String,
    val name: String,
    val trackIdsJson: String,
    val originalTrackIdsJson: String,
    val currentIndex: Int,
    val currentPositionMs: Long,
    val isShuffled: Boolean,
    val repeatMode: String = "OFF",
    val sourceLabel: String
)

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey val trackId: Long,
    val rawText: String,
    val offsetMs: Long = 0L,
    val sourceLabel: String = "Local",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    indices = [Index("trackId")]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: Long,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long
)

@Entity(tableName = "excluded_folders")
data class ExcludedFolderEntity(
    @PrimaryKey val path: String
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestampMs: Long
)

@Entity(
    tableName = "play_history",
    indices = [Index("playedAtMs"), Index("trackId")]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: Long,
    val playedAtMs: Long
)

fun TrackEntity.toDomain(meta: TrackUserMetaEntity?): Track {
    return Track(
        id = id,
        contentUri = contentUri,
        title = meta?.customTitle?.takeIf { it.isNotBlank() } ?: title,
        artist = meta?.customArtist?.takeIf { it.isNotBlank() } ?: artist,
        album = meta?.customAlbum?.takeIf { it.isNotBlank() } ?: album,
        albumId = albumId,
        albumArtist = albumArtist,
        genre = meta?.customGenre?.takeIf { it.isNotBlank() } ?: genre,
        composer = composer,
        trackNumber = trackNumber,
        discNumber = discNumber,
        year = meta?.customYear ?: year,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        mimeType = mimeType,
        folderPath = folderPath,
        fileName = fileName,
        dateAddedSec = dateAddedSec,
        dateModifiedSec = dateModifiedSec,
        artworkUri = artworkUri ?: meta?.remoteArtworkUrl,
        volumeName = volumeName,
        isFavorite = meta?.isFavorite ?: false,
        isHidden = meta?.isHidden ?: false,
        rating = meta?.rating ?: 0,
        playCount = meta?.playCount ?: 0,
        lastPlayedMs = meta?.lastPlayedMs ?: 0L,
        personalTags = meta?.personalTags ?: "",
        notes = meta?.notes ?: ""
    )
}
