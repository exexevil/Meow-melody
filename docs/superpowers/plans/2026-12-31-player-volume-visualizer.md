# Player Volume Stick and Mirrored Visualizer Implementation Plan

> **For agentic workers:** Execute tasks in order with test-first development and verify each task before integration.

**Goal:** Add a real app-owned vertical volume stick and an efficient mirrored visualizer while fixing active-band rendering.

**Architecture:** The existing Media3 PCM visualizer remains the sole analysis engine. Frames carry their active band count; the renderer adds a mirrored style and clamps drawing inputs. Volume changes travel through a private MediaSession command into PlaybackService.baseUserVolume, with PlaybackServiceBridge exposing the value as StateFlow; one shared Compose popup is used in both player themes.

**Tech Stack:** Kotlin, Jetpack Compose, Media3 MediaSession/ExoPlayer, StateFlow, JUnit 4.

**Spec:** docs/superpowers/specs/2026-12-31-player-volume-visualizer-design.md

## Global Constraints
- minSdk 26, compileSdk 36, Kotlin/JVM 17.
- No new dependency or permission.
- No RECORD_AUDIO, system-volume modification, volume normalization, or new FFT engine.
- Preserve service ownership of effective volume and existing sleep/fade/crossfade behavior.
- Use draw-phase Canvas work with bounded loops.
- Keep current low-power and device-tier FPS limits.

## Review Focus
- A frame backing array larger than its active band count must not create extra visible bars.
- NaN, infinity, and out-of-range volume input must never reach the player unbounded.
- Updating user volume during sleep attenuation, fade, or crossfade must preserve base/effective-volume relationship.
- An Activity recreation while the service remains alive must display the bridge's current base volume.
- Small displays and accessibility range adjustments must keep the vertical slider usable and dismissible.

---

### Task 1: Visualizer frame shape and Mirrored Spectrum

**Files**
- Modify: app/src/main/java/com/meowmelody/music/domain/Models.kt
- Modify: app/src/main/java/com/meowmelody/music/domain/CustomizationModels.kt
- Modify: app/src/main/java/com/meowmelody/music/audio/AudioVisualizerEngine.kt
- Modify: app/src/main/java/com/meowmelody/music/ui/components/CommonComponents.kt
- Create: app/src/main/java/com/meowmelody/music/ui/components/VisualizerDrawingMath.kt
- Create: app/src/test/java/com/meowmelody/music/ui/components/VisualizerDrawingMathTest.kt

**Interfaces**
- Produces: VisualizerFrame.bandCount, VisualizerStyle.MIRRORED_SPECTRUM and pure VisualizerDrawingMath helpers.
- Consumes: existing VisualizerSignalProcessor output arrays and VisualizerCanvas frame provider.

- [ ] Write failing tests for active-band clamping, finite magnitude clamping and mirrored half-height calculation (including invalid dimensions and NaN).
- [ ] Run ./gradlew :app:testDebugUnitTest --no-daemon and confirm new helper symbols are missing.
- [ ] Implement helpers, frame bandCount, enum entry, engine frame publication and renderer. Set bandCount=bands in live, decay, offload and waiting frames. Use active count in bars, frequency line, circular and mirrored renderers.
- [ ] Re-run unit tests and confirm drawing math tests pass.

### Task 2: Service-owned playback volume channel

**Files**
- Create: app/src/main/java/com/meowmelody/music/domain/PlaybackVolumeMath.kt
- Create: app/src/test/java/com/meowmelody/music/domain/PlaybackVolumeMathTest.kt
- Modify: app/src/main/java/com/meowmelody/music/playback/PlaybackService.kt
- Modify: app/src/main/java/com/meowmelody/music/playback/PlaybackController.kt

**Interfaces**
- Produces: PlaybackVolumeMath.clamp(Float), PlaybackVolumeMath.fromVerticalPosition(y,height), PlaybackController.playbackVolume: StateFlow<Float> and setPlaybackVolume(Float).
- Service command: private CMD_SET_PLAYBACK_VOLUME plus EXTRA_PLAYBACK_VOLUME.

- [ ] Write failing tests for normalized volume clamping and vertical coordinate mapping (top=1, midpoint=0.5, bottom=0, out-of-bounds clamped, invalid geometry safe).
- [ ] Run ./gradlew :app:testDebugUnitTest --no-daemon and confirm helper symbols are missing.
- [ ] Implement service command and bridge flow. Update baseUserVolume, publish via PlaybackServiceBridge and then call applyEffectiveVolume(). Add command only to this app's session connection. Controller publishes the local StateFlow immediately and sends the service command through the existing connection-safe execution path.
- [ ] Re-run unit tests and confirm volume math tests pass.

### Task 3: Shared vertical volume popup and screen wiring

**Files**
- Create: app/src/main/java/com/meowmelody/music/ui/components/PlayerVolumeControl.kt
- Modify: app/src/main/java/com/meowmelody/music/ui/screens/NowPlayingScreen.kt
- Modify: app/src/main/java/com/meowmelody/music/ui/screens/KawaiiNowPlayingContent.kt
- Modify: app/src/main/java/com/meowmelody/music/MainActivity.kt

**Interfaces**
- Consumes: StateFlow<Float>, PlaybackVolumeMath.fromVerticalPosition and service-safe callback.
- Produces: shared top-row button and dismissible accessible vertical volume panel with percentage readout.

- [ ] Add reusable component with explicit accent/surface/border colors, semantic slider range, tap/drag handling and a short cancellable debounce before issuing service commands.
- [ ] Wire the flow and callback into standard and Kawaii header rows and from MainActivity/PlaybackController.
- [ ] Review both headers and slider for state reads, popup dismissal, TalkBack semantics and touch targets.
- [ ] Run project CI verification: testDebugUnitTest, lintDebug, assembleDebug, APK zip-integrity check and artifact upload.

## Closing verification
- Inspect the complete diff against all design acceptance criteria.
- Confirm enum-based settings selection exposes the new style automatically.
- Confirm the new session command is app-only and no microphone/system-volume permission was added.
- Record CI results and generated debug APK artifact before integrating into main.