package com.meowmelody.music.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.core.PerformanceProfile
import com.meowmelody.music.domain.DoubleTapArtworkAction
import com.meowmelody.music.domain.GlobalBackgroundSettings
import com.meowmelody.music.domain.PlaybackMetadataState
import com.meowmelody.music.domain.PlaybackProgressState
import com.meowmelody.music.domain.PlayerSettings
import com.meowmelody.music.domain.RepeatMode as PlayerRepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import com.meowmelody.music.library.OnlineLyricsCandidate
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.CustomSeekBar
import com.meowmelody.music.ui.components.KawaiiCatMascot
import com.meowmelody.music.ui.components.PlayerVolumeControl
import com.meowmelody.music.ui.components.RatingStars
import com.meowmelody.music.ui.components.VisualizerCanvas
import com.meowmelody.music.ui.lighting.LightingFrameSpec
import com.meowmelody.music.ui.theme.LocalKawaiiPalette
import com.meowmelody.music.ui.theme.resolveKawaiiMotionConfig
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import com.meowmelody.music.ui.theme.advanceKawaiiLoopProgress
import com.meowmelody.music.ui.lighting.consumeFrameClock
import com.meowmelody.music.ui.lighting.smoothVisualValue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class KawaiiParticleSeed(
    val xFraction: Float,
    val startYFraction: Float,
    val speedFactor: Float,
    val radiusDp: Float,
    val kind: Int // 0 = heart, 1 = star, 2 = sparkle, 3 = note
)

/**
 * Dreamy, pastel Kawaii Anime full-screen Now Playing player content.
 * Rendered ONLY inside [com.meowmelody.music.ui.theme.KawaiiPlayerTheme] within NowPlayingScreen.
 * Adapts automatically to [PerformanceProfile.tier] and [PlayerSettings.kawaiiReducedMotion].
 */
