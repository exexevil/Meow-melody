package com.meowmelody.music.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin DSP pipeline for real-time audio visualization.
 * Performs Hann windowing, radix-2 Cooley-Tukey FFT, logarithmic frequency-band mapping,
 * noise-floor gating, asymmetric attack/release smoothing, and peak-hold decay.
 *
 * Zero Android dependencies so every stage is directly unit-testable with JUnit 4.
 */
class VisualizerSignalProcessor(
    val fftSize: Int = 1024,
    maxBands: Int = 64,
    val waveformSize: Int = 64
) {
    init {
        require(fftSize >= 64 && (fftSize and (fftSize - 1)) == 0) {
            "fftSize must be a power of 2 >= 64"
        }
    }

    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }

    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val binMagnitudes = FloatArray(fftSize / 2)

    private val smoothMags = FloatArray(maxBands)
    private val peakMags = FloatArray(maxBands)
    private val smoothWave = FloatArray(waveformSize)

    // Precomputed bit-reversal lookup table
    private val bitReverse = IntArray(fftSize).also { table ->
        val bits = Integer.numberOfTrailingZeros(fftSize)
        for (i in 0 until fftSize) {
            var x = i
            var rev = 0
            for (b in 0 until bits) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            table[i] = rev
        }
    }

    // Precomputed twiddle factors for each FFT stage
    private val cosTable = FloatArray(fftSize / 2) { k -> cos(-2.0 * PI * k / fftSize).toFloat() }
    private val sinTable = FloatArray(fftSize / 2) { k -> sin(-2.0 * PI * k / fftSize).toFloat() }

    data class ProcessedSpectrum(
        val magnitudes: FloatArray,
        val peaks: FloatArray,
        val waveform: FloatArray,
        val rms: Float,
        val hasEnergy: Boolean
    )

    /**
     * Analyzes [monoSamples] (must contain at least [fftSize] normalized samples in [-1, 1]).
     */
    fun process(
        monoSamples: FloatArray,
        sampleRateHz: Int,
        bandCount: Int,
        sensitivity: Float = 1.0f,
        outMagnitudes: FloatArray? = null,
        outPeaks: FloatArray? = null,
        outWaveform: FloatArray? = null
    ): ProcessedSpectrum {
        val bands = bandCount.coerceIn(8, smoothMags.size)
        val safeSr = sampleRateHz.coerceIn(8_000, 192_000).toFloat()
        val gain = sensitivity.coerceIn(0.25f, 3.0f)

        // 1. Apply Hann window & compute RMS energy
        var sumSq = 0.0
        for (i in 0 until fftSize) {
            val s = if (i < monoSamples.size) monoSamples[i].coerceIn(-1f, 1f) else 0f
            sumSq += (s * s).toDouble()
            real[i] = s * hannWindow[i]
            imag[i] = 0f
        }
        val rms = sqrt(sumSq / fftSize).toFloat().coerceIn(0f, 1f)

        // 2. In-place radix-2 Cooley-Tukey FFT
        fftInPlace()

        // 3. Linear half-spectrum magnitude normalized for Hann window coherent gain (~0.5)
        val normScale = 2.0f / (fftSize * 0.5f)
        val halfSize = fftSize / 2
        for (i in 0 until halfSize) {
            val r = real[i]
            val im = imag[i]
            binMagnitudes[i] = sqrt(r * r + im * im) * normScale
        }

        // 4. Logarithmic frequency-band mapping (35 Hz -> min(15.5 kHz, Nyquist * 0.92))
        val minFreq = 35f
        val maxFreq = minOf(15_500f, safeSr * 0.46f).coerceAtLeast(minFreq * 4f)
        val logRatio = ln((maxFreq / minFreq).toDouble())
        val binHz = safeSr / fftSize.toFloat()

        val resultMags = outMagnitudes?.takeIf { it.size == bands } ?: FloatArray(bands)
        val resultPeaks = outPeaks?.takeIf { it.size == bands } ?: FloatArray(bands)

        var anyEnergy = rms > 0.0008f
        for (b in 0 until bands) {
            val fLow = (minFreq * (maxFreq / minFreq).toDouble().pow(b.toDouble() / bands)).toFloat()
            val fHigh = (minFreq * (maxFreq / minFreq).toDouble().pow((b + 1).toDouble() / bands)).toFloat()

            var startBin = (fLow / binHz).toInt().coerceIn(1, halfSize - 1)
            var endBin = (fHigh / binHz).toInt().coerceIn(startBin + 1, halfSize)
            if (startBin >= endBin) endBin = (startBin + 1).coerceAtMost(halfSize)

            // Peak-weighted band energy avoids high-frequency roll-off attenuation
            var maxMag = 0f
            var avgMag = 0f
            val count = endBin - startBin
            for (k in startBin until endBin) {
                val m = binMagnitudes[k]
                if (m > maxMag) maxMag = m
                avgMag += m
            }
            avgMag /= max(1, count)
            val blended = (maxMag * 0.65f + avgMag * 0.35f) * gain

            // Perceptual dB mapping with noise floor at -60 dB
            val db = 20f * log10(blended.coerceAtLeast(1e-5f))
            val tiltBoost = 1f + (b.toFloat() / bands.toFloat()) * 0.38f // gentle high-end lift
            val normalized = (((db + 60f) / 60f) * tiltBoost).coerceIn(0f, 1f)
            val gated = if (normalized < 0.03f) 0f else normalized

            // Asymmetric attack / release smoothing
            val prev = smoothMags[b]
            val coeff = if (gated > prev) 0.56f else 0.24f
            val next = prev + (gated - prev) * coeff
            smoothMags[b] = if (next < 0.005f) 0f else next

            // Peak-hold tracking with steady gravity decay
            val currentPeak = peakMags[b]
            val nextPeak = if (smoothMags[b] >= currentPeak) {
                smoothMags[b]
            } else {
                (currentPeak - 0.018f).coerceAtLeast(smoothMags[b])
            }
            peakMags[b] = nextPeak

            resultMags[b] = smoothMags[b]
            resultPeaks[b] = nextPeak
            if (smoothMags[b] > 0.01f) anyEnergy = true
        }

        // 5. Downsampled time-domain waveform
        val resultWave = outWaveform?.takeIf { it.size == waveformSize } ?: FloatArray(waveformSize)
        val waveStep = max(1, monoSamples.size / waveformSize)
        for (i in 0 until waveformSize) {
            val idx = (i * waveStep).coerceAtMost(monoSamples.lastIndex.coerceAtLeast(0))
            val target = if (monoSamples.isNotEmpty()) (monoSamples[idx] * gain).coerceIn(-1f, 1f) else 0f
            val smoothed = smoothWave[i] + (target - smoothWave[i]) * 0.52f
            smoothWave[i] = if (kotlin.math.abs(smoothed) < 0.002f) 0f else smoothed
            resultWave[i] = smoothWave[i]
        }

        // Avoid unused warning on logRatio by keeping spectral math transparent
        if (logRatio < 0.0) {
            // Unreachable safeguard for extreme sample rates
            resultMags.fill(0f)
        }

        return ProcessedSpectrum(
            magnitudes = resultMags,
            peaks = resultPeaks,
            waveform = resultWave,
            rms = rms,
            hasEnergy = anyEnergy
        )
    }

    /**
     * Smoothly decays all smoothed bands, peaks, and waveform toward silence.
     * Returns true if any residual energy remains above threshold.
     */
    fun decay(
        bandCount: Int,
        outMagnitudes: FloatArray,
        outPeaks: FloatArray,
        outWaveform: FloatArray,
        factor: Float = 0.78f
    ): Boolean {
        val bands = bandCount.coerceIn(8, smoothMags.size)
        var anyLeft = false
        for (b in 0 until bands) {
            smoothMags[b] *= factor
            if (smoothMags[b] < 0.004f) smoothMags[b] = 0f else anyLeft = true
            peakMags[b] = (peakMags[b] - 0.032f).coerceAtLeast(smoothMags[b])
            if (peakMags[b] < 0.004f) peakMags[b] = 0f else anyLeft = true
            if (b < outMagnitudes.size) outMagnitudes[b] = smoothMags[b]
            if (b < outPeaks.size) outPeaks[b] = peakMags[b]
        }
        for (i in 0 until waveformSize) {
            smoothWave[i] *= factor * 0.9f
            if (kotlin.math.abs(smoothWave[i]) < 0.003f) smoothWave[i] = 0f else anyLeft = true
            if (i < outWaveform.size) outWaveform[i] = smoothWave[i]
        }
        return anyLeft
    }

    fun reset() {
        smoothMags.fill(0f)
        peakMags.fill(0f)
        smoothWave.fill(0f)
    }

    /**
     * Returns the FFT bin frequency resolution in Hz for [sampleRateHz].
     */
    fun binResolutionHz(sampleRateHz: Int): Float = sampleRateHz.toFloat() / fftSize.toFloat()

    /**
     * Returns the FFT bin index with highest energy after the most recent [process] call.
     * Useful for DSP verification tests.
     */
    fun dominantBinIndex(): Int {
        var bestIdx = 0
        var bestMag = -1f
        for (i in 1 until binMagnitudes.size) {
            if (binMagnitudes[i] > bestMag) {
                bestMag = binMagnitudes[i]
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun fftInPlace() {
        // Bit-reversal permutation
        for (i in 0 until fftSize) {
            val j = bitReverse[i]
            if (j > i) {
                val tr = real[i]
                val ti = imag[i]
                real[i] = real[j]
                imag[i] = imag[j]
                real[j] = tr
                imag[j] = ti
            }
        }

        // Iterative Cooley-Tukey butterflies
        var size = 2
        while (size <= fftSize) {
            val half = size ushr 1
            val tableStep = fftSize / size
            var start = 0
            while (start < fftSize) {
                var k = 0
                for (j in 0 until half) {
                    val idx1 = start + j
                    val idx2 = idx1 + half
                    val cosVal = cosTable[k]
                    val sinVal = sinTable[k]
                    val tReal = real[idx2] * cosVal - imag[idx2] * sinVal
                    val tImag = real[idx2] * sinVal + imag[idx2] * cosVal
                    real[idx2] = real[idx1] - tReal
                    imag[idx2] = imag[idx1] - tImag
                    real[idx1] += tReal
                    imag[idx1] += tImag
                    k += tableStep
                }
                start += size
            }
            size = size shl 1
        }
    }
}
