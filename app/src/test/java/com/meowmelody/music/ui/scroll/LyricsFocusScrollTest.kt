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
                viewportStartOffsetPx = 0,
                viewportEndOffsetPx = 600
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
                viewportStartOffsetPx = 0,
                viewportEndOffsetPx = 600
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
                viewportStartOffsetPx = 0,
                viewportEndOffsetPx = 600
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
                viewportStartOffsetPx = 0,
                viewportEndOffsetPx = 600,
                focusZoneFraction = 0.20f
            )
        )
    }

    @Test
    fun safelyIgnoresInvalidViewportOrItemSize() {
        assertNull(resolveLyricsFocusScrollDelta(0, 0, 0, 600))
        assertNull(resolveLyricsFocusScrollDelta(0, 40, 0, 0))
        assertNull(resolveLyricsFocusScrollDelta(0, 40, 0, 600, Float.NaN))
    }

    @Test
    fun accountsForContentPaddingWhenFindingViewportCenter() {
        // With 280px symmetric content padding, the list viewport spans -280..320.
        // A 40px first row at offset 0 is therefore already centered at y=20px.
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 0,
                itemSizePx = 40,
                viewportStartOffsetPx = -280,
                viewportEndOffsetPx = 320
            )
        )
    }

    @Test
    fun safelyIgnoresReversedViewportOffsets() {
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 0,
                itemSizePx = 40,
                viewportStartOffsetPx = 320,
                viewportEndOffsetPx = -280
            )
        )
    }

    @Test
    fun clampsFocusZoneFractionToAReasonableRange() {
        assertNull(
            resolveLyricsFocusScrollDelta(
                itemOffsetPx = 150,
                itemSizePx = 40,
                viewportStartOffsetPx = 0,
                viewportEndOffsetPx = 600,
                focusZoneFraction = 2f
            )
        )
    }
}
