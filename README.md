# Meow Melody ♫ — Native Android Music Player

**Meow Melody** (`com.meowmelody.music`) is a genuine, offline-first **native Android music player** built with **Kotlin 2.2.20**, **Jetpack Compose (BOM 2025.12.00)**, **Material 3**, **Jetpack Media3 1.11.1 (ExoPlayer + MediaLibraryService)**, **Room 2.8.5 (v4 with exported schemas)**, and **Jetpack DataStore 1.2.1** — packaged with a **Gradle 8.13 Wrapper** (AGP 8.13.2, KSP `2.2.20-2.0.4`) and automated **GitHub Actions APK workflows**.

> **Note:** This workspace also includes a lightweight read-only Vite/React repository explorer shell (`src/`) for inspecting module metadata in browser-based environments. The actual music player application is 100% native Android Kotlin/Jetpack Compose under `app/`.

---

## Key Architecture & Recent Engineering Improvements

### 1. Fast Cold Startup, SplashScreen & Cache-First Launch
- Integrated `androidx.core:core-splashscreen:1.2.0` (`Theme.MeowMelody.Starting`) hydrating `FullCustomizationState` from DataStore within `180ms` so Frame 1 launches with the user's saved theme with zero flash.
- Deferred `PlaybackController.connect()` past Frame 1 on normal cold launch (`withFrameNanos`) and delayed incremental `MediaStore` sync by `120ms` so cached Room songs render immediately.
- Added `StartupLogic.resolveLibraryEmptyState` to suppress premature `"No local audio files found"` empty-state flashes until Room hydration finishes.

### 2. Cohesive Animated Lighting System
- Unified artwork-responsive ambient lighting (`Off`, `Subtle`, `Enhanced`) with intensity control, bounded 48-entry 64px LRU `ArtworkPaletteCache`, and HSL contrast/luminance guardrails (`LightingMath.kt`).
- Coordinates ambient `GlobalReactiveBackground`, `NowPlayingScreen` artwork halo, and `KawaiiNowPlayingContent` accents while capping FPS (`<= 22` on low-end / realme C31, `<= 45` max), honoring OS Battery Saver & Animator Duration Scale, and dimming peacefully when paused.

### 3. Strictly Offline On-Device AI Suite (`com.meowmelody.music.ai`)
- **Zero Cloud AI & Zero Startup Warmup**: `OnDeviceAiCoordinator` initializes lazily (`by lazy`) only when opened; no cloud SDKs, no external AI endpoints, and no model downloads. Internet access is limited to explicitly requested LRCLIB lyrics.
- **Meow AI DJ**: Deterministic local queue ranking with favorites/rating/recency cooldowns, factual local reasons, artist spacing, refresh, reorder, remove, play, queue, and save-as-playlist.
- **Smart Natural-Language Local Search**: Offline query parser inside `SearchScreen.kt` supporting duration (`favorites under 3m`, `over 5 min`), decades/years (`2010s rock`), listening status (`unplayed`, `recently added`, `not played recently`), moods, and active filter chips.
- **Mood-Based Local Mixes**: 7 metadata/tag/history-driven mixes (`Chill`, `Focus`, `Energetic`, `Nostalgic`, `Happy`, `Melancholic`, `Relaxed`) without fabricated BPM/DSP claims.
- **Library Assistant**: Metadata health score, tag cleanup suggestions with Before/After confirmation & transaction Undo snapshot, explainable duplicates with optional cancellable 128 KB partial SHA-256 verification, and 1-tap playlist groupings.
- **Hardware Capability Check**: `OnDeviceGenAiCapability` truthfully checks API 34+ & 6.5 GB+ RAM; Android 13 / realme C31 runs fast Tier 1 deterministic local intelligence with zero cloud fallback.

### 4. Audio Engine, Room v4 Schemas, Security & Pill Navigation
- Shared Media3 `TeeAudioProcessor` PCM FFT (`AudioVisualizerEngine`) + dual-deck crossfade + offload toggling (`zero` volume normalization / ReplayGain anywhere).
- Room v1/v2/v3/v4 exported schemas under `app/schemas/` with non-destructive `MIGRATION_1_2`, `MIGRATION_2_3` and historical `MIGRATION_3_4`, bounded 16 MB manual JSON backup import, and preserved `FloatingMusicButton`, `PillNavigationBar`, 5 AppWidgets, and Android Auto. Android automatic app backup is disabled; use the in-app JSON export/import for portable backups.

---

## Online Services & Local Data

- Google sign-in and cross-device cloud sync have been removed. The Android app no longer needs Supabase credentials, Google OAuth configuration, or cloud-sync secrets.
- Automatic online music metadata search and remote artwork suggestions have been removed. Track tags, notes, and metadata are edited locally in the app.
- Optional online lyrics lookup remains user-triggered from the Lyrics panel through LRCLIB. The Android `INTERNET` permission is retained only for that feature; normal library scanning and playback remain local.
- Playlists, favorites, user metadata, preferences, and lyrics cache remain in the on-device Room database. JSON backup/restore remains available without an online account.

---

## Automated APK Build (GitHub Actions)

- `.github/workflows/android-build.yml` — installs Android SDK 36/35, verifies Room schemas, runs `testDebugUnitTest`, `lintDebug`, `assembleDebug`, validates APK with `unzip -t`, and uploads **`Meow-Melody-debug-apk`**.
- `.github/workflows/android-release.yml` — builds signed (using `$RUNNER_TEMP` keystore cleanup) or unsigned release APKs.

```bash
chmod +x gradlew
./gradlew --version
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```
