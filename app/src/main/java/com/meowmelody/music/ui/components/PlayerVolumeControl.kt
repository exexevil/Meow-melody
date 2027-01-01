package com.meowmelody.music.ui.components

import android.content.Context
import android.media.AudioManager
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowmelody.music.domain.PlaybackVolumeMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * In-app control for Android's system music stream.
 *
 * Passing flags = 0 to AudioManager.setStreamVolume changes the real STREAM_MUSIC level
 * without requesting Android's system volume panel. The UI stays fully app-owned.
 */
@Composable
fun PlayerVolumeControl(
    accent: Color,
    buttonSurface: Color,
    buttonTint: Color,
    panelSurface: Color,
    panelBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxSystemVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    val readSystemVolume = remember(audioManager, maxSystemVolume) {
        {
            PlaybackVolumeMath.fromStreamIndex(
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC),
                maxSystemVolume
            )
        }
    }

    var displayedVolume by remember(audioManager, maxSystemVolume) {
        mutableFloatStateOf(readSystemVolume())
    }
    var pendingVolume by remember { mutableStateOf<Float?>(null) }
    var expanded by remember { mutableStateOf(false) }

    // Coalesce rapid drag updates while keeping the thumb responsive.
    LaunchedEffect(pendingVolume) {
        val next = pendingVolume ?: return@LaunchedEffect
        delay(40L)
        val targetIndex = PlaybackVolumeMath.toStreamIndex(next, maxSystemVolume)
        runCatching {
            // Intentionally omit FLAG_SHOW_UI: the system volume panel must remain hidden.
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
        }
        displayedVolume = readSystemVolume()
        if (pendingVolume == next) pendingVolume = null
    }

    // Keep the in-app indicator in sync with hardware keys and other system volume changes
    // while the stick is open, without running a permanent polling loop.
    LaunchedEffect(expanded, readSystemVolume) {
        while (expanded && isActive) {
            val actualVolume = readSystemVolume()
            if (pendingVolume == null && abs(actualVolume - displayedVolume) > 0.0001f) {
                displayedVolume = actualVolume
            }
            delay(180L)
        }
    }

    fun updateVolume(value: Float) {
        val safeValue = PlaybackVolumeMath.clamp(value)
        displayedVolume = safeValue
        pendingVolume = safeValue
    }

    val percent = (displayedVolume * 100f).roundToInt()
    Box(modifier = modifier) {
        IconButton(
            onClick = {
                if (!expanded) displayedVolume = readSystemVolume()
                expanded = !expanded
            },
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(buttonSurface)
                .border(1.dp, panelBorder, CircleShape)
        ) {
            Icon(
                imageVector = if (displayedVolume <= 0.001f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                contentDescription = "System media volume",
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
                                stateDescription = "$percent percent"
                                progressBarRangeInfo = ProgressBarRangeInfo(displayedVolume, 0f..1f)
                                setProgress { requested ->
                                    updateVolume(requested)
                                    true
                                }
                            }
                            .pointerInput(maxSystemVolume) {
                                detectTapGestures { offset ->
                                    updateVolume(PlaybackVolumeMath.fromVerticalPosition(offset.y, size.height.toFloat()))
                                }
                            }
                            .pointerInput(maxSystemVolume) {
                                detectVerticalDragGestures { change, _ ->
                                    change.consume()
                                    updateVolume(PlaybackVolumeMath.fromVerticalPosition(change.position.y, size.height.toFloat()))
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
