# Meow Melody

<p align="center">
  <strong>A local-first music player for Android.</strong><br />
  Your music library, playback, personalisation, and listening intelligence — designed to work on-device.
</p>

<p align="center">
  <a href="https://github.com/exexevil/Meow-melody/actions/workflows/android-build.yml">
    <img src="https://github.com/exexevil/Meow-melody/actions/workflows/android-build.yml/badge.svg?branch=main" alt="Android CI" />
  </a>
  <a href="https://meow-melody.vercel.app">
    <img src="https://img.shields.io/badge/Website-Official%20Site-2563EB?style=flat" alt="Official website" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Android" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Playback-Media3-4285F4" alt="Media3" />
  <img src="https://img.shields.io/badge/Storage-Room%20%2B%20DataStore-795548" alt="Room and DataStore" />
</p>

<p align="center">
  <a href="https://github.com/exexevil/Meow-melody/releases/tag/v.00.01"><strong>Download v.00.01</strong></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/exexevil/Meow-melody/blob/main/docs/releases/v.00.01.md">Read the full release notes</a>
</p>

---

## Overview

**Meow Melody** is a native Android music player built around a simple principle: the music library belongs to the listener. The Android application scans and plays audio already available on the device, stores personal library data locally, and keeps its music-intelligence tools on-device.

The project combines a custom Jetpack Compose interface, a Media3 playback service, a Room-backed library, configurable audio effects, synced lyrics, animated visual elements, and a set of deterministic offline music-assistant tools.

The repository also contains two supporting web components:

1. A small Vite + React project explorer that presents technical information about the Android codebase.
2. A lightweight lyrics API layer that connects optional online lyrics lookup to LRCLIB.

