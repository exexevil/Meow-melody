package com.meowmelody.music

import com.meowmelody.music.ai.OnDeviceGenAiCapability
import com.meowmelody.music.domain.LibraryEmptyStateMode
import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavItemConfig
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.StartupLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupAndNavigationTest {

    @Test
    fun `startup suppresses empty-state flash while Room cache is still loading`() {
        val loading = StartupLogic.resolveLibraryEmptyState(
            hasAudioPermission = true,
            isLibraryLoaded = false,
            trackCount = 0,
            isScanning = false
        )
        assertEquals(LibraryEmptyStateMode.LOADING_CACHE, loading)

        val confirmedEmpty = StartupLogic.resolveLibraryEmptyState(
            hasAudioPermission = true,
            isLibraryLoaded = true,
            trackCount = 0,
            isScanning = false
        )
        assertEquals(LibraryEmptyStateMode.EMPTY_CONFIRMED, confirmedEmpty)

        val cachedTracksPresent = StartupLogic.resolveLibraryEmptyState(
            hasAudioPermission = true,
            isLibraryLoaded = false,
            trackCount = 42,
            isScanning = false
        )
        assertEquals(LibraryEmptyStateMode.CONTENT_READY, cachedTracksPresent)
    }

    @Test
    fun `normal launch defers PlaybackService binding while VIEW intent connects immediately`() {
        assertTrue(StartupLogic.shouldDeferPlaybackConnect(hasExternalAudioIntent = false))
        assertFalse(StartupLogic.shouldDeferPlaybackConnect(hasExternalAudioIntent = true))
    }

    @Test
    fun `audio reactive particles stay unmounted while playback is idle`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = false,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = false,
                isEqualizerVisible = false,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `audio reactive particles return on Home after fullscreen player closes`() {
        assertTrue(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = false,
                isEqualizerVisible = false,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `audio reactive particles stay hidden while fullscreen player is visible`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = true,
                isEqualizerVisible = false,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `audio reactive particles stay hidden on Equalizer`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = false,
                isEqualizerVisible = true,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `audio reactive particles stay hidden on Navigation Editor`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = false,
                isEqualizerVisible = false,
                isNavigationEditorVisible = true,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `audio reactive particles stay hidden while More sheet is open`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.HOME,
                isNowPlayingVisible = false,
                isEqualizerVisible = false,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = true
            )
        )
    }

    @Test
    fun `audio reactive particles stay hidden on non Home destinations`() {
        assertFalse(
            StartupLogic.shouldMountAudioReactiveParticles(
                isPlaying = true,
                activeDestination = NavDestinationId.SONGS,
                isNowPlayingVisible = false,
                isEqualizerVisible = false,
                isNavigationEditorVisible = false,
                isMoreSheetVisible = false
            )
        )
    }

    @Test
    fun `ensureAllDestinationsPresent appends MEOW_AI without breaking user nav customization`() {
        val legacyConfig = NavConfig(
            items = listOf(
                NavItemConfig(NavDestinationId.SONGS, customLabel = "Music", order = 0, visibleInPrimary = true),
                NavItemConfig(NavDestinationId.HOME, order = 1, visibleInPrimary = true),
                NavItemConfig(NavDestinationId.SETTINGS, order = 2, visibleInPrimary = false)
            ),
            defaultDestination = NavDestinationId.SONGS
        )

        val migrated = NavigationLogic.ensureAllDestinationsPresent(legacyConfig)
        assertTrue(migrated.items.any { it.id == NavDestinationId.MEOW_AI && !it.visibleInPrimary })
        assertEquals("Music", migrated.items.first { it.id == NavDestinationId.SONGS }.displayLabel)
        assertEquals(NavDestinationId.SONGS, migrated.defaultDestination)
    }

    @Test
    fun `realme C31 Android 13 reports Tier 1 deterministic offline AI truthfully`() {
        val realmeC31 = OnDeviceGenAiCapability.assess(
            apiLevel = 33,
            totalRamBytes = 4L * 1024L * 1024L * 1024L
        )
        assertFalse(realmeC31.isTier2Capable)
        assertTrue(realmeC31.tierLabel.contains("Tier 1"))
    }
}
