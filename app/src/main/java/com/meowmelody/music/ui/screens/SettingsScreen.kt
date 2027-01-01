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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.meowmelody.music.domain.AnimatedLightingMode
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.BackgroundColorSource
import com.meowmelody.music.domain.FloatingButtonShape
import com.meowmelody.music.domain.FullCustomizationState
import com.meowmelody.music.domain.GlobalBackgroundStyle
import com.meowmelody.music.domain.PerformanceMode
import com.meowmelody.music.domain.PlayerLayoutStyle
import com.meowmelody.music.domain.PlayerThemeStyle
import com.meowmelody.music.domain.SeekBarStyle
import com.meowmelody.music.domain.ThemeMode
import com.meowmelody.music.domain.VisualizerStyle
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

private val accentSwatches = listOf(
    "#E8A47C", "#7AA2F7", "#5CE1C6", "#BB9AF7",
    "#F7768E", "#9ECE6A", "#F5A623", "#E0AF68", "#D4A373"
)

private enum class SettingsCategory(val label: String, val keywords: String) {
    ALL("All", ""),
    APPEARANCE("Appearance", "theme dark light amoled accent preset corner transparency"),
    BACKGROUND("Background & Lighting", "aurora flow ribbons nebula reactive artwork palette fps motion lighting glow halo battery saver"),
    PLAYER("Player & Visualizer", "now playing layout seek bar visualizer pcm fps"),
    FLOATING_BUTTON("Floating Button", "floating music button artwork ring shape opacity glow drag reset"),
    PLAYBACK("Playback & Audio", "equalizer eq gapless crossfade fade headphone speed pitch"),
    NAVIGATION("Navigation", "pill bar placement editor gesture swipe back"),
    LIBRARY("Library", "album grid row height artwork duplicate excluded folder rescan cache"),
    BACKUP("Backup & Data", "export restore json backup presets playlists"),
    CLOUD("Cloud & Online", "cloud account google sign in sync online lyrics artwork metadata"),
    ACCESSIBILITY("Performance", "performance low power reduced motion haptic realme"),
    ABOUT("About", "version privacy offline microphone internet")
}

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
    onClearArtworkCache: () -> Unit,
    lyricsFolderLabel: String = "Not selected",
    onPickLyricsFolder: () -> Unit = {},
    onClearLyricsFolder: () -> Unit = {},
    cloudConfigured: Boolean = false,
    cloudAccountEmail: String? = null,
    cloudStatus: String? = null,
    cloudBusy: Boolean = false,
    onCloudSignIn: () -> Unit = {},
    onCloudSignOut: () -> Unit = {},
    onCloudSyncNow: () -> Unit = {}
) {
    val accent = LocalMeowAccent.current
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SettingsCategory.ALL) }
    val allPresets = remember(customPresets) { PreferencesRepository.builtInPresets() + customPresets }

    val query = searchQuery.trim().lowercase()
    fun shouldShow(cat: SettingsCategory, extraKeywords: String = ""): Boolean {
        if (selectedCategory != SettingsCategory.ALL && selectedCategory != cat) return false
        if (query.isEmpty()) return true
        return cat.label.lowercase().contains(query) ||
            cat.keywords.contains(query) ||
            extraKeywords.lowercase().contains(query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Settings", style = MaterialTheme.typography.displaySmall)
            Text(
                "Organized controls for visuals, audio, floating button, and library",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Instant local search filter
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search settings…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        // Category filter chips
        LazyRow(
            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SettingsCategory.entries) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label) }
                )
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.18f)
            ) {
                Text(
                    statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = accent,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        LazyColumn(

            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Appearance & Themes
            if (shouldShow(SettingsCategory.APPEARANCE, "dynamic color swatch visual presets")) {
                item(key = "cat_appearance") {
                    SettingsCard("1. Appearance & Themes") {
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        SettingsSlider(
                            "Global Corner Radius (${customization.globalCornerRadiusDp.toInt()} dp)",
                            customization.globalCornerRadiusDp,
                            8f..32f
                        ) { v ->
                            onUpdateCustomization { it.copy(globalCornerRadiusDp = v) }
                        }
                        SettingsSlider(
                            "Surface Transparency (${(customization.surfaceTransparency * 100).toInt()}%)",
                            customization.surfaceTransparency,
                            0.5f..1.0f
                        ) { v ->
                            onUpdateCustomization { it.copy(surfaceTransparency = v) }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Visual Presets", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showSavePresetDialog = true }) { Text("Save Current") }
                        }
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(allPresets, key = { it.id }) { preset ->
                                FilterChip(
                                    selected = customization.activePresetName == preset.name,
                                    onClick = { onApplyPreset(preset) },
                                    label = { Text(preset.name) }
                                )
                            }
                        }
                        if (customPresets.isNotEmpty()) {
                            LazyRow(
                                flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(customPresets, key = { "del_${it.id}" }) { preset ->
                                    TextButton(onClick = { onDeleteCustomPreset(preset.id) }) {
                                        Text("Remove ${preset.name}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Global Music-Reactive Background & Coherent Lighting
            if (shouldShow(SettingsCategory.BACKGROUND, "liquid aurora atmospheric flow ribbons nebula intensity opacity lighting halo glow battery saver")) {
                item(key = "cat_background") {
                    val bg = customization.globalBackground
                    SettingsCard("2. Global Reactive Background & Lighting") {
                        SettingsToggle("Enable Animated Background & Lighting", bg.enabled) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(enabled = v)) }
                        }
                        Text("Lighting Mode", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AnimatedLightingMode.entries) { lMode ->
                                FilterChip(
                                    selected = bg.lightingMode == lMode,
                                    onClick = {
                                        onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(lightingMode = lMode)) }
                                    },
                                    label = { Text(lMode.displayName) }
                                )
                            }
                        }
                        Text("Visual Style", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(GlobalBackgroundStyle.entries) { style ->
                                FilterChip(
                                    selected = bg.style == style,
                                    onClick = {
                                        onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(style = style)) }
                                    },
                                    label = { Text(style.displayName) }
                                )
                            }
                        }
                        Text("Color Source", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BackgroundColorSource.entries) { source ->
                                FilterChip(
                                    selected = bg.colorSource == source,
                                    onClick = {
                                        onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(colorSource = source)) }
                                    },
                                    label = { Text(source.displayName) }
                                )
                            }
                        }
                        SettingsToggle("Artwork Color Adaptation", bg.artworkColorAdaptation) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(artworkColorAdaptation = v)) }
                        }
                        SettingsToggle("Now Playing Artwork Halo Glow", bg.artworkHaloEnabled) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(artworkHaloEnabled = v)) }
                        }
                        SettingsSlider("Lighting Glow Intensity (${(bg.lightingIntensity * 100).toInt()}%)", bg.lightingIntensity, 0.1f..1.0f) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(lightingIntensity = v)) }
                        }
                        SettingsSlider("Music Reactivity (${(bg.intensity * 100).toInt()}%)", bg.intensity, 0.1f..1.0f) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(intensity = v)) }
                        }
                        SettingsSlider("Background Opacity (${(bg.opacity * 100).toInt()}%)", bg.opacity, 0.1f..0.85f) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(opacity = v)) }
                        }
                        SettingsSlider("Target Frame Rate (${bg.targetFps.coerceIn(15, 60)} FPS)", bg.targetFps.coerceIn(15, 60).toFloat(), 15f..60f) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(targetFps = v.toInt())) }
                        }
                        SettingsToggle("Adapt to OS Battery Saver", bg.respectBatterySaver) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(respectBatterySaver = v)) }
                        }
                        SettingsToggle("Low-Power Background Mode (<= 22 FPS)", bg.lowPowerMode) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(lowPowerMode = v)) }
                        }
                        SettingsToggle("Static / Reduced Motion Lighting", bg.reducedMotion) { v ->
                            onUpdateCustomization { it.copy(globalBackground = it.globalBackground.copy(reducedMotion = v)) }
                        }
                        Text(
                            "Adaptive mode uses hardware-aware FPS limits; Full Performance unlocks 60 FPS. Effects pause in background, respect Reduced Motion, and use no microphone permission.",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }
            }

            // 3. Player & Visualizer
            if (shouldShow(SettingsCategory.PLAYER, "spectrum bars waveform circular frequency sensitivity height kawaii anime theme cat mascot pastel")) {
                item(key = "cat_player") {
                    val vis = customization.playerSettings.visualizer
                    SettingsCard("3. Player & Visualizer") {
                        Text("Now Playing Player Theme (Isolated to Player Only)", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlayerThemeStyle.entries) { themeStyle ->
                                FilterChip(
                                    selected = customization.playerSettings.themeStyle == themeStyle,
                                    onClick = {
                                        onUpdateCustomization {
                                            it.copy(playerSettings = it.playerSettings.copy(themeStyle = themeStyle))
                                        }
                                    },
                                    label = { Text(themeStyle.displayName) }
                                )
                            }
                        }
                        if (customization.playerSettings.themeStyle == PlayerThemeStyle.KAWAII_ANIME) {
                            SettingsToggle("Kawaii Reduced Motion", customization.playerSettings.kawaiiReducedMotion) { v ->
                                onUpdateCustomization {
                                    it.copy(playerSettings = it.playerSettings.copy(kawaiiReducedMotion = v))
                                }
                            }
                            Text(
                                "Pastel Kawaii Anime theme applies exclusively inside the full-screen Now Playing screen.",
                                style = MaterialTheme.typography.labelSmall,
                                color = accent
                            )
                        }
                        Text("Standard Now Playing Layout (10 Designs)", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlayerLayoutStyle.entries) { style ->
                                FilterChip(
                                    selected = customization.playerSettings.layoutStyle == style,
                                    onClick = {
                                        onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(layoutStyle = style)) }
                                    },
                                    label = { Text(style.displayName) }
                                )
                            }
                        }
                        Text("Seek Bar Style", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SeekBarStyle.entries) { style ->
                                FilterChip(
                                    selected = customization.playerSettings.seekBarStyle == style,
                                    onClick = {
                                        onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(seekBarStyle = style)) }
                                    },
                                    label = { Text(style.displayName) }
                                )
                            }
                        }
                        SettingsToggle("Blurred Artwork Backdrop", customization.playerSettings.blurredArtworkBackground) { v ->
                            onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(blurredArtworkBackground = v)) }
                        }
                        SettingsToggle("Swipe Artwork To Skip", customization.playerSettings.swipeArtworkToSkip) { v ->
                            onUpdateCustomization { it.copy(playerSettings = it.playerSettings.copy(swipeArtworkToSkip = v)) }
                        }
                        SettingsToggle("Enable Audio Visualizer", vis.enabled) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(enabled = v)))
                            }
                        }
                        Text("Visualizer Style", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(VisualizerStyle.entries) { style ->
                                FilterChip(
                                    selected = vis.style == style,
                                    onClick = {
                                        onUpdateCustomization {
                                            it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(style = style)))
                                        }
                                    },
                                    label = { Text(style.displayName) }
                                )
                            }
                        }
                        SettingsSlider("Visualizer Bands (${vis.barCount})", vis.barCount.toFloat(), 12f..48f) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(barCount = v.toInt())))
                            }
                        }
                        SettingsSlider("Sensitivity (${String.format("%.1f", vis.sensitivity)}x)", vis.sensitivity, 0.5f..2.0f) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(sensitivity = v)))
                            }
                        }
                        SettingsSlider("Height (${vis.heightDp.toInt()} dp)", vis.heightDp, 32f..96f) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(heightDp = v)))
                            }
                        }
                        SettingsSlider("Visualizer FPS (${vis.targetFps})", vis.targetFps.toFloat(), 18f..60f) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(targetFps = v.toInt())))
                            }
                        }
                        SettingsToggle("Low-Power Visualizer (<= 24 FPS)", vis.lowPowerMode) { v ->
                            onUpdateCustomization {
                                it.copy(playerSettings = it.playerSettings.copy(visualizer = vis.copy(lowPowerMode = v)))
                            }
                        }
                        Text(
                            "Engine: Media3 PCM TeeAudioProcessor (No mic permission) • Status: $visualizerStatusLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }
            }

            // 4. Floating Music Button
            if (shouldShow(SettingsCategory.FLOATING_BUTTON, "floating button position size border shadow circle squircle")) {
                item(key = "cat_floating_button") {
                    val fb = customization.floatingButton
                    SettingsCard("4. Floating Music Button") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent)
                            Text(
                                "Compact artwork button that floats cleanly above screens. Drag freely anywhere and tap to open Now Playing.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SettingsToggle("Show Floating Music Button", fb.enabled) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(enabled = v)) }
                        }
                        Text("Button Shape", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(FloatingButtonShape.entries) { shape ->
                                FilterChip(
                                    selected = fb.shape == shape,
                                    onClick = {
                                        onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(shape = shape)) }
                                    },
                                    label = { Text(shape.displayName) }
                                )
                            }
                        }
                        SettingsSlider("Button Size (${fb.sizeDp.toInt()} dp)", fb.sizeDp, 48f..76f) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(sizeDp = v)) }
                        }
                        SettingsToggle("Show Album Artwork", fb.showArtwork) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(showArtwork = v)) }
                        }
                        SettingsToggle("Show Mini Progress Ring", fb.showProgressRing) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(showProgressRing = v)) }
                        }
                        SettingsSlider("Opacity (${(fb.opacity * 100).toInt()}%)", fb.opacity, 0.45f..1.0f) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(opacity = v)) }
                        }
                        SettingsSlider("Border Intensity (${(fb.borderIntensity * 100).toInt()}%)", fb.borderIntensity, 0f..1.0f) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(borderIntensity = v)) }
                        }
                        SettingsSlider("Glow Intensity (${(fb.glowIntensity * 100).toInt()}%)", fb.glowIntensity, 0f..1.0f) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(glowIntensity = v)) }
                        }
                        SettingsToggle("Drag & Tap Haptic Feedback", fb.hapticFeedback) { v ->
                            onUpdateCustomization { it.copy(floatingButton = it.floatingButton.copy(hapticFeedback = v)) }
                        }
                        OutlinedButton(
                            onClick = {
                                onUpdateCustomization {
                                    it.copy(floatingButton = it.floatingButton.copy(normalizedX = null, normalizedY = null))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Reset Position (Lower-Right Above Navigation)")
                        }
                    }
                }
            }

            // 5. Playback & Audio
            if (shouldShow(SettingsCategory.PLAYBACK, "equalizer crossfade gapless fade headphone speed pitch mono balance queue resume")) {
                item(key = "cat_playback") {
                    SettingsCard("5. Playback & Audio") {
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
                            Text(
                                "Open Equalizer & Audio Effects",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        }
                        SettingsToggle("Gapless Playback", customization.playbackPrefs.gaplessPlayback) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(gaplessPlayback = v)) }
                        }
                        SettingsToggle("Resume Previous Queue On Launch", customization.playbackPrefs.resumePreviousQueueOnLaunch) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(resumePreviousQueueOnLaunch = v)) }
                        }
                        SettingsSlider(
                            "Crossfade Duration (${String.format("%.1f", customization.playbackPrefs.crossfadeDurationMs / 1000f)}s)",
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
                            "Fade-In On Resume (${customization.playbackPrefs.fadeInOnResumeMs} ms)",
                            customization.playbackPrefs.fadeInOnResumeMs.toFloat(),
                            0f..1500f
                        ) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(fadeInOnResumeMs = v.toInt())) }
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
                        SettingsToggle("Mono Audio (L+R Mix)", customization.playbackPrefs.monoAudio) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(monoAudio = v)) }
                        }
                        val balPct = (customization.playbackPrefs.stereoBalance * 100).toInt()
                        val balLabel = when {
                            balPct < -2 -> "L ${-balPct}%"
                            balPct > 2 -> "R $balPct%"
                            else -> "Center"
                        }
                        SettingsSlider(
                            "Stereo Balance ($balLabel)",
                            customization.playbackPrefs.stereoBalance,
                            -1f..1f
                        ) { v ->
                            onUpdateCustomization {
                                it.copy(playbackPrefs = it.playbackPrefs.copy(stereoBalance = if (v > -0.04f && v < 0.04f) 0f else v))
                            }
                        }
                        SettingsSlider(
                            "Playback Speed (${String.format("%.2f", customization.playbackPrefs.playbackSpeed)}x)",
                            customization.playbackPrefs.playbackSpeed,
                            0.5f..2.0f
                        ) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(playbackSpeed = v)) }
                        }
                        SettingsToggle("Preserve Pitch", customization.playbackPrefs.preservePitch) { v ->
                            onUpdateCustomization { it.copy(playbackPrefs = it.playbackPrefs.copy(preservePitch = v)) }
                        }
                    }
                }
            }

            // 6. Navigation & Gestures
            if (shouldShow(SettingsCategory.NAVIGATION, "pill style placement back swipe reorder rename")) {
                item(key = "cat_navigation") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onOpenNavEditor)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("6. Navigation & Gestures", style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = accent)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Open Navigation & Pill Editor", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Style: ${customization.navConfig.pillStyle.displayName} • Placement: ${customization.navConfig.placement.displayName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                            }
                            Text(
                                "Supports Android Back history, predictive back gestures, horizontal pager swiping, and customizable pill order.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 7. Music Library
            if (shouldShow(SettingsCategory.LIBRARY, "columns artwork duplicates excluded rescan cache")) {
                item(key = "cat_library") {
                    SettingsCard("7. Music Library") {
                        SettingsSlider(
                            "Album Grid Columns (${customization.layoutSettings.albumGridColumns})",
                            customization.layoutSettings.albumGridColumns.toFloat(),
                            2f..4f
                        ) { v ->
                            onUpdateCustomization { it.copy(layoutSettings = it.layoutSettings.copy(albumGridColumns = v.toInt())) }
                        }
                        SettingsSlider(
                            "Song Row Height (${customization.layoutSettings.songRowHeightDp.toInt()} dp)",
                            customization.layoutSettings.songRowHeightDp,
                            54f..86f
                        ) { v ->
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(path, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { onRemoveExcludedFolder(path) }) { Text("Restore") }
                                }
                            }
                        }
                        Text(
                            "Lyrics Folder (SAF Scoped Storage): $lyricsFolderLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onPickLyricsFolder, modifier = Modifier.weight(1f)) { Text("Pick Lyrics Folder") }
                            if (lyricsFolderLabel != "Not selected") {
                                TextButton(onClick = onClearLyricsFolder) { Text("Clear") }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onRescanLibrary, modifier = Modifier.weight(1f)) { Text("Full Rescan") }
                            OutlinedButton(onClick = onClearArtworkCache, modifier = Modifier.weight(1f)) { Text("Clear Art Cache") }
                        }
                    }
                }
            }

            // 8. Data & Backup
            if (shouldShow(SettingsCategory.BACKUP, "json export restore migration")) {
                item(key = "cat_backup") {
                    SettingsCard("8. Data & Backup") {
                        Text(
                            "Exports a versioned JSON backup containing playlists, favorites, ratings, notes, navigation config, floating button position, global background settings, presets, lyrics, and audio preferences. Older backups remain compatible.",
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
            }

            // 9. Cloud & Online
            if (shouldShow(SettingsCategory.CLOUD, "google account cloud backup sync online metadata lyrics")) {
                item(key = "cat_cloud") {
                    SettingsCard("9. Cloud & Online") {
                        Text(
                            "Keep playlists, favorites, ratings, notes, custom metadata and selected preferences backed up to your account. Music files stay on this device.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!cloudConfigured) {
                            Text("Cloud services need Supabase project credentials and Google OAuth setup.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (cloudAccountEmail != null) {
                            Text("Signed in as $cloudAccountEmail", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onCloudSyncNow, enabled = cloudConfigured && !cloudBusy, modifier = Modifier.weight(1f)) { Text(if (cloudBusy) "Syncing…" else "Sync Now") }
                                OutlinedButton(onClick = onCloudSignOut, enabled = !cloudBusy, modifier = Modifier.weight(1f)) { Text("Sign Out") }
                            }
                        } else {
                            Button(onClick = onCloudSignIn, enabled = cloudConfigured && !cloudBusy, modifier = Modifier.fillMaxWidth()) { Text(if (cloudBusy) "Please wait…" else "Continue with Google") }
                        }
                        cloudStatus?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text("Background sync requires a network connection and may be delayed by Android battery management.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // 10. Accessibility & Performance
            if (shouldShow(SettingsCategory.ACCESSIBILITY, "performance mode full performance balanced reduced performance reduced motion haptics")) {
                item(key = "cat_accessibility") {
                    SettingsCard("9. Accessibility & Performance") {
                        Text("Performance Mode ($performanceLabel)", style = MaterialTheme.typography.labelMedium)
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(PerformanceMode.FULL_PERFORMANCE, PerformanceMode.BALANCED, PerformanceMode.REDUCED_PERFORMANCE)) { mode ->
                                FilterChip(
                                    selected = customization.performanceMode == mode,
                                    onClick = { onUpdateCustomization { it.copy(performanceMode = mode) } },
                                    label = { Text(mode.displayName) }
                                )
                            }
                        }
                        SettingsToggle("Global Reduced Motion", customization.animationSettings.reducedMotion) { v ->
                            onUpdateCustomization {
                                it.copy(animationSettings = it.animationSettings.copy(reducedMotion = v))
                            }
                        }
                        Text(
                            if (customization.performanceMode == PerformanceMode.FULL_PERFORMANCE) {
                                "Full Performance prioritizes visual smoothness with higher animation targets. It can increase battery use and device temperature; Android thermal protection and Reduced Motion remain respected."
                            } else {
                                "Balanced keeps visual effects and scrolling workload moderate. Reduced Performance lowers animation workload and memory pressure for smoother operation on constrained devices. Snowfall is an independent ambient effect and never reacts to music."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 11. About & Privacy
            if (shouldShow(SettingsCategory.ABOUT, "meow melody version build offline privacy")) {
                item(key = "cat_about") {
                    SettingsCard("10. About & Privacy") {
                        Text("Meow Melody ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Native Android music player with local playback and optional online account sync, lyrics and artwork metadata lookup. Music files remain on your device. No microphone (RECORD_AUDIO) permission is requested.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Preset name") }
                )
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
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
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
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            valueRange = range,
            onValueChange = onValueChange
        )
    }
}
