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
      'JDK 17 (Temurin) + Android SDK Platform 35 + platform-tools',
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
    summary: 'Centralized compatible versions, Compose compiler stability rules for Kotlin 2.0.21, and AOT profileinstaller.',
    highlights: [
      'Official Gradle 8.9 wrapper + KSP Room schema export',
      'stabilityConfigurationFile marks domain.* models stable',
      'androidx.profileinstaller:1.4.1 for faster cold start',
    ],
  },
  {
    id: 'pill-nav',
    category: 'navigation',
    name: 'Finger-Following Pill Navigation',
    path: 'app/src/main/java/com/meowmelody/music/navigation/PillNavigationBar.kt',
    summary: 'Custom gesture-aware capsule navigation bar tracking horizontal finger drag and HorizontalPager progress smoothly.',
    highlights: [
      'pointerInput(detectHorizontalDragGestures) + Animatable',
      'Elastic capsule stretch & cancel snap-back',
      '10 pill styles, 4 indicator styles, haptic ticks',
      'Wide-screen adaptive PillNavigationRail',
    ],
  },
  {
    id: 'nav-editor',
    category: 'navigation',
    name: 'Navigation Editor Screen',
    path: 'app/src/main/java/com/meowmelody/music/navigation/NavigationEditorScreen.kt',
    summary: 'Add, hide, restore, rename, reorder, and customize navigation destinations with a live draggable preview bar.',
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
    name: 'Media3 PlaybackService & Split State',
    path: 'app/src/main/java/com/meowmelody/music/playback/PlaybackService.kt',
    summary: 'Singleton MediaLibraryService with split metadata/progress flows, dual-player PCM crossfade, and dynamic audio offload.',
    highlights: [
      'Injects TeeAudioProcessor into main & crossfade decks',
      'Disables audio offload only while visualizer is active',
      'Progress ticker pauses automatically when paused/hidden',
      'Gapless playback, sleep timer, widgets & Android Auto',
    ],
  },
  {
    id: 'visualizer',
    category: 'playback',
    name: 'Media3 PCM Visualizer & DSP Engine',
    path: 'app/src/main/java/com/meowmelody/music/audio/AudioVisualizerEngine.kt',
    summary: 'Lock-free ring buffer and pure-Kotlin radix-2 Cooley-Tukey FFT processor with zero RECORD_AUDIO mic permission.',
    highlights: [
      'Hann window, 1024-pt FFT, 35 Hz–15.5 kHz log bands',
      'PCM 8/16/24/32-bit & float safe indexed reads',
      'Draw-phase-only Canvas with pre-allocated Path & peaks',
      'All 5 visualizer styles + smooth gravity decay on pause',
    ],
  },
  {
    id: 'library',
    category: 'library',
    name: 'Incremental Sync & Room v2 DB',
    path: 'app/src/main/java/com/meowmelody/music/library/MediaStoreScanner.kt',
    summary: 'Generation-aware MediaStore scanner with Room MIGRATION_1_2 indexes, mutex guard, and chunk-safe >900-track deletes.',
    highlights: [
      'API 30+ MediaStore.getVersion() & getGeneration() skip',
      'Chunked 450-ID stale deletion inside withTransaction',
      'Debounced ContentObserver (1.5s) & SyncLogic helper',
      'LibraryViewModel computes shelves on Dispatchers.Default',
    ],
  },
  {
    id: 'screens',
    category: 'ui',
    name: 'Adaptive Compose UI & Coil Cache',
    path: 'app/src/main/java/com/meowmelody/music/core/DevicePerformance.kt',
    summary: 'RAM-aware ImageLoaderFactory, fast AsyncImage, contentType lazy lists, and blur-free fallback for entry-level GPUs.',
    highlights: [
      'Optimized for realme C31 / Android 13 / <= 4 GB RAM',
      'Replaces SubcomposeAsyncImage with cached AsyncImage',
      'Replaces live blur(64.dp) with radial gradient on low-RAM',
      'Explicit contentType + SavedStateHandle + manual-scroll lyrics',
    ],
  },
  {
    id: 'unit-tests',
    category: 'tests',
    name: 'Kotlin JUnit 4 Unit Tests',
    path: 'app/src/test/java/com/meowmelody/music/',
    summary: 'Deterministic unit tests covering FFT signal math, >900-track sync reconciliation, queue, lyrics, and navigation.',
    highlights: [
      'VisualizerSignalProcessorTest (silence, sine peak, decay)',
      'SyncLogicTest (generation skip, 1,800-track deletion chunks)',
      'LibraryLogicTest, QueueLogicTest & NavigationLogicTest',
    ],
  },
];

export const VERIFICATION_NOTES: string[] = [
  'This browser workspace does not include JDK or Android SDK; Gradle compilation, lintDebug, and JUnit 4 tests run on GitHub Actions or local Android Studio.',
  'All Android XML resources, Kotlin source/test files, and GitHub Actions workflows passed static structural checks with zero RECORD_AUDIO, INTERNET, SubcomposeAsyncImage, or legacy Visualizer references.',
  'Real-device testing (e.g., realme C31 / Android 13) is required to verify live PCM visualizer cadence across codecs, crossfade handoff, OEM EQ hardware effects, scroll frame timing, and Android Auto/widgets.',
  'Room database upgraded safely from v1 to v2 using non-destructive MIGRATION_1_2 preserving all playlists, favorites, ratings, notes, lyrics, and queues.',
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
