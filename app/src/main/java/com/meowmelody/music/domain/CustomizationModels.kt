package com.meowmelody.music.domain

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    DARK,
    LIGHT,
    AMOLED,
    SYSTEM
}

@Serializable
enum class NavDestinationId(val defaultLabel: String, val defaultIconKey: String) {
    HOME("Home", "home"),
    SONGS("Songs", "music_note"),
    ALBUMS("Albums", "album"),
    ARTISTS("Artists", "person"),
    FOLDERS("Folders", "folder"),
    PLAYLISTS("Playlists", "queue_music"),
    FAVORITES("Favorites", "favorite"),
    GENRES("Genres", "category"),
    QUEUE("Queue", "playlist_play"),
    SEARCH("Search", "search"),
    SETTINGS("Settings", "settings"),
    EQUALIZER("Equalizer", "equalizer"),
    MEOW_AI("Meow AI", "auto_awesome"),
    MORE("More", "grid_view")
}

@Serializable
data class NavItemConfig(
    val id: NavDestinationId,
    val customLabel: String? = null,
    val iconKey: String = id.defaultIconKey,
    val visibleInPrimary: Boolean = true,
    val order: Int = 0,
    val showBadge: Boolean = false
) {
    val displayLabel: String
        get() = customLabel?.takeIf { it.isNotBlank() } ?: id.defaultLabel
}

@Serializable
enum class PillStyle(val displayName: String) {
    MINIMAL_PILL("Minimal Pill"),
    GLASS_PILL("Glass Pill"),
    FLOATING_PILL("Floating Pill"),
    FILLED_CAPSULE("Filled Capsule"),
    OUTLINE_CAPSULE("Outline Capsule"),
    COMPACT_ICON_PILL("Compact Icon"),
    ICON_AND_LABEL("Icon & Label"),
    FLOATING_BOTTOM("Floating Bottom"),
    HORIZONTAL_TOP("Top Horizontal"),
    ADAPTIVE("Adaptive")
}

@Serializable
enum class NavPlacement(val displayName: String) {
    BOTTOM("Bottom"),
    FLOATING_BOTTOM("Floating Bottom"),
    TOP_HORIZONTAL("Top Horizontal"),
    SIDE_RAIL("Side Rail (Wide Screens)")
}

@Serializable
enum class PillIndicatorStyle(val displayName: String) {
    SLIDING_CAPSULE("Sliding Capsule"),
    ELASTIC_STRETCH("Elastic Stretch"),
    GLOW_UNDERLINE("Glow Line"),
    OUTLINE_RING("Outline Ring")
}

@Serializable
enum class NavAnimationCurve(val displayName: String) {
    SPRING_FLUID("Fluid Spring"),
    SPRING_SNAPPY("Snappy Spring"),
    EASE_OUT("Smooth Ease"),
    LINEAR("Linear")
}

@Serializable
data class NavConfig(
    val items: List<NavItemConfig> = defaultNavItems(),
    val defaultDestination: NavDestinationId = NavDestinationId.HOME,
    val pillStyle: PillStyle = PillStyle.GLASS_PILL,
    val placement: NavPlacement = NavPlacement.FLOATING_BOTTOM,
    val indicatorStyle: PillIndicatorStyle = PillIndicatorStyle.ELASTIC_STRETCH,
    val animationCurve: NavAnimationCurve = NavAnimationCurve.SPRING_FLUID,
    val animationSpeedMs: Int = 220,
    val cornerRadiusDp: Float = 28f,
    val heightDp: Float = 62f,
    val pillHorizontalPaddingDp: Float = 12f,
    val itemSpacingDp: Float = 4f,
    val iconSizeDp: Float = 22f,
    val labelSizeSp: Float = 11f,
    val iconLabelSpacingDp: Float = 3f,
    val showLabels: Boolean = true,
    val showBorder: Boolean = true,
    val transparency: Float = 0.90f,
    val shadowElevationDp: Float = 10f,
    val hapticFeedback: Boolean = true,
    val swipeNavigationEnabled: Boolean = true,
    val dragIndicatorEnabled: Boolean = true,
    val autoHideOnScroll: Boolean = false,
    val compactMode: Boolean = false,
    val customBackgroundHex: String? = null,
    val customSelectedPillHex: String? = null,
    val customSelectedTextHex: String? = null,
    val customUnselectedTextHex: String? = null
) {
    companion object {
        fun defaultNavItems(): List<NavItemConfig> = listOf(
            NavItemConfig(NavDestinationId.HOME, order = 0, visibleInPrimary = true),
            NavItemConfig(NavDestinationId.SONGS, order = 1, visibleInPrimary = true),
            NavItemConfig(NavDestinationId.ALBUMS, order = 2, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.FOLDERS, order = 3, visibleInPrimary = true),
            NavItemConfig(NavDestinationId.PLAYLISTS, order = 4, visibleInPrimary = true),
            NavItemConfig(NavDestinationId.ARTISTS, order = 5, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.FAVORITES, order = 6, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.GENRES, order = 7, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.QUEUE, order = 8, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.SEARCH, order = 9, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.EQUALIZER, order = 10, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.SETTINGS, order = 11, visibleInPrimary = false),
            NavItemConfig(NavDestinationId.MEOW_AI, order = 12, visibleInPrimary = false)
        )
    }
}