@Composable
fun KawaiiNowPlayingContent(
    track: Track,
    metadataState: PlaybackMetadataState,
    progressFlow: StateFlow<PlaybackProgressState>,
    lyrics: TrackLyrics?,
    playerCfg: PlayerSettings,
    bgCfg: GlobalBackgroundSettings = GlobalBackgroundSettings(),
    lightingSpec: LightingFrameSpec? = null,
    visualizerEngine: AudioVisualizerEngine,
    performanceProfile: PerformanceProfile,
    globalReducedMotion: Boolean,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onFetchOnlineLyrics: () -> Unit,
    isOnlineLyricsLoading: Boolean,
    onSearchOnlineAlternatives: () -> Unit,
    onlineLyricsAlternatives: List<OnlineLyricsCandidate>,
    isSearchingOnlineAlternatives: Boolean,
    onSelectOnlineAlternative: (OnlineLyricsCandidate) -> Unit,
    onEditLyrics: () -> Unit,
    onImportLyrics: () -> Unit,
    onAdjustLyricsOffset: (Long, Long) -> Unit,
    onShowSleepDialog: () -> Unit,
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
    onAddBookmark: (Long, Long, String) -> Unit
) {
    val palette = LocalKawaiiPalette.current
    val motionCfg = remember(performanceProfile.tier, playerCfg.kawaiiReducedMotion, globalReducedMotion) {
        resolveKawaiiMotionConfig(
            tier = performanceProfile.tier,
            reducedMotion = playerCfg.kawaiiReducedMotion || globalReducedMotion,
            fullPerformanceMode = performanceProfile.fullPerformanceMode
        )
    }

    val featuresState = visualizerEngine.features.collectAsStateWithLifecycle()
    val wantsLiveVisualizer = playerCfg.visualizer.enabled && !showLyrics

    val seeds = remember(motionCfg.maxParticles) {
        List(motionCfg.maxParticles) { idx ->
            val fx = ((idx * 37 + 13) % 92 + 4) / 100f
            val fy = ((idx * 53 + 7) % 94 + 3) / 100f
            val sp = 0.65f + (idx % 5) * 0.16f
            val rd = 5.5f + (idx % 4) * 2.2f
            KawaiiParticleSeed(fx, fy, sp, rd, idx % 4)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.backgroundTop,
                        palette.backgroundMid,
                        palette.backgroundBottom
                    )
                )
            )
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
        // Dreamy pastel sky clouds & floating hearts / stars / sparkles / notes
        KawaiiAmbientLayer(
            seeds = seeds,
            animateClouds = motionCfg.animateClouds,
            animateParticles = motionCfg.animateParticles && metadataState.isPlaying,
            frameStepMs = motionCfg.frameStepMs,
            beatPulseProvider = { featuresState.value.beatPulse },
            energyProvider = { featuresState.value.energyEnvelope },
            cloudColor = palette.cloudColor,
            heartColor = palette.heartColor,
            starColor = palette.starColor,
            lavenderColor = palette.lavender,
            babyBlueColor = palette.babyBlue,
            mintColor = palette.mint,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with pastel pill title
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.cardSurface)
                        .border(1.dp, palette.cardBorder, CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Collapse player",
                        tint = palette.inkPrimary
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (showLyrics) "✧ LYRICS ✧" else "♡ MEOW MELODY ♡",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.pastelPink,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = if (metadataState.isPlaying) "Playing sweetly ♪" else "Dreamy pause ✦",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary
                    )
                }
                PlayerVolumeControl(
                    accent = palette.pastelPink,
                    buttonSurface = palette.cardSurface,
                    buttonTint = palette.inkPrimary,
                    panelSurface = palette.cardSurface,
                    panelBorder = palette.cardBorder,
                    primaryText = palette.inkPrimary,
                    secondaryText = palette.inkSecondary
                )
                IconButton(
                    onClick = onShowSleepDialog,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.cardSurface)
                        .border(1.dp, palette.cardBorder, CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.Timer,
                        contentDescription = "Sleep timer",
                        tint = if (metadataState.sleepTimerMode != SleepTimerMode.OFF) palette.pastelPink else palette.inkPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Artwork framed with cute chibi anime cat companion OR Lyrics card
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(targetState = showLyrics, label = "kawaii_np_panel") { lyricsOpen ->
                    if (lyricsOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.cardSurface)
                                .border(1.5.dp, palette.cardBorder, RoundedCornerShape(28.dp))
                                .padding(12.dp)
                        ) {
                            LyricsPanel(
                                lyrics = lyrics,
                                allowBlur = performanceProfile.enableLiveBlur,
                                progressFlow = progressFlow,
                                onSeek = onSeek,
                                onEdit = onEditLyrics,
                                onImport = onImportLyrics,
                                onFindOnline = onFetchOnlineLyrics,
                                isOnlineLoading = isOnlineLyricsLoading,
                                onAdjustOffset = { delta -> onAdjustLyricsOffset(track.id, delta) },
                                onSearchAlternatives = onSearchOnlineAlternatives,
                                searchResults = onlineLyricsAlternatives,
                                isSearchingAlternatives = isSearchingOnlineAlternatives,
                                onSelectAlternative = onSelectOnlineAlternative
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (bgCfg.artworkHaloEnabled && lightingSpec?.enabled == true) {
                                        Modifier.background(
                                            Brush.radialGradient(
                                                colors = listOf(
                                                    palette.pastelPink.copy(alpha = (lightingSpec.artworkHaloAlpha * 0.65f).coerceIn(0.08f, 0.34f)),
                                                    palette.lavender.copy(alpha = (lightingSpec.secondaryGlowAlpha * 0.45f).coerceIn(0.04f, 0.22f)),
                                                    Color.Transparent
                                                )
                                            ),
                                            shape = RoundedCornerShape(36.dp)
                                        )
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(32.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(palette.pastelPinkSoft, palette.lavender.copy(alpha = 0.7f), palette.babyBlue.copy(alpha = 0.7f))
                                        )
                                    )
                                    .padding(6.dp)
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
                                                    DoubleTapArtworkAction.SHOW_LYRICS -> onToggleLyrics()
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
                                    cornerRadius = 26.dp,
                                    sizePx = if (performanceProfile.allowRgb565) 512 else 720,
                                    crossfade = performanceProfile.crossfadeArtMs > 0,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            // Cute original chibi cat mascot peeking happily beside the artwork corner
                            KawaiiCatMascot(
                                isPlaying = metadataState.isPlaying,
                                beatPulseProvider = { featuresState.value.beatPulse },
                                trackChangeKey = track.id,
                                animate = motionCfg.animateMascot,
                                frameStepMs = motionCfg.frameStepMs,
                                accentColor = palette.babyBlue,
                                bowColor = palette.pastelPink,
                                outlineColor = palette.inkPrimary,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = (-6).dp, y = 18.dp)
                                    .size(92.dp)
                            )
                        }
                    }
                }
            }

            if (wantsLiveVisualizer) {
                val frameState = visualizerEngine.frame.collectAsStateWithLifecycle()
                VisualizerCanvas(
                    frameProvider = { frameState.value },
                    style = playerCfg.visualizer.style,
                    color = palette.pastelPink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(playerCfg.visualizer.heightDp.coerceIn(32f, 76f).dp)
                        .padding(vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Pastel rounded control card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(palette.cardSurface)
                    .border(1.5.dp, palette.cardBorder, RoundedCornerShape(30.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track) }) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (track.isFavorite) palette.heartColor else palette.inkSecondary
                        )
                    }
                }

                KawaiiSeekSection(
                    progressFlow = progressFlow,
                    style = playerCfg.seekBarStyle,
                    accent = palette.pastelPink,
                    textColor = palette.inkSecondary,
                    onSeek = onSeek
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (metadataState.isShuffled) palette.pastelPink else palette.inkSecondary
                        )
                    }
                    IconButton(
                        onClick = onPrevious,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.peach.copy(alpha = 0.25f))
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(palette.pastelPink, palette.lavender))
                            )
                            .border(2.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            .clickable(onClick = onPlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (metadataState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (metadataState.isPlaying) "Pause" else "Play",
                            tint = palette.buttonOnPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.babyBlue.copy(alpha = 0.28f))
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (metadataState.repeatMode == PlayerRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (metadataState.repeatMode != PlayerRepeatMode.OFF) palette.pastelPink else palette.inkSecondary
                        )
                    }
                }
            }

            // Secondary tool dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleLyrics) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription = "Lyrics",
                        tint = if (showLyrics) palette.pastelPink else palette.inkSecondary
                    )
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer", tint = palette.inkSecondary)
                }
                IconButton(onClick = {
                    val pos = progressFlow.value.positionMs
                    onAddBookmark(track.id, pos, "Bookmark @ ${Formatters.formatDuration(pos)}")
                }) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Add bookmark", tint = palette.inkSecondary)
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.Rounded.QueueMusic, contentDescription = "Queue", tint = palette.inkSecondary)
                }
                RatingStars(rating = track.rating, onRate = { onRateTrack(track, it) })
            }
        }
    }
}

