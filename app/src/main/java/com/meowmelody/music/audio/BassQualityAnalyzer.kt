package com.meowmelody.music.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Lightweight deterministic on-device classifier. It examines decoded PCM only while the
 * device is idle and stores a compact recommendation; it never runs in the playback callback.
 */
internal class BassQualityAnalyzer(sampleRate: Int) {
    val sampleRate: Int = sampleRate.coerceAtLeast(8_000)

    private val low25 = OnePoleLowPass(this.sampleRate, 25.0)
    private val low60 = OnePoleLowPass(this.sampleRate, 60.0)
    private val low120 = OnePoleLowPass(this.sampleRate, 120.0)
    private val low250 = OnePoleLowPass(this.sampleRate, 250.0)
    private val low2200 = OnePoleLowPass(this.sampleRate, 2_200.0)

    private var sampleCount = 0L
    private var clippedSamples = 0L

    private var subEnergy = 0.0
    private var bassEnergy = 0.0
    private var lowMidEnergy = 0.0
    private var midEnergy = 0.0
    private var bassPeak = 0.0

    private var blockSampleCount = 0
    private var blockBassEnergy = 0.0
    private val blockRms = ArrayList<Double>(96)

    fun addSample(rawSample: Float) {
        val input = if (rawSample.isFinite()) rawSample else 0f
        if (abs(input) >= 0.995f) clippedSamples++

        val safeInput = input.coerceIn(-1.5f, 1.5f)
        val below25 = low25.process(safeInput)
        val below60 = low60.process(safeInput)
        val below120 = low120.process(safeInput)
        val below250 = low250.process(safeInput)
        val below2200 = low2200.process(safeInput)

        val sub = below60 - below25
        val bass = below120 - below60
        val lowMid = below250 - below120
        val mid = below2200 - below250
        val bassBand = sub + bass + lowMid

        subEnergy += sub.toDouble() * sub
        bassEnergy += bass.toDouble() * bass
        lowMidEnergy += lowMid.toDouble() * lowMid
        midEnergy += mid.toDouble() * mid
        bassPeak = maxOf(bassPeak, abs(bassBand.toDouble()))

        blockBassEnergy += bassBand.toDouble() * bassBand
        blockSampleCount++
        sampleCount++

        if (blockSampleCount >= BLOCK_SIZE) {
            blockRms.add(sqrt(blockBassEnergy / blockSampleCount))
            blockSampleCount = 0
            blockBassEnergy = 0.0
        }
    }

    fun finish(
        trackId: Long,
        trackModifiedSec: Long,
        analysedAtMs: Long = System.currentTimeMillis()
    ): BassAnalysisProfile? {
        if (sampleCount < sampleRate / 2L) return null

        if (blockSampleCount > 0) {
            blockRms.add(sqrt(blockBassEnergy / blockSampleCount))
        }

        val sub = subEnergy / sampleCount
        val bass = bassEnergy / sampleCount
        val lowMid = lowMidEnergy / sampleCount
        val mid = midEnergy / sampleCount
        val bassTotal = sub + bass + lowMid
        val total = bassTotal + mid
        val bassRatio = if (total > 1e-12) (bassTotal / total).toFloat() else 0f
        val subRatio = if (bassTotal > 1e-12) (sub / bassTotal).toFloat() else 0f
        val bassRms = sqrt(bassTotal.coerceAtLeast(0.0))
        val crest = if (bassRms > 1e-9) (bassPeak / bassRms).toFloat() else 0f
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
            bassRatio < 0.018f -> 0.08f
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
        if (mean <= 1e-9) return 0.0
        val variance = values.sumOf { value ->
            val delta = value - mean
            delta * delta
        } / values.size
        return sqrt(variance) / mean
    }

    private class OnePoleLowPass(sampleRate: Int, cutoffHz: Double) {
        private val alpha = (1.0 - exp(-2.0 * Math.PI * cutoffHz / sampleRate)).toFloat()
        private var state = 0f

        fun process(input: Float): Float {
            state += alpha * (input - state)
            return state
        }
    }

    private companion object {
        const val BLOCK_SIZE = 2_048
    }
}
