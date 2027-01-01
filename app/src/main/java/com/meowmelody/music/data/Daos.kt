package com.meowmelody.music.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracks(): List<TrackEntity>

    @Query("SELECT id FROM tracks")
    suspend fun getAllTrackIds(): List<Long>

    @Query("SELECT id, dateModifiedSec FROM tracks")
    suspend fun getAllTrackTimestamps(): List<TrackTimestampRow>

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: Long): TrackEntity?

    @Query("""
        SELECT tracks.* FROM tracks
        LEFT JOIN track_metadata_override AS meta ON meta.trackId = tracks.id
        WHERE COALESCE(meta.isHidden, 0) = 0
        ORDER BY tracks.title COLLATE NOCASE ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getVisibleTracksPage(limit: Int, offset: Int): List<TrackEntity>

    /**
     * Room PagingSource for Songs. The user metadata join keeps hidden tracks filtered
     * and custom title/artist/album/year values aligned with the full library sort behavior.
     */
    @Query("""
        SELECT tracks.* FROM tracks
        LEFT JOIN track_metadata_override AS meta ON meta.trackId = tracks.id
        WHERE COALESCE(meta.isHidden, 0) = 0
        ORDER BY
            CASE WHEN :sortField = 'TITLE' AND :ascending = 1
                THEN COALESCE(NULLIF(TRIM(meta.customTitle), ''), tracks.title) END COLLATE NOCASE ASC,
            CASE WHEN :sortField = 'TITLE' AND :ascending = 0
                THEN COALESCE(NULLIF(TRIM(meta.customTitle), ''), tracks.title) END COLLATE NOCASE DESC,
            CASE WHEN :sortField = 'ARTIST' AND :ascending = 1
                THEN COALESCE(NULLIF(TRIM(meta.customArtist), ''), tracks.artist) END COLLATE NOCASE ASC,
            CASE WHEN :sortField = 'ARTIST' AND :ascending = 0
                THEN COALESCE(NULLIF(TRIM(meta.customArtist), ''), tracks.artist) END COLLATE NOCASE DESC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 1
                THEN COALESCE(NULLIF(TRIM(meta.customAlbum), ''), tracks.album) END COLLATE NOCASE ASC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 0
                THEN COALESCE(NULLIF(TRIM(meta.customAlbum), ''), tracks.album) END COLLATE NOCASE DESC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 1 THEN tracks.discNumber END ASC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 0 THEN tracks.discNumber END DESC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 1 THEN tracks.trackNumber END ASC,
            CASE WHEN :sortField = 'ALBUM' AND :ascending = 0 THEN tracks.trackNumber END DESC,
            CASE WHEN :sortField = 'DURATION' AND :ascending = 1 THEN tracks.durationMs END ASC,
            CASE WHEN :sortField = 'DURATION' AND :ascending = 0 THEN tracks.durationMs END DESC,
            CASE WHEN :sortField = 'YEAR' AND :ascending = 1 THEN COALESCE(meta.customYear, tracks.year) END ASC,
            CASE WHEN :sortField = 'YEAR' AND :ascending = 0 THEN COALESCE(meta.customYear, tracks.year) END DESC,
            CASE WHEN :sortField = 'DATE_ADDED' AND :ascending = 1 THEN tracks.dateAddedSec END ASC,
            CASE WHEN :sortField = 'DATE_ADDED' AND :ascending = 0 THEN tracks.dateAddedSec END DESC,
            CASE WHEN :sortField = 'DATE_MODIFIED' AND :ascending = 1 THEN tracks.dateModifiedSec END ASC,
            CASE WHEN :sortField = 'DATE_MODIFIED' AND :ascending = 0 THEN tracks.dateModifiedSec END DESC,
            CASE WHEN :sortField = 'PLAY_COUNT' AND :ascending = 1 THEN COALESCE(meta.playCount, 0) END ASC,
            CASE WHEN :sortField = 'PLAY_COUNT' AND :ascending = 0 THEN COALESCE(meta.playCount, 0) END DESC,
            CASE WHEN :sortField = 'TRACK_NUMBER' AND :ascending = 1 THEN tracks.discNumber END ASC,
            CASE WHEN :sortField = 'TRACK_NUMBER' AND :ascending = 0 THEN tracks.discNumber END DESC,
            CASE WHEN :sortField = 'TRACK_NUMBER' AND :ascending = 1 THEN tracks.trackNumber END ASC,
            CASE WHEN :sortField = 'TRACK_NUMBER' AND :ascending = 0 THEN tracks.trackNumber END DESC,
            CASE WHEN :sortField = 'FILE_SIZE' AND :ascending = 1 THEN tracks.sizeBytes END ASC,
            CASE WHEN :sortField = 'FILE_SIZE' AND :ascending = 0 THEN tracks.sizeBytes END DESC,
            tracks.id ASC
    """)
    fun pagingVisibleTracks(
        sortField: String,
        ascending: Boolean
    ): PagingSource<Int, TrackEntity>

    @Query("""
        SELECT tracks.* FROM tracks
        LEFT JOIN track_metadata_override AS meta ON meta.trackId = tracks.id
        WHERE COALESCE(meta.isFavorite, 0) = 1
          AND COALESCE(meta.isHidden, 0) = 0
        ORDER BY tracks.title COLLATE NOCASE ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getFavoriteTracksPage(limit: Int, offset: Int): List<TrackEntity>

    @Query("""
        SELECT tracks.* FROM tracks
        LEFT JOIN track_metadata_override AS meta ON meta.trackId = tracks.id
        WHERE COALESCE(meta.isHidden, 0) = 0
        ORDER BY tracks.dateAddedSec DESC, tracks.title COLLATE NOCASE ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getRecentlyAddedTracksPage(limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun getTrackCount(): Int

    @Query("SELECT COUNT(*) FROM tracks")
    fun observeTrackCount(): Flow<Int>

    @Query("SELECT * FROM track_metadata_override")
    fun observeAllUserMeta(): Flow<List<TrackUserMetaEntity>>

    @Query("SELECT * FROM track_metadata_override")
    suspend fun getAllUserMeta(): List<TrackUserMetaEntity>

    @Query("SELECT * FROM track_metadata_override WHERE trackId = :trackId")
    suspend fun getUserMeta(trackId: Long): TrackUserMetaEntity?

    @Query("SELECT * FROM track_metadata_override WHERE trackId IN (:trackIds)")
    suspend fun getUserMetaByTrackIds(trackIds: List<Long>): List<TrackUserMetaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteTracksByIds(ids: List<Long>)

    @Query("DELETE FROM tracks")
    suspend fun clearAllTracks()

    @Query("SELECT id FROM tracks WHERE volumeName = :volumeName")
    suspend fun getTrackIdsByVolume(volumeName: String): List<Long>

    @Query("SELECT id, dateModifiedSec FROM tracks WHERE volumeName = :volumeName")
    suspend fun getTrackTimestampsByVolume(volumeName: String): List<TrackTimestampRow>

    @Query("SELECT COUNT(*) FROM tracks WHERE volumeName = :volumeName")
    suspend fun getTrackCountByVolume(volumeName: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserMeta(meta: TrackUserMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlayHistory(entry: PlayHistoryEntity)

    @Query(
        "DELETE FROM play_history WHERE id NOT IN (" +
            "SELECT id FROM play_history ORDER BY playedAtMs DESC LIMIT :keepCount" +
            ")"
    )
    suspend fun trimPlayHistory(keepCount: Int = 500)

    @Transaction
    suspend fun recordVerifiedPlay(trackId: Long, nowMs: Long) {
        val current = getUserMeta(trackId) ?: TrackUserMetaEntity(trackId = trackId)
        upsertUserMeta(
            current.copy(
                playCount = current.playCount + 1,
                lastPlayedMs = nowMs
            )
        )
        insertPlayHistory(PlayHistoryEntity(trackId = trackId, playedAtMs = nowMs))
        trimPlayHistory(500)
    }
}

data class TrackTimestampRow(
    val id: Long,
    val dateModifiedSec: Long
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY updatedAtMs DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_entries ORDER BY playlistId, position")
    fun observeAllEntries(): Flow<List<PlaylistEntryEntity>>

    @Query("SELECT * FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position")
    suspend fun getEntries(playlistId: Long): List<PlaylistEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updatePlaylist(id: Long, name: String, description: String, updatedAtMs: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun clearEntries(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    @Transaction
    suspend fun replacePlaylistTracks(playlistId: Long, trackIds: List<Long>, updatedAtMs: Long) {
        clearEntries(playlistId)
        val entries = trackIds.mapIndexed { idx, trackId ->
            PlaylistEntryEntity(playlistId = playlistId, trackId = trackId, position = idx)
        }
        if (entries.isNotEmpty()) insertEntries(entries)
        updateTimestamp(playlistId, updatedAtMs)
    }

    @Query("UPDATE playlists SET updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateTimestamp(id: Long, updatedAtMs: Long)
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM saved_queues")
    fun observeQueues(): Flow<List<SavedQueueEntity>>

    @Query("SELECT * FROM saved_queues")
    suspend fun getAllQueues(): List<SavedQueueEntity>

    @Query("SELECT * FROM saved_queues WHERE id = :id")
    suspend fun getQueueById(id: String): SavedQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueue(queue: SavedQueueEntity)

    @Query("DELETE FROM saved_queues WHERE id = :id")
    suspend fun deleteQueue(id: String)
}

@Dao
interface ExtrasDao {
    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId")
    suspend fun getLyrics(trackId: Long): LyricsCacheEntity?

    @Query("SELECT * FROM lyrics_cache")
    suspend fun getAllLyrics(): List<LyricsCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(entry: LyricsCacheEntity)

    @Query("DELETE FROM lyrics_cache WHERE trackId = :trackId")
    suspend fun deleteLyrics(trackId: Long)

    @Query("SELECT * FROM bookmarks WHERE trackId = :trackId ORDER BY positionMs ASC")
    fun observeBookmarks(trackId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM excluded_folders ORDER BY path ASC")
    fun observeExcludedFolders(): Flow<List<ExcludedFolderEntity>>

    @Query("SELECT path FROM excluded_folders")
    suspend fun getExcludedFolders(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun excludeFolder(entity: ExcludedFolderEntity)

    @Query("DELETE FROM excluded_folders WHERE path = :path")
    suspend fun removeExcludedFolder(path: String)

    @Query("SELECT * FROM search_history ORDER BY timestampMs DESC LIMIT 20")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}
