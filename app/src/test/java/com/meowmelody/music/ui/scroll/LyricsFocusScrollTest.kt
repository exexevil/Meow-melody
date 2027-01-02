package com.meowmelody.music.ui.scroll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsFocusScrollTest {

    @Test
    fun returnsNullWhenActiveLineIsInsideFocusZone() {
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 250,
                itemSizePx = 80,
                viewportHeightPx = 600
            )
        )
    }

    @Test
    fun scrollsForwardWhenActiveLineIsBelowFocusZone() {
        assertEquals(
            180f,
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 440,
                itemSizePx = 80,
                viewportHeightPx = 600
            )!!,
            0.001f
        )
    }

    @Test
    fun scrollsBackwardWhenActiveLineIsAboveFocusZone() {
        assertEquals(
            -180f,
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 90,
                itemSizePx = 60,
                viewportHeightPx = 600
            )!!,
            0.001f
        )
    }

    @Test
    fun allowsCustomFocusZoneWithoutOverScrolling() {
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 210,
                itemSizePx = 80,
                viewportHeightPx = 600,
                focusZoneFraction = 0.20f
            )
        )
    }

    @Test
    fun safelyIgnoresInvalidViewportOrItemSize() {
        assertNull(resolveLyricsFocusScrollDelta(0, 0, 600))
        assertNull(resolveLyricsFocusScrollDelta(0, 40, 0))
        assertNull(resolveLyricsFocusScrollDelta(0, 40, 600, Float.NaN))
    }

    @Test
    fun clampsFocusZoneFractionToAReasonableRange() {
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 150,
                itemSizePx = 40,
                viewportHeightPx = 600,
                focusZoneFraction = 2f
            )
        )
    }
}
