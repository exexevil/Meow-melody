package com.meowmelody.music.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackVolumeMathTest {

    @Test
    fun clampsVolumeToNormalizedPlaybackRange() {
        assertEquals(0f, PlaybackVolumeMath.clamp(-0.2f), 0f)
        assertEquals(0.5f, PlaybackVolumeMath.clamp(0.5f), 0f)
        assertEquals(1f, PlaybackVolumeMath.clamp(1.8f), 0f)
        assertEquals(1f, PlaybackVolumeMath.clamp(Float.NaN), 0f)
        assertEquals(1f, PlaybackVolumeMath.clamp(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, PlaybackVolumeMath.clamp(Float.NEGATIVE_INFINITY), 0f)
    }

    @Test
    fun mapsTopMiddleAndBottomOfVerticalTrackToVolume() {
        assertEquals(1f, PlaybackVolumeMath.fromVerticalPosition(0f, 100f), 0.001f)
        assertEquals(0.5f, PlaybackVolumeMath.fromVerticalPosition(50f, 100f), 0.001f)
        assertEquals(0f, PlaybackVolumeMath.fromVerticalPosition(100f, 100f), 0.001f)
        assertEquals(1f, PlaybackVolumeMath.fromVerticalPosition(-20f, 100f), 0.001f)
        assertEquals(0f, PlaybackVolumeMath.fromVerticalPosition(120f, 100f), 0.001f)
    }

    @Test
    fun sleepAndFadeScalesRemainMultipliersOfUserVolume() {
        assertEquals(0.1f, PlaybackVolumeMath.effectiveVolume(0.8f, 0.5f, 0.25f), 0.001f)
        assertEquals(0f, PlaybackVolumeMath.effectiveVolume(0f, 0.5f, 0.25f), 0f)
    }

    @Test
    fun invalidPointerGeometryFallsBackToFullVolume() {
        assertEquals(1f, PlaybackVolumeMath.fromVerticalPosition(50f, 0f), 0f)
        assertEquals(1f, PlaybackVolumeMath.fromVerticalPosition(Float.NaN, 100f), 0f)
        assertEquals(1f, PlaybackVolumeMath.fromVerticalPosition(50f, Float.NaN), 0f)
    }
}
