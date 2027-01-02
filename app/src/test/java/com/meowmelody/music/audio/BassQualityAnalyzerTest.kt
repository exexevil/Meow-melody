package com.meowmelody.music.audio

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BassQualityAnalyzerTest {

    @Test
    fun secondaryVolumeNegativeTrackIdsAreValidForBassProfiles() {
        assertTrue(isValidBassAnalysisTrackId(-1L))
        assertTrue(isValidBassAnalysisTrackId(Long.MIN_VALUE))
        assertTrue(isValidBassAnalysisTrackId(1L))
        assertEquals(false, isValidBassAnalysisTrackId(0L))
    }

    @Test
    fun cleanBassRichTrackGetsStrongerRecommendationThanBassPoorTrack() {
        val rich = analyzeSignal { time ->
            0.30f * sin(2.0 * PI * 55.0 * time).toFloat() +
                0.12f * sin(2.0 * PI * 110.0 * time).toFloat() +
                0.08f * sin(2.0 * PI * 700.0 * time).toFloat()
        }
        val poor = analyzeSignal { time ->
            0.34f * sin(2.0 * PI * 700.0 * time).toFloat()
        }

        assertTrue(rich.qualityScore > poor.qualityScore)
        assertTrue(rich.recommendedStrength > poor.recommendedStrength)
    }

    @Test
    fun brightTrebleHeavyTrackIsNotMisclassifiedAsBassRich() {
        val bassRich = analyzeSignal { time ->
            0.28f * sin(2.0 * PI * 55.0 * time).toFloat() +
                0.10f * sin(2.0 * PI * 110.0 * time).toFloat() +
                0.08f * sin(2.0 * PI * 900.0 * time).toFloat()
        }
        val trebleHeavy = analyzeSignal { time ->
            0.28f * sin(2.0 * PI * 55.0 * time).toFloat() +
                0.10f * sin(2.0 * PI * 110.0 * time).toFloat() +
                0.50f * sin(2.0 * PI * 8_000.0 * time).toFloat()
        }

        assertTrue(bassRich.bassEnergyRatio > trebleHeavy.bassEnergyRatio)
        assertTrue(bassRich.recommendedStrength > trebleHeavy.recommendedStrength)
    }

    @Test
    fun phaseInvertedStereoBassDoesNotCancelDuringAnalysis() {
        val sampleRate = 48_000
        val analyzer = BassQualityAnalyzer(sampleRate)
        val frame = FloatArray(2)
        repeat(sampleRate * 3) { index ->
            val time = index.toDouble() / sampleRate
            val left = (0.34 * sin(2.0 * PI * 55.0 * time)).toFloat()
            frame[0] = left
            frame[1] = -left
            analyzer.addFrame(frame, 2)
        }

        val profile = requireNotNull(
            analyzer.finish(
                trackId = 42L,
                trackModifiedSec = 123L,
                analysedAtMs = 1_000L
            )
        )
        assertTrue(profile.bassEnergyRatio > 0.25f)
        assertTrue(profile.recommendedStrength > 0.16f)
    }

    @Test
    fun alreadyClippedBassSourceReceivesConservativeRecommendation() {
        val clipped = analyzeSignal { time ->
            (1.4 * sin(2.0 * PI * 55.0 * time) +
                0.20 * sin(2.0 * PI * 440.0 * time))
                .coerceIn(-1.0, 1.0)
                .toFloat()
        }

        assertTrue(clipped.clippingRatio > 0f)
        assertTrue(clipped.recommendedStrength <= 0.22f)
    }

    @Test
    fun bassPoorSourceDoesNotReceiveStrongVirtualBassRecommendation() {
        val profile = analyzeSignal { time ->
            0.36f * sin(2.0 * PI * 1_000.0 * time).toFloat()
        }

        assertTrue(profile.recommendedStrength <= 0.16f)
    }

    @Test
    fun segmentResetPreservesStatisticsButClearsFilterState() {
        val analyzer = BassQualityAnalyzer(48_000)
        repeat(48_000) { index ->
            analyzer.addSample((0.3 * sin(2.0 * PI * 55.0 * index / 48_000.0)).toFloat())
        }
        analyzer.beginNextSegment()
        repeat(48_000) { index ->
            analyzer.addSample((0.3 * sin(2.0 * PI * 55.0 * index / 48_000.0)).toFloat())
        }
        val profile = requireNotNull(
            analyzer.finish(trackId = 42L, trackModifiedSec = 123L)
        )
        assertEquals(2_000L, profile.sampledDurationMs)
    }

    private fun analyzeSignal(signal: (Double) -> Float): BassAnalysisProfile {
        val sampleRate = 48_000
        val analyzer = BassQualityAnalyzer(sampleRate)
        val sampleCount = sampleRate * 3
        repeat(sampleCount) { index ->
            analyzer.addSample(signal(index.toDouble() / sampleRate))
        }
        return requireNotNull(
            analyzer.finish(
                trackId = 42L,
                trackModifiedSec = 123L,
                analysedAtMs = 1_000L
            )
        )
    }
}
