package com.meowmelody.music.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultCustomizationSettingsTest {

    @Test
    fun `fresh install uses Midnight Kawaii Glass performance defaults`() {
        val state = FullCustomizationState()

        assertEquals(ThemeMode.DARK, state.themeMode)
        assertEquals("#F2A6C9", state.palette.primaryHex)
        assertEquals("#08090D", state.palette.backgroundHex)
        assertEquals("#12141B", state.palette.surfaceHex)
        assertEquals(0.90f, state.surfaceTransparency, 0.0001f)
        assertEquals(22f, state.globalCornerRadiusDp, 0.0001f)

        assertEquals(PillStyle.GLASS_PILL, state.navConfig.pillStyle)
        assertEquals(NavPlacement.FLOATING_BOTTOM, state.navConfig.placement)
        assertFalse(
            state.navConfig.items.first { it.id == NavDestinationId.ALBUMS }.visibleInPrimary
        )

        assertFalse(state.playerSettings.blurredArtworkBackground)
        assertEquals(24, state.playerSettings.visualizer.barCount)
        assertEquals(30, state.playerSettings.visualizer.targetFps)
        assertEquals(20, state.globalBackground.targetFps)
        assertEquals("Midnight Kawaii Glass", state.activePresetName)
        assertEquals(PerformanceMode.FULL_PERFORMANCE, state.performanceMode)
        assertFalse(state.playbackPrefs.gaplessPlayback)
    }

    @Test
    fun `defaults retain the full home dashboard and useful list details`() {
        val state = FullCustomizationState()

        assertTrue(state.homeSections.all { it.visible })
        assertTrue(state.layoutSettings.showArtworkInLists)
        assertTrue(state.layoutSettings.showAlbumInSongRows)
        assertTrue(state.layoutSettings.showDurationInSongRows)
    }
}
