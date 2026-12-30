# Meow Melody ♫ — Native Android Music Player

**Meow Melody** (`com.meowmelody.music`) is a genuine, offline-first **native Android music player** built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Jetpack Media3 (ExoPlayer + MediaLibraryService)**, **Room**, and **Jetpack DataStore** — packaged with a **Gradle 8.9 Wrapper** and automated **GitHub Actions APK workflows**.

> **Note:** This workspace also includes a lightweight read-only Vite/React repository explorer shell for inspecting module metadata in browser-based environments. The actual music player application is 100% native Android Kotlin/Jetpack Compose under `app/`.

---

## Master Re-Engineering Highlights

### 1. Compact Floating Music Button (Old Mini-Player Removed)
- Completely removed `MiniPlayer.kt`, `MiniPlayerStyle`, `showMiniPlayer`, `miniPlayerStyle`, and all mini-player UI bars (while preserving backward compatibility for legacy saved JSON backups via `ignoreUnknownKeys = true`).
- Replaced with a **single compact, freely draggable 2D Floating Music Button** (`FloatingMusicButton.kt`) defaulting to the lower-right safe corner directly above navigation.
- Displays album artwork + tiny playback state badge + optional isolated miniature progress ring (zero song title, artist name, next/prev buttons, or full-width bar).
- Uses deferred `Modifier.offset { }` reads, safe inset/navigation-aware clamping (`FloatingButtonLogic.kt`), and persists normalized coordinates **only on drag end**. Tap opens Now Playing; full customization lives inside Settings Category 4.

### 2. Shared Media3 PCM Visualizer & Global Music-Reactive Background
- Single **`AudioVisualizerEngine`** fed by Media3 **`TeeAudioProcessor.AudioBufferSink`** on both the main `ExoPlayer` and crossfade deck (zero `RECORD_AUDIO` mic permission).
- Multi-consumer bitmask (`FOREGROUND_VISUALIZER` | `GLOBAL_BACKGROUND`) managed exclusively by `PlaybackController` so the engine runs only when at least one visible foreground consumer requests PCM frames — and `PlaybackService` cleanly toggles `AUDIO_OFFLOAD_MODE_DISABLED` / `AUDIO_OFFLOAD_MODE_ENABLED` for battery efficiency.
- Zero-allocation ping-pong double buffers feed both the Now Playing visualizer and a lightweight **`MusicVisualFeatures`** flow (`bass`, `mid`, `treble`, `rms`, `beatPulse`, `energyEnvelope`).
- **`GlobalReactiveBackground.kt`** renders once behind every screen (with transparent screen roots and translucent cards) in 4 styles (`Liquid Aurora`, `Atmospheric Flow`, `Soft Ribbons`, `Nebula Pulse`), offline AndroidX `Palette` artwork adaptation on a 64px bitmap, zero full-screen blur, lifecycle pausing, reduced-motion fallback, and low-RAM FPS caps.

### 3. Pill Navigation Geometry & Android Back Stack
- **`PillNavigationBar.kt`** uses a single shared `SlotGeometry` computed from inner content width after padding (eliminating the double-12dp drift bug), direct `mutableFloatStateOf` drag tracking (zero per-pixel coroutine launches), and deferred layout/graphicsLayer reads.
- **`MainActivity.kt`** enforces explicit priority-ordered Android `BackHandler` navigation (dialogs -> More sheet -> Now Playing -> Navigation Editor -> Equalizer -> deduplicated `navHistory` via `NavigationLogic.resolveBackTarget` -> system Back at true root) with `android:enableOnBackInvokedCallback="true"` in `AndroidManifest.xml`.

### 4. Incremental Sync, Room v2, Library Caching & 10-Category Settings
- **`LibraryViewModel.kt`** enforces strict `StructuralCache` invalidation: transient `playCount`, `lastPlayedMs`, and `isFavorite` updates never rebuild albums, artists, genres, folders, or duplicate groups.
- **`SongsScreen.kt`** uses a transparent canvas, O(1) alphabet jump map, pre-filtered `visibleTracks`, and track-ID-anchored scroll restoration.
- **`SettingsScreen.kt`** is reorganized into 10 searchable categories (Appearance, Global Background, Player & Visualizer, Floating Music Button, Playback & Audio, Navigation & Gestures, Music Library, Data & Backup, Accessibility & Performance, About & Privacy).
- Preserves **Room v2 `MIGRATION_1_2`**, API 30+ generation-aware `MediaStoreScanner` (chunked 450-ID deletes), Coil `ImageLoaderFactory`/`AsyncImage`, `DevicePerformance` (realme C31 / Android 13 / <= 4 GB RAM optimizations), and `profileinstaller:1.4.1`.

---

## Automated APK Build (GitHub Actions)

Workflow files:
- `.github/workflows/android-build.yml` — builds, unit-tests, lints, validates (`unzip -t`), and uploads **`MeowMelody-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`).
- `.github/workflows/android-release.yml` — builds signed (when signing secrets are configured, using `$RUNNER_TEMP` with guaranteed cleanup) or unsigned release APKs.

```bash
chmod +x gradlew
./gradlew --version
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

---

## Verification Status & Honest Limitations

- **Verified inside this workspace (no JDK / Android SDK / Git repo present):**
  - Changes live in this workspace and have **not** been pushed to GitHub.
  - Static Kotlin/XML/workflow audit: valid XML, zero `RECORD_AUDIO`/`INTERNET` permissions, zero legacy `MiniPlayer`/`SubcomposeAsyncImage`/`android.media.audiofx.Visualizer` references, balanced Kotlin delimiters, and preserved workflow safeguards.
  - Companion explorer unit tests (`node:test`), TypeScript/Vite build, lint, and headless browser visual check.
- **Must be executed in GitHub Actions or on a physical Android device (e.g., realme C31 / Android 13):**
  - Full Gradle compilation (`assembleDebug`, `assembleRelease`), `lintDebug`, and JUnit 4 unit tests (`FloatingButtonLogicTest`, `NavigationLogicTest`, `VisualizerSignalProcessorTest`, `SyncLogicTest`, `LibraryLogicTest`, `QueueLogicTest`).
  - Real-device playback, Floating Music Button drag feel, Global Reactive Background smoothness, PCM cadence across codecs, offload toggling, predictive back gesture, OEM EQ effects, Android Auto, and AppWidgets.
