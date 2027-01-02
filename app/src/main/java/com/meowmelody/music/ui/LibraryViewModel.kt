package com.meowmelody.music.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.meowmelody.music.core.AppContainer
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.data.toDomain
import com.meowmelody.music.domain.Album
import com.meowmelody.music.domain.Artist
import com.meowmelody.music.domain.DuplicateGroup
import com.meowmelody.music.domain.FolderNode
import com.meowmelody.music.domain.GenreGroup
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch

data class LibraryDerivedState(
    val allTracks: List<Track> = emptyList(),
    val visibleTracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val genres: List<GenreGroup> = emptyList(),
    val folders: List<FolderNode> = emptyList(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val recentlyPlayed: List<Track> = emptyList(),
    val recentlyAdded: List<Track> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val mostPlayed: List<Track> = emptyList(),
    val trackMap: Map<Long, Track> = emptyMap(),
    val searchIndex: LibraryLogic.SearchIndex? = null,
    val isLoaded: Boolean = false
)

/**
 * Reuses immutable domain Track objects across Room invalidations.
 * Room remains the durable source of truth; this process-local cache only avoids
 * rematerializing unchanged rows and evicts deleted rows after each snapshot.
 */
internal class LibraryTrackObjectCache {
    private data class Snapshot(
        val entity: TrackEntity,
        val userMeta: TrackUserMetaEntity?,
        val track: Track
    )

    private val snapshots = HashMap<Long, Snapshot>()

    fun materialize(
        entities: List<TrackEntity>,
        userMetaById: Map<Long, TrackUserMetaEntity>
    ): List<Track> {
        val liveIds = HashSet<Long>(entities.size * 2 + 1)
        val result = ArrayList<Track>(entities.size)

        for (entity in entities) {
            val meta = userMetaById[entity.id]
            val previous = snapshots[entity.id]
            val track = if (previous != null &&
                previous.entity == entity &&
                previous.userMeta == meta
            ) {
                previous.track
            } else {
                entity.toDomain(meta).also { updated ->
                    snapshots[entity.id] = Snapshot(entity, meta, updated)
                }
            }
            liveIds.add(entity.id)
            result.add(track)
        }

        snapshots.keys.retainAll(liveIds)
        return result
    }
}

/**
 * Process-safe ViewModel with strict invalidation boundaries:
 *
 * - Structural library changes (track add/delete, title/artist/album/genre/folder/hidden edit)
 *   rebuild albums, artists, genres, folders, recentlyAdded, and duplicateGroups.
 * - Transient user-metadata updates (playCount, lastPlayedMs, isFavorite, rating, notes)
 *   NEVER rebuild unrelated albums, artists, genres, folders, or duplicate detection!
 *   Only the affected Track, trackMap, and directly dependent shelves (favorites, recentlyPlayed,
 *   mostPlayed) are refreshed.
 *
 * Also persists active destination + Songs scroll anchor in [SavedStateHandle] for seamless
 * back navigation and process recreation without blocking launch on scans.
 */
class LibraryViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private class StructuralCache(
        var trackEntitiesRef: List<TrackEntity>? = null,
        var structuralMetaHash: Int = 0,
        var visibleTracks: List<Track> = emptyList(),
        var albums: List<Album> = emptyList(),
        var artists: List<Artist> = emptyList(),
        var genres: List<GenreGroup> = emptyList(),
        var folders: List<FolderNode> = emptyList(),
        var duplicateGroups: List<DuplicateGroup> = emptyList(),
        var recentlyAdded: List<Track> = emptyList(),
        var favoritesHash: Int = 0,
        var favorites: List<Track> = emptyList(),
        var playStatsHash: Int = 0,
        var recentlyPlayed: List<Track> = emptyList(),
        var mostPlayed: List<Track> = emptyList(),
        var searchIndex: LibraryLogic.SearchIndex? = null
    )

    private val cache = StructuralCache()
    private val trackObjectCache = LibraryTrackObjectCache()

    val libraryState: StateFlow<LibraryDerivedState> = combine(
        container.database.trackDao().observeAllTracks().distinctUntilChanged(),
        container.database.trackDao().observeAllUserMeta().distinctUntilChanged()
    ) { trackEntities, userMetaEntities -> trackEntities to userMetaEntities }
        .transform { (trackEntities, userMetaEntities) ->
        PerformanceTiming.measureSuspend("Meow.Library.deriveSnapshot") {
        val metaMap = HashMap<Long, TrackUserMetaEntity>(userMetaEntities.size * 2 + 1)
        var structuralMetaHash = 1
        var favoritesHash = 1
        var playStatsHash = 1
        for (m in userMetaEntities) {
            metaMap[m.trackId] = m
            // Hash only fields that alter grouping / visibility / duplicate signature
            // personalTags is used by SearchIndex, so changes must invalidate the index.
            if (m.isHidden || m.customTitle != null || m.customArtist != null ||
                m.customAlbum != null || m.customGenre != null || m.customYear != null ||
                m.personalTags.isNotBlank()
            ) {
                var h = m.trackId.hashCode()
                h = 31 * h + if (m.isHidden) 1 else 0
                h = 31 * h + (m.customTitle?.hashCode() ?: 0)
                h = 31 * h + (m.customArtist?.hashCode() ?: 0)
                h = 31 * h + (m.customAlbum?.hashCode() ?: 0)
                h = 31 * h + (m.customGenre?.hashCode() ?: 0)
                h = 31 * h + (m.customYear ?: 0)
                h = 31 * h + m.personalTags.hashCode()
                structuralMetaHash = structuralMetaHash xor h
            }
            if (m.isFavorite) {
                favoritesHash = favoritesHash xor (m.trackId.hashCode() * 31)
            }
            if (m.playCount > 0 || m.lastPlayedMs > 0L) {
                var ph = m.trackId.hashCode()
                ph = 31 * ph + m.playCount
                ph = 31 * ph + m.lastPlayedMs.hashCode()
                playStatsHash = playStatsHash xor ph
            }
        }

        // Reuse unchanged Track instances when a single user's metadata row changes.
        // This reduces allocation and garbage-collection pressure for large local libraries.
        val allTracks = trackObjectCache.materialize(trackEntities, metaMap)
        val trackMap = HashMap<Long, Track>(allTracks.size * 2 + 1)
        for (t in allTracks) trackMap[t.id] = t

        val firstHydration = cache.trackEntitiesRef == null
        val structuralChanged = cache.trackEntitiesRef != trackEntities ||
            cache.structuralMetaHash != structuralMetaHash

        val visibleTracks = if (structuralChanged) {
            val visible = allTracks.filterNot { it.isHidden }
            cache.trackEntitiesRef = trackEntities
            cache.structuralMetaHash = structuralMetaHash
            cache.visibleTracks = visible

            // Publish the durable Room snapshot before expensive secondary indexes are built.
            // Songs can render from cached rows immediately; album/artist/genre/search indexes
            // follow in the same background flow without delaying the first fully-drawn frame.
            if (firstHydration) {
                emit(
                    LibraryDerivedState(
                        allTracks = allTracks,
                        visibleTracks = visible,
                        trackMap = trackMap,
                        isLoaded = true
                    )
                )
            }

            cache.albums = LibraryLogic.groupAlbums(visible)
            cache.artists = LibraryLogic.groupArtists(visible)
            cache.genres = LibraryLogic.groupGenres(visible)
            cache.folders = LibraryLogic.buildFolders(visible)
            cache.duplicateGroups = LibraryLogic.findPotentialDuplicates(visible)
            cache.recentlyAdded = visible.sortedByDescending { it.dateAddedSec }.take(12)
            cache.searchIndex = LibraryLogic.SearchIndex(
                visible,
                cache.albums,
                cache.artists,
                cache.genres,
                cache.folders
            )
            visible
        } else {
            // Structural grouping unchanged — update only transient track metadata references
            cache.visibleTracks.map { old -> trackMap[old.id] ?: old }.also {
                cache.visibleTracks = it
            }
        }

        val favorites = if (structuralChanged || cache.favoritesHash != favoritesHash) {
            cache.favoritesHash = favoritesHash
            visibleTracks.filter { it.isFavorite }.also { cache.favorites = it }
        } else {
            cache.favorites
        }

        val recentlyPlayed: List<Track>
        val mostPlayed: List<Track>
        if (structuralChanged || cache.playStatsHash != playStatsHash) {
            cache.playStatsHash = playStatsHash
            recentlyPlayed = visibleTracks
                .filter { it.lastPlayedMs > 0L }
                .sortedByDescending { it.lastPlayedMs }
                .take(12)
                .also { cache.recentlyPlayed = it }
            mostPlayed = visibleTracks
                .filter { it.playCount > 0 }
                .sortedByDescending { it.playCount }
                .take(12)
                .also { cache.mostPlayed = it }
        } else {
            recentlyPlayed = cache.recentlyPlayed
            mostPlayed = cache.mostPlayed
        }

        emit(LibraryDerivedState(
            allTracks = allTracks,
            visibleTracks = visibleTracks,
            albums = cache.albums,
            artists = cache.artists,
            genres = cache.genres,
            folders = cache.folders,
            duplicateGroups = cache.duplicateGroups,
            recentlyPlayed = recentlyPlayed,
            recentlyAdded = cache.recentlyAdded,
            favorites = favorites,
            mostPlayed = mostPlayed,
            trackMap = trackMap,
            searchIndex = cache.searchIndex,
            isLoaded = true
        ))
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryDerivedState()
        )

    val playlistsState: StateFlow<List<Playlist>> = combine(
        container.database.playlistDao().observePlaylists(),
        container.database.playlistDao().observeAllEntries()
    ) { playlistEntities, entryEntities ->
        val byPl = entryEntities.groupBy { it.playlistId }
        playlistEntities.map { pl ->
            Playlist(
                id = pl.id,
                name = pl.name,
                description = pl.description,
                createdAtMs = pl.createdAtMs,
                updatedAtMs = pl.updatedAtMs,
                trackIds = byPl[pl.id].orEmpty().sortedBy { it.position }.map { it.trackId }
            )
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val excludedFoldersState: StateFlow<List<String>> = container.database.extrasDao()
        .observeExcludedFolders()
        .map { list -> list.map { it.path } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val searchHistoryState: StateFlow<List<String>> = container.database.extrasDao()
        .observeSearchHistory()
        .map { list -> list.map { it.query } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun savedDestinationName(): String? = savedStateHandle.get<String>(KEY_ACTIVE_DESTINATION)

    fun recordActiveDestination(dest: NavDestinationId) {
        savedStateHandle[KEY_ACTIVE_DESTINATION] = dest.name
        viewModelScope.launch(Dispatchers.IO) {
            container.preferences.setLastDestination(dest.name)
        }
    }

    fun savedSongsScrollTrackId(): Long? = savedStateHandle.get<Long>(KEY_SONGS_SCROLL_TRACK_ID)

    fun recordSongsScrollTrackId(trackId: Long) {
        savedStateHandle[KEY_SONGS_SCROLL_TRACK_ID] = trackId
    }

    fun syncIfNeeded() {
        viewModelScope.launch {
            container.scanner.syncIfNeeded()
        }
    }

    fun forceFullRescan() {
        viewModelScope.launch {
            container.scanner.scanLibrary(forceFullRescan = true)
        }
    }

    companion object {
        private const val KEY_ACTIVE_DESTINATION = "active_destination"
        private const val KEY_SONGS_SCROLL_TRACK_ID = "songs_scroll_track_id"

        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val handle = extras.createSavedStateHandle()
                return LibraryViewModel(container, handle) as T
            }
        }
    }
}
