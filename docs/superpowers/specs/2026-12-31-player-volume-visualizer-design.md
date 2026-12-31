# Player Volume Stick and Mirrored Visualizer Design

**Date:** 2026-12-31

## Intent
Add a new real-time visualizer and a dedicated, attractive in-app volume control to the full-screen player. Both must be functional with the existing Media3 PCM pipeline and playback transitions, not decorative-only UI.

## Goals
- Add a distinct Mirrored Spectrum renderer driven by existing PCM magnitudes and peak data.
- Carry each frame's actual active band count so renderers respect the user's configured band count.
- Improve renderer bounds without per-frame allocations or a second FFT/audio capture path.
- Add a compact rounded vertical volume stick revealed by a button in the upper-right player header.
- Keep volume app-owned: update the service's base user volume, not Android system media volume.
- Reuse the same volume interaction in standard and Kawaii player themes.
- Keep the control accessible and throttle service commands during drag.

## Non-goals
- No audio effects, ReplayGain, normalization, microphone capture, or RECORD_AUDIO permission.
- No replacement audio engine, third-party visualizer library, or new runtime dependency.
- No system-wide media volume changes.
- No preference migration; baseUserVolume remains session-scoped like the existing service state.

## Constraints
- Kotlin, Jetpack Compose and Media3 remain the stack.
- Preserve the single PCM TeeAudioProcessor design and current audio-offload lifecycle.
- Respect device performance profiles and user FPS/band settings.
- Clamp normalized volume to 0.0–1.0 before it reaches the service.
- PlaybackService remains the owner of effective volume because sleep scaling, fades and crossfade share it.

## Approaches
1. **Service-owned base volume plus custom vertical stick (chosen).** A private MediaSession command changes baseUserVolume; the service applies its existing sleep/fade/crossfade-aware path. PlaybackServiceBridge exposes the value through StateFlow. A small vertical popup provides the UI. This preserves one source of truth.
2. **Write MediaController.volume directly.** Rejected because the service currently owns player.volume for fades, sleep attenuation and crossfade; direct writes can race that logic and expose effective rather than intended base volume.
3. **Change AudioManager stream volume.** Rejected because it modifies system-wide media volume and may invoke system UI, contrary to the request.

For the new visualizer, mirrored frequency spectrum is preferred over particle effects: it creates a distinct silhouette from existing FFT bands and peak holds with bounded Canvas work and no additional analysis engine.

## UI behavior
- Add a rounded volume button beside the sleep timer in the full-screen player's top row.
- Pressing it opens a compact floating panel with a vertical track, circular thumb, volume glyphs and percentage readout.
- Drag/tap changes app playback volume; debounce service commands briefly while updating the thumb immediately.
- Tapping outside closes the panel. State remains correct if the full-screen player is reopened.
- The same component accepts theme colors for standard and Kawaii layouts.

## Renderer behavior
- Add MIRRORED_SPECTRUM to VisualizerStyle; existing enum-based settings chips expose it automatically.
- Render each active band symmetrically above and below a center baseline, with small peak markers.
- Spectrum, frequency-line and circular renderers use frame.active band count, not backing-array capacity.
- Clamp non-finite amplitudes and invalid dimensions in pure drawing math helpers.

## Acceptance criteria
- New visualizer reacts to real decoded PCM and respects selected band count.
- Existing visualizer styles remain selectable and use the active band count.
- Volume stick changes only Meow Melody playback volume and not system volume.
- Sleep attenuation, fades and crossfade continue to use the service-owned base volume.
- Both player themes show the same functional control.
- Unit tests, Android lint and debug APK assembly pass in CI.
- Device-specific feel on realme C31 is not claimed until tested on hardware.