package com.meowmelody.music.audio

import kotlinx.serialization.Serializable

/**
 * Compact, local-only analysis result for one library track.
 * No audio samples, filenames, metadata or network identifiers are persisted here.
 */
@Serializable
data class BassAnalysisProfile(
    val trackId: Long,
    val trackModifiedSec: Long,
    val trackSizeBytes: Long = 0L,
    val algorithmVersion: Int,
    val qualityScore: Int,
    val bassEnergyRatio: Float,
    val subBassRatio: Float,
    val bassCrestFactor: Float,
    val clippingRatio: Float,
    val recommendedStrength: Float,
    val sampledDurationMs: Long,
    val analysedAtMs: Long,
    val analysisAvailable: Boolean = true
) {
    /**
     * Failed/unsupported decodes are retried after a cooldown. A wall-clock rollback
     * also makes the marker eligible so a clock change cannot lock a track out forever.
     */
    fun isUnavailableRetryDue(nowMs: Long): Boolean {
        if (analysisAvailable) return false
        val ageMs = nowMs - analysedAtMs
        return ageMs < 0L || ageMs >= UNAVAILABLE_RETRY_INTERVAL_MS
    }

    companion object {
        const val CURRENT_ALGORITHM_VERSION = 3
        const val DEFAULT_RECOMMENDED_STRENGTH = 0.55f
        const val UNAVAILABLE_RETRY_INTERVAL_MS = 6L * 60L * 60L * 1_000L

        fun unavailable(
            trackId: Long,
            modifiedSec: Long,
            sizeBytes: Long = 0L,
            analysedAtMs: Long = System.currentTimeMillis()
        ) = BassAnalysisProfile(
            trackId = trackId,
            trackModifiedSec = modifiedSec,
            trackSizeBytes = sizeBytes,
            algorithmVersion = CURRENT_ALGORITHM_VERSION,
            qualityScore = 0,
            bassEnergyRatio = 0f,
            subBassRatio = 0f,
            bassCrestFactor = 0f,
            clippingRatio = 0f,
            recommendedStrength = DEFAULT_RECOMMENDED_STRENGTH,
            sampledDurationMs = 0L,
            analysedAtMs = analysedAtMs,
            analysisAvailable = false
        )
    }
}

/** Process-local signal from the media service to idle-time analysis workers. */
object BassAnalysisRuntimeGate {
    @Volatile
    var playbackActive: Boolean = false

    private val workerLock = java.util.concurrent.atomic.AtomicBoolean(false)

    fun tryAcquireWorker(): Boolean = workerLock.compareAndSet(false, true)

    fun releaseWorker() {
        workerLock.set(false)
    }
}
