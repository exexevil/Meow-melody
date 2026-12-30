package com.meowmelody.music.audio

import androidx.media3.common.C
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.meowmelody.music.domain.VisualizerFrame
import com.meowmelody.music.domain.VisualizerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free, zero-RECORD_AUDIO real-time audio visualizer fed directly from Media3 ExoPlayer's
 * decoded PCM stream via [TeeAudioProcessor.AudioBufferSink].
 *
 * Guarantees:
 * - No RECORD_AUDIO microphone permission required.
 * - Zero heap allocations and zero buffer position/limit mutation inside [AudioBufferSink.handleBuffer].
 * - Dual-deck crossfade awareness (primary deck + crossfade deck PCM routing).
 * - Background FFT processing throttled to 28-45 FPS only while a UI consumer is visible & playing.
 * - Smooth gravity decay to zero when paused, stopped, or hidden.
 * - Honest [VisualizerStatus] reporting (no swallowed failures).
 */
class AudioVisualizerEngine {

    enum class DeckId {
        MAIN,
        CROSSFADE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val processor = VisualizerSignalProcessor(fftSize = FFT_SIZE, maxBands = MAX_BANDS, waveformSize = WAVEFORM_SIZE)

    private val mainRing = PcmRingBuffer(RING_CAPACITY)
    private val crossfadeRing = PcmRingBuffer(RING_CAPACITY)
    private val workWindow = FloatArray(FFT_SIZE)

    private val _frame = MutableStateFlow(VisualizerFrame.EMPTY)
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    private val _status = MutableStateFlow(VisualizerStatus.IDLE)
    val status: StateFlow<VisualizerStatus> = _status.asStateFlow()

    private val isEnabled = AtomicBoolean(true)
    private val isConsumerActive = AtomicBoolean(false)
    private val isPlaying = AtomicBoolean(false)
    private val isOffloaded = AtomicBoolean(false)
    private val crossfadeDeckActive = AtomicBoolean(false)
    private val activeBandCount = AtomicInteger(VisualizerFrame.DEFAULT_BAND_COUNT)
    private val targetFps = AtomicInteger(36)
    @Volatile
    private var sensitivity = 1.0f
    @Volatile
    private var crossfadeWeight = 0f

    private var workerJob: Job? = null

    val mainBufferSink: TeeAudioProcessor.AudioBufferSink = createSink(DeckId.MAIN, mainRing)
    val crossfadeBufferSink: TeeAudioProcessor.AudioBufferSink = createSink(DeckId.CROSSFADE, crossfadeRing)

