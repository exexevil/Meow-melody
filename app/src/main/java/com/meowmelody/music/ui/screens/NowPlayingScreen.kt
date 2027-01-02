package com.meowmelody.music.ui.screens

import android.os.Build

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.AnimatedLightingMode
import com.meowmelody.music.domain.DoubleTapArtworkAction
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.PlaybackMetadataState
import com.meowmelody.music.domain.PlaybackProgressState
import com.meowmelody.music.domain.PlayerLayoutStyle
import com.meowmelody.music.domain.PlayerThemeStyle
import com.meowmelody.music.domain.RepeatMode as PlayerRepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import com.meowmelody.music.library.OnlineLyricsCandidate
import com.meowmelody.music.domain.VisualizerStatus
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.CustomSeekBar
import com.meowmelody.music.ui.components.RatingStars
import com.meowmelody.music.ui.components.PlayerVolumeControl
import com.meowmelody.music.ui.components.VisualizerCanvas
import com.meowmelody.music.ui.lighting.ArtworkPaletteCache
import com.meowmelody.music.ui.lighting.LightingMath
import com.meowmelody.music.ui.lighting.rememberSystemLightingConstraints
import com.meowmelody.music.ui.theme.KawaiiPlayerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior
import com.meowmelody.music.ui.scroll.resolveLyricsFocusScrollDelta
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    metadataState: PlaybackMetadataState,
    progressFlow: StateFlow<PlaybackProgressState>,
    lyrics: TrackLyrics?,
    visualizerEngine: AudioVisualizerEngine,
    performanceProfile: PerformanceProfile,
    onSetVisualizerActive: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onRateTrack: (Track, Int) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onEditMetadata: (Track) -> Unit,
    onSaveLyrics: (Long, String, Long) -> Unit,
    onAdjustLyricsOffset: (Long, Long) -> Unit,
    onImportLyrics: () -> Unit,
    onFetchOnlineLyrics: () -> Unit,
    isOnlineLyricsLoading: Boolean,
    onAddBookmark: (Long, Long, String) -> Unit,
    onSetSleepDuration: (Long) -> Unit,
    onSetSleepEndOfTrack: () -> Unit,
    onSetSleepTrackCount: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onSearchOnlineAlternatives: () -> Unit = {},
    onlineLyricsAlternatives: List<OnlineLyricsCandidate> = emptyList(),
    isSearchingOnlineAlternatives: Boolean = false,
    onSelectOnlineAlternative: (OnlineLyricsCandidate) -> Unit = {}
) {
    val track = metadataState.currentTrack ?: return
    val context = LocalContext.current
    val custom = LocalMeowCustomization.current
    val playerCfg = custom.playerSettings
    val bgCfg = custom.globalBackground
    val accent = LocalMeowAccent.current
    val isDarkBackdrop = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val sysConstraints = rememberSystemLightingConstraints()
    var artworkHaloColor by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(track.artworkUri, playerCfg.dynamicArtworkColors, bgCfg.lightingMode, bgCfg.artworkHaloEnabled, isDarkBackdrop) {
        if (playerCfg.dynamicArtworkColors && bgCfg.lightingMode != AnimatedLightingMode.OFF && !track.artworkUri.isNullOrBlank()) {
            artworkHaloColor = ArtworkPaletteCache.getOrExtract(context, track.artworkUri, isDarkBackdrop)?.primary
        } else {
            artworkHaloColor = null
        }
    }
    val effectiveAccent = artworkHaloColor ?: accent
    // This spec controls static layout/visibility and device-tier decisions. Keep it independent
    // from the high-frequency visualizer feature stream; reactive beat data is consumed by the
    // dedicated visualizer/background draw layers instead of recomposing the whole player.
    val lightingSpec = remember(
        bgCfg,
        metadataState.isPlaying,
        performanceProfile.tier,
        performanceProfile.fullPerformanceMode,
        custom.animationSettings.reducedMotion,
        sysConstraints.systemAnimatorDisabled,
        sysConstraints.isPowerSaveMode
    ) {
        LightingMath.resolveLightingFrameSpec(
            mode = bgCfg.lightingMode,
            lightingIntensity = bgCfg.lightingIntensity,
            backgroundEnabled = bgCfg.enabled,
            baseOpacity = bgCfg.opacity,
            isPlaying = metadataState.isPlaying,
            audioEnergy = 0f,
            beatPulse = 0f,
            deviceTier = performanceProfile.tier,
            requestedFps = if (performanceProfile.fullPerformanceMode) 60 else bgCfg.targetFps,
            lowPowerMode = bgCfg.lowPowerMode && !performanceProfile.fullPerformanceMode,
            reducedMotion = custom.animationSettings.reducedMotion || bgCfg.reducedMotion || sysConstraints.systemAnimatorDisabled,
            batterySaverActive = sysConstraints.isPowerSaveMode,
            respectBatterySaver = bgCfg.respectBatterySaver,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    var showLyrics by remember { mutableStateOf(false) }
    var showLyricsEditor by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    val toggleLyrics: () -> Unit = {
        val opening = !showLyrics
        showLyrics = opening
        if (opening && lyrics == null) onFetchOnlineLyrics()
    }

    val wantsLiveVisualizer = playerCfg.visualizer.enabled && !showLyrics

    // The shared engine is configured at the app root so this screen only controls visibility/demand.
    // Activate Media3 PCM capture (and disable audio offload) strictly while visible & active
    DisposableEffect(wantsLiveVisualizer, metadataState.isPlaying) {
        val active = wantsLiveVisualizer
        onSetVisualizerActive(active)
        visualizerEngine.setPlaying(metadataState.isPlaying)
        onDispose {
            onSetVisualizerActive(false)
        }
    }

    if (playerCfg.themeStyle == PlayerThemeStyle.KAWAII_ANIME) {
        KawaiiPlayerTheme {
            KawaiiNowPlayingContent(
                track = track,
                metadataState = metadataState,
                progressFlow = progressFlow,
                lyrics = lyrics,
                playerCfg = playerCfg,
                bgCfg = bgCfg,
                lightingSpec = lightingSpec,
                visualizerEngine = visualizerEngine,
                performanceProfile = performanceProfile,
                globalReducedMotion = custom.animationSettings.reducedMotion,
                showLyrics = showLyrics,
                onToggleLyrics = toggleLyrics,
                onFetchOnlineLyrics = onFetchOnlineLyrics,
                isOnlineLyricsLoading = isOnlineLyricsLoading,
                onSearchOnlineAlternatives = onSearchOnlineAlternatives,
                onlineLyricsAlternatives = onlineLyricsAlternatives,
                isSearchingOnlineAlternatives = isSearchingOnlineAlternatives,
                onSelectOnlineAlternative = onSelectOnlineAlternative,
                onEditLyrics = { showLyricsEditor = true },
                onImportLyrics = onImportLyrics,
                onAdjustLyricsOffset = onAdjustLyricsOffset,
                onShowSleepDialog = { showSleepDialog = true },
                onCollapse = onCollapse,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeek = onSeek,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleFavorite = onToggleFavorite,
                onRateTrack = onRateTrack,
                onOpenQueue = onOpenQueue,
                onOpenEqualizer = onOpenEqualizer,
                onEditMetadata = onEditMetadata,
                onAddBookmark = onAddBookmark
            )
        }
    } else {
        val isGlass = playerCfg.layoutStyle == PlayerLayoutStyle.GLASS
        val isMinimal = playerCfg.layoutStyle == PlayerLayoutStyle.MINIMAL
        val isCompact = playerCfg.layoutStyle == PlayerLayoutStyle.COMPACT
        val isEditorial = playerCfg.layoutStyle == PlayerLayoutStyle.EDITORIAL_BLUR
        val isStudio = playerCfg.layoutStyle == PlayerLayoutStyle.STUDIO
        val isGradient = playerCfg.layoutStyle == PlayerLayoutStyle.GRADIENT || playerCfg.layoutStyle == PlayerLayoutStyle.DYNAMIC_ARTWORK
        val isClassic = playerCfg.layoutStyle == PlayerLayoutStyle.CLASSIC

        Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (playerCfg.swipeDownToCollapse) {
                    Modifier.pointerInput(Unit) {
                        var dy = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dy > 160f) onCollapse()
                                dy = 0f
                            },
                            onDragCancel = { dy = 0f },
                            onVerticalDrag = { _, dragAmount -> dy += dragAmount }
                        )
                    }
                } else Modifier
            )
    ) {
        // Adaptive backdrop: live blur only on capable API 31+ devices; fast gradient scrim on low-RAM/realme C31
        if (playerCfg.blurredArtworkBackground && !isMinimal && !track.artworkUri.isNullOrBlank()) {
            if (performanceProfile.enableLiveBlur) {
                ArtworkImage(
                    artworkUri = track.artworkUri,
                    contentDescription = "",
                    cornerRadius = 0.dp,
                    sizePx = 192,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(if (isEditorial) 36.dp else 52.dp)
                        .alpha(if (isEditorial) 0.42f else 0.26f)
                )
            } else {
                // Fast atmospheric gradient tint replacing expensive full-screen RenderEffect blur
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.30f),
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                )
            }
        }

        // Layout-aware tonal scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    when {
                        isGradient -> Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.32f), MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                        )
                        isMinimal -> Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
                        )
                        else -> Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.22f), MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                        )
                    }
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Collapse player", modifier = Modifier.size(30.dp))
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (showLyrics) "LYRICS" else "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                    Text(
                        text = if (wantsLiveVisualizer && metadataState.visualizerStatus == VisualizerStatus.OFFLOADED) {
                            "${playerCfg.layoutStyle.displayName} • Offloaded"
                        } else {
                            playerCfg.layoutStyle.displayName
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                PlayerVolumeControl(
                    accent = accent,
                    buttonSurface = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    buttonTint = MaterialTheme.colorScheme.onBackground,
                    panelSurface = MaterialTheme.colorScheme.surface,
                    panelBorder = accent.copy(alpha = 0.22f),
                    primaryText = MaterialTheme.colorScheme.onSurface,
                    secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = { showSleepDialog = true }) {
                    Icon(
                        Icons.Rounded.Timer,
                        contentDescription = "Sleep timer",
                        tint = if (metadataState.sleepTimerMode != SleepTimerMode.OFF) accent else MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 14.dp))

            // Artwork OR Lyrics Panel
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(targetState = showLyrics, label = "np_panel") { lyricsOpen ->
                    if (lyricsOpen) {
                        LyricsPanel(
                            lyrics = lyrics,
                            allowBlur = true,
                            progressFlow = progressFlow,
                            onSeek = onSeek,
                            onEdit = { showLyricsEditor = true },
                            onImport = onImportLyrics,
                            onFindOnline = onFetchOnlineLyrics,
                            isOnlineLoading = isOnlineLyricsLoading,
                            onAdjustOffset = { delta -> onAdjustLyricsOffset(track.id, delta) },
                            onSearchAlternatives = onSearchOnlineAlternatives,
                            searchResults = onlineLyricsAlternatives,
                            isSearchingAlternatives = isSearchingOnlineAlternatives,
                            onSelectAlternative = onSelectOnlineAlternative
                        )
                    } else {
                        val artFraction = when {
                            isCompact -> 0.68f
                            playerCfg.layoutStyle == PlayerLayoutStyle.LARGE_ARTWORK -> 0.96f
                            isClassic -> 0.80f
                            else -> (0.88f * playerCfg.artworkScale).coerceIn(0.6f, 0.98f)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(artFraction)
                                .aspectRatio(1f)
                                .then(
                                    if (bgCfg.artworkHaloEnabled && lightingSpec.enabled) {
                                        Modifier.background(
                                            Brush.radialGradient(
                                                colors = listOf(
                                                    effectiveAccent.copy(alpha = lightingSpec.artworkHaloAlpha),
                                                    Color.Transparent
                                                )
                                            ),
                                            shape = RoundedCornerShape(playerCfg.artworkCornerRadiusDp.dp + 14.dp)
                                        )
                                    } else Modifier
                                )
                                .padding(if (bgCfg.artworkHaloEnabled && lightingSpec.enabled) 6.dp else 0.dp)
                                .then(
                                    if (playerCfg.swipeArtworkToSkip) {
                                        Modifier.pointerInput(track.id) {
                                            var dx = 0f
                                            detectHorizontalDragGestures(
                                                onDragEnd = {
                                                    if (dx < -90f) onNext() else if (dx > 90f) onPrevious()
                                                    dx = 0f
                                                },
                                                onDragCancel = { dx = 0f },
                                                onHorizontalDrag = { _, dragAmount -> dx += dragAmount }
                                            )
                                        }
                                    } else Modifier
                                )
                                .pointerInput(track.id, playerCfg.doubleTapAction) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            when (playerCfg.doubleTapAction) {
                                                DoubleTapArtworkAction.FAVORITE -> onToggleFavorite(track)
                                                DoubleTapArtworkAction.PLAY_PAUSE -> onPlayPause()
                                                DoubleTapArtworkAction.SHOW_LYRICS -> toggleLyrics()
                                                DoubleTapArtworkAction.SHOW_METADATA -> onEditMetadata(track)
                                                DoubleTapArtworkAction.NONE -> Unit
                                            }
                                        }
                                    )
                                }
                        ) {
                            ArtworkImage(
                                artworkUri = track.artworkUri,
                                contentDescription = track.title,
                                cornerRadius = if (isClassic) 12.dp else playerCfg.artworkCornerRadiusDp.dp,
                                sizePx = if (performanceProfile.allowRgb565) 512 else 720,
                                crossfade = performanceProfile.crossfadeArtMs > 0,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (isGlass || (bgCfg.artworkHaloEnabled && lightingSpec.enabled)) Modifier.border(
                                            1.dp,
                                            if (bgCfg.artworkHaloEnabled && lightingSpec.enabled) {
                                                effectiveAccent.copy(alpha = (lightingSpec.controlAccentAlpha * 1.4f).coerceIn(0.14f, 0.45f))
                                            } else {
                                                Color.White.copy(alpha = 0.24f)
                                            },
                                            RoundedCornerShape(playerCfg.artworkCornerRadiusDp.dp)
                                        ) else Modifier
                                    )
                            )
                        }
                    }
                }
            }

            // Isolated live PCM visualizer section (re-draws in Canvas draw phase only)
            if (wantsLiveVisualizer) {
                LiveVisualizerSection(
                    visualizerEngine = visualizerEngine,
                    style = playerCfg.visualizer.style,
                    color = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(playerCfg.visualizer.heightDp.coerceIn(32f, 96f).dp)
                        .padding(vertical = 4.dp)
                )
            }

            // Metadata & Favorite / Studio Container
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isGlass || isStudio) {
                            Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = if (isGlass) 0.56f else 0.85f))
                                .border(
                                    0.9.dp,
                                    if (lightingSpec.enabled) {
                                        effectiveAccent.copy(alpha = lightingSpec.controlAccentAlpha.coerceIn(0.14f, 0.36f))
                                    } else {
                                        Color.White.copy(alpha = 0.14f)
                                    },
                                    RoundedCornerShape(24.dp)
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        } else Modifier.padding(vertical = 6.dp)
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = if (isEditorial) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track) }) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (track.isFavorite) accent else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                if (playerCfg.showAudioBadge && (isStudio || isGlass || isEditorial)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(track.mimeType.substringAfter('/').uppercase().ifBlank { "AUDIO" })
                            if (track.year > 0) append(" • ${track.year}")
                            if (metadataState.playbackSpeed != 1.0f) append(" • ${metadataState.playbackSpeed}x")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }

                // Isolated seek bar + timestamps so 300ms ticks never recompose artwork or controls
                NowPlayingSeekSection(
                    progressFlow = progressFlow,
                    style = playerCfg.seekBarStyle,
                    accent = accent,
                    onSeek = onSeek
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Main transport controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (metadataState.isShuffled) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isCompact) 58.dp else 68.dp)
                            .clip(if (isStudio) RoundedCornerShape(20.dp) else CircleShape)
                            .background(accent)
                            .clickable(onClick = onPlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (metadataState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (metadataState.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (metadataState.repeatMode == PlayerRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (metadataState.repeatMode != PlayerRepeatMode.OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Secondary tool dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = toggleLyrics) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = "Lyrics", tint = if (showLyrics) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    val pos = progressFlow.value.positionMs
                    onAddBookmark(track.id, pos, "Bookmark @ ${Formatters.formatDuration(pos)}")
                }) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Add bookmark", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.Rounded.QueueMusic, contentDescription = "Queue", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RatingStars(rating = track.rating, onRate = { onRateTrack(track, it) })
            }
        }
    }
    }

    if (showLyricsEditor) {
        var draft by remember(track.id, lyrics?.rawText) { mutableStateOf(lyrics?.rawText.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showLyricsEditor = false },
            title = { Text("Edit Local Lyrics") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    label = { Text("Plain text or LRC [mm:ss.xx] lines") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSaveLyrics(track.id, draft, lyrics?.offsetMs ?: 0L)
                    showLyricsEditor = false
                }) { Text("Save Lyrics") }
            },
            dismissButton = { TextButton(onClick = { showLyricsEditor = false }) { Text("Cancel") } }
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text("Sleep Timer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (metadataState.sleepTimerMode != SleepTimerMode.OFF) {
                        val label = when (metadataState.sleepTimerMode) {
                            SleepTimerMode.DURATION -> "Stopping in ${Formatters.formatDuration(metadataState.sleepTimerRemainingMs)}"
                            SleepTimerMode.END_OF_TRACK -> "Stopping after current song"
                            SleepTimerMode.TRACK_COUNT -> "Stopping after ${metadataState.sleepTimerTracksRemaining} tracks"
                            SleepTimerMode.OFF -> ""
                        }
                        Text(label, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSetSleepDuration(15 * 60_000L); showSleepDialog = false }, modifier = Modifier.weight(1f)) { Text("15m") }
                        OutlinedButton(onClick = { onSetSleepDuration(30 * 60_000L); showSleepDialog = false }, modifier = Modifier.weight(1f)) { Text("30m") }
                        OutlinedButton(onClick = { onSetSleepDuration(60 * 60_000L); showSleepDialog = false }, modifier = Modifier.weight(1f)) { Text("60m") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSetSleepEndOfTrack(); showSleepDialog = false }, modifier = Modifier.weight(1f)) { Text("End Track") }
                        OutlinedButton(onClick = { onSetSleepTrackCount(3); showSleepDialog = false }, modifier = Modifier.weight(1f)) { Text("3 Tracks") }
                    }
                }
            },
            confirmButton = {
                if (metadataState.sleepTimerMode != SleepTimerMode.OFF) {
                    TextButton(onClick = { onCancelSleepTimer(); showSleepDialog = false }) { Text("Cancel Timer") }
                }
                TextButton(onClick = { showSleepDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun LiveVisualizerSection(
    visualizerEngine: AudioVisualizerEngine,
    style: com.meowmelody.music.domain.VisualizerStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val frameState = visualizerEngine.frame.collectAsStateWithLifecycle()
    VisualizerCanvas(
        frameProvider = { frameState.value },
        style = style,
        color = color,
        modifier = modifier
    )
}

@Composable
private fun NowPlayingSeekSection(
    progressFlow: StateFlow<PlaybackProgressState>,
    style: com.meowmelody.music.domain.SeekBarStyle,
    accent: Color,
    onSeek: (Long) -> Unit
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    Column(modifier = Modifier.fillMaxWidth()) {
        CustomSeekBar(
            positionMs = progress.positionMs,
            durationMs = progress.durationMs,
            style = style,
            onSeek = onSeek,
            activeColor = accent
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                Formatters.formatDuration(progress.positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                Formatters.formatDuration(progress.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun LyricsPanel(
    lyrics: TrackLyrics?,
    progressFlow: StateFlow<PlaybackProgressState>,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
    onImport: () -> Unit,
    onFindOnline: () -> Unit,
    isOnlineLoading: Boolean,
    onAdjustOffset: (Long) -> Unit,
    onSearchAlternatives: () -> Unit = {},
    searchResults: List<OnlineLyricsCandidate> = emptyList(),
    isSearchingAlternatives: Boolean = false,
    onSelectAlternative: (OnlineLyricsCandidate) -> Unit = {},
    allowBlur: Boolean = true
) {
    val accent = LocalMeowAccent.current
    val listState = rememberLazyListState()
    val progress by progressFlow.collectAsStateWithLifecycle()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var autoScrollPausedByUser by remember(lyrics?.trackId) { mutableStateOf(false) }
    var showAlternativesDialog by remember { mutableStateOf(false) }
    LaunchedEffect(searchResults) { if (searchResults.isNotEmpty()) showAlternativesDialog = true }

    // Pause auto-follow only for real touch dragging. Programmatic scroll animations and
    // playback-driven flings must never be mistaken for manual input.
    LaunchedEffect(isUserDragging, lyrics?.trackId) {
        if (isUserDragging) {
            autoScrollPausedByUser = true
        } else if (autoScrollPausedByUser) {
            snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
            delay(1_800L)
            autoScrollPausedByUser = false
        }
    }

    val activeIdx = remember(lyrics, progress.positionMs) {
        if (lyrics != null) LibraryLogic.findActiveLyricIndex(lyrics, progress.positionMs) else -1
    }

    // During playback, focus the active timed line. While the user browses manually (or
    // the lyrics are unsynced), focus the row nearest the viewport center instead.
    val focusIdx by remember(listState, activeIdx, autoScrollPausedByUser, lyrics?.isSynced) {
        derivedStateOf {
            if (lyrics?.isSynced == true && activeIdx >= 0 && !autoScrollPausedByUser) {
                activeIdx
            } else {
                val layoutInfo = listState.layoutInfo
                val viewportCenterPx =
                    (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
                layoutInfo.visibleItemsInfo.minByOrNull { item ->
                    abs(item.offset + item.size / 2f - viewportCenterPx)
                }?.index ?: -1
            }
        }
    }

    LaunchedEffect(lyrics?.trackId, lyrics?.lines?.size, activeIdx, autoScrollPausedByUser) {
        if (lyrics?.isSynced != true || activeIdx < 0 || autoScrollPausedByUser) {
            return@LaunchedEffect
        }

        // Wait until the lazy list has a real viewport before computing the focus position.
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        }.first { viewportHeight -> viewportHeight > 0 }

        // If the active line is outside the viewport, bring it into view first.
        // Then wait for LazyColumn to publish the updated layout before measuring its
        // offset; reading layoutInfo immediately after a scroll can otherwise use stale
        // item coordinates and silently skip the focus-centering step.
        val activeItem = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == activeIdx }
            ?: run {
                listState.animateScrollToItem(activeIdx)
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
                }.first { item -> item != null } ?: return@LaunchedEffect
            }

        val layoutInfo = listState.layoutInfo
        val scrollDelta = resolveLyricsFocusScrollDelta(
            itemOffsetPx = activeItem.offset,
            itemSizePx = activeItem.size,
            viewportStartOffsetPx = layoutInfo.viewportStartOffset,
            viewportEndOffsetPx = layoutInfo.viewportEndOffset
        ) ?: return@LaunchedEffect

        listState.animateScrollBy(scrollDelta)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onAdjustOffset(-500L) }) { Text("-0.5s") }
                TextButton(onClick = { onAdjustOffset(+500L) }) { Text("+0.5s") }
            }
            Row {
                TextButton(onClick = onSearchAlternatives, enabled = !isSearchingAlternatives) { Text(if (isSearchingAlternatives) "Searching…" else "Alternatives") }
                IconButton(onClick = onImport) { Icon(Icons.Rounded.FileUpload, contentDescription = "Import LRC file") }
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit lyrics") }
            }
        }

        if (lyrics == null || lyrics.lines.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (isOnlineLoading) "Searching online lyrics..." else "No lyrics found",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Online lyrics are matched by title only. If no exact title match is available, choose an alternative version.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(onClick = onFindOnline, enabled = !isOnlineLoading) {
                        Text(if (isOnlineLoading) "Searching..." else "Find Online Lyrics")
                    }
                    TextButton(onClick = onSearchAlternatives, enabled = !isSearchingAlternatives) {
                        Text(if (isSearchingAlternatives) "Searching alternatives…" else "Search alternative versions")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onImport) { Text("Import LRC") }
                        OutlinedButton(onClick = onEdit) { Text("Write / Paste") }
                    }
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // Symmetric edge padding lets the first and last synced lines reach the
                // same center focus position as lines in the middle of the lyric list.
                val focusEdgePadding = if (lyrics.isSynced) {
                    (maxHeight / 2f - 20.dp).coerceAtLeast(0.dp)
                } else {
                    0.dp
                }

                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = focusEdgePadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    itemsIndexed(lyrics.lines, key = { idx, line -> "${idx}_${line.timestampMs ?: -1L}" }, contentType = { _, _ -> "lyric_line" }) { idx, line ->
                        val isActive = idx == activeIdx
                        val isFocusLine = idx == focusIdx
                        val distanceFromFocus = if (focusIdx >= 0) abs(idx - focusIdx) else Int.MAX_VALUE
                        val blurRadius = when {
                            focusIdx < 0 || isFocusLine -> 0f
                            distanceFromFocus == 1 -> 1.2f
                            distanceFromFocus <= 3 -> 2.0f
                            else -> 3.0f
                        }
                        val inactiveAlpha = when {
                            isFocusLine -> 0.92f
                            distanceFromFocus == 1 -> 0.68f
                            distanceFromFocus <= 3 -> 0.52f
                            else -> 0.38f
                        }
                        val highlightPlaybackLine = isActive && focusIdx == activeIdx
                        val blurModifier = if (
                            allowBlur && blurRadius > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        ) {
                            Modifier.blur(blurRadius.dp)
                        } else {
                            Modifier
                        }

                        Text(
                            text = line.text,
                            fontSize = if (highlightPlaybackLine) 22.sp else 17.sp,
                            fontWeight = if (highlightPlaybackLine) FontWeight.Bold else FontWeight.Normal,
                            color = if (highlightPlaybackLine) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = inactiveAlpha),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(blurModifier)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (highlightPlaybackLine) accent.copy(alpha = 0.10f) else Color.Transparent)
                                .clickable(enabled = line.timestampMs != null) {
                                    line.timestampMs?.let { onSeek(it) }
                                }
                                .padding(vertical = 8.dp, horizontal = 12.dp)
                        )
                    }
                    item(contentType = "spacer") { Spacer(modifier = Modifier.height(40.dp)) }
                }
            }
        }
    }

    if (showAlternativesDialog) {
        AlertDialog(
            onDismissRequest = { showAlternativesDialog = false },
            title = { Text("Choose Online Lyrics") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(searchResults, key = { _, item -> item.id }) { _, item ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { onSelectAlternative(item); showAlternativesDialog = false }) {
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(item.trackName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        listOfNotNull(item.artistName.takeIf { it.isNotBlank() }, item.albumName, if (item.hasSyncedLyrics) "Synced lyrics" else if (item.hasPlainLyrics) "Plain lyrics" else null).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAlternativesDialog = false }) { Text("Close") } }
        )
    }
}
