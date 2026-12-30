package com.meowmelody.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.imageLoader
import com.meowmelody.music.customization.MeowMelodyTheme
import com.meowmelody.music.data.BookmarkEntity
import com.meowmelody.music.data.ExcludedFolderEntity
import com.meowmelody.music.data.PlaylistEntity
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.data.SearchHistoryEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.data.toDomain
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.EqualizerProfile
import com.meowmelody.music.domain.FullCustomizationState
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavPlacement
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import com.meowmelody.music.library.MetadataEditRequest
import com.meowmelody.music.navigation.NavigationEditorScreen
import com.meowmelody.music.navigation.PillNavigationBar
import com.meowmelody.music.navigation.PillNavigationRail
import com.meowmelody.music.ui.components.AddToPlaylistDialog
import com.meowmelody.music.ui.components.MetadataEditDialog
import com.meowmelody.music.ui.screens.AlbumsScreen
import com.meowmelody.music.ui.screens.ArtistsScreen
import com.meowmelody.music.ui.screens.EqualizerScreen
import com.meowmelody.music.ui.screens.FavoritesScreen
import com.meowmelody.music.ui.screens.FoldersScreen
import com.meowmelody.music.ui.screens.GenresScreen
import com.meowmelody.music.ui.screens.HomeScreen
import com.meowmelody.music.ui.screens.MiniPlayerBar
import com.meowmelody.music.ui.screens.MoreDirectoryScreen
import com.meowmelody.music.ui.screens.NowPlayingScreen
import com.meowmelody.music.ui.screens.PlaylistsScreen
import com.meowmelody.music.ui.screens.QueueScreen
import com.meowmelody.music.ui.screens.SearchScreen
import com.meowmelody.music.ui.screens.SettingsScreen
import com.meowmelody.music.ui.screens.SongsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingExternalAudioUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent?.action == Intent.ACTION_VIEW) {
            pendingExternalAudioUri = intent.data
        }

        val container = (application as MeowMelodyApp).container
        container.playbackController.connect()

        setContent {
            val customization by container.preferences.customizationFlow.collectAsState(initial = FullCustomizationState())
            MeowMelodyTheme(customization = customization) {
                MeowMelodyRootApp(
                    container = container,
                    customization = customization,
                    initialExternalAudioUri = pendingExternalAudioUri
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                (application as MeowMelodyApp).container.playbackController.playSingleUri(uri, "Audio File")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeowMelodyRootApp(
    container: com.meowmelody.music.core.AppContainer,
    customization: FullCustomizationState,
    initialExternalAudioUri: Uri?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val audioPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasAudioPermission = results[audioPermission] == true
        if (hasAudioPermission) {
            scope.launch { container.scanner.scanLibrary(forceFullRescan = false) }
        }
    }

    // Reactive Database & Service Flows
    val trackEntities by container.database.trackDao().observeAllTracks().collectAsState(initial = emptyList())
    val userMetaEntities by container.database.trackDao().observeAllUserMeta().collectAsState(initial = emptyList())
    val playlistEntities by container.database.playlistDao().observePlaylists().collectAsState(initial = emptyList())
    val playlistEntryEntities by container.database.playlistDao().observeAllEntries().collectAsState(initial = emptyList())
    val excludedFolderEntities by container.database.extrasDao().observeExcludedFolders().collectAsState(initial = emptyList())
    val searchHistoryEntities by container.database.extrasDao().observeSearchHistory().collectAsState(initial = emptyList())
    val savedQueues by container.queueRepository.queuesFlow.collectAsState(initial = emptyList())
    val customPresets by container.preferences.customPresetsFlow.collectAsState(initial = emptyList())
    val eqProfiles by container.preferences.equalizerProfilesFlow.collectAsState(initial = PreferencesRepository.defaultEqualizerPresets())
    val activeEqId by container.preferences.activeEqProfileIdFlow.collectAsState(initial = "flat")
    val songSort by container.preferences.songSortFlow.collectAsState(initial = SortOrder())
    val scanState by container.scanner.scanState.collectAsState()
    val playbackState by container.playbackController.state.collectAsState()
    val audioHwState by container.audioEffectsManager.hardwareState.collectAsState()

    val metaMap = remember(userMetaEntities) { userMetaEntities.associateBy { it.trackId } }
    val tracks = remember(trackEntities, metaMap) {
        trackEntities.map { it.toDomain(metaMap[it.id]) }
    }
    val visibleTracks = remember(tracks) { tracks.filterNot { it.isHidden } }
    val albums = remember(visibleTracks) { LibraryLogic.groupAlbums(visibleTracks) }
    val artists = remember(visibleTracks) { LibraryLogic.groupArtists(visibleTracks) }
    val genres = remember(visibleTracks) { LibraryLogic.groupGenres(visibleTracks) }
    val folders = remember(visibleTracks) { LibraryLogic.buildFolders(visibleTracks) }
    val duplicateGroups = remember(visibleTracks) { LibraryLogic.findPotentialDuplicates(visibleTracks) }

    val playlists = remember(playlistEntities, playlistEntryEntities) {
        val byPl = playlistEntryEntities.groupBy { it.playlistId }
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

    val activeEqProfile = remember(eqProfiles, activeEqId) {
        eqProfiles.firstOrNull { it.id == activeEqId } ?: eqProfiles.firstOrNull() ?: EqualizerProfile()
    }

    // Keep PlaybackController catalog synced with live Room tracks
    LaunchedEffect(tracks) {
        container.playbackController.updateTrackCatalog(tracks)
    }

    // Apply persisted EQ profile once loaded
    LaunchedEffect(activeEqProfile, audioHwState.attachedSessionId) {
        if (audioHwState.attachedSessionId > 0) {
            container.audioEffectsManager.applyProfile(activeEqProfile)
        }
    }

    // Initial background scan when permission is already granted
    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) {
            container.scanner.scanLibrary(forceFullRescan = false)
        }
    }

    // Handle external VIEW audio intent
    LaunchedEffect(initialExternalAudioUri) {
        initialExternalAudioUri?.let { uri ->
            container.playbackController.playSingleUri(uri, "Audio File")
        }
    }

    // Load local lyrics whenever current track changes
    var currentLyrics by remember { mutableStateOf<TrackLyrics?>(null) }
    LaunchedEffect(playbackState.currentTrack?.id) {
        val t = playbackState.currentTrack
        currentLyrics = if (t != null) container.lyricsRepository.loadLyricsForTrack(t) else null
    }

    // Navigation & Modal UI State
    val primaryItems = remember(customization.navConfig.items) {
        NavigationLogic.primaryItems(customization.navConfig)
    }
    var activeDestination by remember { mutableStateOf(customization.navConfig.defaultDestination) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showNavEditor by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var trackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var trackForMetadata by remember { mutableStateOf<Track?>(null) }
    var pendingExportPlaylist by remember { mutableStateOf<Pair<Playlist, List<Track>>?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val pagerState = rememberPagerState(
        initialPage = primaryItems.indexOfFirst { it.id == activeDestination }.coerceAtLeast(0),
        pageCount = { primaryItems.size }
    )

    // Keep activeDestination aligned with pager swipe
    LaunchedEffect(pagerState.currentPage, primaryItems) {
        primaryItems.getOrNull(pagerState.currentPage)?.let { item ->
            activeDestination = item.id
        }
    }

    // SAF Launchers
    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val res = container.backupManager.exportBackupToUri(uri)
                statusMessage = res.getOrElse { "Backup export failed: ${it.localizedMessage}" }
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = container.backupManager.restoreBackupFromUri(uri)
                statusMessage = res.getOrElse { "Backup restore failed: ${it.localizedMessage}" }
            }
        }
    }

    val exportPlaylistLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val pending = pendingExportPlaylist
        if (uri != null && pending != null) {
            scope.launch {
                val res = container.playlistExporter.exportM3u8ToUri(uri, pending.first.name, pending.second)
                statusMessage = res.getOrElse { "Export failed: ${it.localizedMessage}" }
            }
        }
    }

    val importPlaylistLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = container.playlistExporter.importM3uFromUri(uri, tracks)
                res.onSuccess { matchedIds ->
                    val plId = container.database.playlistDao().insertPlaylist(
                        PlaylistEntity(
                            name = "Imported Playlist",
                            createdAtMs = System.currentTimeMillis(),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    container.database.playlistDao().replacePlaylistTracks(plId, matchedIds, System.currentTimeMillis())
                    statusMessage = "Imported playlist with ${matchedIds.size} matched tracks"
                }.onFailure { err ->
                    statusMessage = "Import failed: ${err.localizedMessage}"
                }
            }
        }
    }

    val importLyricsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val current = playbackState.currentTrack
        if (uri != null && current != null) {
            scope.launch {
                val res = container.lyricsRepository.importLyricsFromUri(current.id, uri)
                res.onSuccess { loaded -> currentLyrics = loaded }
                    .onFailure { statusMessage = "Lyrics import failed: ${it.localizedMessage}" }
            }
        }
    }

    // Helper actions wired directly to Room & Media3
    val toggleFavorite: (Track) -> Unit = { track ->
        scope.launch(Dispatchers.IO) {
            val dao = container.database.trackDao()
            val cur = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
            dao.upsertUserMeta(cur.copy(isFavorite = !cur.isFavorite))
        }
    }

    val toggleHide: (Track) -> Unit = { track ->
        scope.launch(Dispatchers.IO) {
            val dao = container.database.trackDao()
            val cur = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
            dao.upsertUserMeta(cur.copy(isHidden = !cur.isHidden))
        }
    }

    val navigateTo: (NavDestinationId) -> Unit = { dest ->
        when (dest) {
            NavDestinationId.EQUALIZER -> showEqualizer = true
            else -> {
                activeDestination = dest
                val idx = primaryItems.indexOfFirst { it.id == dest }
                if (idx >= 0) {
                    scope.launch { pagerState.animateScrollToPage(idx) }
                }
            }
        }
        showMoreSheet = false
    }

    val renderDestination: @Composable (NavDestinationId) -> Unit = { dest ->
        when (dest) {
            NavDestinationId.HOME -> HomeScreen(
                tracks = visibleTracks,
                albums = albums,
                artists = artists,
                playlists = playlists,
                currentTrack = playbackState.currentTrack,
                scanState = scanState,
                hasAudioPermission = hasAudioPermission,
                onRequestPermission = {
                    val perms = buildList {
                        add(audioPermission)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    permissionLauncher.launch(perms)
                },
                onRescan = { scope.launch { container.scanner.scanLibrary(forceFullRescan = true) } },
                onPlayTrack = { list, idx, shuffle ->
                    container.playbackController.playTracks(list, idx, shuffle)
                },
                onNavigate = navigateTo,
                onOpenNavEditor = { showNavEditor = true },
                onOpenAlbum = { album -> container.playbackController.playTracks(album.tracks, 0, false) }
            )
            NavDestinationId.SONGS -> SongsScreen(
                tracks = tracks,
                currentTrackId = playbackState.currentTrack?.id,
                sortOrder = songSort,
                onChangeSort = { sort -> scope.launch { container.preferences.saveSongSort(sort) } },
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onPlayNext = { container.playbackController.addNext(it) },
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it },
                onToggleHide = toggleHide
            )
            NavDestinationId.ALBUMS -> AlbumsScreen(
                albums = albums,
                currentTrackId = playbackState.currentTrack?.id,
                onToggleGridList = {
                    scope.launch {
                        container.preferences.updateCustomization {
                            it.copy(layoutSettings = it.layoutSettings.copy(albumListMode = !it.layoutSettings.albumListMode))
                        }
                    }
                },
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.ARTISTS -> ArtistsScreen(
                artists = artists,
                currentTrackId = playbackState.currentTrack?.id,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.GENRES -> GenresScreen(
                genres = genres,
                currentTrackId = playbackState.currentTrack?.id,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.FOLDERS -> FoldersScreen(
                folders = folders,
                currentTrackId = playbackState.currentTrack?.id,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it },
                onExcludeFolder = { path ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().excludeFolder(ExcludedFolderEntity(path))
                        container.scanner.scanLibrary(forceFullRescan = false)
                    }
                }
            )
            NavDestinationId.PLAYLISTS -> PlaylistsScreen(
                tracks = visibleTracks,
                playlists = playlists,
                currentTrackId = playbackState.currentTrack?.id,
                onCreatePlaylist = { name ->
                    scope.launch(Dispatchers.IO) {
                        container.database.playlistDao().insertPlaylist(
                            PlaylistEntity(name = name, createdAtMs = System.currentTimeMillis(), updatedAtMs = System.currentTimeMillis())
                        )
                    }
                },
                onDeletePlaylist = { id ->
                    scope.launch(Dispatchers.IO) { container.database.playlistDao().deletePlaylist(id) }
                },
                onExportPlaylist = { pl, list ->
                    pendingExportPlaylist = pl to list
                    exportPlaylistLauncher.launch("${pl.name.replace(' ', '_')}.m3u8")
                },
                onImportPlaylist = { importPlaylistLauncher.launch(arrayOf("*/*")) },
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.FAVORITES -> FavoritesScreen(
                tracks = visibleTracks,
                currentTrackId = playbackState.currentTrack?.id,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.SEARCH -> SearchScreen(
                tracks = visibleTracks,
                albums = albums,
                artists = artists,
                genres = genres,
                folders = folders,
                playlists = playlists,
                recentSearches = searchHistoryEntities.map { it.query },
                currentTrackId = playbackState.currentTrack?.id,
                onRecordSearch = { q ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().upsertSearchQuery(SearchHistoryEntity(q, System.currentTimeMillis()))
                    }
                },
                onClearHistory = {
                    scope.launch(Dispatchers.IO) { container.database.extrasDao().clearSearchHistory() }
                },
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = it },
                onEditMetadata = { trackForMetadata = it }
            )
            NavDestinationId.QUEUE -> QueueScreen(
                queue = playbackState.queue,
                currentIndex = playbackState.currentQueueIndex,
                savedQueues = savedQueues,
                onPlayAtIndex = { idx -> container.playbackController.playTracks(playbackState.queue, idx, false) },
                onMoveItem = { from, to -> container.playbackController.moveQueueItem(from, to) },
                onRemoveAt = { idx -> container.playbackController.removeFromQueue(idx) },
                onClearQueue = { container.playbackController.clearQueue() },
                onSaveQueueAsPlaylist = { name ->
                    scope.launch(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        val id = container.database.playlistDao().insertPlaylist(
                            PlaylistEntity(name = name, createdAtMs = now, updatedAtMs = now)
                        )
                        container.database.playlistDao().replacePlaylistTracks(id, playbackState.queue.map { it.id }, now)
                        statusMessage = "Saved queue as \"$name\""
                    }
                },
                onSwitchSavedQueue = { sq ->
                    val map = tracks.associateBy { it.id }
                    val restored = sq.trackIds.mapNotNull { map[it] }
                    if (restored.isNotEmpty()) {
                        container.playbackController.playTracks(restored, sq.currentIndex, sq.isShuffled)
                    }
                }
            )
            NavDestinationId.SETTINGS -> SettingsScreen(
                customization = customization,
                customPresets = customPresets,
                excludedFolders = excludedFolderEntities.map { it.path },
                duplicateCount = duplicateGroups.size,
                statusMessage = statusMessage,
                onUpdateCustomization = { transform -> scope.launch { container.preferences.updateCustomization(transform) } },
                onApplyPreset = { preset ->
                    scope.launch {
                        container.preferences.updateCustomization { cur ->
                            cur.copy(
                                themeMode = preset.themeMode,
                                palette = preset.palette,
                                globalCornerRadiusDp = preset.cornerRadiusDp,
                                surfaceTransparency = preset.surfaceTransparency,
                                activePresetName = preset.name,
                                navConfig = cur.navConfig.copy(pillStyle = preset.navStyle),
                                playerSettings = cur.playerSettings.copy(layoutStyle = preset.playerLayout)
                            )
                        }
                        statusMessage = "Applied preset \"${preset.name}\""
                    }
                },
                onSaveCustomPreset = { name ->
                    scope.launch {
                        val newPreset = AppearancePreset(
                            id = "custom_${System.currentTimeMillis()}",
                            name = name,
                            isBuiltIn = false,
                            themeMode = customization.themeMode,
                            palette = customization.palette,
                            navStyle = customization.navConfig.pillStyle,
                            playerLayout = customization.playerSettings.layoutStyle,
                            cornerRadiusDp = customization.globalCornerRadiusDp,
                            surfaceTransparency = customization.surfaceTransparency
                        )
                        container.preferences.saveCustomPreset(newPreset)
                        statusMessage = "Saved preset \"$name\""
                    }
                },
                onDeleteCustomPreset = { id -> scope.launch { container.preferences.deleteCustomPreset(id) } },
                onOpenNavEditor = { showNavEditor = true },
                onOpenEqualizer = { showEqualizer = true },
                onRescanLibrary = { scope.launch { container.scanner.scanLibrary(forceFullRescan = true) } },
                onRemoveExcludedFolder = { path ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().removeExcludedFolder(path)
                        container.scanner.scanLibrary(forceFullRescan = false)
                    }
                },
                onExportBackup = { exportBackupLauncher.launch("meow-melody-backup.json") },
                onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                onClearArtworkCache = {
                    context.imageLoader.memoryCache?.clear()
                    statusMessage = "Artwork memory cache cleared"
                }
            )
            NavDestinationId.EQUALIZER -> EqualizerScreen(
                hardwareState = audioHwState,
                profiles = eqProfiles,
                activeProfile = activeEqProfile,
                playbackPrefs = customization.playbackPrefs,
                onSelectPreset = { preset ->
                    scope.launch {
                        container.preferences.setActiveEqProfileId(preset.id)
                        container.audioEffectsManager.applyProfile(preset)
                    }
                },
                onUpdateActiveProfile = { updated ->
                    scope.launch {
                        val nextList = eqProfiles.map { if (it.id == updated.id) updated else it }
                        container.preferences.saveEqualizerProfiles(nextList)
                        container.audioEffectsManager.applyProfile(updated)
                    }
                },
                onUpdatePlaybackPrefs = { prefs ->
                    scope.launch {
                        container.preferences.updateCustomization { it.copy(playbackPrefs = prefs) }
                        container.playbackController.setPlaybackSpeed(prefs.playbackSpeed, prefs.preservePitch)
                    }
                },
                onBack = { navigateTo(NavDestinationId.SETTINGS) }
            )
            NavDestinationId.MORE -> MoreDirectoryScreen(
                navConfig = customization.navConfig,
                onSelectDestination = navigateTo,
                onOpenNavEditor = { showNavEditor = true }
            )
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 700.dp || customization.navConfig.placement == NavPlacement.SIDE_RAIL
            val showTopNav = !isWideScreen && customization.navConfig.placement == NavPlacement.TOP_HORIZONTAL

            val inPrimary = primaryItems.any { it.id == activeDestination }

            Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                if (isWideScreen) {
                    PillNavigationRail(
                        config = customization.navConfig,
                        selectedDestination = activeDestination,
                        onSelectDestination = navigateTo,
                        onOpenMore = { showMoreSheet = true }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (showTopNav) {
                            PillNavigationBar(
                                config = customization.navConfig,
                                selectedDestination = activeDestination,
                                onSelectDestination = navigateTo,
                                onOpenMore = { showMoreSheet = true },
                                pagerPositionOverride = if (inPrimary) {
                                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                                } else null,
                                animationsEnabled = customization.animationSettings.enabled && !customization.animationSettings.reducedMotion,
                                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
                            )
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (inPrimary) {
                                HorizontalPager(
                                    state = pagerState,
                                    userScrollEnabled = customization.navConfig.swipeNavigationEnabled,
                                    modifier = Modifier.fillMaxSize()
                                ) { page ->
                                    val dest = primaryItems.getOrNull(page)?.id ?: NavDestinationId.HOME
                                    renderDestination(dest)
                                }
                            } else {
                                renderDestination(activeDestination)
                            }
                        }
                    }

                    // Bottom Overlay: Persistent Mini-Player + Finger-Following Pill Navigation Bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = if (customization.navConfig.placement == NavPlacement.BOTTOM) 0.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (customization.playerSettings.showMiniPlayer && playbackState.currentTrack != null) {
                            MiniPlayerBar(
                                playbackState = playbackState,
                                onExpand = { showNowPlaying = true },
                                onPlayPause = { container.playbackController.togglePlayPause() },
                                onNext = { container.playbackController.next() },
                                onPrevious = { container.playbackController.previous() }
                            )
                        }

                        if (!isWideScreen && !showTopNav) {
                            PillNavigationBar(
                                config = customization.navConfig,
                                selectedDestination = activeDestination,
                                onSelectDestination = navigateTo,
                                onOpenMore = { showMoreSheet = true },
                                pagerPositionOverride = if (inPrimary && customization.navConfig.swipeNavigationEnabled) {
                                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                                } else null,
                                animationsEnabled = customization.animationSettings.enabled && !customization.animationSettings.reducedMotion
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Now Playing Sheet
        AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            NowPlayingScreen(
                playbackState = playbackState,
                lyrics = currentLyrics,
                visualizerEngine = container.visualizerEngine,
                onCollapse = { showNowPlaying = false },
                onPlayPause = { container.playbackController.togglePlayPause() },
                onNext = { container.playbackController.next() },
                onPrevious = { container.playbackController.previous() },
                onSeek = { container.playbackController.seekTo(it) },
                onToggleShuffle = { container.playbackController.toggleShuffle() },
                onCycleRepeat = { container.playbackController.cycleRepeatMode() },
                onToggleFavorite = toggleFavorite,
                onRateTrack = { track, rating ->
                    scope.launch(Dispatchers.IO) {
                        val dao = container.database.trackDao()
                        val cur = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
                        dao.upsertUserMeta(cur.copy(rating = rating))
                    }
                },
                onOpenQueue = {
                    showNowPlaying = false
                    navigateTo(NavDestinationId.QUEUE)
                },
                onOpenEqualizer = {
                    showNowPlaying = false
                    showEqualizer = true
                },
                onEditMetadata = { trackForMetadata = it },
                onSaveLyrics = { trackId, text, offset ->
                    scope.launch {
                        currentLyrics = container.lyricsRepository.saveManualLyrics(trackId, text, offset)
                    }
                },
                onAdjustLyricsOffset = { trackId, delta ->
                    scope.launch {
                        val nextOffset = (currentLyrics?.offsetMs ?: 0L) + delta
                        container.lyricsRepository.updateOffset(trackId, nextOffset)
                        currentLyrics = currentLyrics?.copy(offsetMs = nextOffset)
                    }
                },
                onImportLyrics = { importLyricsLauncher.launch(arrayOf("text/*", "*/*")) },
                onAddBookmark = { trackId, posMs, label ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().insertBookmark(
                            BookmarkEntity(trackId = trackId, positionMs = posMs, label = label, createdAtMs = System.currentTimeMillis())
                        )
                        statusMessage = "Bookmark added"
                    }
                },
                onSetSleepDuration = { container.playbackController.setSleepTimerDuration(it) },
                onSetSleepEndOfTrack = { container.playbackController.setSleepTimerEndOfTrack() },
                onSetSleepTrackCount = { container.playbackController.setSleepTimerTrackCount(it) },
                onCancelSleepTimer = { container.playbackController.cancelSleepTimer() }
            )
        }

        // Full-Screen Navigation Editor
        AnimatedVisibility(
            visible = showNavEditor,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                NavigationEditorScreen(
                    config = customization.navConfig,
                    onUpdateConfig = { transform -> scope.launch { container.preferences.updateNavConfig(transform) } },
                    onBack = { showNavEditor = false }
                )
            }
        }

        // Full-Screen Equalizer
        AnimatedVisibility(
            visible = showEqualizer,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                EqualizerScreen(
                    hardwareState = audioHwState,
                    profiles = eqProfiles,
                    activeProfile = activeEqProfile,
                    playbackPrefs = customization.playbackPrefs,
                    onSelectPreset = { preset ->
                        scope.launch {
                            container.preferences.setActiveEqProfileId(preset.id)
                            container.audioEffectsManager.applyProfile(preset)
                        }
                    },
                    onUpdateActiveProfile = { updated ->
                        scope.launch {
                            val nextList = eqProfiles.map { if (it.id == updated.id) updated else it }
                            container.preferences.saveEqualizerProfiles(nextList)
                            container.audioEffectsManager.applyProfile(updated)
                        }
                    },
                    onUpdatePlaybackPrefs = { prefs ->
                        scope.launch {
                            container.preferences.updateCustomization { it.copy(playbackPrefs = prefs) }
                            container.playbackController.setPlaybackSpeed(prefs.playbackSpeed, prefs.preservePitch)
                        }
                    },
                    onBack = { showEqualizer = false }
                )
            }
        }

        // More Destinations Bottom Sheet
        if (showMoreSheet) {
            ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
                MoreDirectoryScreen(
                    navConfig = customization.navConfig,
                    onSelectDestination = navigateTo,
                    onOpenNavEditor = {
                        showMoreSheet = false
                        showNavEditor = true
                    }
                )
            }
        }

        // Add to Playlist Dialog
        trackForPlaylist?.let { target ->
            AddToPlaylistDialog(
                trackTitle = target.title,
                playlists = playlists,
                onSelectPlaylist = { playlistId ->
                    scope.launch(Dispatchers.IO) {
                        val dao = container.database.playlistDao()
                        val existing = dao.getEntries(playlistId).map { it.trackId }
                        dao.replacePlaylistTracks(playlistId, existing + target.id, System.currentTimeMillis())
                        statusMessage = "Added \"${target.title}\" to playlist"
                    }
                    trackForPlaylist = null
                },
                onCreatePlaylist = { name ->
                    scope.launch(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        val newId = container.database.playlistDao().insertPlaylist(
                            PlaylistEntity(name = name, createdAtMs = now, updatedAtMs = now)
                        )
                        container.database.playlistDao().replacePlaylistTracks(newId, listOf(target.id), now)
                    }
                },
                onDismiss = { trackForPlaylist = null }
            )
        }

        // Edit Metadata & Notes Dialog
        trackForMetadata?.let { target ->
            MetadataEditDialog(
                track = target,
                onSave = { title, artist, album, genre, year, tags, notes ->
                    scope.launch {
                        val res = container.metadataEditor.updateMetadata(
                            MetadataEditRequest(
                                trackId = target.id,
                                contentUri = target.contentUri,
                                title = title,
                                artist = artist,
                                album = album,
                                genre = genre,
                                year = year,
                                personalTags = tags,
                                notes = notes
                            )
                        )
                        statusMessage = res.message
                    }
                },
                onDismiss = { trackForMetadata = null }
            )
        }
    }
}
