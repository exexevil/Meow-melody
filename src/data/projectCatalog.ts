export type ModuleCategory = 'all' | 'build' | 'navigation' | 'playback' | 'library' | 'ui' | 'tests';

export interface ProjectModuleItem {
  id: string;
  category: Exclude<ModuleCategory, 'all'>;
  name: string;
  path: string;
  summary: string;
  highlights: string[];
}

export interface BuildFact {
  label: string;
  value: string;
}

export const BUILD_FACTS: BuildFact[] = [
  { label: 'Package ID', value: 'com.meowmelody.music' },
  { label: 'Language & UI', value: 'Kotlin 2.0.21 · Jetpack Compose' },
  { label: 'Audio Engine', value: 'Media3 1.5.1 · TeeAudioProcessor' },
  { label: 'Persistence', value: 'Room 2.6.1 (v2) · DataStore 1.1.1' },
  { label: 'SDK Target', value: 'minSdk 26 · compile/target 35' },
  { label: 'Gradle Wrapper', value: 'Gradle 8.9 · AGP 8.7.3' },
];

export const PROJECT_MODULES: ProjectModuleItem[] = [
  {
    id: 'workflows',
    category: 'build',
    name: 'GitHub Actions APK Workflows',
    path: '.github/workflows/android-build.yml',
    summary: 'Builds, tests, lints, validates with unzip -t, and uploads debug/release APKs on Ubuntu without Android Studio.',
    highlights: [
      'actions/checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6',
      'accept-android-sdk-licenses & strict set -euo pipefail',
      'Runs testDebugUnitTest, lintDebug, assembleDebug',
      'Release keystore decoded safely inside $RUNNER_TEMP',
    ],
  },
  {
    id: 'gradle',
    category: 'build',
    name: 'Gradle, Stability & ProfileInstaller',
    path: 'app/compose_compiler_config.conf',
    summary: 'Compatible versions, immutable-only Compose stability rules for Kotlin 2.0.21, and AOT profileinstaller.',
    highlights: [
      'Official Gradle 8.9 wrapper + KSP Room schema export',
      'Removed mutable java.util.{List,Set,Map} stability entries',
      'Marks MusicVisualFeatures, PerformanceProfile & domain.* stable',
    ],
  },
  {
    id: 'pill-nav',
    category: 'navigation',
    name: 'Pill Navigation & Shared SlotGeometry',
    path: 'app/src/main/java/com/meowmelody/music/navigation/PillNavigationBar.kt',
    summary: 'Shared coordinate geometry eliminates double-padding drift with zero per-pixel coroutine launches during drag.',
    highlights: [
      'Single SlotGeometry source of truth for indicator & touch targets',
      'Direct mutableFloatStateOf drag tracking & deferred offset reads',
      'Explicit BackHandler priority stack + enableOnBackInvokedCallback',
      'Wide-screen adaptive PillNavigationRail',
    ],
  },
  {
    id: 'nav-editor',
    category: 'navigation',
    name: 'Navigation Editor Screen',
    path: 'app/src/main/java/com/meowmelody/music/navigation/NavigationEditorScreen.kt',
    summary: 'Add, hide, restore, rename, reorder, and customize navigation destinations over a translucent scrim.',
    highlights: [
      'Preserves at least 1 primary destination at all times',
      'Hidden destinations remain reachable in More directory',
      '20 Material Rounded icons + custom label renaming',
      'Persisted via Jetpack DataStore',
    ],
  },
  {
    id: 'playback',
    category: 'playback',
    name: 'Media3 PlaybackService & Offload Control',
    path: 'app/src/main/java/com/meowmelody/music/playback/PlaybackService.kt',
    summary: 'Singleton MediaLibraryService with dual-player PCM crossfade, audio offload toggling, and PlaybackController bitmask ownership.',
    highlights: [
      'Injects TeeAudioProcessor into main & crossfade decks',
      'Uses AUDIO_OFFLOAD_MODE_ENABLED when PCM analysis is idle',
      'Consumer bitmask owned solely by PlaybackController',
      'Gapless playback, sleep timer, widgets & Android Auto',
    ],
  },
  {
    id: 'visualizer',
    category: 'playback',
    name: 'Shared PCM FFT & Global Background',
    path: 'app/src/main/java/com/meowmelody/music/audio/AudioVisualizerEngine.kt',
    summary: 'Multi-consumer zero-allocation ping-pong FFT engine powering both Now Playing visualizer and GlobalReactiveBackground.',
    highlights: [
      'FOREGROUND_VISUALIZER | GLOBAL_BACKGROUND bitmask demand',
      'MusicVisualFeatures flow: bass, mid, treble, rms, beatPulse',
      '4 background styles + offline AndroidX Palette (64px bitmap)',
      'Zero RECORD_AUDIO mic permission & zero full-screen blur',
    ],
  },
  {
    id: 'library',
    category: 'library',
    name: 'Structural Cache & Room v2 Sync',
    path: 'app/src/main/java/com/meowmelody/music/ui/LibraryViewModel.kt',
    summary: 'Generation-aware MediaStore scanner paired with StructuralCache invalidation and O(1) Songs alphabet jumps.',
    highlights: [
      'Play counts & favorites never rebuild albums/artists/genres/folders',
      'API 30+ MediaStore.getVersion() & getGeneration() skip',
      'Chunked 450-ID stale deletion inside withTransaction',
      'Track-ID-anchored SongsScreen scroll restoration',
    ],
  },
  {
    id: 'floating-button',
    category: 'ui',
    name: 'Floating Music Button & 10-Category Settings',
    path: 'app/src/main/java/com/meowmelody/music/ui/components/FloatingMusicButton.kt',
    summary: 'Replaces the old mini-player with one compact draggable artwork button and reorganizes Settings into 10 searchable categories.',
    highlights: [
      'Default lower-right above nav; free 2D drag with safe clamping',
      'Artwork + state badge + isolated optional mini progress ring',
      'Old MiniPlayer removed while legacy JSON backups decode safely',
      '10 searchable Settings categories with translucent cards',
    ],
  },
  {
    id: 'unit-tests',
    category: 'tests',
    name: 'Kotlin JUnit 4 Unit Tests',
    path: 'app/src/test/java/com/meowmelody/music/',
    summary: 'Deterministic unit tests covering FloatingButtonLogic, Back stack & SlotGeometry, ping-pong FFT, sync, and library logic.',
    highlights: [
      'FloatingButtonLogicTest (bounds, clamping, orientation, slop)',
      'NavigationLogicTest (SlotGeometry, pushDestination, resolveBackTarget)',
      'VisualizerSignalProcessorTest (silence, sine, decay, ping-pong)',
      'SyncLogicTest (generation skip, 1,800-track deletion chunks)',
    ],
  },
];