@Serializable
enum class PlayerLayoutStyle(val displayName: String) {
    MINIMAL("Minimal"),
    LARGE_ARTWORK("Large Artwork"),
    GLASS("Glass"),
    EDITORIAL_BLUR("Editorial Blur"),
    CLASSIC("Classic"),
    COMPACT("Compact"),
    GRADIENT("Gradient"),
    DYNAMIC_ARTWORK("Dynamic Artwork"),
    STUDIO("Studio"),
    CUSTOM("Custom")
}

@Serializable
enum class PlayerThemeStyle(val displayName: String) {
    STANDARD("Standard"),
    KAWAII_ANIME("Kawaii Anime Player")
}

@Serializable
enum class FloatingButtonShape(val displayName: String) {
    CIRCLE("Circle"),
    SQUIRCLE("Soft Rounded"),
    ROUNDED_SQUARE("Rounded Square")
}

@Serializable
data class FloatingButtonSettings(
    val enabled: Boolean = true,
    val sizeDp: Float = 56f,
    val shape: FloatingButtonShape = FloatingButtonShape.CIRCLE,
    val showArtwork: Boolean = true,
    val showProgressRing: Boolean = true,
    val opacity: Float = 0.96f,
    val borderIntensity: Float = 0.30f,
    val glowIntensity: Float = 0.18f,
    val hapticFeedback: Boolean = true,
    /** Normalized [0f..1f] coordinates inside safe usable bounds; null means default lower-right above nav. */
    val normalizedX: Float? = null,
    val normalizedY: Float? = null
)

@Serializable
enum class GlobalBackgroundStyle(val displayName: String) {
    LIQUID_AURORA("Liquid Aurora"),
    ATMOSPHERIC_FLOW("Atmospheric Flow"),
    SOFT_RIBBONS("Soft Ribbons"),
    NEBULA_PULSE("Nebula Pulse")
}

@Serializable
enum class BackgroundColorSource(val displayName: String) {
    ARTWORK_AND_ACCENT("Artwork + Accent"),
    THEME_ACCENT("Theme Accent"),
    ARTWORK_ONLY("Artwork Palette"),
    AMBIENT_MONOCHROME("Ambient Dark")
}

@Serializable
enum class AnimatedLightingMode(val displayName: String) {
    OFF("Off"),
    SUBTLE("Subtle"),
    ENHANCED("Enhanced")
}

@Serializable
data class GlobalBackgroundSettings(
    val enabled: Boolean = true,
    val style: GlobalBackgroundStyle = GlobalBackgroundStyle.LIQUID_AURORA,
    val intensity: Float = 0.34f,
    val opacity: Float = 0.28f,
    val colorSource: BackgroundColorSource = BackgroundColorSource.ARTWORK_AND_ACCENT,
    val artworkColorAdaptation: Boolean = true,
    val targetFps: Int = 20,
    val lowPowerMode: Boolean = false,
    val reducedMotion: Boolean = false,
    val lightingMode: AnimatedLightingMode = AnimatedLightingMode.SUBTLE,
    val lightingIntensity: Float = 0.48f,
    val artworkHaloEnabled: Boolean = true,
    val respectBatterySaver: Boolean = true
)

@Serializable
enum class SeekBarStyle(val displayName: String) {
    WAVE_BAR("Smooth Line"),
    THICK_PILL("Thick Pill"),
    SEGMENTED("Segmented Bars"),
    SLIM_MINIMAL("Slim Minimal")
}

