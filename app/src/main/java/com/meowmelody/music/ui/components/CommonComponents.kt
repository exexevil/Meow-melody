package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.Album
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.SeekBarStyle
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.VisualizerFrame
import com.meowmelody.music.domain.VisualizerStyle
import com.meowmelody.music.library.RemoteMetadataSuggestion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

/**
 * Fast, subcomposition-free artwork loader backed by Coil's global low-RAM-aware ImageLoader.
 * Uses stable memory/disk cache keys and exact target pixel sizes for smooth scrolling.
 */
@Composable
fun ArtworkImage(
    artworkUri: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    sizePx: Int = 256,
    crossfade: Boolean = false
) {
    val context = LocalContext.current
    val accent = LocalMeowAccent.current
    val shape = RoundedCornerShape(cornerRadius)
    val fallbackPainter = rememberVectorPainter(Icons.Rounded.MusicNote)

    val model = remember(context, artworkUri, sizePx, crossfade) {
        if (artworkUri.isNullOrBlank()) null
        else ImageRequest.Builder(context)
            .data(artworkUri)
            .memoryCacheKey("${artworkUri}_${sizePx}")
            .diskCacheKey("${artworkUri}_${sizePx}")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .size(sizePx)
            .crossfade(crossfade)
            .build()
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = contentDescription,
                tint = accent.copy(alpha = 0.78f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun SongRow(
    track: Track,
    isCurrent: Boolean,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: () -> Unit,
    onToggleHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val custom = LocalMeowCustomization.current
    val layout = custom.layoutSettings
    val accent = LocalMeowAccent.current
    var menuExpanded by remember { mutableStateOf(false) }

    val rowBg = when {
        isSelected -> accent.copy(alpha = 0.22f)
        isCurrent -> accent.copy(alpha = 0.12f)
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(layout.cardCornerRadiusDp.dp))
            .background(rowBg)
            .clickable(onClick = onClick)
            .height(layout.songRowHeightDp.coerceIn(54f, 88f).dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (layout.showArtworkInLists) {
            ArtworkImage(
                artworkUri = track.artworkUri,
                contentDescription = track.title,
                cornerRadius = 12.dp,
                sizePx = 144,
                modifier = Modifier.size(layout.artworkSizeDp.coerceIn(38f, 64f).dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) accent else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (layout.showAlbumInSongRows) "${track.artist} • ${track.album}" else track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (layout.showDurationInSongRows) {
            Text(
                text = Formatters.formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 2.dp)
            )
        }

        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                tint = if (track.isFavorite) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Track options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("Play Next") }, onClick = { menuExpanded = false; onPlayNext() })
                DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuExpanded = false; onAddToQueue() })
                DropdownMenuItem(text = { Text("Add to Playlist") }, onClick = { menuExpanded = false; onAddToPlaylist() })
                DropdownMenuItem(text = { Text("Edit Tags & Notes") }, onClick = { menuExpanded = false; onEditMetadata() })
                DropdownMenuItem(
                    text = { Text(if (track.isHidden) "Unhide Song" else "Hide Song") },
                    onClick = { menuExpanded = false; onToggleHide() }
                )
            }
        }
    }
}