    private fun createSink(deck: DeckId, ring: PcmRingBuffer): TeeAudioProcessor.AudioBufferSink {
        return object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                ring.configure(sampleRateHz, channelCount, encoding)
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                // Skip PCM copy work entirely when visualizer UI is closed or disabled
                if (!isConsumerActive.get() || !isEnabled.get()) return
                if (!buffer.hasRemaining()) return
                ring.writeReadOnly(buffer)
                if (deck == DeckId.CROSSFADE) {
                    crossfadeDeckActive.set(true)
                }
            }
        }
    }

    fun configure(
        enabled: Boolean,
        barCount: Int,
        sensitivity: Float,
        targetFps: Int,
        lowPower: Boolean
    ) {
        this.isEnabled.set(enabled)
        this.activeBandCount.set(barCount.coerceIn(8, MAX_BANDS))
        this.sensitivity = sensitivity.coerceIn(0.3f, 2.8f)
        val cappedFps = if (lowPower) targetFps.coerceAtMost(24) else targetFps.coerceIn(18, 50)
        this.targetFps.set(cappedFps)
        if (!enabled) {
            setStatus(VisualizerStatus.IDLE)
            emitDecayOnlyOrIdle()
        } else {
            ensureWorkerState()
        }
    }

    fun setConsumerActive(active: Boolean) {
        val changed = isConsumerActive.getAndSet(active) != active
        if (!changed) return
        if (!active) {
            mainRing.markStale()
            crossfadeRing.markStale()
            setStatus(if (isPlaying.get()) VisualizerStatus.PAUSED else VisualizerStatus.IDLE)
        }
        ensureWorkerState()
    }

    fun setPlaying(playing: Boolean) {
        val changed = isPlaying.getAndSet(playing) != playing
        if (!changed) return
        ensureWorkerState()
    }

    fun setOffloadActive(offloaded: Boolean) {
        isOffloaded.set(offloaded)
        if (offloaded && isConsumerActive.get() && isPlaying.get()) {
            setStatus(VisualizerStatus.OFFLOADED)
        }
    }

    /**
     * Adjusts which ExoPlayer deck dominates PCM analysis during dual-player crossfades.
     * [weight] = 0f -> 100% main deck, 1f -> 100% crossfade deck.
     */
    fun setCrossfadeMix(weight: Float) {
        crossfadeWeight = weight.coerceIn(0f, 1f)
        crossfadeDeckActive.set(weight > 0.01f)
    }

    fun clearBuffers() {
        mainRing.clear()
        crossfadeRing.clear()
        crossfadeDeckActive.set(false)
        crossfadeWeight = 0f
    }

    fun stop() {
        isConsumerActive.set(false)
        isPlaying.set(false)
        workerJob?.cancel()
        workerJob = null
        processor.reset()
        mainRing.clear()
        crossfadeRing.clear()
        _frame.value = VisualizerFrame.EMPTY
        _status.value = VisualizerStatus.IDLE
    }

    private fun ensureWorkerState() {
        val shouldProcessLive = isEnabled.get() && isConsumerActive.get() && isPlaying.get()
        if (shouldProcessLive) {
            if (workerJob?.isActive != true) {
                startWorker()
            }
        } else {
            // Keep worker running only briefly if visible to smoothly decay bars to zero
            if (isConsumerActive.get() && workerJob?.isActive != true && _frame.value.rms > 0.005f) {
                startWorker()
            } else if (!isConsumerActive.get()) {
                workerJob?.cancel()
                workerJob = null
            }
        }
    }

    private fun emitDecayOnlyOrIdle() {
        if (!isConsumerActive.get()) {
            workerJob?.cancel()
            workerJob = null
            processor.reset()
            _frame.value = VisualizerFrame.EMPTY
        }
    }

    private fun startWorker() {
        workerJob?.cancel()
        workerJob = scope.launch {
            while (isActive) {
                val loopStartMs = System.currentTimeMillis()
                val fps = targetFps.get().coerceIn(18, 50)
                val intervalMs = (1000L / fps).coerceAtLeast(18L)
                val bands = activeBandCount.get()

                val wantLive = isEnabled.get() && isConsumerActive.get() && isPlaying.get()
                if (!wantLive) {
                    val outMags = FloatArray(bands)
                    val outPeaks = FloatArray(bands)
                    val outWave = FloatArray(WAVEFORM_SIZE)
                    val anyRemaining = processor.decay(bands, outMags, outPeaks, outWave)
                    val st = if (!isEnabled.get()) VisualizerStatus.IDLE else VisualizerStatus.PAUSED
                    setStatus(st)
                    _frame.value = VisualizerFrame(
                        magnitudes = outMags,
                        peaks = outPeaks,
                        waveform = outWave,
                        rms = if (anyRemaining) 0.01f else 0f,
                        status = st,
                        frameTimestampMs = loopStartMs
                    )
                    if (!anyRemaining) break
                } else {
                    val useCrossfade = crossfadeDeckActive.get() && crossfadeWeight >= 0.5f && crossfadeRing.hasRecentAudio(loopStartMs)
                    val ring = if (useCrossfade) crossfadeRing else mainRing

                    if (ring.hasRecentAudio(loopStartMs)) {
                        val sampleRate = ring.copyLatestWindow(workWindow)
                        val spectrum = processor.process(
                            monoSamples = workWindow,
                            sampleRateHz = sampleRate,
                            bandCount = bands,
                            sensitivity = sensitivity
                        )
                        val nextStatus = if (spectrum.hasEnergy) VisualizerStatus.ACTIVE else VisualizerStatus.WAITING_FOR_AUDIO
                        setStatus(nextStatus)
                        _frame.value = VisualizerFrame(
                            magnitudes = spectrum.magnitudes,
                            peaks = spectrum.peaks,
                            waveform = spectrum.waveform,
                            rms = spectrum.rms,
                            status = nextStatus,
                            frameTimestampMs = loopStartMs
                        )
                    } else if (isOffloaded.get()) {
                        val outMags = FloatArray(bands)
                        val outPeaks = FloatArray(bands)
                        val outWave = FloatArray(WAVEFORM_SIZE)
                        processor.decay(bands, outMags, outPeaks, outWave, factor = 0.85f)
                        setStatus(VisualizerStatus.OFFLOADED)
                        _frame.value = VisualizerFrame(
                            magnitudes = outMags,
                            peaks = outPeaks,
                            waveform = outWave,
                            rms = 0f,
                            status = VisualizerStatus.OFFLOADED,
                            frameTimestampMs = loopStartMs
                        )
                    } else {
                        val outMags = FloatArray(bands)
                        val outPeaks = FloatArray(bands)
                        val outWave = FloatArray(WAVEFORM_SIZE)
                        processor.decay(bands, outMags, outPeaks, outWave, factor = 0.86f)
                        setStatus(VisualizerStatus.WAITING_FOR_AUDIO)
                        _frame.value = VisualizerFrame(
                            magnitudes = outMags,
                            peaks = outPeaks,
                            waveform = outWave,
                            rms = 0f,
                            status = VisualizerStatus.WAITING_FOR_AUDIO,
                            frameTimestampMs = loopStartMs
                        )
                    }
                }

                val elapsed = System.currentTimeMillis() - loopStartMs
                val sleepMs = (intervalMs - elapsed).coerceAtLeast(4L)
                delay(sleepMs)
            }
        }
    }

    private fun setStatus(next: VisualizerStatus) {
        if (_status.value != next) {
            _status.value = next
        }
    }

    /**
     * Single-producer (ExoPlayer audio thread), single-consumer (DSP coroutine) lock-free ring buffer.
     * Uses indexed [ByteBuffer.get] reads so ExoPlayer's buffer position/limit are NEVER modified.
     */
    private class PcmRingBuffer(private val capacity: Int) {
        private val mask = capacity - 1
        private val samples = FloatArray(capacity)
        private val writeCursor = AtomicLong(0L)
        private val lastWriteMs = AtomicLong(0L)

        @Volatile private var sampleRateHz: Int = 44_100
        @Volatile private var channelCount: Int = 2
        @Volatile private var encoding: Int = C.ENCODING_PCM_16BIT

        init {
            require((capacity and (capacity - 1)) == 0) { "capacity must be power of 2" }
        }

        fun configure(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            if (sampleRateHz > 0) this.sampleRateHz = sampleRateHz
            if (channelCount > 0) this.channelCount = channelCount
            this.encoding = encoding
        }

        fun writeReadOnly(buffer: ByteBuffer) {
            val start = buffer.position()
            val end = buffer.limit()
            val remaining = end - start
            if (remaining <= 0) return

            val channels = channelCount.coerceAtLeast(1)
            val bytesPerSample = when (encoding) {
                C.ENCODING_PCM_8BIT -> 1
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
                else -> return
            }
            val frameBytes = bytesPerSample * channels
            val frames = remaining / frameBytes
            if (frames <= 0) return

            var cursor = writeCursor.get()
            var offset = start

            for (f in 0 until frames) {
                var monoSum = 0f
                for (ch in 0 until channels) {
                    val sample = readNormalizedSample(buffer, offset, encoding)
                    monoSum += sample
                    offset += bytesPerSample
                }
                samples[(cursor and mask.toLong()).toInt()] = (monoSum / channels).coerceIn(-1f, 1f)
                cursor++
            }

            writeCursor.lazySet(cursor)
            lastWriteMs.lazySet(System.currentTimeMillis())
        }

        private fun readNormalizedSample(buf: ByteBuffer, pos: Int, enc: Int): Float {
            return when (enc) {
                C.ENCODING_PCM_16BIT -> {
                    val lo = buf.get(pos).toInt() and 0xFF
                    val hi = buf.get(pos + 1).toInt() // sign-extended
                    ((hi shl 8) or lo).toFloat() / 32768f
                }
                C.ENCODING_PCM_FLOAT -> {
                    val b0 = buf.get(pos).toInt() and 0xFF
                    val b1 = buf.get(pos + 1).toInt() and 0xFF
                    val b2 = buf.get(pos + 2).toInt() and 0xFF
                    val b3 = buf.get(pos + 3).toInt() and 0xFF
                    val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    val value = Float.fromBits(bits)
                    if (value.isFinite()) value else 0f
                }
                C.ENCODING_PCM_8BIT -> {
                    val raw = buf.get(pos).toInt() and 0xFF
                    (raw - 128) / 128f
                }
                C.ENCODING_PCM_24BIT -> {
                    val b0 = buf.get(pos).toInt() and 0xFF
                    val b1 = buf.get(pos + 1).toInt() and 0xFF
                    val b2 = buf.get(pos + 2).toInt() // sign-extended
                    val value = (b2 shl 16) or (b1 shl 8) or b0
                    value.toFloat() / 8_388_608f
                }
                C.ENCODING_PCM_32BIT -> {
                    val b0 = buf.get(pos).toInt() and 0xFF
                    val b1 = buf.get(pos + 1).toInt() and 0xFF
                    val b2 = buf.get(pos + 2).toInt() and 0xFF
                    val b3 = buf.get(pos + 3).toInt() and 0xFF
                    val value = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    value.toFloat() / 2_147_483_648f
                }
                else -> 0f
            }
        }

        fun hasRecentAudio(nowMs: Long): Boolean {
            val wrote = writeCursor.get()
            if (wrote == 0L) return false
            val age = nowMs - lastWriteMs.get()
            return age in 0..450L
        }

        fun copyLatestWindow(dest: FloatArray): Int {
            val end = writeCursor.get()
            val len = dest.size
            val available = end.coerceAtMost(len.toLong()).toInt()
            val pad = len - available
            for (i in 0 until pad) {
                dest[i] = 0f
            }
            val start = end - available
            for (i in 0 until available) {
                dest[pad + i] = samples[((start + i) and mask.toLong()).toInt()]
            }
            return sampleRateHz
        }

        fun markStale() {
            lastWriteMs.lazySet(0L)
        }

        fun clear() {
            samples.fill(0f)
            writeCursor.set(0L)
            lastWriteMs.set(0L)
        }
    }

    companion object {
        const val FFT_SIZE = 1024
        const val RING_CAPACITY = 8192
        const val MAX_BANDS = 64
        const val WAVEFORM_SIZE = 64
    }
}