@Serializable
enum class VisualizerStyle(val displayName: String) {
    SPECTRUM_BARS("Spectrum Bars"),
    WAVEFORM("Waveform"),
    CIRCULAR_SPECTRUM("Circular Spectrum"),
    FREQUENCY_LINE("Frequency Line"),
    MINIMAL_PULSE("Minimal Pulse"),
    MIRRORED_SPECTRUM("Mirrored Spectrum")
}

@Serializable
enum class DoubleTapArtworkAction(val displayName: String) {
    FAVORITE("Toggle Favorite"),
    PLAY_PAUSE("Play / Pause"),
    SHOW_LYRICS("Toggle Lyrics"),
    SHOW_METADATA("Show Metadata"),
    NONE("Disabled")
}

@Serializable
data class VisualizerSettings(
    val enabled: Boolean = true,
    val style: VisualizerStyle = VisualizerStyle.SPECTRUM_BARS,
    val barCount: Int = 24,
    val sensitivity: Float = 0.9f,
    val heightDp: Float = 44f,
    val targetFps: Int = 30,
    val lowPowerMode: Boolean = false,
    val useAccentColor: Boolean = true
)

@Serializable
data class PlayerSettings(
    val layoutStyle: PlayerLayoutStyle = PlayerLayoutStyle.GLASS,
    val seekBarStyle: SeekBarStyle = SeekBarStyle.THICK_PILL,
    val artworkCornerRadiusDp: Float = 26f,
    val artworkScale: Float = 1.0f,
    val blurredArtworkBackground: Boolean = false,
    val dynamicArtworkColors: Boolean = true,
    val swipeArtworkToSkip: Boolean = true,
    val swipeDownToCollapse: Boolean = true,
    val doubleTapAction: DoubleTapArtworkAction = DoubleTapArtworkAction.FAVORITE,
    val showAudioBadge: Boolean = true,
    val themeStyle: PlayerThemeStyle = PlayerThemeStyle.STANDARD,
    val kawaiiReducedMotion: Boolean = false,
    val visualizer: VisualizerSettings = VisualizerSettings()
)

@Serializable
data class ColorPaletteConfig(
    val primaryHex: String = "#F2A6C9",
    val secondaryHex: String = "#B5AAFF",
    val tertiaryHex: String = "#91DCCB",
    val accentHex: String = "#F2A6C9",
    val highlightHex: String = "#FFD4E7",
    val backgroundHex: String = "#08090D",
    val surfaceHex: String = "#12141B",
    val textPrimaryHex: String = "#F7F4F8",
    val textSecondaryHex: String = "#AAA5B2",
    val playerControlHex: String = "#FFF8FC",
    val artworkOverlayHex: String = "#9908090D",
    val useDynamicColor: Boolean = false
)

@Serializable
data class LayoutSettings(
    val songRowHeightDp: Float = 64f,
    val artworkSizeDp: Float = 44f,
    val cardCornerRadiusDp: Float = 18f,
    val cardSpacingDp: Float = 10f,
    val albumGridColumns: Int = 2,
    val showArtworkInLists: Boolean = true,
    val showAlbumInSongRows: Boolean = true,
    val showDurationInSongRows: Boolean = true,
    val albumListMode: Boolean = false,
    val linearFolderMode: Boolean = false
)

@Serializable
data class AnimationSettings(
    val enabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val screenTransitionMs: Int = 200,
    val artworkTransitionEnabled: Boolean = true,
    val favoritePopAnimation: Boolean = true,
    val playerExpandMs: Int = 260
)

@Serializable
enum class HomeSectionId(val displayName: String) {
    QUICK_SHORTCUTS("Quick Shortcuts"),
    CONTINUE_LISTENING("Continue Listening"),
    RECENTLY_PLAYED("Recently Played"),
    RECENTLY_ADDED("Recently Added"),
    FAVORITES("Favorites"),
    MOST_PLAYED("Most Played"),
    RECENT_ALBUMS("Recently Played Albums"),
    FREQUENT_ARTISTS("Frequently Played Artists"),
    RECENT_PLAYLISTS("Playlists")
}

@Serializable
data class HomeSectionConfig(
    val id: HomeSectionId,
    val visible: Boolean = true,
    val order: Int = 0
)

