package com.meowmelody.music.audio

import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot

/**
 * Genuine audio session visualizer bound directly to ExoPlayer's audioSessionId.
 * Does NOT request RECORD_AUDIO microphone permission.
 */
class AudioVisualizerEngine {

    private var visualizer: Visualizer? = null
    private var attachedSessionId: Int = 0
    private var lastUpdateMs: Long = 0L
    private var minIntervalMs: Long = 22L // ~45 FPS default

    private val _magnitudes = MutableStateFlow(FloatArray(32) { 0f })
    val magnitudes: StateFlow<FloatArray> = _magnitudes.asStateFlow()

    private val _waveform = MutableStateFlow(FloatArray(64) { 0f })
    val waveform: StateFlow<FloatArray> = _waveform.asStateFlow()

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    fun start(sessionId: Int, barCount: Int = 28, targetFps: Int = 45, lowPower: Boolean = false) {
        if (sessionId <= 0) return
        val effectiveFps = if (lowPower) targetFps.coerceAtMost(20) else targetFps.coerceIn(15, 60)
        minIntervalMs = (1000L / effectiveFps).coerceAtLeast(16L)

        if (attachedSessionId == sessionId && visualizer != null) {
            runCatching { visualizer?.enabled = true }
            return
        }

        stop()
        attachedSessionId = sessionId
        val ok = runCatching {
            val captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(512)
            visualizer = Visualizer(sessionId).apply {
                this.captureSize = captureSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, data: ByteArray?, samplingRate: Int) {
                            if (data == null || !shouldEmit()) return
                            val samples = FloatArray(64)
                            val step = (data.size / samples.size).coerceAtLeast(1)
                            for (i in samples.indices) {
                                val raw = data[(i * step).coerceAtMost(data.lastIndex)].toInt() and 0xFF
                                samples[i] = ((raw - 128) / 128f).coerceIn(-1f, 1f)
                            }
                            _waveform.value = samples
                        }

                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                            if (fft == null || fft.size < 4) return
                            val count = barCount.coerceIn(8, 64)
                            val out = FloatArray(count)
                            val bins = (fft.size / 2)
                            val step = (bins / count).coerceAtLeast(1)
                            for (i in 0 until count) {
                                val idx = (i * step * 2).coerceAtMost(fft.size - 2)
                                val re = fft[idx].toDouble()
                                val im = fft[idx + 1].toDouble()
                                val mag = hypot(re, im) / 96.0
                                out[i] = mag.toFloat().coerceIn(0.04f, 1f)
                            }
                            _magnitudes.value = out
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    true
                )
                enabled = true
            }
        }.isSuccess
        _isAvailable.value = ok
    }

    private fun shouldEmit(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastUpdateMs < minIntervalMs) return false
        lastUpdateMs = now
        return true
    }

    fun pause() {
        runCatching { visualizer?.enabled = false }
    }

    fun stop() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        attachedSessionId = 0
        _magnitudes.value = FloatArray(32) { 0f }
    }
}
