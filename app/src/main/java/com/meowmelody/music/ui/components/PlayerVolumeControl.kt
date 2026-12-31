package com.meowmelody.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meowmelody.music.domain.PlaybackVolumeMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * A compact in-app volume stick. The service owns playback gain; this control only
 * updates its normalized user-volume value and never touches Android's system stream volume.
 */
@Composable
fun PlayerVolumeControl(
    volumeFlow: StateFlow<Float>,
    onVolumeChange: (Float) -> Unit,
    accent: Color,
    buttonSurface: Color,
    buttonTint: Color,
    panelSurface: Color,
    panelBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val serviceVolume by volumeFlow.collectAsStateWithLifecycle()
    var displayedVolume by remember { mutableFloatStateOf(PlaybackVolumeMath.clamp(serviceVolume)) }
    var pendingVolume by remember { mutableStateOf<Float?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val currentOnVolumeChange by rememberUpdatedState(onVolumeChange)

    LaunchedEffect(serviceVolume) {
        displayedVolume = PlaybackVolumeMath.clamp(serviceVolume)
    }

    // Debounce drag events so the local MediaSession does not receive a command for every pixel.
    LaunchedEffect(pendingVolume) {
        val next = pendingVolume ?: return@LaunchedEffect
        delay(48L)
        currentOnVolumeChange(next)
        if (pendingVolume == next) pendingVolume = null
    }

    fun updateVolume(value: Float) {
        val safeValue = PlaybackVolumeMath.clamp(value)
        displayedVolume = safeValue
        pendingVolume = safeValue
    }

    val percent = (displayedVolume * 100f).roundToInt()
    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(buttonSurface)
                .border(1.dp, panelBorder, CircleShape)
        ) {
            Icon(
                imageVector = if (displayedVolume <= 0.001f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                contentDescription = "Playback volume",
                tint = buttonTint,
                modifier = Modifier.size(21.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            offset = DpOffset(x = 2.dp, y = 8.dp)
        ) {
            Surface(
                color = panelSurface,
                shape = RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, panelBorder),
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .width(104.dp)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "VOLUME",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryText,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.1.sp
                    )
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(112.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .semantics {
                                contentDescription = listOf("Playback volume")
                                stateDescription = "$percent percent"
                                progressBarRangeInfo = ProgressBarRangeInfo(displayedVolume, 0f..1f)
                                setProgress { requested ->
                                    updateVolume(requested)
                                    true
                                }
                            }
                            .pointerInput(Unit) {
                                val trackHeightPx = size.height.toFloat()
                                detectTapGestures { offset ->
                                    updateVolume(PlaybackVolumeMath.fromVerticalPosition(offset.y, trackHeightPx))
                                }
                            }
                            .pointerInput(Unit) {
                                val trackHeightPx = size.height.toFloat()
                                detectVerticalDragGestures { change, _ ->
                                    change.consume()
                                    updateVolume(PlaybackVolumeMath.fromVerticalPosition(change.position.y, trackHeightPx))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 9.dp)
                        ) {
                            val centerX = size.width * 0.5f
                            val top = 1.dp.toPx()
                            val bottom = size.height - 1.dp.toPx()
                            val thumbY = bottom - ((bottom - top) * displayedVolume)
                            val stroke = 5.dp.toPx()
                            drawLine(
                                color = accent.copy(alpha = 0.22f),
                                start = Offset(centerX, top),
                                end = Offset(centerX, bottom),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = accent,
                                start = Offset(centerX, bottom),
                                end = Offset(centerX, thumbY),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = panelSurface,
                                radius = 9.dp.toPx(),
                                center = Offset(centerX, thumbY)
                            )
                            drawCircle(
                                color = accent,
                                radius = 6.3.dp.toPx(),
                                center = Offset(centerX, thumbY)
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.86f),
                                radius = 2.dp.toPx(),
                                center = Offset(centerX - 1.dp.toPx(), thumbY - 1.dp.toPx())
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Icon(Icons.Rounded.VolumeDown, contentDescription = "Low volume", tint = secondaryText, modifier = Modifier.size(17.dp))
                        Icon(Icons.Rounded.VolumeUp, contentDescription = "High volume", tint = secondaryText, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}
