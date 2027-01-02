package com.meowmelody.music.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.ColorPaletteConfig
import com.meowmelody.music.domain.EqualizerProfile
import com.meowmelody.music.domain.FullCustomizationState
import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.PillStyle
import com.meowmelody.music.domain.PlayerLayoutStyle
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.meowDataStore: DataStore<Preferences> by preferencesDataStore(name = "meow_melody_prefs")

class PreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private object Keys {
        val CUSTOMIZATION = stringPreferencesKey("customization_json")
        val CUSTOM_PRESETS = stringPreferencesKey("custom_presets_json")
        val EQUALIZER_PROFILES = stringPreferencesKey("eq_profiles_json")
        val ACTIVE_EQ_PROFILE_ID = stringPreferencesKey("active_eq_profile_id")
        val ACTIVE_QUEUE_ID = stringPreferencesKey("active_queue_id")
        val SONG_SORT = stringPreferencesKey("song_sort_json")
        val SYNC_METADATA = stringPreferencesKey("sync_volume_metadata_json")
        val LAST_DESTINATION = stringPreferencesKey("last_destination_id")
        val LYRICS_TREE_URI = stringPreferencesKey("lyrics_tree_uri")
        val ENDLESS_QUEUE_ELAPSED_MS = longPreferencesKey("endless_queue_elapsed_ms")
    }

    val customizationFlow: Flow<FullCustomizationState> = context.meowDataStore.data.map { prefs ->
        val raw = prefs[Keys.CUSTOMIZATION]
        val decoded = if (raw.isNullOrBlank()) {
            FullCustomizationState()
        } else {
            runCatching { json.decodeFromString<FullCustomizationState>(raw) }
                .getOrElse { FullCustomizationState() }
        }
        decoded.copy(navConfig = NavigationLogic.ensureAllDestinationsPresent(decoded.navConfig))
    }

    val customPresetsFlow: Flow<List<AppearancePreset>> = context.meowDataStore.data.map { prefs ->
        val raw = prefs[Keys.CUSTOM_PRESETS]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<AppearancePreset>>(raw) }
                .getOrElse { emptyList() }
        }
    }

    val equalizerProfilesFlow: Flow<List<EqualizerProfile>> = context.meowDataStore.data.map { prefs ->
        val raw = prefs[Keys.EQUALIZER_PROFILES]
        if (raw.isNullOrBlank()) {
            defaultEqualizerPresets()
        } else {
            runCatching { json.decodeFromString<List<EqualizerProfile>>(raw) }
                .getOrElse { defaultEqualizerPresets() }
        }
    }

    val activeEqProfileIdFlow: Flow<String> = context.meowDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_EQ_PROFILE_ID] ?: "flat"
    }

    val activeQueueIdFlow: Flow<String> = context.meowDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_QUEUE_ID] ?: "default_queue"
    }

    val songSortFlow: Flow<SortOrder> = context.meowDataStore.data.map { prefs ->
        val raw = prefs[Keys.SONG_SORT]
        if (raw.isNullOrBlank()) SortOrder()
        else runCatching { json.decodeFromString<SortOrder>(raw) }.getOrElse { SortOrder() }
    }

    val lastDestinationFlow: Flow<String?> = context.meowDataStore.data.map { prefs ->
        prefs[Keys.LAST_DESTINATION]
    }

    val lyricsTreeUriFlow: Flow<String?> = context.meowDataStore.data.map { prefs ->
        prefs[Keys.LYRICS_TREE_URI]
    }

    suspend fun setLyricsTreeUri(uriString: String?) {
        context.meowDataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) prefs.remove(Keys.LYRICS_TREE_URI)
            else prefs[Keys.LYRICS_TREE_URI] = uriString
        }
    }

    suspend fun getSyncVolumeStates(): List<com.meowmelody.music.domain.SyncVolumeState> {
        val raw = context.meowDataStore.data.first()[Keys.SYNC_METADATA]
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<com.meowmelody.music.domain.SyncVolumeState>>(raw)
        }.getOrDefault(emptyList())
    }

    suspend fun saveSyncVolumeStates(states: List<com.meowmelody.music.domain.SyncVolumeState>) {
        context.meowDataStore.edit { prefs ->
            prefs[Keys.SYNC_METADATA] = json.encodeToString(states)
        }
    }

    suspend fun clearSyncVolumeStates() {
        context.meowDataStore.edit { prefs ->
            prefs.remove(Keys.SYNC_METADATA)
        }
    }

    suspend fun setLastDestination(destinationName: String) {
        context.meowDataStore.edit { prefs ->
            prefs[Keys.LAST_DESTINATION] = destinationName
        }
    }

    suspend fun getEndlessQueueElapsedMs(): Long {
        return context.meowDataStore.data.first()[Keys.ENDLESS_QUEUE_ELAPSED_MS] ?: 0L
    }

    suspend fun saveEndlessQueueElapsedMs(elapsedMs: Long) {
        context.meowDataStore.edit { prefs ->
            if (elapsedMs <= 0L) {
                prefs.remove(Keys.ENDLESS_QUEUE_ELAPSED_MS)
            } else {
                prefs[Keys.ENDLESS_QUEUE_ELAPSED_MS] = elapsedMs
            }
        }
    }

    suspend fun getCustomization(): FullCustomizationState = customizationFlow.first()

    suspend fun updateCustomization(transform: (FullCustomizationState) -> FullCustomizationState) {
        context.meowDataStore.edit { prefs ->
            val decoded = prefs[Keys.CUSTOMIZATION]?.let {
                runCatching { json.decodeFromString<FullCustomizationState>(it) }.getOrNull()
            } ?: FullCustomizationState()
            val normalized = decoded.copy(navConfig = NavigationLogic.ensureAllDestinationsPresent(decoded.navConfig))
            prefs[Keys.CUSTOMIZATION] = json.encodeToString(transform(normalized))
        }
    }

    suspend fun saveCustomization(state: FullCustomizationState) {
        context.meowDataStore.edit { prefs ->
            prefs[Keys.CUSTOMIZATION] = json.encodeToString(state)
        }
    }

    suspend fun updateNavConfig(transform: (NavConfig) -> NavConfig) {
        updateCustomization { state -> state.copy(navConfig = transform(state.navConfig)) }
    }

    suspend fun saveCustomPreset(preset: AppearancePreset) {
        context.meowDataStore.edit { prefs ->
            val list = prefs[Keys.CUSTOM_PRESETS]?.let {
                runCatching { json.decodeFromString<List<AppearancePreset>>(it) }.getOrNull()
            }.orEmpty().toMutableList()
            val idx = list.indexOfFirst { it.id == preset.id }
            if (idx >= 0) list[idx] = preset else list.add(preset)
            prefs[Keys.CUSTOM_PRESETS] = json.encodeToString(list)
        }
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.meowDataStore.edit { prefs ->
            val list = prefs[Keys.CUSTOM_PRESETS]?.let {
                runCatching { json.decodeFromString<List<AppearancePreset>>(it) }.getOrNull()
            }.orEmpty().filterNot { it.id == presetId }
            prefs[Keys.CUSTOM_PRESETS] = json.encodeToString(list)
        }
    }

    suspend fun saveEqualizerProfiles(profiles: List<EqualizerProfile>) {
        context.meowDataStore.edit { prefs ->
            prefs[Keys.EQUALIZER_PROFILES] = json.encodeToString(profiles)
        }
    }

    suspend fun setActiveEqProfileId(id: String) {
        context.meowDataStore.edit { prefs -> prefs[Keys.ACTIVE_EQ_PROFILE_ID] = id }
    }

    suspend fun setActiveQueueId(id: String) {
        context.meowDataStore.edit { prefs -> prefs[Keys.ACTIVE_QUEUE_ID] = id }
    }

    suspend fun saveSongSort(sort: SortOrder) {
        context.meowDataStore.edit { prefs -> prefs[Keys.SONG_SORT] = json.encodeToString(sort) }
    }

    companion object {
        fun builtInPresets(): List<AppearancePreset> = listOf(
            AppearancePreset(
                id = "meow_glass",
                name = "Midnight Kawaii Glass",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#F2A6C9",
                    secondaryHex = "#B5AAFF",
                    tertiaryHex = "#91DCCB",
                    accentHex = "#F2A6C9",
                    highlightHex = "#FFD4E7",
                    backgroundHex = "#08090D",
                    surfaceHex = "#12141B"
                ),
                navStyle = PillStyle.GLASS_PILL,
                playerLayout = PlayerLayoutStyle.GLASS,
                cornerRadiusDp = 22f,
                surfaceTransparency = 0.90f
            ),
            AppearancePreset(
                id = "midnight",
                name = "Midnight",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#7AA2F7",
                    secondaryHex = "#BB9AF7",
                    tertiaryHex = "#7DCFFF",
                    accentHex = "#7AA2F7",
                    highlightHex = "#A9C4FF",
                    backgroundHex = "#0B0E17",
                    surfaceHex = "#131826"
                ),
                navStyle = PillStyle.FLOATING_PILL,
                playerLayout = PlayerLayoutStyle.EDITORIAL_BLUR,
                cornerRadiusDp = 20f,
                surfaceTransparency = 0.90f
            ),
            AppearancePreset(
                id = "minimal",
                name = "Minimal",
                isBuiltIn = true,
                themeMode = ThemeMode.LIGHT,
                palette = ColorPaletteConfig(
                    primaryHex = "#1E222A",
                    secondaryHex = "#5A6272",
                    tertiaryHex = "#C27D57",
                    accentHex = "#C27D57",
                    highlightHex = "#3A404D",
                    backgroundHex = "#F7F7F5",
                    surfaceHex = "#FFFFFF",
                    textPrimaryHex = "#16191F",
                    textSecondaryHex = "#626975",
                    playerControlHex = "#16191F"
                ),
                navStyle = PillStyle.MINIMAL_PILL,
                playerLayout = PlayerLayoutStyle.MINIMAL,
                cornerRadiusDp = 16f,
                surfaceTransparency = 0.96f
            ),
            AppearancePreset(
                id = "amoled",
                name = "AMOLED",
                isBuiltIn = true,
                themeMode = ThemeMode.AMOLED,
                palette = ColorPaletteConfig(
                    primaryHex = "#F0B38E",
                    secondaryHex = "#8BB2FF",
                    tertiaryHex = "#8AD6A0",
                    accentHex = "#F0B38E",
                    highlightHex = "#FFD4B8",
                    backgroundHex = "#000000",
                    surfaceHex = "#0C0D10"
                ),
                navStyle = PillStyle.OUTLINE_CAPSULE,
                playerLayout = PlayerLayoutStyle.LARGE_ARTWORK,
                cornerRadiusDp = 22f,
                surfaceTransparency = 0.95f
            ),
            AppearancePreset(
                id = "aurora",
                name = "Aurora",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#5CE1C6",
                    secondaryHex = "#7A9CFF",
                    tertiaryHex = "#E598D8",
                    accentHex = "#5CE1C6",
                    highlightHex = "#9CF2DF",
                    backgroundHex = "#0A1216",
                    surfaceHex = "#122026"
                ),
                navStyle = PillStyle.FILLED_CAPSULE,
                playerLayout = PlayerLayoutStyle.GRADIENT,
                cornerRadiusDp = 28f,
                surfaceTransparency = 0.84f
            ),
            AppearancePreset(
                id = "studio",
                name = "Studio",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#F5A623",
                    secondaryHex = "#9B9FA8",
                    tertiaryHex = "#50E3C2",
                    accentHex = "#F5A623",
                    highlightHex = "#FFCB6B",
                    backgroundHex = "#121212",
                    surfaceHex = "#1D1D1F"
                ),
                navStyle = PillStyle.ICON_AND_LABEL,
                playerLayout = PlayerLayoutStyle.STUDIO,
                cornerRadiusDp = 12f,
                surfaceTransparency = 0.94f
            ),
            AppearancePreset(
                id = "classic",
                name = "Classic",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#D4A373",
                    secondaryHex = "#A3B18A",
                    tertiaryHex = "#CCD5AE",
                    accentHex = "#D4A373",
                    highlightHex = "#E9C8A6",
                    backgroundHex = "#141210",
                    surfaceHex = "#1F1B17"
                ),
                navStyle = PillStyle.COMPACT_ICON_PILL,
                playerLayout = PlayerLayoutStyle.CLASSIC,
                cornerRadiusDp = 14f,
                surfaceTransparency = 0.92f
            ),
            AppearancePreset(
                id = "natural",
                name = "Natural",
                isBuiltIn = true,
                themeMode = ThemeMode.DARK,
                palette = ColorPaletteConfig(
                    primaryHex = "#95C78E",
                    secondaryHex = "#C4B488",
                    tertiaryHex = "#7FA99B",
                    accentHex = "#95C78E",
                    highlightHex = "#BDE0B8",
                    backgroundHex = "#0F1410",
                    surfaceHex = "#18201A"
                ),
                navStyle = PillStyle.FLOATING_BOTTOM,
                playerLayout = PlayerLayoutStyle.DYNAMIC_ARTWORK,
                cornerRadiusDp = 26f,
                surfaceTransparency = 0.88f
            )
        )

        fun defaultEqualizerPresets(): List<EqualizerProfile> = listOf(
            EqualizerProfile("flat", "Flat", enabled = false, listOf(0, 0, 0, 0, 0)),
            EqualizerProfile("natural", "Natural", enabled = true, listOf(100, 50, 0, 100, 150)),
            EqualizerProfile("balanced", "Balanced", enabled = true, listOf(150, 50, 0, 50, 150)),
            EqualizerProfile("bass", "Bass", enabled = true, listOf(550, 350, 0, 50, 0), bassBoostStrength = 450),
            EqualizerProfile("treble", "Treble", enabled = true, listOf(-50, 0, 100, 350, 550)),
            EqualizerProfile("vocal", "Vocal", enabled = true, listOf(-150, 100, 450, 300, -50)),
            EqualizerProfile("pop", "Pop", enabled = true, listOf(-100, 200, 400, 200, -100)),
            EqualizerProfile("rock", "Rock", enabled = true, listOf(450, 250, -100, 250, 450)),
            EqualizerProfile("jazz", "Jazz", enabled = true, listOf(300, 150, 100, 200, 350)),
            EqualizerProfile("classical", "Classical", enabled = true, listOf(400, 200, -100, 200, 400)),
            EqualizerProfile("electronic", "Electronic", enabled = true, listOf(500, 300, 0, 200, 450), virtualizerStrength = 300)
        )
    }
}