@Composable
private fun KawaiiSeekSection(
    progressFlow: StateFlow<PlaybackProgressState>,
    style: com.meowmelody.music.domain.SeekBarStyle,
    accent: Color,
    textColor: Color,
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
                color = textColor
            )
            Text(
                Formatters.formatDuration(progress.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = textColor
            )
        }
    }
}

@Composable
private fun KawaiiAmbientLayer(
    seeds: List<KawaiiParticleSeed>,
    animateClouds: Boolean,
    animateParticles: Boolean,
    frameStepMs: Int,
    beatPulseProvider: () -> Float,
    energyProvider: () -> Float,
    cloudColor: Color,
    heartColor: Color,
    starColor: Color,
    lavenderColor: Color,
    babyBlueColor: Color,
    mintColor: Color,
    modifier: Modifier = Modifier
) {
    val progressState = remember { mutableFloatStateOf(0f) }
    val displayBeatPulse = remember { mutableFloatStateOf(0f) }
    val displayEnergy = remember { mutableFloatStateOf(0f) }
    val heartPath = remember { createMiniHeartPath() }
    val sparklePath = remember { createSparkleStarPath() }

    LaunchedEffect(animateClouds, animateParticles, frameStepMs) {
        if ((!animateClouds && !animateParticles) || frameStepMs <= 0) {
            progressState.floatValue = 0f
            displayBeatPulse.floatValue = 0f
            displayEnergy.floatValue = 0f
            return@LaunchedEffect
        }

        val targetFps = (1000 / frameStepMs.coerceAtLeast(16)).coerceIn(1, 60)
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                val step = consumeFrameClock(lastFrameNs, frameTimeNs, targetFps)
                if (step != null) {
                    lastFrameNs = step.nextFrameNanos
                    val elapsedNs = (step.elapsedSeconds * 1_000_000_000f).toLong()
                    progressState.floatValue = advanceKawaiiLoopProgress(
                        progressState.floatValue,
                        elapsedNs,
                        12_000
                    )
                    val targetBeat = if (animateParticles) beatPulseProvider() else 0f
                    displayBeatPulse.floatValue = smoothVisualValue(
                        displayBeatPulse.floatValue,
                        targetBeat,
                        step.elapsedSeconds,
                        attackSeconds = 0.025f,
                        releaseSeconds = 0.13f
                    )
                    val targetEnergy = if (animateParticles) energyProvider() else 0f
                    displayEnergy.floatValue = smoothVisualValue(
                        displayEnergy.floatValue,
                        targetEnergy,
                        step.elapsedSeconds,
                        attackSeconds = 0.055f,
                        releaseSeconds = 0.19f
                    )
                }
            }
        }
    }

    Canvas(
        modifier = modifier.drawWithCache {
            val glowCenter = Offset(size.width * 0.5f, size.height * 0.42f)
            val glowRadius = maxOf(size.width, size.height).coerceAtLeast(1f) * 0.86f
            // The brush depends only on size and palette, so it is reused between animation frames.
            val ambientGlowBrush = Brush.radialGradient(
                colors = listOf(
                    lavenderColor.copy(alpha = 0.72f),
                    heartColor.copy(alpha = 0.24f),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = glowRadius
            )
            onDrawBehind {
                val glowAlpha = (
                    0.035f + displayEnergy.floatValue * 0.12f + displayBeatPulse.floatValue * 0.10f
                ).coerceIn(0.035f, 0.22f)
                drawCircle(
                    brush = ambientGlowBrush,
                    center = glowCenter,
                    radius = glowRadius,
                    alpha = glowAlpha
                )
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val progress = progressState.floatValue
        val beatBoost = 1f + displayBeatPulse.floatValue * 0.22f
        val cloudDrift = if (animateClouds) sin(progress * 2f * PI.toFloat()) * w * 0.04f else 0f

        // Soft top & bottom pastel clouds
        drawPastelCloud(w * 0.16f + cloudDrift, h * 0.10f, w * 0.22f, cloudColor)
        drawPastelCloud(w * 0.84f - cloudDrift, h * 0.15f, w * 0.20f, cloudColor.copy(alpha = 0.72f))
        drawPastelCloud(w * 0.12f - cloudDrift * 0.6f, h * 0.88f, w * 0.25f, cloudColor.copy(alpha = 0.65f))
        drawPastelCloud(w * 0.88f + cloudDrift * 0.6f, h * 0.90f, w * 0.24f, cloudColor.copy(alpha = 0.78f))

        // Floating hearts, stars, sparkles, and music notes
        for (seed in seeds) {
            val driftY = if (animateParticles) {
                val raw = (seed.startYFraction - progress * seed.speedFactor) % 1f
                if (raw < 0f) raw + 1f else raw
            } else {
                seed.startYFraction
            }
            val swayX = if (animateParticles) {
                sin((progress * 2f * PI.toFloat() * seed.speedFactor) + seed.xFraction * 10f) * w * 0.025f
            } else 0f

            val px = seed.xFraction * w + swayX
            val py = driftY * h
            val r = seed.radiusDp * density * beatBoost

            when (seed.kind) {
                0 -> drawCenteredPath(heartPath, Offset(px, py), r, heartColor.copy(alpha = 0.42f))
                1 -> drawCenteredPath(sparklePath, Offset(px, py), r * 1.05f, starColor.copy(alpha = 0.56f))
                2 -> drawCenteredPath(sparklePath, Offset(px, py), r * 0.85f, lavenderColor.copy(alpha = 0.50f))
                else -> drawMiniMusicNote(
                    Offset(px, py),
                    r,
                    if (seed.xFraction > 0.5f) babyBlueColor.copy(alpha = 0.55f) else mintColor.copy(alpha = 0.55f)
                )
            }
        }
    }
}

private fun DrawScope.drawPastelCloud(cx: Float, cy: Float, radius: Float, color: Color) {
    drawCircle(color = color, radius = radius * 0.55f, center = Offset(cx, cy))
    drawCircle(color = color, radius = radius * 0.40f, center = Offset(cx - radius * 0.42f, cy + radius * 0.12f))
    drawCircle(color = color, radius = radius * 0.42f, center = Offset(cx + radius * 0.40f, cy + radius * 0.10f))
}

private fun createMiniHeartPath(): Path = Path().apply {
    moveTo(0f, 0.7f)
    cubicTo(-1.25f, -0.1f, -0.65f, -1.15f, 0f, -0.35f)
    cubicTo(0.65f, -1.15f, 1.25f, -0.1f, 0f, 0.7f)
    close()
}

private fun createSparkleStarPath(): Path = Path().apply {
    for (i in 0 until 8) {
        val angle = i * (PI / 4.0)
        val distance = if (i % 2 == 0) 1f else 0.30f
        val x = (cos(angle) * distance).toFloat()
        val y = (sin(angle) * distance).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.drawCenteredPath(
    path: Path,
    center: Offset,
    radius: Float,
    color: Color
) {
    withTransform({
        translate(left = center.x, top = center.y)
        scale(scaleX = radius, scaleY = radius, pivot = Offset.Zero)
    }) {
        drawPath(path, color)
    }
}

private fun DrawScope.drawMiniMusicNote(center: Offset, r: Float, color: Color) {
    rotate(degrees = -12f, pivot = center) {
        drawCircle(color = color, radius = r * 0.45f, center = Offset(center.x, center.y + r * 0.4f))
        drawLine(
            color = color,
            start = Offset(center.x + r * 0.38f, center.y + r * 0.4f),
            end = Offset(center.x + r * 0.38f, center.y - r * 0.85f),
            strokeWidth = (r * 0.24f).coerceAtLeast(1.8f)
        )
        drawLine(
            color = color,
            start = Offset(center.x + r * 0.38f, center.y - r * 0.85f),
            end = Offset(center.x + r * 0.95f, center.y - r * 0.55f),
            strokeWidth = (r * 0.24f).coerceAtLeast(1.8f)
        )
    }
}
