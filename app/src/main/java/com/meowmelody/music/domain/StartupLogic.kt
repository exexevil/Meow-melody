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
     * The app-wide particle layer has no useful idle frame. Keep it out of cold-start composition
     * and mount it only while audio is playing outside the full-screen player.
     */
    fun shouldMountAudioReactiveParticles(
        isPlaying: Boolean,
        isFullscreenPlayerVisible: Boolean
    ): Boolean {
        return isPlaying && !isFullscreenPlayerVisible
    }
}
