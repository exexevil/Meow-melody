package com.meowmelody.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.meowmelody.music.audio.AudioEffectsHardwareState
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.EqualizerProfile
import com.meowmelody.music.domain.PlaybackPrefs
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun EqualizerScreen(
    hardwareState: AudioEffectsHardwareState,
    profiles: List<EqualizerProfile>,
    activeProfile: EqualizerProfile,
    playbackPrefs: PlaybackPrefs,
    onSelectPreset: (EqualizerProfile) -> Unit,
    onUpdateActiveProfile: (EqualizerProfile) -> Unit,
    onUpdatePlaybackPrefs: (PlaybackPrefs) -> Unit,
    onBack: () -> Unit
) {
    val accent = LocalMeowAccent.current

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Equalizer & Audio DSP", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = accent)
                    Text(
                        "Output: ${hardwareState.currentOutput.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = activeProfile.enabled,
                onCheckedChange = { onUpdateActiveProfile(activeProfile.copy(enabled = it)) }
            )
        }

        LazyColumn(

            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Presets", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(profiles, key = { it.id }) { preset ->
                        FilterChip(
                            selected = preset.id == activeProfile.id,
                            onClick = { onSelectPreset(preset) },
                            label = { Text(preset.name) }
                        )
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Equalizer Bands", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = {
                                onUpdateActiveProfile(activeProfile.copy(bandLevelsMb = activeProfile.bandLevelsMb.map { 0 }))
                            }) { Text("Reset Flat") }
                        }

                        if (!hardwareState.equalizerSupported && hardwareState.attachedSessionId > 0) {
                            Text(
                                "This device audio driver does not expose hardware equalizer bands.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        val freqs = hardwareState.bandCenterFreqHz
                        val minF = hardwareState.minLevelMb.toFloat()
                        val maxF = hardwareState.maxLevelMb.toFloat()
                        freqs.forEachIndexed { idx, hz ->
                            val currentVal = activeProfile.bandLevelsMb.getOrElse(idx) { 0 }.toFloat()
                            val label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, style = MaterialTheme.typography.labelMedium)
                                    Text("${String.format("%.1f", currentVal / 100f)} dB", color = accent, style = MaterialTheme.typography.labelMedium)
                                }
                                Slider(
                                    value = currentVal.coerceIn(minF, maxF),
                                    valueRange = minF..maxF,
                                    enabled = activeProfile.enabled,
                                    onValueChange = { newV ->
                                        val mutable = activeProfile.bandLevelsMb.toMutableList()
                                        while (mutable.size <= idx) mutable.add(0)
                                        mutable[idx] = newV.toInt()
                                        onUpdateActiveProfile(activeProfile.copy(bandLevelsMb = mutable))
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Audio Effects", style = MaterialTheme.typography.titleMedium)

                        EffectSlider("Bass Boost", activeProfile.bassBoostStrength.toFloat(), 0f..1000f, activeProfile.enabled) { v ->
                            onUpdateActiveProfile(activeProfile.copy(bassBoostStrength = v.toInt()))
                        }
                        EffectSlider("Virtualizer", activeProfile.virtualizerStrength.toFloat(), 0f..1000f, activeProfile.enabled) { v ->
                            onUpdateActiveProfile(activeProfile.copy(virtualizerStrength = v.toInt()))
                        }
                        EffectSlider("Manual Loudness Boost (mB)", activeProfile.loudnessGainMb.toFloat(), 0f..1200f, activeProfile.enabled) { v ->
                            onUpdateActiveProfile(activeProfile.copy(loudnessGainMb = v.toInt()))
                        }
                        EffectSlider("Reverb Preset", activeProfile.reverbPreset.toFloat(), 0f..6f, activeProfile.enabled) { v ->
                            onUpdateActiveProfile(activeProfile.copy(reverbPreset = v.toInt()))
                        }
                    }
                }
            }

            item {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Speed, Balance & Mono", style = MaterialTheme.typography.titleMedium)

                        EffectSlider("Playback Speed (${String.format("%.2f", playbackPrefs.playbackSpeed)}x)", playbackPrefs.playbackSpeed, 0.5f..2.0f, true) { v ->
                            onUpdatePlaybackPrefs(playbackPrefs.copy(playbackSpeed = v))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Preserve Pitch")
                            Switch(checked = playbackPrefs.preservePitch, onCheckedChange = { onUpdatePlaybackPrefs(playbackPrefs.copy(preservePitch = it)) })
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Mono Audio (L+R Mix)")
                            Switch(checked = playbackPrefs.monoAudio, onCheckedChange = { onUpdatePlaybackPrefs(playbackPrefs.copy(monoAudio = it)) })
                        }
                        val balPct = (playbackPrefs.stereoBalance * 100).toInt()
                        val balLabel = when {
                            balPct < -2 -> "Left ${-balPct}%"
                            balPct > 2 -> "Right $balPct%"
                            else -> "Center"
                        }
                        EffectSlider("Stereo Balance ($balLabel)", playbackPrefs.stereoBalance, -1f..1f, true) { v ->
                            onUpdatePlaybackPrefs(playbackPrefs.copy(stereoBalance = if (v > -0.04f && v < 0.04f) 0f else v))
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(100.dp)) }
        }
    }
}

@Composable
private fun EffectSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value.coerceIn(range.start, range.endInclusive), valueRange = range, enabled = enabled, onValueChange = onValueChange)
    }
}