@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val radius = LocalMeowCustomization.current.layoutSettings.cardCornerRadiusDp.dp
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(radius),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            ArtworkImage(
                artworkUri = album.artworkUri,
                contentDescription = album.title,
                cornerRadius = (radius - 4.dp).coerceAtLeast(8.dp),
                sizePx = 320,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${album.artist} • ${Formatters.formatTrackCount(album.trackCount)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CustomSeekBar(
    positionMs: Long,
    durationMs: Long,
    style: SeekBarStyle,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = LocalMeowAccent.current
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    when (style) {
        SeekBarStyle.SEGMENTED -> {
            val segments = 32
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(34.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
                    val gap = 4.dp.toPx()
                    val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(2f)
                    for (i in 0 until segments) {
                        val active = (i.toFloat() / segments) <= progress
                        val barH = if (i % 3 == 0) size.height else size.height * 0.62f
                        drawRoundRect(
                            color = if (active) activeColor else activeColor.copy(alpha = 0.22f),
                            topLeft = Offset(i * (segW + gap), (size.height - barH) / 2f),
                            size = Size(segW, barH),
                            cornerRadius = CornerRadius(segW / 2f, segW / 2f)
                        )
                    }
                }
                Slider(
                    value = progress,
                    onValueChange = { onSeek((it * safeDuration).toLong()) },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.Transparent,
                        activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        else -> {
            Slider(
                value = progress,
                onValueChange = { onSeek((it * safeDuration).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = activeColor,
                    activeTrackColor = activeColor,
                    inactiveTrackColor = activeColor.copy(alpha = 0.24f)
                ),
                modifier = modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Draw-phase-only real-time PCM visualizer canvas.
 * Reads [frameProvider] exclusively inside [Canvas] so the surrounding Compose tree never recomposes.
 * Reuses a pre-allocated [Path] instance to keep GC pressure zero at 30-45 FPS.
 */
@Composable
fun VisualizerCanvas(
    frameProvider: () -> VisualizerFrame,
    style: VisualizerStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val reusablePath = remember { Path() }
    val fillPath = remember { Path() }
    val frequencyFillBrush = remember(color) {
        Brush.verticalGradient(
            listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f))
        )
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val frame = frameProvider()
        val magnitudes = frame.magnitudes
        val peaks = frame.peaks
        val waveform = frame.waveform

        val bandCount = VisualizerDrawingMath.resolveBandCount(frame.bandCount, magnitudes.size)

        when (style) {
            VisualizerStyle.SPECTRUM_BARS -> {
                val count = bandCount
                if (count <= 0) return@Canvas
                val gap = (w / (count * 5f)).coerceIn(1f, 4.dp.toPx())
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(1f)
                val peakH = 2.5.dp.toPx()
                for (i in 0 until count) {
                    val v = VisualizerDrawingMath.sanitizeMagnitude(magnitudes[i]).coerceAtLeast(0.03f)
                    val p = if (i < peaks.size) VisualizerDrawingMath.sanitizeMagnitude(peaks[i]).coerceAtLeast(v) else v
                    val barH = v * h
                    drawRoundRect(
                        color = color.copy(alpha = (0.42f + v * 0.58f).coerceIn(0.3f, 1f)),
                        topLeft = Offset(i * (barW + gap), h - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                    if (p > 0.08f) {
                        val peakY = (h - p * h).coerceIn(0f, h - peakH)
                        drawRoundRect(
                            color = color.copy(alpha = 0.92f),
                            topLeft = Offset(i * (barW + gap), peakY),
                            size = Size(barW, peakH),
                            cornerRadius = CornerRadius(peakH / 2f, peakH / 2f)
                        )
                    }
                }
            }
            VisualizerStyle.WAVEFORM -> {
                reusablePath.rewind()
                val count = waveform.size.coerceAtLeast(2)
                val stepX = w / (count - 1).toFloat()
                val midY = h / 2f
                // Subtle baseline guide
                drawLine(
                    color = color.copy(alpha = 0.16f),
                    start = Offset(0f, midY),
                    end = Offset(w, midY),
                    strokeWidth = 1.dp.toPx()
                )
                for (i in 0 until count) {
                    val y = midY + VisualizerDrawingMath.sanitizeWaveformSample(waveform[i]) * (h * 0.44f)
                    if (i == 0) reusablePath.moveTo(0f, y) else reusablePath.lineTo(i * stepX, y)
                }
                drawPath(
                    path = reusablePath,
                    color = color,
                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            VisualizerStyle.FREQUENCY_LINE -> {
                if (bandCount < 2) return@Canvas
                reusablePath.rewind()
                fillPath.rewind()
                val count = bandCount
                val stepX = w / (count - 1).toFloat()
                fillPath.moveTo(0f, h)
                for (i in 0 until count) {
                    val v = VisualizerDrawingMath.sanitizeMagnitude(magnitudes[i]).coerceAtLeast(0.02f)
                    val x = i * stepX
                    val y = h - (v * h * 0.92f)
                    if (i == 0) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                fillPath.lineTo(w, h)
                fillPath.close()
                drawPath(
                    path = fillPath,
                    brush = frequencyFillBrush
                )
                drawPath(
                    path = reusablePath,
                    color = color,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            VisualizerStyle.CIRCULAR_SPECTRUM -> {
                val center = Offset(w / 2f, h / 2f)
                val baseRadius = minOf(w, h) * 0.28f
                val maxExtend = minOf(w, h) * 0.21f
                val count = bandCount
                if (count <= 0) return@Canvas
                drawCircle(
                    color = color.copy(alpha = 0.20f),
                    radius = baseRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                for (i in 0 until count) {
                    val angle = (2.0 * PI * i) / count.toDouble() - (PI / 2.0)
                    val v = VisualizerDrawingMath.sanitizeMagnitude(magnitudes[i]).coerceAtLeast(0.04f)
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    val x1 = center.x + cosA * baseRadius
                    val y1 = center.y + sinA * baseRadius
                    val x2 = center.x + cosA * (baseRadius + v * maxExtend)
                    val y2 = center.y + sinA * (baseRadius + v * maxExtend)
                    drawLine(
                        color = color.copy(alpha = 0.45f + v * 0.55f),
                        start = Offset(x1, y1),
                        end = Offset(x2, y2),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            VisualizerStyle.MIRRORED_SPECTRUM -> {
                val count = bandCount
                if (count <= 0) return@Canvas
                val centerY = h * 0.5f
                val gap = (w / (count * 5f)).coerceIn(1f, 4.dp.toPx())
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(1f)
                val markerH = 2.dp.toPx().coerceAtMost(h * 0.08f)
                drawLine(
                    color = color.copy(alpha = 0.28f),
                    start = Offset(0f, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = 1.dp.toPx()
                )
                for (i in 0 until count) {
                    val magnitude = VisualizerDrawingMath.sanitizeMagnitude(magnitudes[i])
                    val peak = if (i < peaks.size) {
                        VisualizerDrawingMath.sanitizeMagnitude(peaks[i]).coerceAtLeast(magnitude)
                    } else magnitude
                    val halfHeight = VisualizerDrawingMath.mirroredHalfHeight(magnitude, h)
                    val peakHalfHeight = VisualizerDrawingMath.mirroredHalfHeight(peak, h)
                    val x = i * (barW + gap)
                    val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
                    if (halfHeight > 0f) {
                        drawRoundRect(
                            color = color.copy(alpha = (0.48f + magnitude * 0.52f).coerceIn(0.3f, 1f)),
                            topLeft = Offset(x, centerY - halfHeight),
                            size = Size(barW, halfHeight),
                            cornerRadius = radius
                        )
                        drawRoundRect(
                            color = color.copy(alpha = (0.48f + magnitude * 0.52f).coerceIn(0.3f, 1f)),
                            topLeft = Offset(x, centerY),
                            size = Size(barW, halfHeight),
                            cornerRadius = radius
                        )
                    }
                    if (peakHalfHeight > 1f && markerH > 0f) {
                        val markerY = (centerY - peakHalfHeight).coerceAtLeast(0f)
                        val lowerMarkerY = (centerY + peakHalfHeight - markerH).coerceAtMost(h - markerH)
                        drawRoundRect(
                            color = color.copy(alpha = 0.96f),
                            topLeft = Offset(x, markerY),
                            size = Size(barW, markerH),
                            cornerRadius = CornerRadius(markerH * 0.5f, markerH * 0.5f)
                        )
                        drawRoundRect(
                            color = color.copy(alpha = 0.96f),
                            topLeft = Offset(x, lowerMarkerY),
                            size = Size(barW, markerH),
                            cornerRadius = CornerRadius(markerH * 0.5f, markerH * 0.5f)
                        )
                    }
                }
            }
            VisualizerStyle.MINIMAL_PULSE -> {
                val energy = VisualizerDrawingMath.sanitizeMagnitude(frame.rms)
                val peakBoost = if (bandCount > 0) VisualizerDrawingMath.sanitizeMagnitude(magnitudes[0]) else 0f
                val combined = (energy * 0.7f + peakBoost * 0.3f).coerceIn(0.06f, 1f)
                val base = minOf(w, h) * 0.16f
                val r = base + (minOf(w, h) * 0.30f * combined)
                val center = Offset(w / 2f, h / 2f)
                drawCircle(color = color.copy(alpha = 0.14f), radius = r * 1.45f, center = center)
                drawCircle(color = color.copy(alpha = 0.28f), radius = r * 1.15f, center = center)
                drawCircle(color = color.copy(alpha = 0.72f), radius = r * 0.85f, center = center)
            }
        }
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = LocalMeowAccent.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun RatingStars(
    rating: Int,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalMeowAccent.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..5) {
            IconButton(onClick = { onRate(if (rating == star) 0 else star) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Rate $star stars",
                    tint = if (star <= rating) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    trackTitle: String,
    playlists: List<Playlist>,
    onSelectPlaylist: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"$trackTitle\" to playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            onCreatePlaylist(newName.trim())
                            newName = ""
                        }
                    ) {
                        Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Create playlist")
                    }
                }
                if (playlists.isEmpty()) {
                    Text(
                        "Create your first custom playlist above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        flingBehavior = currentMeowFlingBehavior(),modifier = Modifier.height(180.dp)) {
                        items(playlists, key = { it.id }, contentType = { "playlist_picker" }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectPlaylist(pl.id) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.QueueMusic, contentDescription = null)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(pl.name, modifier = Modifier.weight(1f))
                                Text(
                                    "${pl.trackIds.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun MetadataEditDialog(
    track: Track,
    onSave: (title: String, artist: String, album: String, genre: String, year: Int?, tags: String, notes: String) -> Unit,
    onDismiss: () -> Unit,
    onlineSuggestions: List<RemoteMetadataSuggestion> = emptyList(),
    isSearchingOnline: Boolean = false,
    onSearchOnline: () -> Unit = {},
    onApplyOnlineSuggestion: (RemoteMetadataSuggestion) -> Unit = {}
) {
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var genre by remember(track.id) { mutableStateOf(track.genre) }
    var yearText by remember(track.id) { mutableStateOf(if (track.year > 0) track.year.toString() else "") }
    var tags by remember(track.id) { mutableStateOf(track.personalTags) }
    var notes by remember(track.id) { mutableStateOf(track.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Metadata & Notes") },
        text = {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),
                modifier = Modifier.height(390.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(contentType = "online_search") {
                    Button(onClick = onSearchOnline, enabled = !isSearchingOnline, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isSearchingOnline) "Searching MusicBrainz…" else "Find Online Metadata")
                    }
                }
                if (onlineSuggestions.isNotEmpty()) {
                    item(contentType = "online_header") { Text("Online suggestions • choose one to apply", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(onlineSuggestions, key = { it.recordingMbid }, contentType = { "online_suggestion" }) { suggestion ->
                        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(suggestion.title, style = MaterialTheme.typography.titleSmall)
                                Text(listOf(suggestion.artist, suggestion.album, suggestion.year?.toString()).filter { !it.isNullOrBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { onApplyOnlineSuggestion(suggestion) }) { Text("Apply this match") }
                            }
                        }
                    }
                }
                item(contentType = "field") { OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = yearText, onValueChange = { yearText = it }, label = { Text("Year") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Personal Tags (comma-separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item(contentType = "field") { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(title, artist, album, genre, yearText.toIntOrNull(), tags, notes)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