These web components are separate from the native Android player. The Android application itself lives under the **app/** directory.

### Project facts

| Item | Current source configuration |
|---|---|
| Android application | Meow Melody |
| Official website | [meow-melody.vercel.app](https://meow-melody.vercel.app) |
| Application ID | `com.meowmelody.music` |
| Native language | Kotlin |
| UI framework | Jetpack Compose + Material 3 |
| Minimum Android version | Android 8.0 (API 26) |
| Compile SDK | Android 16 / API 36 |
| Target SDK | API 35 |
| App version in Gradle | 1.0.0 |
| Playback engine | AndroidX Media3 / ExoPlayer |
| Local database | Room, schema version 4 |
| Preferences | Jetpack DataStore |
| Build system | Gradle 8.13 |
| CI | GitHub Actions |

---

## Contents

- [Product principles](#product-principles)
- [Feature set](#feature-set)
  - [Local music library](#1-local-music-library)
  - [Playback and queue management](#2-playback-and-queue-management)
  - [Audio controls and sound processing](#3-audio-controls-and-sound-processing)
  - [Lyrics](#4-lyrics)
  - [Meow AI](#5-meow-ai--offline-music-intelligence)
  - [Visual design and customisation](#6-visual-design-and-customisation)
  - [Performance controls](#7-performance-and-resource-management)
  - [Widgets and Android Auto](#8-widgets-and-android-auto)
  - [Backup and restore](#9-backup-and-restore)
- [Privacy and network behaviour](#privacy-and-network-behaviour)
- [Permissions](#android-permissions)
- [Architecture](#architecture)
- [Repository structure](#repository-structure)
- [Technology stack](#technology-stack)
- [Build the Android app](#build-the-android-app)
- [Run the web explorer](#run-the-web-explorer)
- [Lyrics API](#lyrics-api)
- [GitHub Actions and APKs](#github-actions-and-apks)
- [Tests and quality checks](#tests-and-quality-checks)
- [Current scope and limitations](#current-scope-and-limitations)
- [Contributing](#contributing)
- [License](#license)

---

## Product principles

Meow Melody is developed with the following engineering priorities:

- **Local-first:** normal music discovery, library management, playback, and Meow AI operations use local device data.
- **Fast launch:** cached library data is shown before a full MediaStore scan completes. Expensive service binding and background work are deferred where possible.
- **Respect the original audio:** the player does not apply ReplayGain or automatic volume normalisation. Optional sound processing is separate from the original track data.
- **Hardware-aware audio:** audio effects are attached to the active Media3 audio session and the app reports the capabilities exposed by the current device.
- **Bounded resource use:** artwork caches, library scanning, and audio-analysis buffers have explicit limits. Rendering settings adapt to device capability.
- **Transparent intelligence:** the built-in DJ, search, mood mixes, and library assistant use explainable local rules and existing metadata. They do not pretend to be a cloud generative AI service.
- **User-controlled network activity:** online lyrics lookup is optional and initiated from the lyrics experience. It is not required for local playback.

---

# Feature set

## 1. Local music library

Meow Melody discovers audio already indexed by Android MediaStore and keeps a local library in Room.

### Library organisation

- Browse songs, albums, artists, genres, and folders.
- Keep track of favourites, ratings, play counts, recently played tracks, and recently added tracks.
- Create and manage playlists.
- Search and filter a local collection.
- Hide tracks from the visible library without deleting the underlying audio file.
- Exclude selected folders from library scans.
- Open supported audio files from Android file managers through the system audio intent.

### Efficient library scanning

The MediaStore scanner is designed for large libraries and devices with limited memory:

- Incremental synchronisation based on MediaStore volume state.
- Multi-volume awareness for internal storage and currently mounted external volumes.
- Batched Room writes instead of keeping the entire library in memory.
- Transactional updates and bounded deletion batches.
- Preservation of tracks from temporarily unmounted storage volumes.
- A ContentObserver-backed path for detecting library changes.
- Room remains the durable source of truth; process-local object caching avoids rebuilding unchanged track objects on every database update.

A first launch may need to request audio access and index the device library. Subsequent launches can use the cached Room data while incremental synchronisation runs.

### Local metadata editing

The metadata editor supports user-specific title, artist, album, genre, year, personal tags, and notes.

Edits are saved in the app's Room database so the Meow Melody library can reflect them immediately. The editor also attempts a native MediaStore update where Android grants the required access; the app distinguishes a database-only save from a successful underlying file update rather than claiming every file was modified.

---

## 2. Playback and queue management

Playback is powered by **Jetpack Media3 ExoPlayer**, hosted by an Android **MediaLibraryService**.

### Player capabilities

- Background audio playback through a dedicated media playback service.
- Persistent media notification and lock-screen controls.
- Bluetooth and hardware media-button support.
- Previous, play/pause, next, seek, shuffle, and repeat controls.
- Queue management, track reordering, and saved queues.
- Playback resumption using a persisted queue snapshot.
- Gapless playback support.
- Dual-player crossfade handling.
- Sleep timer options, including duration-based and end-of-track behaviour.
- A gradual final-volume fade for duration-based sleep timers.
- Media browsing integration for Android Auto.
- Support for opening local audio files from compatible external applications.

### Queue persistence

The active queue is saved with its track IDs, current index, playback position, shuffle state, repeat mode, and source label. Named queues are stored separately. The queue repository uses Room and serialised track-ID lists so the player can restore a previous listening session without rebuilding the queue from scratch.

### Playback reliability

The service includes cancellation-aware crossfade state handling, queue snapshot persistence, bounded retry/error handling, and play-count tracking that avoids treating rapid track skips as completed listening sessions.

---

## 3. Audio controls and sound processing

Audio processing is implemented in native Android audio components and Media3 audio processors. Actual effect availability depends on the Android device, audio route, and OEM implementation.

### Equalizer and device effects

The Equalizer screen exposes the capabilities reported by the active Android audio session. Depending on device support, the app can work with:

- System Equalizer.
- Bass Boost.
- Virtualizer.
- Loudness Enhancer.
- Preset Reverb.
- Saved and selectable equalizer profiles.
- Per-band level adjustment when the active equalizer exposes bands.

The app checks the available band count, frequency centres, and level range instead of assuming every device has the same equalizer hardware.

### Stereo controls

The playback pipeline contains a dedicated audio processor for stereo balance and mono handling. Output-device changes are observed so audio controls can respond to the active route.

### Speaker-focused bass enhancement

Meow Melody includes a conservative virtual-bass processing stage for speaker output. It analyses the low-frequency signal and adds a controlled harmonic component to improve perceived bass on small speakers.

Important implementation details:

- The original programme signal remains the dry signal.
- Processing is output-route aware.
- The contribution is reduced when the app's own EQ already boosts bass.
- Cached per-track analysis profiles can adjust processing strength.
- The final sample-peak guard is not represented as a true-peak limiter.

### PCM visualizer engine

A shared Media3 PCM tap feeds the visualizer and reactive visual components.

- FFT-based signal analysis.
- Bass, mid, treble, RMS, beat-pulse, and energy-envelope features.
- Waveform and frequency-band visual data.
- Multiple consumers sharing one PCM reader and FFT pass.
- Preallocated output buffers to reduce per-frame allocation.
- Analysis demand is stopped when no visual consumer needs it.
- Audio offload can be enabled when PCM analysis is not required.

The visualizer does not request microphone access; it analyses decoded audio from the app's own playback pipeline.

---

## 4. Lyrics

The lyrics system supports local files, manual editing, cached lyrics, and optional LRCLIB lookup.

### Local lyrics sources

Lookup priority is designed to favour user-owned lyrics:

1. Lyrics already cached in the Room database, including manually edited or imported lyrics.
2. A user-selected lyrics directory accessed through Android's Storage Access Framework.
3. Best-effort legacy sidecar files next to the audio track.

Supported text formats include LRC and TXT. Imported and edited lyrics are cached locally for later use.

### Synced lyrics experience

- Timed LRC line parsing and playback-position tracking.
- Automatic focus scrolling for synced lyrics.
- Animated movement to the active lyric line.
- Automatic scrolling pauses while the user is manually dragging the lyrics list.
- Active-line highlighting.
- Progressive focus styling with reduced opacity and blur on surrounding lines where supported.
- Tap-to-seek for lyric lines with timestamps.
- Lyrics offset adjustment.
- Manual write/paste and edit support.

### Optional online lyrics

Online lyrics are requested only when the user opens the lyrics panel or explicitly requests a search.

The current implementation uses the LRCLIB provider through the repository's lyrics API:

- Search is based on the track title, not artist, album, or duration metadata.
- A single usable exact title match can be selected automatically.
- Ambiguous or non-exact results are not silently treated as confirmed matches.
- Alternative records can be displayed for the listener to choose.
- Plain and synced lyrics are supported when supplied by the provider.
- A selected result is cached locally in Room.
- Provider rate limits and temporary failures are handled without interrupting playback.

This title-first matching strategy avoids rejecting a potential lyric result solely because local artist or album tags are missing or incorrect.

---

## 5. Meow AI — offline music intelligence

Meow AI is a collection of local, deterministic music-library tools. Its coordinator is lazy-initialised when the user opens the AI experience or invokes smart local search.

The current Meow AI features do not require a cloud LLM, account login, or remote model download.

### Meow AI DJ

Creates a suggested listening session from the tracks already in the library.

Its ranking can use:

- Favourite state.
- User ratings.
- Listening history and recency.
- Artist and genre relationships.
- An optional seed track.
- Cooldown and diversity spacing.

Suggestions include local reasons explaining why a track was selected. The resulting session can be refreshed, reordered, played, queued, or saved as a playlist. The current DJ planner uses a bounded session size of up to 25 tracks.

### Smart natural-language search

The offline parser converts common listening requests into structured library filters.

Examples of supported query patterns include:

- “Favorites under 3 minutes”
- “Songs over 5 minutes”
- “2010s rock”
- “Unplayed tracks”
- “Recently added”
- “Not played recently”
- Mood-oriented searches such as chill tracks

Parsed filters are reflected as visible filter chips where applicable. Search operates over local library and user metadata.

### Mood mixes

Meow Melody can build seven metadata-driven mood collections:

| Mood | Typical local cues |
|---|---|
| Chill | Ambient, lo-fi, downtempo, dream |
| Focus | Instrumental, soundtrack, piano, study |
| Energetic | Rock, electronic, dance, upbeat |
| Nostalgic | Retro, oldies, 80s, 90s, throwback |
| Happy | Pop, funk, disco, feel-good |
| Melancholic | Ballad, blues, acoustic, slow |
| Relaxed | Jazz, bossa, soul, calm |

Mood selection uses available genre, tags, notes, title/album metadata, and listening history. These mixes do not claim to extract BPM, musical key, or acoustic energy from the audio.

### Library Assistant

The local library audit can report:

- Metadata completeness and a library health summary.
- Missing artist, album, genre, or year information.
- Suggested tag-cleanup proposals.
- Before/after summaries for proposed edits.
- An undo snapshot for applied cleanup operations.
- Explainable duplicate groups.
- Artist, genre, and era-based playlist grouping suggestions.

Duplicate candidates can optionally be checked with a cancellable partial SHA-256 comparison. The implementation reads up to 128 KB per candidate track for this verification step, limiting unnecessary memory and I/O use.

### On-device GenAI capability reporting

A separate capability check reports whether the device meets the app's configured Android version and memory requirements for an on-device GenAI path. This hardware check is not a claim that every device has a generative model installed. The deterministic Meow AI tools remain available independently of that capability check.

---

## 6. Visual design and customisation

The interface is built with Jetpack Compose and Material 3. Customisation state is persisted through Jetpack DataStore.

### Themes and appearance

- Dark, light, AMOLED, and system theme modes.
- Custom accent colours.
- Built-in appearance presets.
- User-created appearance presets.
- Customisable player layouts and visual styles.
- Configurable background and lighting presentation.
- Artwork-aware accent lighting and artwork halo options.
- Artwork backdrop treatment with device-aware blur fallback.
- Configurable home sections and visual components.

### Navigation customisation

The navigation editor is backed by typed configuration models and persisted preferences.

Depending on the selected navigation configuration, users can customise:

- Which destinations appear in the primary navigation.
- Destination order.
- Labels and icon choices.
- Pill and capsule styles.
- Navigation placement.
- Indicator style and animation curve.
- Compact icon-only or icon-and-label presentations.
- Access to destinations moved into the More directory.

The navigation model preserves access to the app's destinations rather than relying on a fixed one-layout navigation bar.

### Player and visual elements

The player UI includes configurable layouts, artwork presentation, seek-bar styles, visualizer options, and a floating music button. Decorative animated backgrounds and particle overlays are separate UI components, allowing them to be managed independently from playback controls.

Artwork palette extraction uses a bounded cache and applies contrast/luminance guardrails before colours are used in the interface.

---

## 7. Performance and resource management

Performance is treated as a device capability rather than a single fixed graphics setting.

### Hardware profiles

The app classifies devices into low-end, mid-range, and high-end tiers using Android memory information and the system low-RAM flag.

The resulting profile can affect:

- Visualizer frame-rate targets.
- Live blur availability.
- Artwork bitmap format.
- Memory and disk artwork cache budgets.
- Artwork crossfade duration.
- Rendering budgets for performance modes.

### User-selectable performance modes

The current model includes automatic hardware-aware behaviour and selectable quality/performance modes, including:

- Full Performance.
- Balanced.
- Reduced Performance / Low Power.

The exact visualizer target and cache budget depend on the selected mode and detected device tier. Full Performance can raise rendering targets; it does not remove every hardware or system limitation.

### Android system settings

The visual-motion and lighting code takes system Battery Saver and animator-duration settings into account. Background and visualizer work is designed to reduce or stop when it is not needed.

### Startup and caching

The startup path is designed to show a useful first frame without waiting for every subsystem:

- Saved appearance state is hydrated early.
- Cached Room library data is preferred while the initial scan is pending.
- Playback controller connection is deferred on a normal cold launch where possible.
- The initial empty-library state is delayed until cache hydration and scanning can establish that the library is genuinely empty.
- Artwork caches use bounded memory and disk budgets.
- WorkManager initialisation is deferred until background analysis work is needed.

These are implementation goals and safeguards, not a guarantee of identical launch times on all Android devices.

---

## 8. Widgets and Android Auto

### Android home-screen widgets

The manifest registers five distinct widget presentations:

1. Minimal
2. Compact
3. Standard
4. Artwork
5. Glass

Widget state is stored separately from the main UI and refreshed through an internal update broadcast. Widget layouts expose playback information and controls according to their presentation.

### Android Auto and media integration

The app declares Media3 media-library service support and the Android Auto media application descriptor. The playback service exposes media-session integration for compatible Android media clients.

Actual Android Auto availability and behaviour depend on the device, Android Auto host, and platform configuration.

---

## 9. Backup and restore

Meow Melody provides in-app backup and preset import/export.

### Backup capabilities

- Export app library and user data to a JSON backup.
- Restore a previously exported JSON backup.
- Export and import individual appearance presets.
- Preserve playlists, favourites, metadata overrides, saved queues, lyrics cache, and other supported user data.
- Handle restored playlist-name collisions without blindly overwriting an existing playlist.

The current backup reader accepts supported backup versions and ignores unknown JSON fields for forward-compatible parsing. The backup manager enforces a 16 MB maximum backup input size; preset imports have a separate 1 MB limit.

**Important:** Android's automatic application backup is disabled in the manifest. Use the in-app backup/export flow when you need a portable copy of supported Meow Melody data.

---

# Privacy and network behaviour

Meow Melody is designed to keep normal music-player operations local.

| Operation | Behaviour |
|---|---|
| Music library scan | Local Android MediaStore |
| Audio playback | Local audio through Media3 |
| Playlists and favourites | Local Room database |
| App preferences and appearance | Local Jetpack DataStore |
| Meow AI DJ | Local deterministic logic |
| Smart local search | Local parser and library metadata |
| Mood mixes | Local tags, genres, notes, and history |
| Library Assistant | Local metadata and optional local-file partial hashing |
| Lyrics cache and manual lyrics | Local Room database |
| Online lyrics search | Optional request to the configured lyrics API and LRCLIB |

The current Android source no longer implements Google sign-in or cross-device cloud library synchronisation. Automatic remote music-metadata search and remote artwork suggestions are not part of the current app flow.

The Android app retains network access for the explicitly requested online lyrics feature. A lyrics search sends the requested title to the configured lyrics service; it is not a full-library upload.

The source does not request microphone recording permission. Visualizer data comes from the app's decoded playback stream, not microphone capture.

---

# Android permissions

The Android manifest currently declares the following permissions:

| Permission | Purpose |
|---|---|
| READ_MEDIA_AUDIO | Read local audio on supported Android versions |
| READ_EXTERNAL_STORAGE (up to API 32) | Legacy audio-library access on older Android versions |
| INTERNET | Optional online lyrics lookup |
| FOREGROUND_SERVICE | Run the playback foreground service |
| FOREGROUND_SERVICE_MEDIA_PLAYBACK | Declare the media playback foreground-service type |
| POST_NOTIFICATIONS | Show playback notifications on Android versions that require notification permission |
| WAKE_LOCK | Support active background playback |
| MODIFY_AUDIO_SETTINGS | Apply supported audio controls |

The app does **not** request MANAGE_EXTERNAL_STORAGE or RECORD_AUDIO in the current manifest. Lyrics directory access uses the Storage Access Framework, which grants access to the directory selected by the user.

The app also declares Android's media-library service, media-button receiver, file-opening intent filters, five widget providers, and a non-exported FileProvider for safe sharing of supported exported files.

---

# Architecture

The Android application is organised by responsibility rather than placing all functionality in a single activity.

### High-level flow

    Jetpack Compose screens
            |
            v
    LibraryViewModel / app state
            |
            v
    AppContainer
       |       |          |           |
       v       v          v           v
      Room  DataStore  MediaStore   Media3 service
       |                  |           |
       v                  v           v
    Local data        Local audio   ExoPlayer session
       |
       +---- Meow AI local engines
       |
       +---- Lyrics cache and user metadata

Online lyrics lookup is a separate, explicit path:

    Lyrics panel
         |
         v
    LyricsRepository
         |
         v
    Configured lyrics API
         |
         v
    LRCLIB

### Main components

| Package | Responsibility |
|---|---|
| ai | Offline DJ planning, mood mixes, local search parsing, library auditing, capability reporting |
| audio | Audio effects, PCM visualizer, signal processing, bass analysis and enhancement |
| core | App dependency container, device-performance profiles, formatting utilities |
| customization | Theme, accent colour, and appearance composition locals |
| data | Room database, entities, DAOs, preferences, backup and export |
| domain | Track/library models, playback helpers, navigation and customisation models |
| library | MediaStore scanning, lyrics repository, text parsing and metadata editing |
| navigation | Customisable navigation editor and pill navigation components |
| playback | Media3 service, playback controller, queue repository and sleep timer |
| ui | Library ViewModel, screens, visual components, lighting and scroll behaviour |
| widgets | Android home-screen widget providers and widget state |

### Persistence model

- **Room database, schema version 4:** tracks, user metadata, playlists, queue snapshots, lyrics cache, bookmarks, excluded folders, search history, and play history.
- **Room schema history:** exported schemas are stored under app/schemas and migration logic is maintained in AppDatabase.
- **DataStore:** persisted preferences and appearance configuration.
- **Process-local caches:** derived objects and artwork are cached only as performance layers; they are not substitutes for durable Room data.

The Room migration path includes non-destructive migrations for existing database versions. The CI workflow validates that exported schema files form a continuous version history.

---

# Repository structure

    .
    ├── .github/
    │   └── workflows/
    │       ├── android-build.yml
    │       └── android-release.yml
    │
    ├── app/
    │   ├── build.gradle.kts
    │   ├── schemas/
    │   │   └── com.meowmelody.music.data.AppDatabase/
    │   └── src/
    │       ├── main/
    │       │   ├── AndroidManifest.xml
    │       │   ├── java/com/meowmelody/music/
    │       │       ├── ai/
    │       │       ├── audio/
    │       │       ├── core/
    │       │       ├── customization/
    │       │       ├── data/
    │       │       ├── domain/
    │       │       ├── library/
    │       │       ├── navigation/
    │       │       ├── playback/
    │       │       ├── ui/
    │       │       └── widgets/
    │       └── test/
    │
    ├── api/
    │   ├── health.js
    │   ├── lyrics.js
    │   └── search.js
    │
    ├── lib/
    │   └── lrclib.js
    │
    ├── baselineprofile/
    │   ├── build.gradle.kts
    │   └── src/
    │
    ├── docs/
    │   └── superpowers/
    │
    ├── src/
    │   ├── App.tsx
    │   └── data/projectCatalog.ts
    │
    ├── gradle/
    │   ├── libs.versions.toml
    │   └── wrapper/
    │
    ├── build.gradle.kts
    ├── settings.gradle.kts
    ├── package.json
    ├── vite.config.ts
    └── README.md

The Android application source is under **app/src/main**. The **src/** directory is the separate React/Vite repository explorer, while **api/** and **lib/** contain the supporting lyrics API.

---

# Technology stack

### Android

| Technology | Role |
|---|---|
| Kotlin 2.2.20 | Android application language |
| Java 17 | JVM compatibility target |
| Android Gradle Plugin 8.13.2 | Android build tooling |
| Gradle 8.13 | Build automation |
| Jetpack Compose | Declarative UI |
| Material 3 | UI components and theming |
| AndroidX Media3 1.11.1 | ExoPlayer, media sessions, media-library service |
| Room 2.8.5 | Local relational database |
| Jetpack DataStore 1.2.1 | Persistent preferences |
| Kotlin Coroutines 1.10.2 | Asynchronous and reactive work |
| KSP 2.2.20-2.0.4 | Kotlin symbol processing |
| Coil 2.7.0 | Artwork image loading |
| WorkManager 2.12.0 | Deferred background analysis work |
| AndroidX Baseline Profile 1.5.0 | Startup/runtime performance tooling |

Dependency versions are maintained in **gradle/libs.versions.toml**.

### Web explorer and lyrics API

The supporting web project uses:

- React 19.
- TypeScript.
- Vite.
- Tailwind CSS 4.
- Lucide React icons.
- Vercel-compatible serverless API handlers.
- LRCLIB as the optional lyrics data provider.

The web explorer is not required to compile or run the Android application.

---

# Build the Android app

## Requirements

Install the following tools on a development machine:

- JDK 17.
- Android SDK with Android SDK Platform 36.
- Android SDK Build Tools and Platform Tools.
- A working internet connection for the initial Gradle and dependency resolution.

The repository includes the Gradle Wrapper, so a separate system Gradle installation is not required.

## Clone the repository

    git clone https://github.com/exexevil/Meow-melody.git
    cd Meow-melody

## Build a debug APK

On Linux or macOS:

    chmod +x ./gradlew
    ./gradlew :app:assembleDebug

On Windows:

    gradlew.bat :app:assembleDebug

The debug APK is generated at:

    app/build/outputs/apk/debug/app-debug.apk

The Android package ID is:

    com.meowmelody.music

## Run tests and lint

    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:lintDebug

Compile the Baseline Profile generator:

    ./gradlew :baselineprofile:compileNonMinifiedReleaseKotlin

Run the main quality tasks together:

    ./gradlew :app:testDebugUnitTest :app:lintDebug :baselineprofile:compileNonMinifiedReleaseKotlin

The CI workflow also checks the Gradle Wrapper distribution checksum, exported Room schema history, launcher artwork integrity, and the generated APK archive/package/signature.

---

# Run the web explorer

The browser-based project explorer is a separate Vite + React application.

Install dependencies:

    npm install

Start the development server:

    npm run dev

Create a production build:

    npm run build

Run the TypeScript check:

    npm run lint

Preview the production build:

    npm run preview

The web explorer presents project/module information. It does not provide Android audio playback in a browser.

---

# Lyrics API

The repository includes a small API layer used by the Android app's optional online lyrics flow.

The Android build currently configures this API base URL:

    https://meow-melody.vercel.app

### Endpoints

| Method and path | Purpose |
|---|---|
| GET /api/health | Return API health information |
| GET /api/search?q=TITLE | Search LRCLIB and return a bounded list of lyric candidates |
| GET /api/lyrics?track=TITLE | Resolve a unique exact title match when possible |
| GET /api/lyrics?id=ID | Fetch a selected lyrics record by provider ID |

### API behaviour

- GET and OPTIONS requests are supported.
- Search input is length-bounded.
- Lyrics are accepted only when plain or synced lyrics are available.
- Track-title comparison is normalised before exact matching.
- Multiple exact-title records are treated as ambiguous instead of selecting an arbitrary artist/version.
- Upstream requests have a 10-second timeout.
- Provider rate-limit and temporary-unavailability responses are propagated in a controlled form.
- Cache headers are set according to the type of response.

The API is a small adapter around LRCLIB, not a music-streaming backend. Online lyrics availability depends on the API deployment and the upstream provider.

---

# GitHub Actions and APKs

Two Android workflows are maintained in the repository.

## Android CI — debug APK and quality checks

Workflow: [android-build.yml](https://github.com/exexevil/Meow-melody/blob/main/.github/workflows/android-build.yml)

Triggers:

- Pushes to main or master.
- Pull requests targeting main or master.
- Manual workflow dispatch.

The workflow has separate build and quality jobs.

### Debug APK job

- Checks out the repository.
- Configures JDK 17 and Android SDK Platform 36.
- Validates the Gradle Wrapper URL and checksum.
- Validates the Room schema history.
- Checks launcher WebP file integrity.
- Builds the debug APK.
- Verifies the APK archive, package ID, and signature.
- Uploads the debug APK as a workflow artifact.

Artifact name: **Meow-Melody-debug-apk**

Retention: **30 days**

### Quality-check job

Runs:

- App unit tests.
- Android Lint.
- Baseline Profile generator Kotlin compilation.

Quality reports and test results are uploaded as a separate artifact:

**Meow-Melody-quality-reports** — retained for 14 days.

## Signed release APK

Workflow: [android-release.yml](https://github.com/exexevil/Meow-melody/blob/main/.github/workflows/android-release.yml)

Triggers:

- A pushed tag matching v*.
- Manual workflow dispatch.

The signed release workflow requires these repository Actions secrets:

| Secret | Description |
|---|---|
| ANDROID_KEYSTORE_BASE64 | Base64-encoded release keystore |
| ANDROID_KEYSTORE_PASSWORD | Keystore password |
| ANDROID_KEY_ALIAS | Signing key alias |
| ANDROID_KEY_PASSWORD | Signing key password |

The workflow validates the keystore and alias, builds the release variant, verifies the APK signature and package ID, and uploads the result.

Artifact name: **Meow-Melody-signed-release-apk**

Retention: **90 days**

The temporary keystore file is removed from the runner after the job. Do not commit signing keys, passwords, or generated keystore files to the repository.

### Download a build

- [Latest GitHub Actions runs](https://github.com/exexevil/Meow-melody/actions)
- [Android CI runs](https://github.com/exexevil/Meow-melody/actions/workflows/android-build.yml)
- [Release workflow runs](https://github.com/exexevil/Meow-melody/actions/workflows/android-release.yml)
- [GitHub Releases](https://github.com/exexevil/Meow-melody/releases)

To download a CI debug APK, open a successful Android CI run and download the **Meow-Melody-debug-apk** artifact. Release artifacts are available from successful signed release workflow runs.

A workflow artifact is not the same as a published GitHub Release. A release page entry appears only when a release is separately published.

---

# Tests and quality checks

The Android test source tree contains 28 Kotlin test files. The current coverage includes:

- Startup and navigation state.
- Library filtering, indexing, and cached track objects.
- Smart local search parsing.
- Meow AI DJ ranking and mood-mix generation.
- Library Assistant and duplicate-analysis logic.
- Playback helpers, volume calculations, and queue behaviour.
- Room schema and migration validation.
- Lyrics text parsing and focus-scroll behaviour.
- Audio visualizer signal processing and multi-consumer lifecycle.
- Bass analysis and sound-enhancement processing.
- Particle, lighting, and visual-motion calculations.
- Theme and interface motion behaviour.

The CI workflow runs the unit-test and lint tasks on repository pushes and pull requests targeting the configured branches. The existence of tests does not imply that every device, OEM audio effect, or Android Auto host has been physically tested.

---

# Current scope and limitations

A few boundaries are intentional and important to understand:

- Meow Melody is a **local audio player**, not a music streaming service.
- It does not download commercial music or provide a catalogue of hosted tracks.
- Meow AI currently uses deterministic on-device ranking, filtering, and metadata analysis. It does not generate music or use a cloud chatbot.
- Online lyrics are optional and depend on LRCLIB and the configured API service.
- Hardware equalizer/effect availability varies by Android device and output route.
- Some visual effects, especially live blur, depend on Android version and detected device capability.
- Audio-library access follows Android permission and scoped-storage rules.
- The Android app and the repository's web explorer are separate applications.

---

# Contributing

Contributions that improve playback stability, audio correctness, library integrity, accessibility, performance, or maintainability are welcome.

Before submitting a change:

1. Keep Android application changes inside the appropriate app module.
2. Preserve the local-first behaviour unless a change explicitly requires a network service.
3. Treat Room schema changes as database migrations; do not remove historical schemas or bypass migration validation.
4. Keep audio processing bounded and avoid unnecessary work on the playback thread.
5. Respect device-dependent audio-effect capability checks.
6. Avoid adding permissions that are not required by a concrete feature.
7. Run the relevant unit tests and lint checks.
8. Update this README when user-visible behaviour, build requirements, permissions, or release steps change.

For bug reports, include the Android version, device model, app build variant, reproduction steps, and relevant log output. Do not attach private music files or personal data unless they are essential and safe to share.

---

# License

No LICENSE file is currently present in this repository. Until a license is added by the repository owner, do not assume that the source code is available for unrestricted reuse, redistribution, or modification.

---

<p align="center">
  <strong>Meow Melody</strong><br />
  Local music. Personal control. Thoughtful engineering.
</p>
