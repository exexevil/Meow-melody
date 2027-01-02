package com.meowmelody.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.imageLoader
import com.meowmelody.music.core.AppContainer
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.audio.AudioEffectsHardwareState
import com.meowmelody.music.audio.BassAnalysisScheduler
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.customization.MeowMelodyTheme
import com.meowmelody.music.data.BookmarkEntity
import com.meowmelody.music.data.ExcludedFolderEntity
import com.meowmelody.music.data.PlaylistEntity
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.data.SearchHistoryEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.EqualizerProfile
import com.meowmelody.music.domain.FullCustomizationState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavPlacement
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.StartupLogic
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import com.meowmelody.music.library.MetadataEditRequest
import com.meowmelody.music.library.OnlineLyricsCandidate
import com.meowmelody.music.navigation.NavigationEditorScreen
import com.meowmelody.music.navigation.PillNavigationBar
import com.meowmelody.music.navigation.PillNavigationRail
import com.meowmelody.music.ui.LibraryViewModel
import com.meowmelody.music.ui.components.AddToPlaylistDialog
import com.meowmelody.music.ui.components.FloatingMusicButton
import com.meowmelody.music.ui.components.GlobalReactiveBackground
import com.meowmelody.music.ui.components.AudioReactiveParticleOverlay
import com.meowmelody.music.ui.components.SnowParticleOverlay
import com.meowmelody.music.ui.components.MetadataEditDialog
import com.meowmelody.music.ui.lighting.ArtworkPaletteCache
import com.meowmelody.music.ui.scroll.LocalMeowFlingBehavior
import com.meowmelody.music.ui.scroll.rememberMeowFlingBehavior
import com.meowmelody.music.ui.screens.AlbumsScreen
import com.meowmelody.music.ui.screens.ArtistsScreen
import com.meowmelody.music.ui.screens.EqualizerScreen
import com.meowmelody.music.ui.screens.FavoritesScreen
import com.meowmelody.music.ui.screens.FoldersScreen
import com.meowmelody.music.ui.screens.GenresScreen
import com.meowmelody.music.ui.screens.HomeScreen
import com.meowmelody.music.ui.screens.MeowAiScreen
import com.meowmelody.music.ui.screens.rememberMeowAiScreenState
import com.meowmelody.music.ui.screens.MoreDirectoryScreen
import com.meowmelody.music.ui.screens.NowPlayingScreen
import com.meowmelody.music.ui.screens.PlaylistsScreen
import com.meowmelody.music.ui.screens.QueueScreen
import com.meowmelody.music.ui.screens.SearchScreen
import com.meowmelody.music.ui.screens.SettingsScreen
import com.meowmelody.music.ui.screens.SongsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val navHistorySaver = listSaver<List<NavDestinationId>, String>(
    save = { history -> history.map { it.name } },
    restore = { names ->
        names.mapNotNull { name ->
            runCatching { NavDestinationId.valueOf(name) }.getOrNull()
        }
    }
)

class MainActivity : ComponentActivity() {

    private companion object {
        const val TAG = "MeowMelodyMain"
    }

