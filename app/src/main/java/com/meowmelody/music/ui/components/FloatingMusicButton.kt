package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.FloatingButtonLogic
import com.meowmelody.music.domain.FloatingButtonShape
import com.meowmelody.music.domain.FloatingButtonSettings
import com.meowmelody.music.domain.PlaybackMetadataState
import com.meowmelody.music.domain.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Compact, freely draggable 2D Floating Music Button replacing the old full-width mini-player.
 *
 * Design & performance guarantees:
 * - Zero song title, artist name, next/prev controls, or full-width progress bar.
 * - Free two-axis pointer dragging with deferred [Modifier.offset] reads (zero full-app recomposition).
 * - Clamped inside measured safe-content bounds accounting for system bars and nav placement.
 * - Persists final normalized coordinates ONLY on drag end (never on pointer move).
 * - Optional miniature progress ring isolated into its own Canvas composable so 300ms progress
 *   ticks never recompose artwork or parent screens.
 */
@Composable
fun FloatingMusicButton(
    metadataState: PlaybackMetadataState,
    progressFlow: StateFlow<PlaybackProgressState>?,
    settings: FloatingButtonSettings,
    containerWidthPx: Float,
    containerHeightPx: Float,
    insetLeftPx: Float,
    insetRightPx: Float,
    insetTopPx: Float,
    insetBottomPx: Float,
    onOpenNowPlaying: () -> Unit,
    onPersistPosition: (normalizedX: Float, normalizedY: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = metadataState.currentTrack ?: return
    if (!settings.enabled || containerWidthPx <= 0f || containerHeightPx <= 0f) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val accent = LocalMeowAccent.current

    val buttonSizeDp = settings.sizeDp.coerceIn(48f, 76f).dp
    val buttonSizePx = with(density) { buttonSizeDp.toPx() }
    val edgeMarginPx = with(density) { 12.dp.toPx() }

    val safeBounds = remember(
        containerWidthPx, containerHeightPx, buttonSizePx,
        insetLeftPx, insetRightPx, insetTopPx, insetBottomPx, edgeMarginPx
    ) {
        FloatingButtonLogic.computeSafeBounds(
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            buttonSizePx = buttonSizePx,
            insetLeftPx = insetLeftPx,
            insetRightPx = insetRightPx,
            insetTopPx = insetTopPx,
            insetBottomPx = insetBottomPx,
            edgeMarginPx = edgeMarginPx
        )
    }

    var isDragging by remember { mutableStateOf(false) }
    var posX by remember {
        mutableFloatStateOf(
            FloatingButtonLogic.resolvePixelPosition(settings.normalizedX, settings.normalizedY, safeBounds).x
        )
    }
    var posY by remember {
        mutableFloatStateOf(
            FloatingButtonLogic.resolvePixelPosition(settings.normalizedX, settings.normalizedY, safeBounds).y
        )
    }

    // Re-clamp cleanly whenever bounds, orientation, nav placement, or reset preference changes
    LaunchedEffect(settings.normalizedX, settings.normalizedY, safeBounds) {
        if (!isDragging) {
            val resolved = FloatingButtonLogic.resolvePixelPosition(
                settings.normalizedX,
                settings.normalizedY,
                safeBounds
            )
            posX = resolved.x
            posY = resolved.y
        }
    }

    val shape = remember(settings.shape, buttonSizeDp) {
        when (settings.shape) {
            FloatingButtonShape.CIRCLE -> CircleShape
            FloatingButtonShape.SQUIRCLE -> RoundedCornerShape(buttonSizeDp * 0.34f)
            FloatingButtonShape.ROUNDED_SQUARE -> RoundedCornerShape(buttonSizeDp * 0.22f)
        }
    }
    val innerCornerRadius = when (settings.shape) {
        FloatingButtonShape.CIRCLE -> buttonSizeDp
        FloatingButtonShape.SQUIRCLE -> buttonSizeDp * 0.30f
        FloatingButtonShape.ROUNDED_SQUARE -> buttonSizeDp * 0.18f
    }

    val stateLabel = if (metadataState.isPlaying) "playing" else "paused"
    val buttonDesc = "Open Now Playing: ${track.title}, $stateLabel. Double tap to open or drag to reposition."

    Box(
        modifier = modifier
            .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
            .size(buttonSizeDp)
            .graphicsLayer {
                alpha = settings.opacity.coerceIn(0.45f, 1f)
                val scale = if (isDragging) 1.08f else 1f
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = (4f + settings.glowIntensity.coerceIn(0f, 1f) * 14f).dp,
                shape = shape,
                ambientColor = accent,
                spotColor = accent
            )
            .clip(shape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.26f + settings.glowIntensity * 0.2f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .then(
                if (settings.borderIntensity > 0.02f) {
                    Modifier.border(
                        width = (0.8f + settings.borderIntensity * 1.4f).dp,
                        color = accent.copy(alpha = (0.2f + settings.borderIntensity * 0.7f).coerceIn(0f, 1f)),
                        shape = shape
                    )
                } else Modifier
            )
            .semantics(mergeDescendants = true) {
                contentDescription = buttonDesc
                role = Role.Button
                onClick(label = "Open Now Playing") {
                    onOpenNowPlaying()
                    true
                }
            }
            .pointerInput(safeBounds, settings.hapticFeedback) {
                detectTapGestures(
                    onTap = {
                        if (settings.hapticFeedback) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onOpenNowPlaying()
                    }
                )
            }
            .pointerInput(safeBounds, settings.hapticFeedback, viewConfig.touchSlop) {
                var totalMoved = 0f
                detectDragGestures(
                    onDragStart = {
                        totalMoved = 0f
                        isDragging = true
                        if (settings.hapticFeedback) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalMoved += hypot(dragAmount.x, dragAmount.y)
                        val clamped = FloatingButtonLogic.clampPosition(
                            x = posX + dragAmount.x,
                            y = posY + dragAmount.y,
                            bounds = safeBounds
                        )
                        posX = clamped.x
                        posY = clamped.y
                    },
                    onDragEnd = {
                        isDragging = false
                        if (FloatingButtonLogic.isDragExceeded(totalMoved, viewConfig.touchSlop) || totalMoved > 0f) {
                            val norm = FloatingButtonLogic.toNormalized(posX, posY, safeBounds)
                            onPersistPosition(norm.x, norm.y)
                            if (settings.hapticFeedback) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        val norm = FloatingButtonLogic.toNormalized(posX, posY, safeBounds)
                        onPersistPosition(norm.x, norm.y)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Optional artwork fill
        if (settings.showArtwork && !track.artworkUri.isNullOrBlank()) {
            ArtworkImage(
                artworkUri = track.artworkUri,
                contentDescription = "",
                cornerRadius = innerCornerRadius,
                sizePx = 160,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (settings.showProgressRing) 3.5.dp else 0.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(buttonSizeDp * 0.44f)
            )
        }

        // Miniature isolated progress ring (observes progressFlow ONLY when enabled)
        if (settings.showProgressRing && progressFlow != null) {
            FloatingButtonProgressRing(
                progressFlow = progressFlow,
                shape = settings.shape,
                accent = accent,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle playback state badge in lower-right corner of the button
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                .border(1.dp, accent.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (metadataState.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.Pause,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
private fun FloatingButtonProgressRing(
    progressFlow: StateFlow<PlaybackProgressState>,
    shape: FloatingButtonShape,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val progress = if (progressState.durationMs > 0L) {
        (progressState.positionMs.toFloat() / progressState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Canvas(modifier = modifier) {
        val strokeWidth = 2.6.dp.toPx()
        val inset = strokeWidth / 2f + 1.dp.toPx()
        val arcSize = Size(
            width = (size.width - inset * 2f).coerceAtLeast(1f),
            height = (size.height - inset * 2f).coerceAtLeast(1f)
        )
        val topLeft = Offset(inset, inset)
        if (shape == FloatingButtonShape.CIRCLE) {
            drawArc(
                color = accent.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth)
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = progress * 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        } else {
            val cornerPx = if (shape == FloatingButtonShape.SQUIRCLE) size.minDimension * 0.32f else size.minDimension * 0.20f
            drawRoundRect(
                color = accent.copy(alpha = (0.28f + progress * 0.65f).coerceIn(0.28f, 1f)),
                topLeft = topLeft,
                size = arcSize,
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = Stroke(width = strokeWidth)
            )
        }
    }
}