@Serializable
data class PlaybackPrefs(
    val gaplessPlayback: Boolean = false,
    /** Repeat the complete active queue indefinitely when enabled. */
    val endlessPlayback: Boolean = false,
    val crossfadeDurationMs: Int = 0,
    val fadeInOnPlayMs: Int = 250,
    val fadeOutOnPauseMs: Int = 200,
    val fadeInOnResumeMs: Int = 200,
    val playbackSpeed: Float = 1.0f,
    val preservePitch: Boolean = true,
    val pauseOnHeadphoneDisconnect: Boolean = true,
    val resumePreviousQueueOnLaunch: Boolean = true,
    val monoAudio: Boolean = false,
    val stereoBalance: Float = 0f
)

@Serializable
data class EqualizerProfile(
    val id: String = "default",
    val name: String = "Flat",
    val enabled: Boolean = false,
    val bandLevelsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val loudnessGainMb: Int = 0,
    val reverbPreset: Int = 0,
    val outputTarget: AudioOutputTarget = AudioOutputTarget.ALL
)

@Serializable
enum class AudioOutputTarget(val displayName: String) {
    ALL("All Outputs"),
    SPEAKER("Device Speaker"),
    WIRED("Wired Headphones"),
    BLUETOOTH("Bluetooth Audio")
}

@Serializable
enum class PerformanceMode(val displayName: String) {
    FULL_PERFORMANCE("Full Performance"),
    BALANCED("Balanced"),
    REDUCED_PERFORMANCE("Reduced Performance"),

    // Retained only to safely read older saved preference values.
    AUTO("Auto (Adaptive)"),
    QUALITY("Full Quality"),
    LOW_POWER("Low-Power")
}

@Serializable
data class FullCustomizationState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val palette: ColorPaletteConfig = ColorPaletteConfig(),
    val borderOpacity: Float = 0.16f,
    val surfaceTransparency: Float = 0.90f,
    val globalCornerRadiusDp: Float = 22f,
    val navConfig: NavConfig = NavConfig(),
    val playerSettings: PlayerSettings = PlayerSettings(),
    val floatingButton: FloatingButtonSettings = FloatingButtonSettings(),
    val globalBackground: GlobalBackgroundSettings = GlobalBackgroundSettings(),
    val layoutSettings: LayoutSettings = LayoutSettings(),
    val animationSettings: AnimationSettings = AnimationSettings(),
    val homeSections: List<HomeSectionConfig> = defaultHomeSections(),
    val playbackPrefs: PlaybackPrefs = PlaybackPrefs(),
    val performanceMode: PerformanceMode = PerformanceMode.FULL_PERFORMANCE,
    val widgetStyle: String = "GLASS",
    val activePresetName: String = "Midnight Kawaii Glass"
) {
    companion object {
        fun defaultHomeSections(): List<HomeSectionConfig> = HomeSectionId.entries.mapIndexed { idx, id ->
            HomeSectionConfig(id = id, visible = true, order = idx)
        }
    }
}

@Serializable
data class AppearancePreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val themeMode: ThemeMode,
    val palette: ColorPaletteConfig,
    val navStyle: PillStyle,
    val playerLayout: PlayerLayoutStyle,
    val cornerRadiusDp: Float,
    val surfaceTransparency: Float
)

@Serializable
data class LyricsBackupEntry(
    val rawText: String,
    val offsetMs: Long = 0L,
    val sourceLabel: String = "Restored",
    val updatedAtMs: Long = 0L
)

@Serializable
data class MeowMelodyBackup(
    val version: Int = 1,
    val exportedAtMs: Long = 0L,
    val customization: FullCustomizationState = FullCustomizationState(),
    val customPresets: List<AppearancePreset> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val favoriteTrackIds: List<Long> = emptyList(),
    val ratings: Map<Long, Int> = emptyMap(),
    val notes: Map<Long, String> = emptyMap(),
    val tags: Map<Long, String> = emptyMap(),
    val lyricsOverrides: Map<Long, String> = emptyMap(),
    val equalizerProfiles: List<EqualizerProfile> = emptyList(),
    val excludedFolders: List<String> = emptyList(),
    // Version 3 preserves exact lyric timing offsets and provenance. Older backups use lyricsOverrides.
    val lyricsCache: Map<Long, LyricsBackupEntry> = emptyMap()
)
