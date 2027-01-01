# Meow Melody ♫ — Native Android Music Player

**Meow Melody** (`com.meowmelody.music`) is a genuine, offline-first **native Android music player** built with **Kotlin 2.2.20**, **Jetpack Compose (BOM 2025.12.00)**, **Material 3**, **Jetpack Media3 1.11.1 (ExoPlayer + MediaLibraryService)**, **Room 2.8.5 (v3 with exported schemas)**, and **Jetpack DataStore 1.2.1** — packaged with a **Gradle 8.13 Wrapper** (AGP 8.13.2, KSP `2.2.20-2.0.4`) and automated **GitHub Actions APK workflows**.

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
- **Zero Cloud AI & Zero Startup Warmup**: `OnDeviceAiCoordinator` initializes lazily (`by lazy`) only when opened; zero `INTERNET` permission, zero external endpoints, and zero model downloads.
- **Meow AI DJ**: Deterministic local queue ranking with favorites/rating/recency cooldowns, factual local reasons, artist spacing, refresh, reorder, remove, play, queue, and save-as-playlist.
- **Smart Natural-Language Local Search**: Offline query parser inside `SearchScreen.kt` supporting duration (`favorites under 3m`, `over 5 min`), decades/years (`2010s rock`), listening status (`unplayed`, `recently added`, `not played recently`), moods, and active filter chips.
- **Mood-Based Local Mixes**: 7 metadata/tag/history-driven mixes (`Chill`, `Focus`, `Energetic`, `Nostalgic`, `Happy`, `Melancholic`, `Relaxed`) without fabricated BPM/DSP claims.
- **Library Assistant**: Metadata health score, tag cleanup suggestions with Before/After confirmation & transaction Undo snapshot, explainable duplicates with optional cancellable 128 KB partial SHA-256 verification, and 1-tap playlist groupings.
- **Hardware Capability Check**: `OnDeviceGenAiCapability` truthfully checks API 34+ & 6.5 GB+ RAM; Android 13 / realme C31 runs fast Tier 1 deterministic local intelligence with zero cloud fallback.

### 4. Audio Engine, Room v3 Schemas, Security & Pill Navigation
- Shared Media3 `TeeAudioProcessor` PCM FFT (`AudioVisualizerEngine`) + dual-deck crossfade + offload toggling (`zero` volume normalization / ReplayGain anywhere).
- Room v1/v2/v3 exported schemas under `app/schemas/` with non-destructive `MIGRATION_1_2` and `MIGRATION_2_3`, bounded 16 MB JSON backup import, hardened Auto Backup rules (`backup_rules.xml`, `data_extraction_rules.xml`), and preserved `FloatingMusicButton`, `PillNavigationBar`, 5 AppWidgets, and Android Auto.

---

## Supabase Cloud Sync Build Configuration

The Android app reads its Supabase project URL and **public client key** from Gradle properties or environment variables in `app/build.gradle.kts`. GitHub Actions must provide these values when Gradle configures the Android app; Vercel environment variables are separate and are **not** automatically forwarded to GitHub Actions.

### Required GitHub Actions repository secrets

Open **GitHub → Meow-melody → Settings → Secrets and variables → Actions → New repository secret**, then add:

| Secret name | Value |
|---|---|
| `SUPABASE_URL` | The Supabase project URL, for example `https://YOUR_PROJECT_REF.supabase.co` |
| `SUPABASE_ANON_KEY` | The project's anon key or publishable client key |

Use the public client key protected by the database's Row Level Security (RLS) policies. **Never put a Supabase `service_role` key or secret key in the Android app, Gradle properties committed to Git, or an APK.** Do not put the real credential values in this README.

Both Android workflows pass these repository secrets to Gradle as job-level environment variables:

- `.github/workflows/android-build.yml` — debug APK, unit tests and lint.
- `.github/workflows/android-release.yml` — release APK.

The workflows now validate that both values are present before building. A missing value or invalid non-HTTPS project URL stops a trusted build early with an actionable error instead of silently producing an APK with cloud sync disabled. GitHub withholds repository secrets from pull requests opened from forks; those PRs still run a cloud-disabled validation build and show a warning. Build from the trusted repository after adding the secrets to produce a cloud-enabled APK.

### Local build

Set the same values in the shell before running Gradle:

```bash
export SUPABASE_URL="https://YOUR_PROJECT_REF.supabase.co"
export SUPABASE_ANON_KEY="YOUR_SUPABASE_PUBLIC_CLIENT_KEY"
./gradlew :app:assembleDebug
```

The Supabase database migration and Google OAuth provider configuration must also be completed in the Supabase project for sign-in and cloud backup to work end to end.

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


## Performance architecture and verification

The local Room database remains the source of truth. The Songs screen reads visible, sorted rows through a Room PagingSource and Paging Compose. Home, album, artist, search, AI, and playback features continue to use the shared in-memory catalog to preserve their existing behavior. Pages use 60 rows, a 90-row initial load, an 18-row prefetch distance, and placeholders so absolute positions remain available for the alphabet rail and saved-song scroll anchor.

Library metadata updates reuse unchanged Track objects. Only tracks whose user metadata changed are remapped, and PlaybackController retains the ViewModel-owned catalog map rather than rebuilding a second full map after every metadata emission. Songs sorting used by the alphabet index and scroll restoration now runs on Dispatchers.Default.

### Baseline Profile and Macrobenchmark

The baselineprofile test module contains a startup/navigation profile journey and Macrobenchmark scenarios for cold startup and Songs navigation/scroll frame timing.

The profile producer is configured with a Gradle-managed Pixel 6 / API 33 emulator, so the commands below can run in CI or on a development machine without a USB-connected phone:

```bash
./gradlew :app:generateReleaseBaselineProfile
./gradlew :baselineprofile:pixel6Api33BenchmarkReleaseAndroidTest
```

The first command records a release Baseline Profile from the startup/navigation journey. Commit the generated rules from app/src/release/generated/baselineProfiles/ so release builds can package them (the exact variant source-set path is shown in Gradle output). The second command runs the Macrobenchmark scenarios on the same managed emulator. The generated Baseline Profile is copied to app/src/release/generated/baselineProfiles/ and must be committed so release APKs include it. Emulator measurements are useful for repeatable regression checks, but they are not representative of a user's physical phone; use a physical device for final speed comparisons.

Record median timeToInitialDisplayMs and timeToFullDisplayMs, plus frame timing P50/P90/P95/P99. Compare builds with and without the profile under the same device, Android version, battery/thermal state, and library contents. A successful compile alone does not prove a runtime speedup.
