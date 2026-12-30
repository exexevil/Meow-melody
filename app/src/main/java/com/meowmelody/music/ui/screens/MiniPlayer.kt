package com.meowmelody.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.MiniPlayerStyle
import com.meowmelody.music.domain.PlaybackUiState
import com.meowmelody.music.ui.components.ArtworkImage

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack ?: return
    val custom = LocalMeowCustomization.current
    val style = custom.playerSettings.miniPlayerStyle
    val accent = LocalMeowAccent.current
    val progress = if (playbackState.durationMs > 0L) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val shape = when (style) {
        MiniPlayerStyle.COMPACT_PILL -> CircleShape
        MiniPlayerStyle.DOCKED_BAR -> RoundedCornerShape(0.dp)
        MiniPlayerStyle.ARTWORK_STRIP -> RoundedCornerShape(14.dp)
        MiniPlayerStyle.FLOATING_GLASS -> RoundedCornerShape(22.dp)
    }

    val horizontalPad = if (style == MiniPlayerStyle.DOCKED_BAR) 0.dp else 12.dp
    val bgAlpha = if (style == MiniPlayerStyle.FLOATING_GLASS) 0.90f else 0.97f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad)
            .shadow(if (style == MiniPlayerStyle.DOCKED_BAR) 0.dp else 10.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = bgAlpha))
            .then(
                if (style == MiniPlayerStyle.FLOATING_GLASS) {
                    Modifier.border(0.8.dp, Color.White.copy(alpha = 0.16f), shape)
                } else Modifier
            )
            .pointerInput(track.id) {
                var accum = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (accum < -90f) onNext() else if (accum > 90f) onPrevious()
                        accum = 0f
                    },
                    onDragCancel = { accum = 0f },
                    onHorizontalDrag = { _, dragAmount -> accum += dragAmount }
                )
            }
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (style == MiniPlayerStyle.COMPACT_PILL) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkImage(
                artworkUri = track.artworkUri,
                contentDescription = track.title,
                cornerRadius = if (style == MiniPlayerStyle.COMPACT_PILL) 24.dp else 12.dp,
                sizePx = 160,
                modifier = Modifier.size(if (style == MiniPlayerStyle.COMPACT_PILL) 40.dp else 46.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                    tint = accent
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
            }
        }
        if (style != MiniPlayerStyle.COMPACT_PILL) {
            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = accent.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }
    }
}