    private var pendingExternalAudioUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) = PerformanceTiming.measure("Meow.Startup.activityCreate") {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent?.action == Intent.ACTION_VIEW) {
            pendingExternalAudioUri = intent.data
        }

        val container = (application as MeowMelodyApp).container

        var isCustomizationReady by mutableStateOf(false)
        var initialCustomization by mutableStateOf(FullCustomizationState())

        splashScreen.setKeepOnScreenCondition { !isCustomizationReady }

        lifecycleScope.launch {
            PerformanceTiming.measureSuspend("Meow.Startup.appearanceHydration") {
                try {
                val hydrated = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(StartupLogic.INITIAL_HYDRATION_TIMEOUT_MS) {
                        container.preferences.customizationFlow.first()
                    }
                }
                if (hydrated != null) {
                    initialCustomization = hydrated
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A transient DataStore read failure should fall back to defaults rather
                // than leave startup hydration as an uncaught Activity-scope exception.
                Log.w(TAG, "Could not hydrate saved appearance; using defaults", error)
            } finally {
                isCustomizationReady = true
            }
            }
        }

        // Only connect PlaybackService eagerly when launched from an external audio VIEW intent.
        // Normal cold launches defer service binding past Frame 1 so UI opens immediately.
        if (!StartupLogic.shouldDeferPlaybackConnect(pendingExternalAudioUri != null)) {
            container.playbackController.connect()
        }

        setContent {
            val customization by container.preferences.customizationFlow.collectAsStateWithLifecycle(
                initialValue = initialCustomization
            )
            val libraryViewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.factory(container))
            val performanceProfile = remember(customization.performanceMode) {
                container.resolvePerformanceProfile(customization.performanceMode)
            }
            val flingBehavior = rememberMeowFlingBehavior(performanceProfile.tier)

            MeowMelodyTheme(customization = customization) {
                CompositionLocalProvider(LocalMeowFlingBehavior provides flingBehavior) {
                    MeowMelodyRootApp(
                        container = container,
                        libraryViewModel = libraryViewModel,
                        customization = customization,
                        performanceProfile = performanceProfile,
                        initialExternalAudioUri = pendingExternalAudioUri
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val container = (application as MeowMelodyApp).container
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
    container: AppContainer,
    libraryViewModel: LibraryViewModel,
    customization: FullCustomizationState,
    performanceProfile: PerformanceProfile,
    initialExternalAudioUri: Uri?
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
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
            libraryViewModel.syncIfNeeded()
        }
    }

    // Lifecycle-aware, background-computed library state with strict invalidation boundaries
    val library by libraryViewModel.libraryState.collectAsStateWithLifecycle()

    // Report fully drawn only once the persisted Room snapshot is ready for the first usable
    // screen. When permission is absent, the permission-request screen is already interactive.
    ReportDrawnWhen { !hasAudioPermission || library.isLoaded }
    val playlists by libraryViewModel.playlistsState.collectAsStateWithLifecycle()
    val excludedFolders by libraryViewModel.excludedFoldersState.collectAsStateWithLifecycle()
    val recentSearches by libraryViewModel.searchHistoryState.collectAsStateWithLifecycle()
    val savedQueues by container.queueRepository.queuesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val customPresets by container.preferences.customPresetsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val eqProfiles by container.preferences.equalizerProfilesFlow.collectAsStateWithLifecycle(
        initialValue = PreferencesRepository.defaultEqualizerPresets()
    )
    val activeEqId by container.preferences.activeEqProfileIdFlow.collectAsStateWithLifecycle(initialValue = "flat")
    val songSort by container.preferences.songSortFlow.collectAsStateWithLifecycle(initialValue = SortOrder())
    val scanState by container.scanner.scanState.collectAsStateWithLifecycle()

    // Optional bass analysis is scheduled only after audio permission and a real cached
    // library are available. WorkManager therefore initializes on demand, not on every launch.
    val shouldScheduleBassAnalysis = hasAudioPermission &&
        library.isLoaded && library.visibleTracks.isNotEmpty()
    LaunchedEffect(shouldScheduleBassAnalysis) {
        if (!shouldScheduleBassAnalysis) return@LaunchedEffect
        withFrameNanos { }
        try {
            withContext(Dispatchers.IO) {
                BassAnalysisScheduler.ensureScheduled(context.applicationContext)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("MeowMelodyMain", "Idle bass analysis scheduling skipped", error)
        }
    }

    // Collect ONLY low-frequency metadata at root; high-frequency progress stays inside FloatingMusicButtonProgressRing & NowPlayingScreen.
    val playbackMeta by container.playbackController.metadataState.collectAsStateWithLifecycle()

    // Discover audio hardware only when EQ is opened or a real playback session exists.
    // PlaybackService still attaches effects on session creation; ordinary launches avoid
    // constructing AudioEffectsManager and making its device-query IPCs.
    var showEqualizer by remember { mutableStateOf(false) }
    var audioHwState by remember { mutableStateOf(AudioEffectsHardwareState()) }
    LaunchedEffect(showEqualizer, playbackMeta.audioSessionId) {
        if (showEqualizer || playbackMeta.audioSessionId > 0) {
            container.audioEffectsManager.hardwareState.collect { audioHwState = it }
        } else {
            audioHwState = AudioEffectsHardwareState()
        }
    }

    // Keep the shared PCM engine's frame budget in sync even when the Now Playing sheet is closed.
    val visualizerSettings = customization.playerSettings.visualizer
    val effectiveVisualizerFps = minOf(
        visualizerSettings.targetFps,
        performanceProfile.visualizerTargetFps
    )
    LaunchedEffect(
        visualizerSettings.enabled,
        visualizerSettings.barCount,
        visualizerSettings.sensitivity,
        effectiveVisualizerFps,
        visualizerSettings.lowPowerMode,
        performanceProfile.fullPerformanceMode
    ) {
        container.visualizerEngine.configure(
            enabled = visualizerSettings.enabled,
            barCount = visualizerSettings.barCount,
            sensitivity = visualizerSettings.sensitivity,
            targetFps = effectiveVisualizerFps,
            lowPower = visualizerSettings.lowPowerMode && !performanceProfile.fullPerformanceMode,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    val activeEqProfile = remember(eqProfiles, activeEqId) {
        eqProfiles.firstOrNull { it.id == activeEqId } ?: eqProfiles.firstOrNull() ?: EqualizerProfile()
    }

    // Keep PlaybackController catalog synced whenever visible tracks change
    LaunchedEffect(library.allTracks) {
        container.playbackController.updateTrackCatalog(library.allTracks)
    }

    // Keep the selected EQ active alongside speaker-only virtual bass. When the EQ
    // already boosts low frequencies, reduce the virtual-bass wet mix to avoid blind stacking.
    val eqBassMix = remember(activeEqProfile) {
        if (!activeEqProfile.enabled) {
            1f
        } else {
            val lowBandBoost = (activeEqProfile.bandLevelsMb.firstOrNull() ?: 0)
                .coerceAtLeast(0)
                .coerceAtMost(1_500) / 1_500f
            val hardwareBassBoost = activeEqProfile.bassBoostStrength
                .coerceIn(0, 1_000) / 1_000f
            (1f - maxOf(lowBandBoost * 0.20f, hardwareBassBoost * 0.45f))
                .coerceIn(0.55f, 1f)
        }
    }

    LaunchedEffect(
        activeEqProfile,
        audioHwState.attachedSessionId,
        audioHwState.currentOutput,
        eqBassMix
    ) {
        if (audioHwState.attachedSessionId > 0) {
            container.audioEffectsManager.applyProfile(activeEqProfile)
            container.playbackController.setDefaultSoundEnhancement(
                enabled = true,
                outputTarget = audioHwState.currentOutput,
                eqBassMix = eqBassMix
            )
        }
    }

    // Deferred PlaybackService connection on normal cold launch so Frame 1 renders cleanly first
    LaunchedEffect(initialExternalAudioUri) {
        if (StartupLogic.shouldDeferPlaybackConnect(initialExternalAudioUri != null)) {
            withFrameNanos { }
            container.playbackController.connect()
        }
    }

    // Register debounced MediaStore observer & trigger lightweight incremental sync slightly after Frame 1
    // so cached Room data renders immediately without MediaStore binder contention.
    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) {
            withFrameNanos { }
            container.scanner.registerObserver()
            libraryViewModel.syncIfNeeded()
        }
    }
    DisposableEffect(hasAudioPermission) {
        onDispose {
            container.scanner.unregisterObserver()
        }
    }

    val lyricsTreeUriStr by container.preferences.lyricsTreeUriFlow.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(lyricsTreeUriStr) {
        container.lyricsRepository.setLyricsDirectoryUri(lyricsTreeUriStr?.let { Uri.parse(it) })
    }

    // Restore last playing queue on cold launch when preference is enabled and no external intent overrides it
    LaunchedEffect(library.isLoaded, customization.playbackPrefs.resumePreviousQueueOnLaunch, initialExternalAudioUri) {
        if (library.isLoaded && customization.playbackPrefs.resumePreviousQueueOnLaunch && initialExternalAudioUri == null) {
            container.playbackController.restoreLastQueueIfIdle()
        }
    }

    // Handle external VIEW audio intent
    LaunchedEffect(initialExternalAudioUri) {
        initialExternalAudioUri?.let { uri ->
            container.playbackController.playSingleUri(uri, "Audio File")
        }
    }

    // Load local lyrics on track change. Online lookup is opt-in from the Lyrics panel only.
    var currentLyrics by remember { mutableStateOf<TrackLyrics?>(null) }
    var onlineLyricsLoadingForTrackId by remember { mutableStateOf<Long?>(null) }
    var onlineLyricsAlternatives by remember { mutableStateOf<List<OnlineLyricsCandidate>>(emptyList()) }
    var onlineLyricsSearchLoading by remember { mutableStateOf(false) }
    LaunchedEffect(playbackMeta.currentTrack?.id) {
        val t = playbackMeta.currentTrack
        currentLyrics = null
        onlineLyricsLoadingForTrackId = null
        onlineLyricsAlternatives = emptyList()
        onlineLyricsSearchLoading = false
        currentLyrics = if (t != null) container.lyricsRepository.loadLyricsForTrack(t) else null
    }

    // Navigation & Explicit Back-Stack UI State (restored from SavedStateHandle)
    val primaryItems = remember(customization.navConfig.items) {
        NavigationLogic.primaryItems(customization.navConfig)
    }
    var activeDestination by rememberSaveable {
        val restored = libraryViewModel.savedDestinationName()
            ?.let { name -> runCatching { NavDestinationId.valueOf(name) }.getOrNull() }
        mutableStateOf(restored ?: customization.navConfig.defaultDestination)
    }
    var navHistory by rememberSaveable(stateSaver = navHistorySaver) {
        mutableStateOf(emptyList())
    }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showNavEditor by remember { mutableStateOf(false) }
    var trackForPlaylist by remember { mutableStateOf<List<Track>?>(null) }
    var trackForMetadata by remember { mutableStateOf<Track?>(null) }
    var pendingExportPlaylist by remember { mutableStateOf<Pair<Playlist, List<Track>>?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val pagerState = rememberPagerState(
        initialPage = primaryItems.indexOfFirst { it.id == activeDestination }.coerceAtLeast(0),
        pageCount = { primaryItems.size }
    )
    // Preserve saveable UI state by destination ID without eagerly composing every tab.
    val destinationStateHolder = rememberSaveableStateHolder()
    val meowAiScreenState = rememberMeowAiScreenState()

    // Keep activeDestination + navHistory aligned with pager swipes
    LaunchedEffect(pagerState.currentPage, primaryItems) {
        primaryItems.getOrNull(pagerState.currentPage)?.let { item ->
            if (item.id != activeDestination) {
                navHistory = NavigationLogic.pushDestination(navHistory, activeDestination, item.id)
                activeDestination = item.id
                libraryViewModel.recordActiveDestination(item.id)
            }
        }
    }

    // Explicit priority Android Back stack (enables Predictive Back at true root)
    val backTarget = remember(navHistory, activeDestination, customization.navConfig.defaultDestination) {
        NavigationLogic.resolveBackTarget(navHistory, activeDestination, customization.navConfig.defaultDestination)
    }
    val hasInternalBackDestination = trackForPlaylist != null ||
        trackForMetadata != null ||
        showMoreSheet ||
        showNowPlaying ||
        showNavEditor ||
        showEqualizer ||
        backTarget != null

    BackHandler(enabled = hasInternalBackDestination) {
        when {
            trackForPlaylist != null -> trackForPlaylist = null
            trackForMetadata != null -> trackForMetadata = null
            showMoreSheet -> showMoreSheet = false
            showNowPlaying -> showNowPlaying = false
            showNavEditor -> showNavEditor = false
            showEqualizer -> showEqualizer = false
            backTarget != null -> {
                val (prevDest, remainingHistory) = backTarget
                navHistory = remainingHistory
                activeDestination = prevDest
                libraryViewModel.recordActiveDestination(prevDest)
                val idx = primaryItems.indexOfFirst { it.id == prevDest }
                if (idx >= 0) {
                    scope.launch { pagerState.animateScrollToPage(idx) }
                }
            }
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
                res.onSuccess {
                    // Restored folder exclusions are app-owned filters, so MediaStore
                    // generation tracking cannot detect this change on its own.
                    container.scanner.scanLibrary(forceFullRescan = true)
                }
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
                val res = container.playlistExporter.importM3uFromUri(uri, library.allTracks)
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
        val current = playbackMeta.currentTrack
        if (uri != null && current != null) {
            scope.launch {
                val res = container.lyricsRepository.importLyricsFromUri(current.id, uri)
                res.onSuccess { loaded -> currentLyrics = loaded }
                    .onFailure { statusMessage = "Lyrics import failed: ${it.localizedMessage}" }
            }
        }
    }

    val pickLyricsFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            container.lyricsRepository.persistDirectoryPermission(uri)
            scope.launch {
                container.preferences.setLyricsTreeUri(uri.toString())
                statusMessage = "Lyrics folder saved"
                playbackMeta.currentTrack?.let { t ->
                    currentLyrics = container.lyricsRepository.loadLyricsForTrack(t)
                }
            }
        }
    }

    val toggleFavorite: (Track) -> Unit = remember(scope, container) {
        { track ->
            scope.launch(Dispatchers.IO) {
                val dao = container.database.trackDao()
                val cur = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
                dao.upsertUserMeta(cur.copy(isFavorite = !cur.isFavorite))
            }
        }
    }

    val toggleHide: (Track) -> Unit = remember(scope, container) {
        { track ->
            scope.launch(Dispatchers.IO) {
                val dao = container.database.trackDao()
                val cur = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
                dao.upsertUserMeta(cur.copy(isHidden = !cur.isHidden))
            }
        }
    }

    val navigateTo: (NavDestinationId) -> Unit = remember(primaryItems, scope, pagerState, activeDestination, navHistory) {
        { dest ->
            when (dest) {
                NavDestinationId.EQUALIZER -> showEqualizer = true
                else -> {
                    if (dest != activeDestination) {
                        navHistory = NavigationLogic.pushDestination(navHistory, activeDestination, dest)
                        activeDestination = dest
                        libraryViewModel.recordActiveDestination(dest)
                    }
                    val idx = primaryItems.indexOfFirst { it.id == dest }
                    if (idx >= 0) {
                        scope.launch { pagerState.animateScrollToPage(idx) }
                    }
                }
            }
            showMoreSheet = false
        }
    }

    val renderDestination: @Composable (NavDestinationId) -> Unit = { dest ->
        when (dest) {
            NavDestinationId.HOME -> HomeScreen(
                tracks = library.visibleTracks,
                recentlyPlayed = library.recentlyPlayed,
                recentlyAdded = library.recentlyAdded,
                favorites = library.favorites.take(12),
                mostPlayed = library.mostPlayed,
                albums = library.albums,
                artists = library.artists,
                playlists = playlists,
                currentTrack = playbackMeta.currentTrack,
                scanState = scanState,
                hasAudioPermission = hasAudioPermission,
                isLibraryLoaded = library.isLoaded,
                onRequestPermission = {
                    val perms = buildList {
                        add(audioPermission)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    permissionLauncher.launch(perms)
                },
                onRescan = { libraryViewModel.forceFullRescan() },
                onPlayTrack = { list, idx, shuffle ->
                    container.playbackController.playTracks(list, idx, shuffle)
                },
                onNavigate = navigateTo,
                onOpenNavEditor = { showNavEditor = true },
                onOpenAlbum = { album -> container.playbackController.playTracks(album.tracks, 0, false) }
            )
            NavDestinationId.SONGS -> SongsScreen(
                tracks = library.visibleTracks,
                currentTrackId = playbackMeta.currentTrack?.id,
                sortOrder = songSort,
                isLibraryLoaded = library.isLoaded,
                savedScrollTrackId = libraryViewModel.savedSongsScrollTrackId(),
                onSaveScrollTrackId = { trackId -> libraryViewModel.recordSongsScrollTrackId(trackId) },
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
                albums = library.albums,
                currentTrackId = playbackMeta.currentTrack?.id,
                isLibraryLoaded = library.isLoaded,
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
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
            )
            NavDestinationId.ARTISTS -> ArtistsScreen(
                artists = library.artists,
                currentTrackId = playbackMeta.currentTrack?.id,
                isLibraryLoaded = library.isLoaded,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
            )
            NavDestinationId.GENRES -> GenresScreen(
                genres = library.genres,
                currentTrackId = playbackMeta.currentTrack?.id,
                isLibraryLoaded = library.isLoaded,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
            )
            NavDestinationId.FOLDERS -> FoldersScreen(
                folders = library.folders,
                currentTrackId = playbackMeta.currentTrack?.id,
                isLibraryLoaded = library.isLoaded,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
                onExcludeFolder = { path ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().excludeFolder(ExcludedFolderEntity(path))
                        // Folder filters are app-owned preferences, not MediaStore changes.
                        // A generation-only sync can therefore skip reconciliation completely.
                        container.scanner.scanLibrary(forceFullRescan = true)
                    }
                }
            )
            NavDestinationId.PLAYLISTS -> PlaylistsScreen(
                tracks = library.visibleTracks,
                trackMap = library.trackMap,
                playlists = playlists,
                currentTrackId = playbackMeta.currentTrack?.id,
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
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
            )
            NavDestinationId.FAVORITES -> FavoritesScreen(
                tracks = library.favorites,
                currentTrackId = playbackMeta.currentTrack?.id,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onToggleFavorite = toggleFavorite,
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide,
            )
            NavDestinationId.SEARCH -> SearchScreen(
                tracks = library.visibleTracks,
                albums = library.albums,
                artists = library.artists,
                genres = library.genres,
                folders = library.folders,
                playlists = playlists,
                recentSearches = recentSearches,
                currentTrackId = playbackMeta.currentTrack?.id,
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
                onAddToPlaylist = { trackForPlaylist = listOf(it) },
                onEditMetadata = { trackForMetadata = it },
                searchIndex = library.searchIndex,
                onPlayNext = { container.playbackController.addNext(it) },
                onToggleHide = toggleHide
            )
            NavDestinationId.QUEUE -> QueueScreen(
                queue = playbackMeta.queue,
                currentIndex = playbackMeta.currentQueueIndex,
                savedQueues = savedQueues,
                onPlayAtIndex = { idx -> container.playbackController.playTracks(playbackMeta.queue, idx, false) },
                onMoveItem = { from, to -> container.playbackController.moveQueueItem(from, to) },
                onRemoveAt = { idx -> container.playbackController.removeFromQueue(idx) },
                onClearQueue = { container.playbackController.clearQueue() },
                onSaveQueueSnapshot = { name ->
                    scope.launch {
                        val posMs = container.playbackController.progressState.value.positionMs
                        val trackIds = playbackMeta.queue.map { it.id }
                        if (trackIds.isNotEmpty()) {
                            container.queueRepository.saveQueue(
                                NamedQueue(
                                    id = "queue_${System.currentTimeMillis()}",
                                    name = name,
                                    trackIds = trackIds,
                                    originalTrackIds = trackIds,
                                    currentIndex = playbackMeta.currentQueueIndex.coerceIn(0, trackIds.lastIndex),
                                    currentPositionMs = posMs,
                                    isShuffled = playbackMeta.isShuffled,
                                    repeatMode = playbackMeta.repeatMode,
                                    sourceLabel = "Saved Snapshot"
                                )
                            )
                            statusMessage = "Saved queue \"$name\""
                        }
                    }
                },
                onSaveQueueAsPlaylist = { name ->
                    scope.launch(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        val id = container.database.playlistDao().insertPlaylist(
                            PlaylistEntity(name = name, createdAtMs = now, updatedAtMs = now)
                        )
                        container.database.playlistDao().replacePlaylistTracks(id, playbackMeta.queue.map { it.id }, now)
                        statusMessage = "Saved queue as playlist \"$name\""
                    }
                },
                onSwitchSavedQueue = { sq ->
                    container.playbackController.restoreQueue(sq, autoPlay = true)
                    statusMessage = "Restored queue \"${sq.name}\""
                },
                onDeleteSavedQueue = { qid ->
                    scope.launch { container.queueRepository.deleteQueue(qid) }
                }
            )
            NavDestinationId.SETTINGS -> SettingsScreen(
                customization = customization,
                customPresets = customPresets,
                excludedFolders = excludedFolders,
                duplicateCount = library.duplicateGroups.size,
                performanceLabel = performanceProfile.label,
                visualizerStatusLabel = playbackMeta.visualizerStatus.displayLabel,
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
                onRescanLibrary = { libraryViewModel.forceFullRescan() },
                onRemoveExcludedFolder = { path ->
                    scope.launch(Dispatchers.IO) {
                        container.database.extrasDao().removeExcludedFolder(path)
                        // Re-index unchanged MediaStore rows so previously excluded tracks return.
                        container.scanner.scanLibrary(forceFullRescan = true)
                    }
                },
                onExportBackup = { exportBackupLauncher.launch("meow-melody-backup.json") },
                onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                onClearArtworkCache = {
                    context.imageLoader.memoryCache?.clear()
                    ArtworkPaletteCache.clear()
                    statusMessage = "Artwork memory & lighting palette cache cleared"
                },
                lyricsFolderLabel = lyricsTreeUriStr?.substringAfterLast("%3A")?.substringAfterLast('/')?.ifBlank { "Selected" } ?: "Not selected",
                onPickLyricsFolder = { pickLyricsFolderLauncher.launch(null) },
                onClearLyricsFolder = {
                    scope.launch {
                        container.preferences.setLyricsTreeUri(null)
                        container.lyricsRepository.setLyricsDirectoryUri(null)
                        statusMessage = "Lyrics folder cleared"
                    }
                },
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
                        container.playbackController.setBalanceAndMono(prefs.stereoBalance, prefs.monoAudio)
                    }
                },
                onBack = { navigateTo(NavDestinationId.SETTINGS) }
            )
            NavDestinationId.MEOW_AI -> MeowAiScreen(
                tracks = library.visibleTracks,
                currentTrack = playbackMeta.currentTrack,
                aiCoordinator = container.aiCoordinator,
                screenState = meowAiScreenState,
                onPlayTracks = { list, idx, shuffle -> container.playbackController.playTracks(list, idx, shuffle) },
                onAddToQueue = { container.playbackController.addToQueue(it) },
                onSavePlaylist = { name, list ->
                    scope.launch(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        val id = container.database.playlistDao().insertPlaylist(
                            PlaylistEntity(name = name, createdAtMs = now, updatedAtMs = now)
                        )
                        container.database.playlistDao().replacePlaylistTracks(id, list.map { it.id }, now)
                    }
                },
                onStatusMessage = { msg -> statusMessage = msg }
            )
            NavDestinationId.MORE -> MoreDirectoryScreen(
                navConfig = customization.navConfig,
                onSelectDestination = navigateTo,
                onOpenNavEditor = { showNavEditor = true }
            )
        }
    }

    // Root container with SINGLE shared GlobalReactiveBackground rendered behind all app screens
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GlobalReactiveBackground(
                artworkUri = playbackMeta.currentTrack?.artworkUri,
                visualizerEngine = container.visualizerEngine,
                settings = customization.globalBackground,
                performanceProfile = performanceProfile,
                globalReducedMotion = customization.animationSettings.reducedMotion,
                onConsumerDemandChanged = { active ->
                    container.playbackController.setGlobalBackgroundConsumerActive(active)
                },
                modifier = Modifier.fillMaxSize()
            )

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth >= 700.dp || customization.navConfig.placement == NavPlacement.SIDE_RAIL
                val showTopNav = !isWideScreen && customization.navConfig.placement == NavPlacement.TOP_HORIZONTAL
                val inPrimary = primaryItems.any { it.id == activeDestination }

                val systemBars = WindowInsets.systemBars
                val containerWidthPx = with(density) { maxWidth.toPx() }
                val containerHeightPx = with(density) { maxHeight.toPx() }
                val insetLeftPx = systemBars.getLeft(density, layoutDirection).toFloat() +
                    if (isWideScreen) with(density) { 86.dp.toPx() } else 0f
                val insetRightPx = systemBars.getRight(density, layoutDirection).toFloat()
                val insetTopPx = systemBars.getTop(density).toFloat() +
                    if (showTopNav) with(density) { (customization.navConfig.heightDp + 24f).dp.toPx() } else 0f
                val insetBottomPx = systemBars.getBottom(density).toFloat() +
                    if (!isWideScreen && !showTopNav) with(density) { (customization.navConfig.heightDp + 20f).dp.toPx() } else 0f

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
                                        // Keep pages lazy for low-memory devices. Stable keys restore the
                                        // correct destination state even when tabs are reordered.
                                        beyondViewportPageCount = 0,
                                        key = { page ->
                                            primaryItems.getOrNull(page)?.id?.name ?: "page_$page"
                                        },
                                        userScrollEnabled = customization.navConfig.swipeNavigationEnabled,
                                        modifier = Modifier.fillMaxSize()
                                    ) { page ->
                                        val dest = primaryItems.getOrNull(page)?.id ?: NavDestinationId.HOME
                                        destinationStateHolder.SaveableStateProvider(dest.name) {
                                            renderDestination(dest)
                                        }
                                    }
                                } else {
                                    destinationStateHolder.SaveableStateProvider(activeDestination.name) {
                                        renderDestination(activeDestination)
                                    }
                                }
                            }
                        }

                        // Bottom Overlay: Finger-Following Pill Navigation Bar only (mini-player completely removed)
                        if (!isWideScreen && !showTopNav) {
                            PillNavigationBar(
                                config = customization.navConfig,
                                selectedDestination = activeDestination,
                                onSelectDestination = navigateTo,
                                onOpenMore = { showMoreSheet = true },
                                pagerPositionOverride = if (inPrimary && customization.navConfig.swipeNavigationEnabled) {
                                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                                } else null,
                                animationsEnabled = customization.animationSettings.enabled && !customization.animationSettings.reducedMotion,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(bottom = if (customization.navConfig.placement == NavPlacement.BOTTOM) 0.dp else 10.dp)
                            )
                        }
                    }
                }

                // Compact freely draggable Floating Music Button (single global replacement for the old mini-player)
                if (playbackMeta.currentTrack != null && !showNowPlaying && customization.floatingButton.enabled) {
                    FloatingMusicButton(
                        metadataState = playbackMeta,
                        progressFlow = if (customization.floatingButton.showProgressRing) container.playbackController.progressState else null,
                        settings = customization.floatingButton,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        insetLeftPx = insetLeftPx,
                        insetRightPx = insetRightPx,
                        insetTopPx = insetTopPx,
                        insetBottomPx = insetBottomPx,
                        onOpenNowPlaying = { showNowPlaying = true },
                        onPersistPosition = { normX, normY ->
                            scope.launch {
                                container.preferences.updateCustomization { cur ->
                                    cur.copy(
                                        floatingButton = cur.floatingButton.copy(
                                            normalizedX = normX,
                                            normalizedY = normY
                                        )
                                    )
                                }
                            }
                        }
                    )
                }
            }

            // Full-Screen Now Playing Sheet
            AnimatedVisibility(
                visible = showNowPlaying && playbackMeta.currentTrack != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                NowPlayingScreen(
                    metadataState = playbackMeta,
                    progressFlow = container.playbackController.progressState,
                    lyrics = currentLyrics,
                    visualizerEngine = container.visualizerEngine,
                    performanceProfile = performanceProfile,
                    onSetVisualizerActive = { active -> container.playbackController.setVisualizerActive(active) },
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
                    isOnlineLyricsLoading = onlineLyricsLoadingForTrackId == playbackMeta.currentTrack?.id,
                    onFetchOnlineLyrics = {
                        val target = playbackMeta.currentTrack
                        if (target != null && currentLyrics == null && onlineLyricsLoadingForTrackId != target.id) {
                            onlineLyricsLoadingForTrackId = target.id
                            scope.launch {
                                val remote = runCatching {
                                    container.lyricsRepository.loadOnlineLyricsForTrack(target)
                                }.getOrNull()
                                if (playbackMeta.currentTrack?.id == target.id) {
                                    if (remote != null) {
                                        currentLyrics = remote
                                        onlineLyricsAlternatives = emptyList()
                                    } else {
                                        // Exact title lookup failed or was ambiguous. Offer user-selectable
                                        // title-based alternatives rather than applying a guessed version.
                                        onlineLyricsSearchLoading = true
                                        val alternatives = runCatching {
                                            container.lyricsRepository.searchOnlineLyrics(target)
                                        }.getOrDefault(emptyList())
                                        onlineLyricsSearchLoading = false

                                        if (playbackMeta.currentTrack?.id == target.id) {
                                            onlineLyricsAlternatives = alternatives
                                            if (alternatives.isEmpty()) {
                                                statusMessage = "No exact title match or alternative lyrics are currently available."
                                            }
                                        }
                                    }
                                }
                                if (onlineLyricsLoadingForTrackId == target.id) {
                                    onlineLyricsLoadingForTrackId = null
                                }
                            }
                        }
                    },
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
                    onCancelSleepTimer = { container.playbackController.cancelSleepTimer() },
                    onSearchOnlineAlternatives = {
                        val target = playbackMeta.currentTrack
                        if (target != null && !onlineLyricsSearchLoading) {
                            onlineLyricsSearchLoading = true
                            scope.launch {
                                onlineLyricsAlternatives = runCatching { container.lyricsRepository.searchOnlineLyrics(target) }.getOrDefault(emptyList())
                                onlineLyricsSearchLoading = false
                                if (onlineLyricsAlternatives.isEmpty()) statusMessage = "No alternative lyrics were found or the provider is temporarily unavailable."
                            }
                        }
                    },
                    onlineLyricsAlternatives = onlineLyricsAlternatives,
                    isSearchingOnlineAlternatives = onlineLyricsSearchLoading,
                    onSelectOnlineAlternative = { candidate ->
                        val target = playbackMeta.currentTrack
                        if (target != null) {
                            scope.launch {
                                val selected = container.lyricsRepository.loadOnlineLyricsById(target, candidate.id)
                                if (selected != null && playbackMeta.currentTrack?.id == target.id) {
                                    currentLyrics = selected
                                    statusMessage = "Selected ${candidate.trackName} lyrics."
                                } else {
                                    statusMessage = "Unable to load that lyrics version."
                                }
                            }
                        }
                    }
                )
            }

            // Full-Screen Navigation Editor
            AnimatedVisibility(
                visible = showNavEditor,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.25f))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.25f))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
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
                                container.playbackController.setBalanceAndMono(prefs.stereoBalance, prefs.monoAudio)
                            }
                        },
                        onBack = { showEqualizer = false }
                    )
                }
            }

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

            trackForPlaylist?.let { targets ->
                AddToPlaylistDialog(
                    trackTitle = targets.singleOrNull()?.title ?: "${targets.size} selected songs",
                    playlists = playlists,
                    onSelectPlaylist = { playlistId ->
                        scope.launch(Dispatchers.IO) {
                            val dao = container.database.playlistDao()
                            val existing = dao.getEntries(playlistId).map { it.trackId }
                            val selectedIds = targets.map { it.id }
                            dao.replacePlaylistTracks(playlistId, existing + selectedIds, System.currentTimeMillis())
                            statusMessage = if (targets.size == 1) {
                                "Added \"${targets.first().title}\" to playlist"
                            } else {
                                "Added ${targets.size} songs to playlist"
                            }
                        }
                        trackForPlaylist = null
                    },
                    onCreatePlaylist = { name ->
                        scope.launch(Dispatchers.IO) {
                            val now = System.currentTimeMillis()
                            val newId = container.database.playlistDao().insertPlaylist(
                                PlaylistEntity(name = name, createdAtMs = now, updatedAtMs = now)
                            )
                            container.database.playlistDao().replacePlaylistTracks(newId, targets.map { it.id }, now)
                        }
                    },
                    onDismiss = { trackForPlaylist = null }
                )
            }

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

            // Keep the particle layer exclusive to Home. Full-screen playback, EQ, other
            // destinations, and blocking navigation/dialog surfaces must not display it.
            val showAudioReactiveParticles = activeDestination == NavDestinationId.HOME &&
                !showNowPlaying &&
                !showEqualizer &&
                !showMoreSheet &&
                !showNavEditor &&
                trackForPlaylist == null &&
                trackForMetadata == null

            AudioReactiveParticleOverlay(
                visualizerEngine = container.visualizerEngine,
                performanceProfile = performanceProfile,
                visible = showAudioReactiveParticles,
                isPlaying = playbackMeta.isPlaying,
                animationsEnabled = customization.animationSettings.enabled,
                reducedMotion = customization.animationSettings.reducedMotion ||
                    customization.globalBackground.reducedMotion,
                onConsumerDemandChanged = { active ->
                    container.playbackController.setAppParticlesConsumerActive(active)
                },
                modifier = Modifier.fillMaxSize()
            )

            // Keep snowfall independent from playback and from the audio-reactive particle layer.
            // It remains visible on regular destinations only and keeps its existing behavior.
            SnowParticleOverlay(
                performanceProfile = performanceProfile,
                visible = !showNowPlaying,
                animationsEnabled = customization.animationSettings.enabled,
                reducedMotion = customization.animationSettings.reducedMotion,
                modifier = Modifier.fillMaxSize()
            )

            // Dismissible playback error banner surfaced from PlaybackService / PlaybackController
            playbackMeta.errorMessage?.let { errMsg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errMsg,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { container.playbackController.dismissError() }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
