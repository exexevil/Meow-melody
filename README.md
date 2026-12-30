# Meow Melody ♫ — Native Android Music Player

**Meow Melody** (`com.meowmelody.music`) is a genuine, offline-first **native Android music player** built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Jetpack Media3 (ExoPlayer + MediaLibraryService)**, **Room**, and **Jetpack DataStore** — packaged with a verified **Gradle 8.9 Wrapper** and automated **GitHub Actions APK workflows**.

> **Note:** This repository also includes a lightweight documentation viewer shell used for previewing the repository structure inside browser-based workspaces. The actual music player application is 100% native Android Kotlin/Jetpack Compose under `app/`.

---

## Core Features Implemented

- **Finger-Following Pill Navigation (`PillNavigationBar.kt`)**
  - Continuous horizontal drag tracking via `pointerInput(detectHorizontalDragGestures)` + `Animatable`
  - Synced frame-by-frame with `HorizontalPager` page swipe progress
  - Elastic capsule stretch, cancel snap-back, haptic ticks, tap animations
  - 10 pill style presets (Minimal, Glass, Floating, Filled Capsule, Outline Capsule, Compact Icon, Icon & Label, Floating Bottom, Top Horizontal, Adaptive)
  - Wide-screen adaptive `PillNavigationRail`
- **Dedicated Navigation Editor (`NavigationEditorScreen.kt`)**
  - Add/remove/hide/restore destinations while preserving at least 1 primary destination
  - Hidden buttons remain reachable inside the **More** directory
  - Reorder items, rename labels, choose from 20 Material Rounded icons, pick default landing screen
  - Live interactive preview bar with sliders for corner radius, height, icon size, label size, transparency, and animation speed
- **Deep Customization Engine (`Theme.kt`, `PreferencesRepository.kt`)**
  - Light, Dark, AMOLED Black, System, and Android 12+ Dynamic Color
  - Custom hex accent palettes, corner radii, surface transparency, layout density
  - 8 built-in presets (`Meow Glass`, `Midnight`, `Minimal`, `AMOLED`, `Aurora`, `Studio`, `Classic`, `Natural`) + custom save/delete
- **Offline Music Library (`MediaStoreScanner.kt`, `AppDatabase.kt`)**
  - Scoped-storage compliant (`READ_MEDIA_AUDIO` on Android 13+, `READ_EXTERNAL_STORAGE` on older versions)
  - Incremental scanning preserving favorites, playlists, ratings, notes, tags, play counts, and lyrics across rescans
  - Songs (with alphabetical fast-scroll rail & multi-select), Albums (grid/list), Artists (multi-artist split), Genres (multi-genre split), Folders (with exclusion), Favorites, Smart & Custom Playlists (M3U/M3U8 import & export), Duplicate finder, Grouped search with history
- **Native Playback Engine (`PlaybackService.kt`, `PlaybackController.kt`)**
  - Media3 `MediaLibraryService` + singleton `ExoPlayer` (no duplicate player instances)
  - Gapless playback, real player-level fade-in/out/resume-fade, **dual-player crossfade** when crossfade duration > 0
  - Audio focus, becoming-noisy headphone disconnect pause, playback speed & pitch preservation
  - Notification, lock-screen, Bluetooth headset controls, and Android Auto browse tree
  - Background-safe Sleep Timer (duration with gradual fade-out, end of track, track count)
- **Audio Effects & Visualizer (`AudioEffectsManager.kt`, `AudioVisualizerEngine.kt`)**
  - Hardware `Equalizer`, `BassBoost`, `Virtualizer`, `LoudnessEnhancer`, `PresetReverb` attached to ExoPlayer's `audioSessionId`
  - 11 EQ presets, ReplayGain multiplier calculation, output device detection (Speaker / Wired / Bluetooth)
  - `Visualizer` attached directly to playback `audioSessionId` (**no microphone permission requested!**) with 5 Canvas styles (Spectrum Bars, Waveform, Circular Spectrum, Frequency Line, Minimal Pulse)
- **Now Playing (10 Layouts) & Mini-Player (4 Styles)**
  - Distinct layouts: Minimal, Large Artwork, Glass, Editorial Blur, Classic, Compact, Gradient, Dynamic Artwork, Studio, Custom
  - Swipe artwork next/prev, swipe down collapse, double-tap configurable action, LRC + word-level lyrics parser with offset & editor, bookmarks, 5-star ratings
- **5 Real Home-Screen AppWidgets** (`Minimal`, `Compact`, `Standard`, `Artwork`, `Glass`) wired directly to `PlaybackService`
- **Versioned JSON Backup & Restore** via SAF (playlists, favorites, ratings, notes, tags, lyrics, nav config, theme, presets, EQ profiles)

---

## Automated APK Build (GitHub Actions)

Workflow file: `.github/workflows/android-build.yml`

1. Upload this repository to GitHub (push to `main` or `master`).
2. Open the **Actions** tab and run **Meow Melody Android APK Build** (also runs automatically on push and PR).
3. Download the generated APK artifact named **`Meow-Melody-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`).

Optional signed release workflow: `.github/workflows/android-release.yml` (configure `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` in GitHub Secrets).

## Local Build (Android Studio / CLI)

```bash
chmod +x gradlew
./gradlew --version
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Expected output: `app/build/outputs/apk/debug/app-debug.apk`

## Known Limitations & Real-Device Testing Notes

- This project was generated in a container without JDK / Android SDK installed, so Gradle APK compilation, JUnit execution, and Lint checks run in **GitHub Actions** (or local Android Studio) rather than inside this browser sandbox.
- Hardware-dependent features requiring real Android device verification: `android.media.audiofx.Equalizer`/`BassBoost`/`Virtualizer`/`Visualizer` availability (varies by OEM audio driver), Android Auto head-unit connection, Bluetooth AVRCP headset buttons, scoped-storage `MediaStore` direct file tag writes (`RecoverableSecurityException` prompt flow), and home-screen AppWidget rendering across launchers.
- Chromecast (Google Cast SDK) is not bundled so the core APK stays strictly offline-first with zero `INTERNET` permission or proprietary Cast dependencies.
