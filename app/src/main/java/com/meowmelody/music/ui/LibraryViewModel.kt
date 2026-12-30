package com.meowmelody.music.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.meowmelody.music.core.AppContainer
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
    val isLoaded: Boolean = false
)

/**
 * Process-safe ViewModel offloading all library grouping, deduplication, and shelf sorting
 * onto [Dispatchers.Default] with [SharingStarted.WhileSubscribed] caching.
 *
 * Also keeps active destination restoration via [SavedStateHandle] + DataStore and triggers
 * lightweight incremental MediaStore sync (never an unconditional full rescan on launch).
 */
class LibraryViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val libraryState: StateFlow<LibraryDerivedState> = combine(
        container.database.trackDao().observeAllTracks(),
        container.database.trackDao().observeAllUserMeta()
    ) { trackEntities, userMetaEntities ->
        val metaMap = userMetaEntities.associateBy { it.trackId }
        val allTracks = trackEntities.map { it.toDomain(metaMap[it.id]) }
        val visibleTracks = allTracks.filterNot { it.isHidden }
        LibraryDerivedState(
            allTracks = allTracks,
            visibleTracks = visibleTracks,
            albums = LibraryLogic.groupAlbums(visibleTracks),
            artists = LibraryLogic.groupArtists(visibleTracks),
            genres = LibraryLogic.groupGenres(visibleTracks),
            folders = LibraryLogic.buildFolders(visibleTracks),
            duplicateGroups = LibraryLogic.findPotentialDuplicates(visibleTracks),
            recentlyPlayed = visibleTracks.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }.take(12),
            recentlyAdded = visibleTracks.sortedByDescending { it.dateAddedSec }.take(12),
            favorites = visibleTracks.filter { it.isFavorite },
            mostPlayed = visibleTracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(12),
            trackMap = allTracks.associateBy { it.id },
            isLoaded = true
        )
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

        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val handle = extras.createSavedStateHandle()
                return LibraryViewModel(container, handle) as T
            }
        }
    }
}
