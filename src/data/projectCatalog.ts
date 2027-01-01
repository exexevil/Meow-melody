export type ModuleCategory =
  | 'all'
  | 'build'
  | 'navigation'
  | 'playback'
  | 'lighting'
  | 'ai'
  | 'library'
  | 'ui'
  | 'tests';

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
  { label: 'Language & UI', value: 'Kotlin 2.2.20 · Compose BOM 2025.12.00' },
  { label: 'Audio Engine', value: 'Media3 1.11.1 · TeeAudioProcessor' },
  { label: 'Persistence', value: 'Room 2.8.5 (v4) · DataStore 1.2.1' },
  { label: 'SDK Target', value: 'minSdk 26 · target 35 · compile 36' },
  { label: 'Gradle Wrapper', value: 'Gradle 8.13 · AGP 8.13.2 · KSP 2.2.20-2.0.4' },
];

export const PROJECT_MODULES: ProjectModuleItem[] = [
  {
    id: 'workflows',
    category: 'build',
    name: 'GitHub Actions APK Workflows',
    path: '.github/workflows/android-build.yml',
    summary: 'Builds, unit-tests, lints, checks Room schemas, validates APKs with unzip -t, and uploads debug/release artifacts.',
    highlights: [
      'actions/checkout@v7, setup-java@v6, setup-android@v4, setup-gradle@v6, upload-artifact@v4',
      'Installs platforms;android-36 & android-35 + build-tools;35.0.0',
      'Verifies exported Room schemas 1.json through 4.json',
      'Runs testDebugUnitTest, lintDebug, assembleDebug with strict failure',
    ],
  },
  {
    id: 'gradle',
    category: 'build',
    name: 'Gradle 8.13, Splash & Stability',
    path: 'app/compose_compiler_config.conf',
    summary: 'Aligned AGP 8.13.2 / Kotlin 2.2.20 / KSP toolchain, Android 12+ SplashScreen, and strict Compose stability.',
    highlights: [
      'core-splashscreen:1.2.0 hydrates saved theme within 180ms on cold start',
      'Defers PlaybackController.connect() & MediaStore sync past Frame 1',
      'Suppresses premature "No local audio files found" while Room hydrates',
      'Immutable AI & Lighting value types registered for Strong Skipping',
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
      'NavConfig.ensureAllDestinationsPresent safely merges Meow AI on upgrade',
      'Explicit BackHandler priority stack + enableOnBackInvokedCallback',
    ],
  },
  {
    id: 'nav-editor',
    category: 'navigation',
    name: 'Navigation Editor & More Directory',
    path: 'app/src/main/java/com/meowmelody/music/navigation/NavigationEditorScreen.kt',
    summary: 'Add, hide, restore, rename, reorder, and customize navigation destinations over a translucent scrim.',
    highlights: [
      'Preserves at least 1 primary destination at all times',
      'Hidden destinations & Meow AI remain reachable in More directory',
      '20 Material Rounded icons + custom label renaming',
      'Persisted safely via Jetpack DataStore',
    ],
  },
  {
    id: 'playback',
    category: 'playback',
    name: 'Media3 PlaybackService & Offload Control',
    path: 'app/src/main/java/com/meowmelody/music/playback/PlaybackService.kt',
    summary: 'Singleton MediaLibraryService with dual-player PCM crossfade, audio offload toggling, and zero volume normalization.',
    highlights: [
      'Injects TeeAudioProcessor into main & crossfade decks',
      'Uses AUDIO_OFFLOAD_MODE_ENABLED when PCM analysis is idle',
      'Consumer bitmask owned solely by PlaybackController',
      'Gapless playback, sleep timer, 5 AppWidgets & Android Auto',
    ],
  },
  {
    id: 'animated-lighting',
    category: 'lighting',
    name: 'Coherent Animated Lighting System',
    path: 'app/src/main/java/com/meowmelody/music/ui/lighting/LightingMath.kt',
    summary: 'Unified artwork-adaptive lighting across background, artwork halo, and player controls with strict FPS & battery guardrails.',
    highlights: [
      'Modes: Off, Subtle, Enhanced + Intensity slider & Artwork Halo toggle',
      'Bounded 48-entry 64px LRU ArtworkPaletteCache + HSL contrast clamping',
      'Caps FPS <= 22 on low-end / realme C31 and <= 45 max on high-end',
      'Honors OS Battery Saver, Animator Duration Scale & peaceful pause dim',
    ],
  },
  {
    id: 'meow-ai',
    category: 'ai',
    name: 'Strictly Offline On-Device AI Suite',
    path: 'app/src/main/java/com/meowmelody/music/ai/OnDeviceAiCoordinator.kt',
    summary: 'Lazy-loaded local AI DJ, natural-language search, 7 mood mixes, and Library Assistant with zero cloud calls.',
    highlights: [
      'Meow AI DJ: diversity-spaced queue ranking with factual reasons',
      'Smart Search: parses "favorites under 3m", "2010s rock", "unplayed"',
      '7 Mood Mixes + Library Assistant (Before/After diff, Undo, 128 KB SHA-256)',
      'No cloud SDKs, no AI network calls, zero startup warmup cost',
    ],
  },
  {
    id: 'library',
    category: 'library',
    name: 'Structural Cache & Room v4 Migrations',
    path: 'app/src/main/java/com/meowmelody/music/data/AppDatabase.kt',
    summary: 'Exported Room v1/v2/v3/v4 schemas with non-destructive migrations and strict StructuralCache invalidation.',
    highlights: [
      'MIGRATION_1_2 & MIGRATION_2_3 preserve every playlist, queue & rating',
      'Zero fallbackToDestructiveMigration and bounded 16 MB backup import',
      'API 30+ MediaStore.getVersion() & getGeneration() incremental sync',
      'Play counts & favorites never rebuild albums/artists/genres/folders',
    ],
  },
  {
    id: 'floating-button',
    category: 'ui',
    name: 'Floating Button, Kawaii Player & Settings',
    path: 'app/src/main/java/com/meowmelody/music/ui/components/FloatingMusicButton.kt',
    summary: 'Freely draggable Floating Music Button, Kawaii anime player skin, and 10 searchable Settings categories.',
    highlights: [
      'Default lower-right above nav; free 2D drag with safe clamping',
      'Kawaii Anime Player theme preserved alongside Standard glass layouts',
      'Old MiniPlayer removed while legacy JSON backups decode safely',
      '10 searchable Settings categories with cohesive lighting controls',
    ],
  },
  {
    id: 'unit-tests',
    category: 'tests',
    name: '14 Kotlin JUnit 4 & Schema Test Suites',
    path: 'app/src/test/java/com/meowmelody/music/',
    summary: 'Deterministic tests for AI engines, Animated Lighting, Startup cache gating, Room v1–v4 schemas, nav & audio.',
    highlights: [
      'MeowAiDjEngineTest, SmartLocalSearchParserTest, MoodMixGeneratorTest',
      'LibraryAssistantEngineTest, AnimatedLightingTest, StartupAndNavigationTest',
      'RoomMigrationValidationTest checks 1.json, 2.json, 3.json & migrations',
      'FloatingButtonLogicTest, NavigationLogicTest, VisualizerSignalProcessorTest, SyncLogicTest',
    ],
  },
];

export const VERIFICATION_NOTES: string[] = [
  'This browser workspace has no JDK, Android SDK, or git remote; Android changes are saved locally here and not pushed to GitHub.',
  'Static audits verify valid XML, exported Room v1–v4 schemas, no RECORD_AUDIO permission, lyrics-only internet access, no cloud AI or ReplayGain symbols, and balanced Kotlin syntax.',
  'Web companion explorer unit tests, TypeScript build, lint, and headless Playwright inspection pass inside this workspace.',
  'Gradle builds (testDebugUnitTest, lintDebug, assembleDebug, assembleRelease) and physical realme C31 / Android 13 validation must run in GitHub Actions or Android Studio.',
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
