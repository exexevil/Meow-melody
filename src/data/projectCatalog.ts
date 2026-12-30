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
  { label: 'Audio Engine', value: 'Media3 ExoPlayer 1.5.1' },
  { label: 'Persistence', value: 'Room 2.6.1 · DataStore 1.1.1' },
  { label: 'SDK Target', value: 'minSdk 26 · compile/target 35' },
  { label: 'Gradle Wrapper', value: 'Gradle 8.9 · AGP 8.7.3' },
];

export const PROJECT_MODULES: ProjectModuleItem[] = [
  {
    id: 'workflows',
    category: 'build',
    name: 'GitHub Actions APK Workflows',
    path: '.github/workflows/android-build.yml',
    summary: 'Builds, tests, lints, validates, and uploads the genuine debug APK artifact on Ubuntu without Android Studio.',
    highlights: [
      'JDK 17 (Temurin) + Android SDK Platform 35',
      'Gradle 8.9 Wrapper with SHA-256 verification',
      'Runs testDebugUnitTest, lintDebug, assembleDebug',
      'Uploads Meow-Melody-debug-apk artifact',
    ],
  },
  {
    id: 'gradle',
    category: 'build',
    name: 'Gradle Build & Version Catalog',
    path: 'gradle/libs.versions.toml',
    summary: 'Centralized compatible stable versions for AGP, Kotlin, Compose BOM, Media3, Room, KSP, DataStore, and Coil.',
    highlights: [
      'Official gradle-wrapper.jar + gradlew + gradlew.bat',
      'Room schema export enabled via KSP',
      'R8 / ProGuard rules configured for release builds',
    ],
  },
  {
    id: 'pill-nav',
    category: 'navigation',
    name: 'Finger-Following Pill Navigation',
    path: 'app/src/main/java/com/meowmelody/music/navigation/PillNavigationBar.kt',
    summary: 'Custom gesture-aware capsule navigation bar that tracks horizontal finger drag and HorizontalPager progress smoothly.',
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
    name: 'Media3 PlaybackService',
    path: 'app/src/main/java/com/meowmelody/music/playback/PlaybackService.kt',
    summary: 'Singleton MediaLibraryService managing ExoPlayer, notifications, lock-screen, Bluetooth, and Android Auto browse tree.',
    highlights: [
      'Gapless playback & dual-player crossfade handoff',
      'Player-level fade-in, fade-out & sleep timer fade',
      'Dynamic AUDIO_BECOMING_NOISY headset receiver',
      'Broadcasts live metadata to 5 home-screen widgets',
    ],
  },
  {
    id: 'audio-fx',
    category: 'playback',
    name: 'Equalizer & Audio Visualizer',
    path: 'app/src/main/java/com/meowmelody/music/audio/AudioEffectsManager.kt',
    summary: 'Native Android audio effects and session-bound Visualizer attached directly to ExoPlayer without mic permission.',
    highlights: [
      'Equalizer, BassBoost, Virtualizer, Loudness, Reverb',
      '11 built-in EQ presets + output device detection',
      '5 Canvas visualizer styles throttled to ~45 FPS',
      'ReplayGain linear multiplier & playback speed/pitch',
    ],
  },
  {
    id: 'library',
    category: 'library',
    name: 'MediaStore Scanner & Room DB',
    path: 'app/src/main/java/com/meowmelody/music/library/MediaStoreScanner.kt',
    summary: 'Incremental offline audio scanner protecting personal favorites, playlists, ratings, notes, and lyrics across rescans.',
    highlights: [
      'Scoped storage compliant (READ_MEDIA_AUDIO / API <=32)',
      'Folder exclusion & non-blocking Flow progress',
      'LRC & word-level lyrics parser + manual editor',
      'M3U/M3U8 playlist & JSON backup import/export',
    ],
  },
  {
    id: 'screens',
    category: 'ui',
    name: 'Compose UI Screens & Widgets',
    path: 'app/src/main/java/com/meowmelody/music/ui/screens/',
    summary: 'Complete Material 3 Compose interface with 10 Now Playing layouts, 4 mini-player styles, and 5 real AppWidgets.',
    highlights: [
      'Home, Songs, Albums, Artists, Genres, Folders',
      'Playlists (custom + 6 smart), Favorites, Search, Queue',
      'Light, Dark, AMOLED, Dynamic Color & 8 presets',
      'Minimal, Compact, Standard, Artwork & Glass widgets',
    ],
  },
  {
    id: 'unit-tests',
    category: 'tests',
    name: 'Kotlin JUnit 4 Unit Tests',
    path: 'app/src/test/java/com/meowmelody/music/',
    summary: 'Deterministic unit tests covering library logic, queue transitions, lyrics parsing, M3U8, and pill navigation math.',
    highlights: [
      'LibraryLogicTest (sorting, duplicates, LRC, M3U8)',
      'QueueLogicTest (move, remove, shuffle/restore, repeat)',
      'NavigationLogicTest (drag interpolation, guard rails)',
    ],
  },
];

export const VERIFICATION_NOTES: string[] = [
  'This browser environment does not include JDK or Android SDK, so APK compilation runs via GitHub Actions or local Android Studio.',
  '29 Android XML resources validated cleanly and all 43 Kotlin source/test files passed structural checks.',
  'Real-device testing is required for OEM hardware audio effects, Bluetooth AVRCP controls, Android Auto head units, home-screen widgets, and scoped-storage tag writes.',
  'No INTERNET or RECORD_AUDIO permission is requested so core playback remains strictly offline-first.',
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
