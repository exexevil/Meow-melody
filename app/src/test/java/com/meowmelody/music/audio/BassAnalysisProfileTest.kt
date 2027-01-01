package com.meowmelody.music.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BassAnalysisProfileTest {

    @Test
    fun `successful analysis profiles never enter unavailable retry path`() {
        val profile = BassAnalysisProfile.unavailable(
            trackId = 1L,
            modifiedSec = 10L,
            analysedAtMs = 1_000L
        ).copy(analysisAvailable = true)

        assertFalse(profile.isUnavailableRetryDue(10_000_000L))
    }

    @Test
    fun `unavailable profile is suppressed until cooldown expires`() {
        val profile = BassAnalysisProfile.unavailable(
            trackId = 1L,
            modifiedSec = 10L,
            analysedAtMs = 1_000L
        )

        assertFalse(
            profile.isUnavailableRetryDue(
                1_000L + BassAnalysisProfile.UNAVAILABLE_RETRY_INTERVAL_MS - 1L
            )
        )
        assertTrue(
            profile.isUnavailableRetryDue(
                1_000L + BassAnalysisProfile.UNAVAILABLE_RETRY_INTERVAL_MS
            )
        )
    }

    @Test
    fun `wall clock rollback does not permanently suppress unavailable profile`() {
        val profile = BassAnalysisProfile.unavailable(
            trackId = 1L,
            modifiedSec = 10L,
            analysedAtMs = 10_000L
        )

        assertTrue(profile.isUnavailableRetryDue(9_000L))
    }

    @Test
    fun `unavailable profile retains normal playback strength`() {
        val profile = BassAnalysisProfile.unavailable(
            trackId = 1L,
            modifiedSec = 10L,
            analysedAtMs = 1_000L
        )

        assertFalse(profile.analysisAvailable)
        assertEquals(BassAnalysisProfile.DEFAULT_RECOMMENDED_STRENGTH, profile.recommendedStrength, 0f)
    }
}
