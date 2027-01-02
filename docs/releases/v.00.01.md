# Meow Melody v.00.01

<p align="center">
  <strong>A local-first Android music player, built around your library.</strong><br />
  Playback · Personalisation · On-device music intelligence · Synced lyrics
</p>

<p align="center">
  <a href="https://github.com/exexevil/Meow-melody/releases/download/v.00.01/Meow.Melody.apk"><strong>Download APK</strong></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/exexevil/Meow-melody/releases/tag/v.00.01">GitHub Release</a>
  &nbsp;·&nbsp;
  <a href="https://meow-melody.vercel.app">Official Website</a>
</p>

---

## Release overview

| Detail | Value |
|---|---|
| Release | `v.00.01` |
| Published | 2 January 2027 |
| Android application version | `1.0.0` |
| Version code | `1` |
| Package ID | `com.meowmelody.music` |
| Minimum Android | Android 8.0 (API 26) |
| Target SDK | API 35 |
| Compile SDK | API 36 |
| Release channel | Stable |

> **Version note:** `v.00.01` is the GitHub release tag. The Android Gradle configuration independently identifies this build as app version `1.0.0` (version code `1`).

## Downloads

| Package | Description | Download |
|---|---|---|
| Android APK | Installable Android application | [Meow.Melody.apk](https://github.com/exexevil/Meow-melody/releases/download/v.00.01/Meow.Melody.apk) |
| ZIP asset | Additional release package | [Meow.Melody.zip](https://github.com/exexevil/Meow-melody/releases/download/v.00.01/Meow.Melody.zip) |
| Git source archive | GitHub-generated source snapshot for this tag | [Source ZIP](https://github.com/exexevil/Meow-melody/archive/refs/tags/v.00.01.zip) |

### SHA-256 checksums

Use these values to verify that a downloaded release asset matches the file published with this release.

**Meow.Melody.apk**
```text
321b234ffa36563ed216490e001472607042287e1efe8ad31a68c3814aad48d1
```

**Meow.Melody.zip**
```text
fa3d6c58817c382710c7780562694ca4d6383049070cbe2e9484cd8d74a6e51e
```

---

## What's included

### 1. Local music library

- Scans audio indexed by Android MediaStore.
- Organises music by songs, albums, artists, genres and folders.
- Supports playlists, favourites, ratings and listening history.
- Stores library records and user-specific metadata locally with Room.
- Uses incremental library synchronisation and cached data to avoid making every launch a full rebuild.
- Supports supported audio-file opening through Android file managers.
- Includes folder exclusions and user-controlled library organisation.

### 2. Playback and queue management

- Native playback powered by AndroidX Media3 / ExoPlayer.
- Dedicated media playback service for background listening.
- Persistent media notification, lock-screen controls and hardware/Bluetooth media buttons.
- Queue management, shuffle, repeat, seeking and playback resumption.
- Sleep timer support.
- Media-library integration for compatible Android Auto hosts.

### 3. Audio controls and visualisation

- Equalizer and supported system audio effects, depending on device capability.
- Bass enhancement and stereo controls in the app's audio-processing pipeline.
- PCM-based audio visualisation using decoded playback audio.
- Frequency and waveform visual data for reactive visual components.
- Artwork-responsive ambient lighting and configurable visual effects.
- Performance-aware rendering that can reduce visual work when resources are constrained.

**Device note:** Equalizer bands, audio effects, output routing and visual-effect performance depend on Android version, device firmware and the active audio route. The app does not assume every device exposes identical audio hardware.

### 4. Meow AI — local music intelligence

Meow AI focuses on explainable, on-device music-library tools:

- Smart DJ queue suggestions based on local library information and listening signals.
- Mood-based mixes built from available tags, genres and history.
- Natural-language-style local library search using a deterministic query parser.
- Library health analysis and metadata-cleanup suggestions.
- Duplicate-track inspection tools.

**AI transparency:** These features use local ranking, filtering and metadata analysis. This release does not depend on a cloud generative-AI service, does not require a model download, and does not claim to generate music.

### 5. Lyrics

- Loads local LRC/TXT sidecar lyrics and user-imported lyrics.
- Stores lyrics and manual edits in the local Room cache.
- Offers optional, user-triggered online lyrics lookup through the Meow Melody API and LRCLIB.
- Searches using the track title and automatically applies a result only when there is one unique exact title match.
- Keeps other available lyric candidates selectable when an exact automatic match is not unambiguous.
- Supports synced lyric timing, offset adjustment and tap-to-seek.
- Adds playback-following lyric auto-scroll, active-line focus styling and reduced emphasis/blur for surrounding lines.
- Respects manual scrolling so playback-follow does not constantly pull the list away from the user's touch interaction.

Online lyrics are optional; local playback and the local music library do not require an account or an online lyrics request.

### 6. Appearance and personalisation

- Jetpack Compose and Material 3 interface.
- Theme and appearance customisation.
- Configurable visual presentation and navigation options.
- Artwork-aware colour and ambient visual treatment.
- Motion and rendering behaviour that can respond to device performance and system animation settings.

### 7. Widgets and Android integration

The Android manifest registers five home-screen widget styles:

1. Minimal
2. Compact
3. Standard
4. Artwork
5. Glass

The app also declares Media3 media-library integration, Android Auto media support, media-button handling and supported audio-file intent filters. Actual behaviour depends on the Android launcher, connected device and compatible host app.

### 8. Backup and local data

- In-app JSON backup and restore for supported app data.
- Local persistence for playlists, favourites, preferences, metadata and other supported library information.
- Room database schema history and migration support.
- Automatic Android application backup is disabled; use the in-app export flow for a portable backup.

---

## Privacy and network behaviour

Meow Melody is designed as a local-first music player.

| Area | Release behaviour |
|---|---|
| Music library | Read from local Android MediaStore |
| Playback | Local audio through Media3 |
| Playlists and favourites | Stored locally |
| Preferences | Stored locally with DataStore |
| Meow AI tools | Local, deterministic processing |
| Lyrics cache and manual lyrics | Stored locally |
| Online lyrics | Optional request initiated from the lyrics experience |
| Google account | No Google sign-in requirement |
| Cloud library sync | Not part of this release |
| Microphone recording | No microphone permission requested |

When online lyrics are requested, the lookup uses the configured lyrics service. It is not a music-streaming service and is not intended to upload the user's complete music library.

---

## Technology and build configuration

| Component | Version / configuration |
|---|---|
| Language | Kotlin 2.2.20 |
| JVM target | Java 17 |
| UI | Jetpack Compose + Material 3 |
| Android Gradle Plugin | 8.13.2 |
| Gradle wrapper | 8.13 |
| AndroidX Media3 | 1.11.1 |
| Room | 2.8.5 |
| DataStore | 1.2.1 |
| Minimum SDK | 26 |
| Target SDK | 35 |
| Compile SDK | 36 |

The native Android application is located in `app/`. The repository also contains a separate Vite/React project explorer and a small serverless lyrics API; these web components are not required for local Android playback.

## Useful project links

- [Official website](https://meow-melody.vercel.app)
- [Repository overview and full documentation](https://github.com/exexevil/Meow-melody#readme)
- [Android application source](https://github.com/exexevil/Meow-melody/tree/v.00.01/app)
- [Version catalog](https://github.com/exexevil/Meow-melody/blob/v.00.01/gradle/libs.versions.toml)
- [Android CI workflow](https://github.com/exexevil/Meow-melody/blob/v.00.01/.github/workflows/android-build.yml)
- [Signed release workflow](https://github.com/exexevil/Meow-melody/blob/v.00.01/.github/workflows/android-release.yml)
- [All workflow runs](https://github.com/exexevil/Meow-melody/actions)
- [Report an issue](https://github.com/exexevil/Meow-melody/issues)

## Installation

1. Download `Meow.Melody.apk` from the **Downloads** section above.
2. Open the downloaded APK on an Android device and follow the system installation prompts.
3. Launch Meow Melody and grant audio access when prompted so the app can index music stored on the device.
4. Start with the local library. Open the lyrics experience when you want to use optional online lyrics lookup.

For the best security, download the APK only from the official GitHub release and verify its SHA-256 checksum when possible.

## Important notes

- Android audio permissions and scoped-storage behaviour vary by OS version.
- Hardware equalizer and audio-effect availability varies by manufacturer and output device.
- Android Auto support depends on the compatible host and device configuration.
- Online lyrics availability depends on the configured API deployment and LRCLIB service.
- Performance and animation behaviour vary by device capability and system settings.
- The release tag and the Android app's Gradle version name are separate identifiers.

---

<p align="center">
  <strong>Meow Melody</strong><br />
  Your music. Your mood. Your melody.
</p>
