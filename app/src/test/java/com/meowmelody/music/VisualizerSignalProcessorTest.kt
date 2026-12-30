package com.meowmelody.music

import com.meowmelody.music.audio.VisualizerSignalProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VisualizerSignalProcessorTest {

    @Test
    fun silenceProducesZeroEnergyAndZeroBands() {
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val silence = FloatArray(1024) { 0f }

        val result = processor.process(
            monoSamples = silence,
            sampleRateHz = 44_100,
            bandCount = 28,
            sensitivity = 1.0f
        )

        assertEquals(0f, result.rms, 1e-5f)
        assertFalse(result.hasEnergy)
        assertTrue(result.magnitudes.all { it == 0f })
        assertTrue(result.peaks.all { it == 0f })
        assertTrue(result.waveform.all { it == 0f })
    }

    @Test
    fun sineWavePeaksAtExpectedFrequencyBinAndBand() {
        val sampleRate = 44_100
        val targetHz = 1000.0
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val sine = FloatArray(1024) { i ->
            (0.8 * sin(2.0 * PI * targetHz * i / sampleRate)).toFloat()
        }

        val result = processor.process(
            monoSamples = sine,
            sampleRateHz = sampleRate,
            bandCount = 32,
            sensitivity = 1.0f
        )

        assertTrue(result.hasEnergy)
        assertTrue("Expected significant RMS for 0.8 amplitude sine wave", result.rms > 0.5f)

        val expectedBin = (targetHz / processor.binResolutionHz(sampleRate)).toInt()
        val dominantBin = processor.dominantBinIndex()
        assertTrue(
            "Expected dominant bin near $expectedBin, got $dominantBin",
            abs(dominantBin - expectedBin) <= 2
        )

        val peakBandIndex = result.magnitudes.indices.maxByOrNull { result.magnitudes[it] } ?: -1
        assertTrue("1 kHz should fall in mid-range bands, got $peakBandIndex", peakBandIndex in 10..22)
    }

    @Test
    fun lowFrequencyToneHasHigherEnergyInLowerBandsThanHighBands() {
        val sampleRate = 48_000
        val bassHz = 110.0
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val bass = FloatArray(1024) { i ->
            (0.85 * sin(2.0 * PI * bassHz * i / sampleRate)).toFloat()
        }

        val result = processor.process(bass, sampleRateHz = sampleRate, bandCount = 32, sensitivity = 1.0f)
        val lowBandAvg = result.magnitudes.slice(0..7).average()
        val highBandAvg = result.magnitudes.slice(24..31).average()

        assertTrue("Low bands ($lowBandAvg) should exceed high bands ($highBandAvg)", lowBandAvg > highBandAvg + 0.25)
    }

    @Test
    fun decaySmoothlyReturnsActiveSpectrumTowardZero() {
        val sampleRate = 44_100
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val tone = FloatArray(1024) { i ->
            (0.9 * sin(2.0 * PI * 440.0 * i / sampleRate)).toFloat()
        }

        val active = processor.process(tone, sampleRateHz = sampleRate, bandCount = 24, sensitivity = 1.0f)
        val initialPeak = active.peaks.maxOrNull() ?: 0f
        assertTrue(initialPeak > 0.3f)

        val mags = FloatArray(24)
        val peaks = FloatArray(24)
        val wave = FloatArray(64)
        var remaining = true
        repeat(80) {
            remaining = processor.decay(24, mags, peaks, wave, factor = 0.78f)
        }

        assertFalse("Expected all energy to decay to zero after pause cycles", remaining)
        assertTrue(mags.all { it == 0f })
        assertTrue(peaks.all { it == 0f })
        assertTrue(wave.all { it == 0f })
    }

    @Test
    fun resetClearsInternalSmoothingState() {
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val tone = FloatArray(1024) { i -> (0.8 * sin(2.0 * PI * 880.0 * i / 44_100.0)).toFloat() }
        processor.process(tone, sampleRateHz = 44_100, bandCount = 20)
        processor.reset()

        val silence = FloatArray(1024) { 0f }
        val afterReset = processor.process(silence, sampleRateHz = 44_100, bandCount = 20)
        assertFalse(afterReset.hasEnergy)
        assertTrue(afterReset.magnitudes.all { it == 0f })
    }

    @Test
    fun pingPongOversizedBuffersPopulateLeadingBandsSafely() {
        val processor = VisualizerSignalProcessor(fftSize = 1024, maxBands = 64, waveformSize = 64)
        val tone = FloatArray(1024) { i -> (0.75 * sin(2.0 * PI * 440.0 * i / 44_100.0)).toFloat() }
        val mags = FloatArray(64)
        val peaks = FloatArray(64)
        val wave = FloatArray(64)

        val result = processor.process(
            monoSamples = tone,
            sampleRateHz = 44_100,
            bandCount = 24,
            sensitivity = 1.0f,
            outMagnitudes = mags,
            outPeaks = peaks,
            outWaveform = wave
        )
        assertTrue(result.hasEnergy)
        assertTrue(mags.slice(0 until 24).any { it > 0.1f })
        assertTrue(peaks.slice(0 until 24).any { it > 0.1f })
    }
}
