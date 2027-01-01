package com.meowmelody.music.domain

enum class LibraryEmptyStateMode {
    LOADING_CACHE,
    PERMISSION_REQUIRED,
    SCANNING_FIRST_RUN,
    EMPTY_CONFIRMED,
    CONTENT_READY
}

/**
 * Pure, unit-testable startup coordination helpers ensuring Meow Melody:
 * - Never flashes "No local audio files found" before Room cache hydration completes.
 * - Defers background PlaybackService controller binding on normal cold launch so Frame 1
 *   renders immediately, while connecting promptly when launched via an external VIEW audio URI.
 */
object StartupLogic {

    const val INITIAL_HYDRATION_TIMEOUT_MS = 180L
    const val POST_FRAME_SYNC_DELAY_MS = 120L

    fun resolveLibraryEmptyState(
        hasAudioPermission: Boolean,
        isLibraryLoaded: Boolean,
        trackCount: Int,
        isScanning: Boolean
    ): LibraryEmptyStateMode {
        if (!hasAudioPermission) {
            return if (trackCount > 0) LibraryEmptyStateMode.CONTENT_READY
            else LibraryEmptyStateMode.PERMISSION_REQUIRED
        }
        if (trackCount > 0) {
            return LibraryEmptyStateMode.CONTENT_READY
        }
        if (!isLibraryLoaded) {
            return LibraryEmptyStateMode.LOADING_CACHE
        }
        if (isScanning) {
            return LibraryEmptyStateMode.SCANNING_FIRST_RUN
        }
        return LibraryEmptyStateMode.EMPTY_CONFIRMED
    }

    fun shouldDeferPlaybackConnect(hasExternalAudioIntent: Boolean): Boolean {
        return !hasExternalAudioIntent
    }

    /**
     * Audio-reactive particles belong only to the active Home screen.
     *
     * The full-screen player, Equalizer, Navigation Editor, and More sheet must not
     * compose this layer. Keeping the gate here makes the screen policy deterministic
     * and unit-testable, while also avoiding visualizer work on unrelated destinations.
     */
    fun shouldMountAudioReactiveParticles(
        isPlaying: Boolean,
        activeDestination: NavDestinationId,
        isNowPlayingVisible: Boolean,
        isEqualizerVisible: Boolean,
        isNavigationEditorVisible: Boolean,
        isMoreSheetVisible: Boolean
    ): Boolean {
        return isPlaying &&
            activeDestination == NavDestinationId.HOME &&
            !isNowPlayingVisible &&
            !isEqualizerVisible &&
            !isNavigationEditorVisible &&
            !isMoreSheetVisible
    }
}
