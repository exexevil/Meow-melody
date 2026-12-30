package com.meowmelody.music.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meowmelody.music.BuildConfig
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.parseHexColor
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.FullCustomizationState
import com.meowmelody.music.domain.MiniPlayerStyle
import com.meowmelody.music.domain.PerformanceMode
import com.meowmelody.music.domain.PlayerLayoutStyle
import com.meowmelody.music.domain.SeekBarStyle
import com.meowmelody.music.domain.ThemeMode
import com.meowmelody.music.domain.VisualizerStyle

private val accentSwatches = listOf(
    "#E8A47C", "#7AA2F7", "#5CE1C6", "#BB9AF7",
    "#F7768E", "#9ECE6A", "#F5A623", "#E0AF68", "#D4A373"
)

@Composable
fun SettingsScreen(
    customization: FullCustomizationState,
    customPresets: List<AppearancePreset>,
    excludedFolders: List<String>,
    duplicateCount: Int,
    performanceLabel: String,
    visualizerStatusLabel: String,
    statusMessage: String?,
    onUpdateCustomization: ((FullCustomizationState) -> FullCustomizationState) -> Unit,
    onApplyPreset: (AppearancePreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onOpenNavEditor: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onRescanLibrary: () -> Unit,
    onRemoveExcludedFolder: (String) -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onClearArtworkCache: () -> Unit
) {
    val accent = LocalMeowAccent.current
    var showSavePresetDialog by remember { mutableStateOf(false) }
    val allPresets = remember(customPresets) { PreferencesRepository.builtInPresets() + customPresets }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Settings", style = MaterialTheme.typography.displaySmall)
            Text(
                "Complete visual, navigation, audio, and library customization",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.16f)
            ) {
                Text(statusMessage, style = MaterialTheme.typography.bodyMedium, color = accent, modifier = Modifier.padding(12.dp))
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Navigation Editor CTA
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenNavEditor)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = accent)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Navigation & Pill Editor", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Style: ${customization.navConfig.pillStyle.displayName} • Drag, reorder, hide & rename buttons",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                }
            }

            // Appearance & Theme Presets
            item {
                SettingsCard("Appearance & Theme") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemeMode.entries) { mode ->
                            FilterChip(
                                selected = customization.themeMode == mode,
                                onClick = { onUpdateCustomization { it.copy(themeMode = mode) } },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsToggle("Android Dynamic Color", customization.palette.useDynamicColor) { v ->
                            onUpdateCustomization { it.copy(palette = it.palette.copy(useDynamicColor = v)) }
                        }
                    }
                    Text("Accent Color", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(accentSwatches) { hex ->
                            val swatch = parseHexColor(hex, accent)
                            val selected = customization.palette.accentHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else Color.White.copy(alpha = 0.25f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        onUpdateCustomization {
                                            it.copy(
                                                palette = it.palette.copy(
                                                    accentHex = hex,
                                                    primaryHex = hex,
                                                    useDynamicColor = false
                                                )
                                            )
                                        }
                                    }
                            )
                        }
                    }
                    SettingsSlider("Global Corner Radius (${customization.globalCornerRadiusDp.toInt()} dp)", customization.globalCornerRadiusDp, 8f..32f) { v ->
                        onUpdateCustomization { it.copy(globalCornerRadiusDp = v) }
                    }
                    SettingsSlider("Surface Transparency (${(customization.surfaceTransparency * 100).toInt()}%)", customization.surfaceTransparency, 0.5f..1.0f) { v ->
                        onUpdateCustomization { it.copy(surfaceTransparency = v) }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Visual Presets", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { showSavePresetDialog = true }) { Text("Save Current") }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allPresets, key = { it.id }) { preset ->
                            FilterChip(
                                selected = customization.activePresetName == preset.name,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                }
            }

            // Player Customization
            item {
                SettingsCard("Now Playing & Mini-Player") {
                    Text("Player Layout (10 Designs)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PlayerLayoutStyle.entries) { style ->
                            FilterChip(
                                selected = customization.playerSettings.layoutStyle == style,
                                onClick = { onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(layoutStyle = style)) } },
                                label = { Text(style.displayName) }
                            )
                        }
                    }
                    Text("Mini-Player Style", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MiniPlayerStyle.entries) { style ->
                            FilterChip(
                                selected = customization.playerSettings.miniPlayerStyle == style,
                                onClick = { onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(miniPlayerStyle = style)) } },
                                label = { Text(style.displayName) }
                            )
                        }
                    }
                    Text("Seek Bar Style", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SeekBarStyle.entries) { style ->
                            FilterChip(
                                selected = customization.playerSettings.seekBarStyle == style,
                                onClick = { onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(seekBarStyle = style)) } },
                                label = { Text(style.displayName) }
                            )
                        }
                    }
                    Text("Visualizer Style", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(VisualizerStyle.entries) { style ->
                            FilterChip(
                                selected = customization.playerSettings.visualizer.style == style,
                                onClick = {
                                    onUpdateCustomization {
                                        it.copy(playerSettings = it.playerSettings.copy(visualizer = it.playerSettings.visualizer.copy(style = style)))
                                    }
                                },
                                label = { Text(style.displayName) }
                            )
                        }
                    }
                    SettingsToggle("Enable Audio Visualizer", customization.playerSettings.visualizer.enabled) { v ->
                        onUpdateCustomization {
                            it.copy(playerSettings = it.playerSettings.copy(visualizer = it.playerSettings.visualizer.copy(enabled = v)))
                        }
                    }
                    Text(
                        "Visualizer Engine: Media3 PCM (No mic permission) • Status: $visualizerStatusLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                    SettingsToggle("Low-Power Visualizer (<= 24 FPS)", customization.playerSettings.visualizer.lowPowerMode) { v ->
                        onUpdateCustomization {
                            it.copy(playerSettings = it.playerSettings.copy(visualizer = it.playerSettings.visualizer.copy(lowPowerMode = v)))
                        }
                    }
                    Text("Performance Mode ($performanceLabel)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PerformanceMode.entries) { mode ->
                            FilterChip(
                                selected = customization.performanceMode == mode,
                                onClick = { onUpdateCustomization { it.copy(performanceMode = mode) } },
                                label = { Text(mode.displayName) }
                            )
                        }
                    }
                    SettingsToggle("Blurred Artwork Backdrop", customization.playerSettings.blurredArtworkBackground) { v ->
                        onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(blurredArtworkBackground = v)) }
                    }
                    SettingsToggle("Show Mini-Player", customization.playerSettings.showMiniPlayer) { v ->
                        onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(showMiniPlayer = v)) }
                    }
                    SettingsToggle("Swipe Artwork To Skip", customization.playerSettings.swipeArtworkToSkip) { v ->
                        onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(swipeArtworkToSkip = v)) }
                    }
                }
            }

            // Playback & Audio
            item {
                SettingsCard("Playback & Audio Engine") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenEqualizer)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = accent)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Open Equalizer & Audio Effects", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                    SettingsToggle("Gapless Playback", customization.playbackPrefs.gaplessPlayback) { v ->
                        onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(gaplessPlayback = v)) }
                    }
                    SettingsSlider(
                        "Crossfade Duration (${customization.playbackPrefs.crossfadeDurationMs / 1000f}s)",
                        customization.playbackPrefs.crossfadeDurationMs.toFloat(),
                        0f..12000f
                    ) { v ->
                        onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(crossfadeDurationMs = v.toInt())) }
                    }
                    SettingsSlider(
                        "Fade-In On Play (${customization.playbackPrefs.fadeInOnPlayMs} ms)",
                        customization.playbackPrefs.fadeInOnPlayMs.toFloat(),
                        0f..1500f
                    ) { v ->
                        onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(fadeInOnPlayMs = v.toInt())) }
                    }
                    SettingsSlider(
                        "Fade-Out On Pause (${customization.playbackPrefs.fadeOutOnPauseMs} ms)",
                        customization.playbackPrefs.fadeOutOnPauseMs.toFloat(),
                        0f..1500f
                    ) { v ->
                        onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(fadeOutOnPauseMs = v.toInt())) }
                    }
                    SettingsToggle("Pause On Headphone Disconnect", customization.playbackPrefs.pauseOnHeadphoneDisconnect) { v ->
                        onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(pauseOnHeadphoneDisconnect = v)) }
                    }
                }
            }

            // Library & Layout
            item {
                SettingsCard("Library & Layout") {
                    SettingsSlider("Album Grid Columns (${customization.layoutSettings.albumGridColumns})", customization.layoutSettings.albumGridColumns.toFloat(), 2f..4f) { v ->
                        onUpdateCustomization { it.copy(layoutSettings = it.layoutSettings.copy(albumGridColumns = v.toInt())) }
                    }
                    SettingsSlider("Song Row Height (${customization.layoutSettings.songRowHeightDp.toInt()} dp)", customization.layoutSettings.songRowHeightDp, 54f..86f) { v ->
                        onUpdateCustomization { it.copy(layoutSettings = it.layoutSettings.copy(songRowHeightDp = v)) }
                    }
                    SettingsToggle("Show Artwork In Lists", customization.layoutSettings.showArtworkInLists) { v ->
                        onUpdateCustomization { it.copy(layoutSettings = it.layoutSettings.copy(showArtworkInLists = v)) }
                    }
                    SettingsToggle("Show Album Name In Song Rows", customization.layoutSettings.showAlbumInSongRows) { v ->
                        onUpdateCustomization { it.copy(layoutSettings = it.layoutSettings.copy(showAlbumInSongRows = v)) }
                    }
                    Text(
                        "Possible duplicate groups detected: $duplicateCount (files are never auto-deleted).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (excludedFolders.isNotEmpty()) {
                        Text("Excluded Folders", style = MaterialTheme.typography.labelMedium)
                        excludedFolders.forEach { path ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(path, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onRemoveExcludedFolder(path) }) { Text("Restore") }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRescanLibrary, modifier = Modifier.weight(1f)) { Text("Full Rescan") }
                        OutlinedButton(onClick = onClearArtworkCache, modifier = Modifier.weight(1f)) { Text("Clear Art Cache") }
                    }
                }
            }

            // Data Backup & Restore
            item {
                SettingsCard("Backup, Restore & Data") {
                    Text(
                        "Exports a versioned JSON backup containing playlists, favorites, ratings, notes, navigation config, presets, lyrics, and audio preferences. Music files are excluded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export")
                        }
                        OutlinedButton(onClick = onRestoreBackup, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Restore, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                }
            }

            // About & Privacy
            item {
                SettingsCard("About & Privacy") {
                    Text("Meow Melody ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Offline-first native Android music player built with Kotlin, Jetpack Compose, Material 3, Media3 ExoPlayer, Room, and DataStore. No accounts, no tracking, no microphone permission, and no internet permission required for core playback.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showSavePresetDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save Appearance Preset") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Preset name") })
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    onSaveCustomPreset(name.trim())
                    showSavePresetDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value.coerceIn(range.start, range.endInclusive), valueRange = range, onValueChange = onValueChange)
    }
}
