package com.meowmelody.music.audio

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class BassQualityAnalyzerTest {

    @Test
    fun cleanBassRichTrackGetsStrongerRecommendationThanBassPoorTrack() {
        val rich = analyzeSignal { time ->
            0.30f * sin(2.0 * PI * 55.0 * time) +
                0.12f * sin(2.0 * PI * 110.0 * time) +
                0.08f * sin(2.0 * PI * 700.0 * time)
        }
        val poor = analyzeSignal { time ->
            0.34f * sin(2.0 * PI * 700.0 * time)
        }

        assertTrue(rich.qualityScore > poor.qualityScore)
        assertTrue(rich.recommendedStrength > poor.recommendedStrength)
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
            0.36f * sin(2.0 * PI * 1_000.0 * time)
        }

        assertTrue(profile.recommendedStrength <= 0.16f)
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
