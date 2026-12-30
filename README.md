# Meow Melody ♫ — Native Android Music Player

**Meow Melody** (`com.meowmelody.music`) is a genuine, offline-first **native Android music player** built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Jetpack Media3 (ExoPlayer + MediaLibraryService)**, **Room**, and **Jetpack DataStore** — packaged with a verified **Gradle 8.9 Wrapper** and automated **GitHub Actions APK workflows**.

> **Note:** This repository also includes a lightweight read-only Vite/React repository explorer shell for inspecting module metadata inside browser-based workspaces. The actual music player application is 100% native Android Kotlin/Jetpack Compose under `app/`.

---

## Re-Engineered Performance & Visualizer Architecture

### 1. Real-Time Media3 PCM Audio Visualizer (Zero `RECORD_AUDIO`!)
- Replaced the legacy `android.media.audiofx.Visualizer` API with a **Media3 `TeeAudioProcessor.AudioBufferSink`** injected into both the primary `ExoPlayer` and crossfade secondary deck via `DefaultRenderersFactory.buildAudioSink()`.
- Lock-free, pre-allocated ring buffers (`PcmRingBuffer`) decode `PCM_8BIT`, `PCM_16BIT`, `PCM_24BIT`, `PCM_32BIT`, and `PCM_FLOAT` safely using indexed `ByteBuffer` reads (zero allocations and zero buffer mutation on the audio thread).
- Pure-Kotlin **`VisualizerSignalProcessor`** implements Hann windowing, iterative radix-2 Cooley-Tukey FFT (`1024` samples), logarithmic frequency-band mapping (`35 Hz`–`15.5 kHz`), noise-floor gating, asymmetric attack/release smoothing, and gravity peak decay.
- Dynamically toggles `TrackSelectionParameters.AudioOffloadPreferences` (`AUDIO_OFFLOAD_MODE_DISABLED` only while the visualizer is visible and active; `AUDIO_OFFLOAD_MODE_PREFERRED` otherwise for battery savings).
- Draw-phase-only **`VisualizerCanvas`** with pre-allocated `Path` instances drives all 5 styles (`Spectrum Bars`, `Waveform`, `Frequency Line`, `Circular Spectrum`, `Minimal Pulse`) without recomposing the screen tree.

### 2. Incremental Generation-Aware MediaStore Sync & Room v2
- **Room Database v2** with non-destructive **`MIGRATION_1_2`** adding indexes on `tracks(albumId)`, `tracks(dateAddedSec)`, `tracks(folderPath)`, `tracks(artist)`, `bookmarks(trackId)`, and `play_history(playedAtMs, trackId)`. Preserves all playlists, favorites, ratings, notes, lyrics, queues, and overrides.
- **API 30+ Incremental Sync (`MediaStoreScanner.kt`)**: inspects `MediaStore.getVersion()` and `MediaStore.getGeneration()` per volume, skips warm-launch scans completely when unchanged, queries only `GENERATION_ADDED > lastGen OR GENERATION_MODIFIED > lastGen`, and reconciles deletions via lightweight `_ID`-only queries chunked into SQLite-safe batches of **450 IDs** inside `withTransaction` (fixes the `>900`-track deletion bug).
- **Debounced `ContentObserver`** (1.5s) and coroutine `Mutex` guard prevent duplicate concurrent scans.

### 3. Split Playback State, Startup, ViewModel & Low-RAM Rendering
- **`PlaybackController.kt`** splits low-frequency `PlaybackMetadataState` from high-frequency `PlaybackProgressState`. The 300ms progress ticker stops automatically whenever playback is paused or zero UI collectors are attached.
- **`LibraryViewModel.kt`** moves all Room entity mapping, album/artist/genre/folder grouping, duplicate detection, and Home shelf sorting onto `Dispatchers.Default` with `SharingStarted.WhileSubscribed(5_000)` and `SavedStateHandle` destination persistence.
- **Compose Compiler Stability Config** (`app/compose_compiler_config.conf`) marks `com.meowmelody.music.domain.*` and standard collections stable for Kotlin `2.0.21`.
- **Coil 2.7.0 `ImageLoaderFactory`** in `MeowMelodyApp.kt` configures RAM-aware `MemoryCache` (14% low-RAM / 20% balanced / 24% high-end), bounded `DiskCache` (`artwork_cache`), `RGB_565` bitmaps on entry-level devices, and subcomposition-free `AsyncImage` in `CommonComponents.kt`.
- **`DevicePerformance.kt`** adapts rendering for modest hardware (such as **realme C31 / Android 13 / <= 4 GB RAM**): replaces expensive full-screen `Modifier.blur()` with atmospheric radial gradients on low-RAM devices, caps visualizer FPS, and offers an `Auto / Full Quality / Balanced / Low-Power` selector in Settings.
- All Compose lazy lists declare explicit `contentType` and stable keys; eliminated O(n) `indexOf(track)` calls; added manual-scroll cooldown in `LyricsPanel`.
- Added `androidx.profileinstaller:profileinstaller:1.4.1` for faster AOT profile compilation on Android devices.

---

## Automated APK Build (GitHub Actions)

Workflow files:
- `.github/workflows/android-build.yml` — builds, unit-tests, lints, validates (`unzip -t`), and uploads **`MeowMelody-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`).
- `.github/workflows/android-release.yml` — builds signed (when all 4 signing secrets are configured, using `$RUNNER_TEMP` with guaranteed cleanup) or unsigned release APKs.

```bash
chmod +x gradlew
./gradlew --version
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

---

## Verification Status & Known Limitations

- **Verified inside this container (no JDK / Android SDK present):**
  - Static Kotlin/XML structural checks across all source, test, and resource files (valid XML, balanced braces, no `RECORD_AUDIO`/`INTERNET`, no `SubcomposeAsyncImage` or legacy `android.media.audiofx.Visualizer` references).
  - Companion read-only explorer unit tests, TypeScript/Vite build, lint, and headless browser visual inspection.
- **Must be executed in GitHub Actions or on a physical Android device (e.g., realme C31):**
  - Full Gradle compilation (`assembleDebug`, `assembleRelease`), `lintDebug`, and JUnit 4 tests (`VisualizerSignalProcessorTest`, `SyncLogicTest`, `LibraryLogicTest`, `QueueLogicTest`, `NavigationLogicTest`).
  - Real-device playback/visualizer validation (PCM responsiveness across MP3/FLAC/OGG/M4A/WAV, crossfade handoff, offload toggle, OEM EQ effects, Bluetooth AVRCP, Android Auto, AppWidgets, and scroll frame timing).
