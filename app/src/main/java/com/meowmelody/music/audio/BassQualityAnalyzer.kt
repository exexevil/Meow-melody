package com.meowmelody.music.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Lightweight deterministic on-device classifier.
 *
 * Analysis is performed by the idle worker on decoded PCM. Every channel is filtered
 * independently, then its energy is averaged, so phase-inverted stereo bass cannot cancel
 * during a mono downmix. Playback code only consumes the saved profile.
 */
internal class BassQualityAnalyzer(sampleRate: Int) {
    val sampleRate: Int = sampleRate.coerceAtLeast(8_000)

    private val channels = Array(MAX_CHANNELS) { ChannelFilters(this.sampleRate) }
    private val singleSampleFrame = FloatArray(1)

    private var sampleCount = 0L
    private var clippedSamples = 0L

    private var subEnergy = 0.0
    private var bassEnergy = 0.0
    private var lowMidEnergy = 0.0
    private var fullBandEnergy = 0.0
    private var bassPeak = 0.0

    private var blockSampleCount = 0
    private var blockBassEnergy = 0.0
    private val blockRms = ArrayList<Double>(96)

    fun addSample(rawSample: Float) {
        singleSampleFrame[0] = rawSample
        addFrame(singleSampleFrame, 1)
    }

    /**
     * Adds one interleaved PCM frame without allocating per sample.
     * Up to eight channels are analysed independently and power-averaged.
     */
    fun addFrame(frameSamples: FloatArray, channelCount: Int) {
        val count = channelCount.coerceIn(1, minOf(MAX_CHANNELS, frameSamples.size))
        val channelWeight = 1.0 / count
        var frameSubEnergy = 0.0
        var frameBassEnergy = 0.0
        var frameLowMidEnergy = 0.0
        var frameFullEnergy = 0.0
        var frameBassPeak = 0.0
        var frameBassSquared = 0.0
        var frameClipped = false

        for (channelIndex in 0 until count) {
            val raw = frameSamples[channelIndex]
            val input = if (raw.isFinite()) raw else 0f
            if (abs(input) >= CLIPPING_THRESHOLD) frameClipped = true

            val safeInput = input.coerceIn(-1.5f, 1.5f)
            val filtered = channels[channelIndex]
            val below25 = filtered.low25.process(safeInput)
            val below60 = filtered.low60.process(safeInput)
            val below120 = filtered.low120.process(safeInput)
            val below250 = filtered.low250.process(safeInput)

            val sub = below60 - below25
            val bass = below120 - below60
            val lowMid = below250 - below120
            val bassBand = sub + bass + lowMid

            frameSubEnergy += sub.toDouble() * sub * channelWeight
            frameBassEnergy += bass.toDouble() * bass * channelWeight
            frameLowMidEnergy += lowMid.toDouble() * lowMid * channelWeight
            frameFullEnergy += safeInput.toDouble() * safeInput * channelWeight
            frameBassSquared += bassBand.toDouble() * bassBand * channelWeight
            frameBassPeak = maxOf(frameBassPeak, abs(bassBand.toDouble()))
        }

        if (frameClipped) clippedSamples++
        subEnergy += frameSubEnergy
        bassEnergy += frameBassEnergy
        lowMidEnergy += frameLowMidEnergy
        fullBandEnergy += frameFullEnergy
        bassPeak = maxOf(bassPeak, frameBassPeak)

        blockBassEnergy += frameBassSquared
        blockSampleCount++
        sampleCount++

        if (blockSampleCount >= BLOCK_SIZE) {
            blockRms.add(sqrt(blockBassEnergy / blockSampleCount))
            blockSampleCount = 0
            blockBassEnergy = 0.0
        }
    }

    /**
     * Clears filter memory between disjoint sampled regions, while retaining accumulated
     * energy statistics. This prevents one region's final samples leaking into the next.
     */
    fun beginNextSegment() {
        if (blockSampleCount > 0) {
            blockRms.add(sqrt(blockBassEnergy / blockSampleCount))
            blockSampleCount = 0
            blockBassEnergy = 0.0
        }
        channels.forEach(ChannelFilters::reset)
    }

