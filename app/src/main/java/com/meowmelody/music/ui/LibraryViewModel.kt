package com.meowmelody.music.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.meowmelody.music.core.AppContainer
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    val isLoaded: Boolean = false,
    val catalogRevision: Long = 0L
)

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
        var trackEntitiesById: Map<Long, TrackEntity> = emptyMap(),
        var metaById: Map<Long, TrackUserMetaEntity> = emptyMap(),
        var trackMap: MutableMap<Long, Track> = HashMap(),
        var catalogRevision: Long = 0L,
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

    val libraryState: StateFlow<LibraryDerivedState> = combine(
        container.database.trackDao().observeAllTracks(),
        container.database.trackDao().observeAllUserMeta()
    ) { trackEntities, userMetaEntities ->
        val metaMap = HashMap<Long, TrackUserMetaEntity>(userMetaEntities.size * 2 + 1)
        var structuralMetaHash = 1
        var favoritesHash = 1
        var playStatsHash = 1
        for (m in userMetaEntities) {
            metaMap[m.trackId] = m
            // Hash only fields that alter grouping / visibility / duplicate signature
            if (m.isHidden || m.customTitle != null || m.customArtist != null ||
                m.customAlbum != null || m.customGenre != null || m.customYear != null
            ) {
                var h = m.trackId.hashCode()
                h = 31 * h + if (m.isHidden) 1 else 0
                h = 31 * h + (m.customTitle?.hashCode() ?: 0)
                h = 31 * h + (m.customArtist?.hashCode() ?: 0)
                h = 31 * h + (m.customAlbum?.hashCode() ?: 0)
                h = 31 * h + (m.customGenre?.hashCode() ?: 0)
                h = 31 * h + (m.customYear ?: 0)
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

        val structuralChanged = cache.trackEntitiesRef != trackEntities ||
            cache.structuralMetaHash != structuralMetaHash

        if (structuralChanged) {
            // Rebuild the catalog only when track rows or grouping/visibility metadata change.
            cache.trackEntitiesRef = trackEntities
            cache.structuralMetaHash = structuralMetaHash
            cache.trackEntitiesById = trackEntities.associateBy { it.id }
            cache.trackMap = HashMap<Long, Track>(trackEntities.size * 2).apply {
                trackEntities.forEach { entity ->
                    put(entity.id, entity.toDomain(metaMap[entity.id]))
                }
            }
            cache.metaById = metaMap
            cache.catalogRevision++
        } else {
            // A favourite, play count, rating, note, or artwork change should replace only
            // the affected Track object; unchanged Track instances remain referentially stable.
            val changedMetaIds = HashSet<Long>()
            for ((trackId, meta) in metaMap) {
                if (cache.metaById[trackId] != meta) changedMetaIds.add(trackId)
            }
            for (trackId in cache.metaById.keys) {
                if (trackId !in metaMap) changedMetaIds.add(trackId)
            }
            if (changedMetaIds.isNotEmpty()) {
                for (trackId in changedMetaIds) {
                    val entity = cache.trackEntitiesById[trackId] ?: continue
                    // ConcurrentHashMap makes single-row replacements safe for Main-thread
                    // playback lookups while this Flow collector runs on Dispatchers.Default.
                    cache.trackMap[trackId] = entity.toDomain(metaMap[trackId])
                }
                cache.metaById = metaMap
                cache.catalogRevision++
            }
        }

        // Publish one immutable-by-convention snapshot per revision. Never expose the
        // mutable working map to Compose/playback readers: that could pair an older list
        // with partially updated Track values during a metadata batch.
        val trackMap = cache.trackMap.toMap()
        // Reuse cached domain objects. The list container is cheap to refresh, but
        // mapping every database row into a new Track object on each metadata update is not.
        val allTracks = trackEntities.mapNotNull { entity -> trackMap[entity.id] }

        val visibleTracks = if (structuralChanged) {
            val visible = allTracks.filterNot { it.isHidden }
            cache.visibleTracks = visible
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
            // Structural grouping unchanged — update only references to changed domain rows.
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

        LibraryDerivedState(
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
            isLoaded = true,
            catalogRevision = cache.catalogRevision
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryDerivedState()
        )

    /**
     * Room-backed Songs paging. Placeholders preserve absolute indexes for the alphabet rail
     * and saved-song scroll anchor while pages are loaded on demand.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pagedSongs: Flow<PagingData<TrackEntity>> = container.preferences.songSortFlow
        .flatMapLatest { sortOrder ->
            Pager(
                config = PagingConfig(
                    pageSize = 60,
                    initialLoadSize = 90,
                    prefetchDistance = 18,
                    enablePlaceholders = true,
                    maxSize = 240
                ),
                pagingSourceFactory = {
                    container.database.trackDao().pagingVisibleTracks(
                        sortField = sortOrder.field.name,
                        ascending = sortOrder.ascending
                    )
                }
            ).flow
        }
        .cachedIn(viewModelScope)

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