export const VERIFICATION_NOTES: string[] = [
  'This browser workspace has no JDK, Android SDK, or git remote; changes are saved locally here and not pushed to GitHub.',
  'Static audits verify valid XML, zero RECORD_AUDIO/INTERNET permissions, zero MiniPlayer/SubcomposeAsyncImage/legacy Visualizer references, and balanced Kotlin syntax.',
  'Gradle builds (assembleDebug, assembleRelease), lintDebug, and JUnit 4 tests must run on GitHub Actions or local Android Studio.',
  'Physical realme C31 / Android 13 testing is required to validate live PCM reactivity, Floating Button drag feel, predictive back, and scroll cadence.',
];

export function filterModules(
  modules: ProjectModuleItem[],
  category: ModuleCategory,
  searchQuery: string
): ProjectModuleItem[] {
  const q = searchQuery.trim().toLowerCase();
  return modules.filter((mod) => {
    const matchCategory = category === 'all' || mod.category === category;
    if (!matchCategory) return false;
    if (!q) return true;
    return (
      mod.name.toLowerCase().includes(q) ||
      mod.path.toLowerCase().includes(q) ||
      mod.summary.toLowerCase().includes(q) ||
      mod.highlights.some((h) => h.toLowerCase().includes(q))
    );
  });
}