    fun finish(
        trackId: Long,
        trackModifiedSec: Long,
        trackSizeBytes: Long = 0L,
        analysedAtMs: Long = System.currentTimeMillis()
    ): BassAnalysisProfile? {
        if (sampleCount < sampleRate / 2L) return null

        if (blockSampleCount > 0) {
            blockRms.add(sqrt(blockBassEnergy / blockSampleCount))
        }

        val sub = subEnergy / sampleCount
        val bass = bassEnergy / sampleCount
        val lowMid = lowMidEnergy / sampleCount
        val bassTotal = sub + bass + lowMid
        // Use broadband source power, including treble, so bright tracks are not
        // mistakenly classified as bass-rich simply because high frequencies were omitted.
        val total = fullBandEnergy / sampleCount
        val bassRatio = if (total > ENERGY_EPSILON) (bassTotal / total).toFloat() else 0f
        val subRatio = if (bassTotal > ENERGY_EPSILON) (sub / bassTotal).toFloat() else 0f
        val bassRms = sqrt(bassTotal.coerceAtLeast(0.0))
        val crest = if (bassRms > ENERGY_EPSILON) (bassPeak / bassRms).toFloat() else 0f
        val clippingRatio = (clippedSamples.toDouble() / sampleCount).toFloat().coerceIn(0f, 1f)
        val variation = coefficientOfVariation(blockRms)

        val presenceScore = ((bassRatio - 0.015f) / 0.15f).coerceIn(0f, 1f)
        val subBalanceScore = (1f - abs(subRatio - 0.24f) / 0.48f).coerceIn(0f, 1f)
        val crestScore = ((crest - 1.15f) / 4.5f).coerceIn(0f, 1f)
        val dynamicsScore = (1.0 - (variation / 2.2)).toFloat().coerceIn(0f, 1f)
        val cleanScore = (1f - clippingRatio * 65f).coerceIn(0f, 1f)

        val qualityScore = (
            100f * (
                presenceScore * 0.42f +
                    subBalanceScore * 0.18f +
                    crestScore * 0.18f +
                    dynamicsScore * 0.12f +
                    cleanScore * 0.10f
                )
            ).toInt().coerceIn(0, 100)

        var strength = when {
            bassRatio < 0.04f -> 0.08f
            clippingRatio >= 0.01f -> 0.08f
            qualityScore >= 78 -> 0.68f
            qualityScore >= 65 -> 0.56f
            qualityScore >= 52 -> 0.43f
            qualityScore >= 40 -> 0.29f
            else -> 0.16f
        }

        // A track that is already very bass-heavy receives less additional enhancement.
        val alreadyBassHeavy = ((bassRatio - 0.18f) / 0.20f).coerceIn(0f, 1f)
        strength = (strength - alreadyBassHeavy * 0.20f).coerceIn(0.08f, 0.68f)

        // Clipped source material is never given a strong virtual-bass recommendation.
        if (clippingRatio > 0.002f) strength = minOf(strength, 0.22f)

        return BassAnalysisProfile(
            trackId = trackId,
            trackModifiedSec = trackModifiedSec,
            trackSizeBytes = trackSizeBytes,
            algorithmVersion = BassAnalysisProfile.CURRENT_ALGORITHM_VERSION,
            qualityScore = qualityScore,
            bassEnergyRatio = bassRatio,
            subBassRatio = subRatio,
            bassCrestFactor = crest,
            clippingRatio = clippingRatio,
            recommendedStrength = strength,
            sampledDurationMs = sampleCount * 1_000L / sampleRate,
            analysedAtMs = analysedAtMs,
            analysisAvailable = true
        )
    }

    private fun coefficientOfVariation(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        if (mean <= ENERGY_EPSILON) return 0.0
        val variance = values.sumOf { value ->
            val delta = value - mean
            delta * delta
        } / values.size
        return sqrt(variance) / mean
    }

    private class ChannelFilters(sampleRate: Int) {
        val low25 = OnePoleLowPass(sampleRate, 25.0)
        val low60 = OnePoleLowPass(sampleRate, 60.0)
        val low120 = OnePoleLowPass(sampleRate, 120.0)
        val low250 = OnePoleLowPass(sampleRate, 250.0)

        fun reset() {
            low25.reset()
            low60.reset()
            low120.reset()
            low250.reset()
        }
    }

    private class OnePoleLowPass(sampleRate: Int, cutoffHz: Double) {
        private val alpha = (1.0 - exp(-2.0 * Math.PI * cutoffHz / sampleRate)).toFloat()
        private var state = 0f

        fun process(input: Float): Float {
            state += alpha * (input - state)
            return state
        }

        fun reset() {
            state = 0f
        }
    }

    private companion object {
        const val MAX_CHANNELS = 8
        const val BLOCK_SIZE = 2_048
        const val CLIPPING_THRESHOLD = 0.995f
        const val ENERGY_EPSILON = 1e-12
    }
}
