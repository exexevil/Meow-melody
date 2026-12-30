package com.meowmelody.music.ui.screens

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.DoubleTapArtworkAction
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.PlaybackUiState
import com.meowmelody.music.domain.PlayerLayoutStyle
import com.meowmelody.music.domain.RepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.CustomSeekBar
import com.meowmelody.music.ui.components.RatingStars
import com.meowmelody.music.ui.components.VisualizerCanvas

@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    lyrics: TrackLyrics?,
    visualizerEngine: AudioVisualizerEngine,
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
    onAddBookmark: (Long, Long, String) -> Unit,
    onSetSleepDuration: (Long) -> Unit,
    onSetSleepEndOfTrack: () -> Unit,
    onSetSleepTrackCount: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit
) {
    val track = playbackState.currentTrack ?: return
    val custom = LocalMeowCustomization.current
    val playerCfg = custom.playerSettings
    val accent = LocalMeowAccent.current

    var showLyrics by remember { mutableStateOf(false) }
    var showLyricsEditor by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }

    val magnitudes by visualizerEngine.magnitudes.collectAsState()
    val waveform by visualizerEngine.waveform.collectAsState()

    // Attach visualizer only while Now Playing is visible and playing
    DisposableEffect(playbackState.audioSessionId, playbackState.isPlaying, playerCfg.visualizer.enabled) {
        if (playerCfg.visualizer.enabled && playbackState.isPlaying && playbackState.audioSessionId > 0) {
            visualizerEngine.start(
                sessionId = playbackState.audioSessionId,
                barCount = playerCfg.visualizer.barCount,
                targetFps = playerCfg.visualizer.targetFps,
                lowPower = playerCfg.visualizer.lowPowerMode
            )
        } else {
            visualizerEngine.pause()
        }
        onDispose { visualizerEngine.pause() }
    }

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
        // Optional blurred artwork backdrop
        if (playerCfg.blurredArtworkBackground && !isMinimal && !track.artworkUri.isNullOrBlank()) {
            ArtworkImage(
                artworkUri = track.artworkUri,
                contentDescription = "",
                cornerRadius = 0.dp,
                sizePx = 256,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(if (isEditorial) 42.dp else 64.dp)
                    .alpha(if (isEditorial) 0.45f else 0.28f)
            )
        }

        // Layout-aware tonal scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    when {
                        isGradient -> Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.34f), MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                        )
                        isMinimal -> Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
                        )
                        else -> Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.25f), MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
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
                        text = playerCfg.layoutStyle.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = { showSleepDialog = true }) {
                    Icon(
                        Icons.Rounded.Timer,
                        contentDescription = "Sleep timer",
                        tint = if (playbackState.sleepTimerMode != SleepTimerMode.OFF) accent else MaterialTheme.colorScheme.onBackground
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
                            positionMs = playbackState.positionMs,
                            onSeek = onSeek,
                            onEdit = { showLyricsEditor = true },
                            onImport = onImportLyrics,
                            onAdjustOffset = { delta -> onAdjustLyricsOffset(track.id, delta) }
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
                                                DoubleTapArtworkAction.SHOW_LYRICS -> showLyrics = !showLyrics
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
                                sizePx = 800,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (isGlass) Modifier.border(
                                            1.dp,
                                            Color.White.copy(alpha = 0.24f),
                                            RoundedCornerShape(playerCfg.artworkCornerRadiusDp.dp)
                                        ) else Modifier
                                    )
                            )
                        }
                    }
                }
            }

            // Visualizer Strip (attached to ExoPlayer audioSessionId)
            if (playerCfg.visualizer.enabled && !showLyrics) {
                VisualizerCanvas(
                    magnitudes = magnitudes,
                    waveform = waveform,
                    style = playerCfg.visualizer.style,
                    color = accent,
                    sensitivity = playerCfg.visualizer.sensitivity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(playerCfg.visualizer.heightDp.coerceIn(28f, 96f).dp)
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
                                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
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
                            if (playbackState.playbackSpeed != 1.0f) append(" • ${playbackState.playbackSpeed}x")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }

                // Seek bar
                CustomSeekBar(
                    positionMs = playbackState.positionMs,
                    durationMs = playbackState.durationMs,
                    style = playerCfg.seekBarStyle,
                    onSeek = onSeek,
                    activeColor = accent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Formatters.formatDuration(playbackState.positionMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Formatters.formatDuration(playbackState.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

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
                            tint = if (playbackState.isShuffled) accent else MaterialTheme.colorScheme.onSurfaceVariant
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
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (playbackState.repeatMode != RepeatMode.OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant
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
                IconButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = "Lyrics", tint = if (showLyrics) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    onAddBookmark(track.id, playbackState.positionMs, "Bookmark @ ${Formatters.formatDuration(playbackState.positionMs)}")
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
                    if (playbackState.sleepTimerMode != SleepTimerMode.OFF) {
                        val label = when (playbackState.sleepTimerMode) {
                            SleepTimerMode.DURATION -> "Stopping in ${Formatters.formatDuration(playbackState.sleepTimerRemainingMs)}"
                            SleepTimerMode.END_OF_TRACK -> "Stopping after current song"
                            SleepTimerMode.TRACK_COUNT -> "Stopping after ${playbackState.sleepTimerTracksRemaining} tracks"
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
                if (playbackState.sleepTimerMode != SleepTimerMode.OFF) {
                    TextButton(onClick = { onCancelSleepTimer(); showSleepDialog = false }) { Text("Cancel Timer") }
                }
                TextButton(onClick = { showSleepDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun LyricsPanel(
    lyrics: TrackLyrics?,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
    onImport: () -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    val accent = LocalMeowAccent.current
    val listState = rememberLazyListState()
    val activeIdx = remember(lyrics, positionMs) {
        if (lyrics != null) LibraryLogic.findActiveLyricIndex(lyrics, positionMs) else -1
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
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
                IconButton(onClick = onImport) { Icon(Icons.Rounded.FileUpload, contentDescription = "Import LRC file") }
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit lyrics") }
            }
        }

        if (lyrics == null || lyrics.lines.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No local lyrics found", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Place a matching .lrc/.txt file next to your song, import one, or paste lyrics manually.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onImport) { Text("Import LRC") }
                        OutlinedButton(onClick = onEdit) { Text("Write / Paste") }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                itemsIndexed(lyrics.lines) { idx, line ->
                    val isActive = idx == activeIdx
                    Text(
                        text = line.text,
                        fontSize = if (isActive) 22.sp else 17.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                        color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = line.timestampMs != null) {
                                line.timestampMs?.let { onSeek(it) }
                            }
                            .padding(vertical = 4.dp, horizontal = 8.dp)
                    )
                }
                item { Spacer(modifier = Modifier.height(40.dp)) }
            }
        }
    }
}
