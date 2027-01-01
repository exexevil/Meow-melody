package com.meowmelody.music.audio

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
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
 * Lightweight, normalized music-energy snapshot derived directly from the shared Media3 PCM FFT.
 * Drives the global music-reactive background without spinning up a second FFT engine.
 */
data class MusicVisualFeatures(
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    val rms: Float = 0f,
    val beatPulse: Float = 0f,
    val energyEnvelope: Float = 0f,
    val isPlaying: Boolean = false,
    val timestampMs: Long = 0L
) {
    companion object {
        val IDLE = MusicVisualFeatures()
    }
}

/**
 * Multi-consumer demand identifier. All consumers share one PCM reader and one FFT pass.
 */
enum class VisualizerConsumer(val mask: Int) {
    FOREGROUND_VISUALIZER(1 shl 0),
    GLOBAL_BACKGROUND(1 shl 1),
    APP_PARTICLES(1 shl 2)
}

/** Returns true when every active consumer is a passive, non-player-screen visual layer. */
internal fun isPassiveVisualizerConsumerMask(mask: Int): Boolean {
    val passiveVisualMask = VisualizerConsumer.GLOBAL_BACKGROUND.mask or
        VisualizerConsumer.APP_PARTICLES.mask
    return mask != 0 && (mask and passiveVisualMask) == mask
}

/**
 * Lock-free, zero-RECORD_AUDIO real-time audio visualizer & feature extractor fed directly from
 * Media3 ExoPlayer's decoded PCM stream via [TeeAudioProcessor.AudioBufferSink].
 *
 * Key upgrades:
 * - Multi-consumer bitmask ([VisualizerConsumer.FOREGROUND_VISUALIZER] + [VisualizerConsumer.GLOBAL_BACKGROUND]):
 *   one consumer leaving never kills the other; zero consumers stops DSP completely.
 * - Pre-allocated ping-pong double-buffered output arrays eliminating per-frame FloatArray heap
 *   allocations during live analysis, decay, offload, and waiting states.
 * - Derives [MusicVisualFeatures] (bass/mid/treble/RMS/beat/envelope) from the same FFT pass.
 * - Smooth crossfade energy awareness across main and crossfade decks.
 * - Honest [VisualizerStatus] reporting with zero playback interruption on error.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class AudioVisualizerEngine {

    enum class DeckId {
        MAIN,
        CROSSFADE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val processor = VisualizerSignalProcessor(
        fftSize = FFT_SIZE,
        maxBands = MAX_BANDS,
        waveformSize = WAVEFORM_SIZE
    )

    private val mainRing = PcmRingBuffer(RING_CAPACITY)
    private val crossfadeRing = PcmRingBuffer(RING_CAPACITY)
    private val workWindow = FloatArray(FFT_SIZE)
    private val crossfadeWorkWindow = FloatArray(FFT_SIZE)

    // 4-slot ring buffer gives Compose UI >120ms safety headroom while staying zero-allocation
    private val magSlots = Array(BUFFER_SLOTS) { FloatArray(MAX_BANDS) }
    private val peakSlots = Array(BUFFER_SLOTS) { FloatArray(MAX_BANDS) }
    private val waveSlots = Array(BUFFER_SLOTS) { FloatArray(WAVEFORM_SIZE) }
    private var slotIndex = 0
    private var lastBandCount = VisualizerFrame.DEFAULT_BAND_COUNT

    // Lightweight envelope trackers for global background reactivity
    private var energyEnvelope = 0f
    private var prevBass = 0f
    private var beatPulse = 0f

    private val _frame = MutableStateFlow(VisualizerFrame.EMPTY)
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    private val _features = MutableStateFlow(MusicVisualFeatures.IDLE)
    val features: StateFlow<MusicVisualFeatures> = _features.asStateFlow()

    private val _status = MutableStateFlow(VisualizerStatus.IDLE)
    val status: StateFlow<VisualizerStatus> = _status.asStateFlow()

    private val isEnabled = AtomicBoolean(true)
    private val consumerMask = AtomicInteger(0)
    private val isPlaying = AtomicBoolean(false)
    private val isOffloaded = AtomicBoolean(false)
    private val crossfadeDeckActive = AtomicBoolean(false)
    private val activeBandCount = AtomicInteger(VisualizerFrame.DEFAULT_BAND_COUNT)
    private val targetFps = AtomicInteger(36)
    private val maxTargetFps = AtomicInteger(45)
    @Volatile
    private var sensitivity = 1.0f
    @Volatile
    private var crossfadeWeight = 0f

    private var workerJob: Job? = null

    val mainBufferSink: TeeAudioProcessor.AudioBufferSink = createSink(DeckId.MAIN, mainRing)
    val crossfadeBufferSink: TeeAudioProcessor.AudioBufferSink = createSink(DeckId.CROSSFADE, crossfadeRing)

    private fun hasActiveConsumer(): Boolean = consumerMask.get() != 0

    private fun hasOnlyPassiveVisualConsumers(mask: Int): Boolean =
        isPassiveVisualizerConsumerMask(mask)

    private fun createSink(deck: DeckId, ring: PcmRingBuffer): TeeAudioProcessor.AudioBufferSink {
        return object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                ring.configure(sampleRateHz, channelCount, encoding)
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                val activeMask = consumerMask.get()
                if (activeMask == 0 || (!isEnabled.get() && !isPassiveVisualizerConsumerMask(activeMask))) return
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
        lowPower: Boolean,
        fullPerformanceMode: Boolean = false
    ) {
        this.isEnabled.set(enabled)
        this.activeBandCount.set(barCount.coerceIn(8, MAX_BANDS))
        this.sensitivity = sensitivity.coerceIn(0.3f, 2.8f)
        val frameLimit = if (fullPerformanceMode) 60 else 45
        maxTargetFps.set(frameLimit)
        val cappedFps = when {
            fullPerformanceMode -> targetFps.coerceIn(18, frameLimit)
            lowPower -> targetFps.coerceAtMost(24)
            else -> targetFps.coerceIn(18, frameLimit)
        }
        this.targetFps.set(cappedFps)
        if (!enabled && !hasActiveConsumer()) {
            setStatus(VisualizerStatus.IDLE)
            emitIdleIfNoConsumers()
        } else {
            ensureWorkerState()
        }
    }

    fun setConsumerActive(consumer: VisualizerConsumer, active: Boolean) {
        val before = consumerMask.get()
        val after = consumerMask.updateAndGet { cur ->
            if (active) cur or consumer.mask else cur and consumer.mask.inv()
        }
        if (before == after) return
        if (after == 0) {
            mainRing.markStale()
            crossfadeRing.markStale()
            setStatus(if (isPlaying.get()) VisualizerStatus.PAUSED else VisualizerStatus.IDLE)
        }
        ensureWorkerState()
    }

    /** Convenience overload targeting the foreground Now Playing visualizer consumer. */
    fun setConsumerActive(active: Boolean) {
        setConsumerActive(VisualizerConsumer.FOREGROUND_VISUALIZER, active)
    }

    fun setPlaying(playing: Boolean) {
        val changed = isPlaying.getAndSet(playing) != playing
        if (!changed) return
        ensureWorkerState()
    }

    fun setOffloadActive(offloaded: Boolean) {
        isOffloaded.set(offloaded)
        if (offloaded && hasActiveConsumer() && isPlaying.get()) {
            setStatus(VisualizerStatus.OFFLOADED)
        }
    }

    /**
     * Blends primary and crossfade ExoPlayer decks during dual-player crossfades.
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
        consumerMask.set(0)
        isPlaying.set(false)
        workerJob?.cancel()
        workerJob = null
        processor.reset()
        energyEnvelope = 0f
        prevBass = 0f
        beatPulse = 0f
        mainRing.clear()
        crossfadeRing.clear()
        _frame.value = VisualizerFrame.EMPTY
        _features.value = MusicVisualFeatures.IDLE
        _status.value = VisualizerStatus.IDLE
    }

    private fun ensureWorkerState() {
        val anyConsumer = hasActiveConsumer()
        val activeConsumers = consumerMask.get()
        val onlyPassiveVisuals = hasOnlyPassiveVisualConsumers(activeConsumers)
        val shouldProcessLive = anyConsumer && isPlaying.get() && (isEnabled.get() || onlyPassiveVisuals)
        if (shouldProcessLive) {
            if (workerJob?.isActive != true) {
                startWorker()
            }
        } else if (anyConsumer && workerJob?.isActive != true && (_frame.value.rms > 0.005f || energyEnvelope > 0.005f)) {
            startWorker()
        } else if (!anyConsumer) {
            workerJob?.cancel()
            workerJob = null
            energyEnvelope = 0f
            beatPulse = 0f
            _features.value = MusicVisualFeatures.IDLE
        }
    }

    private fun emitIdleIfNoConsumers() {
        if (!hasActiveConsumer()) {
            workerJob?.cancel()
            workerJob = null
            processor.reset()
            _frame.value = VisualizerFrame.EMPTY
            _features.value = MusicVisualFeatures.IDLE
        }
    }

    private fun nextSlot(): Int {
        slotIndex = (slotIndex + 1) % BUFFER_SLOTS
        return slotIndex
    }

    private fun publishFeatures(
        magnitudes: FloatArray,
        bandCount: Int,
        rms: Float,
        playing: Boolean,
        timestampMs: Long
    ) {
        val n = bandCount.coerceIn(1, magnitudes.size)
        val bassEnd = (n * 0.22f).toInt().coerceAtLeast(1)
        val midEnd = (n * 0.65f).toInt().coerceAtLeast(bassEnd + 1).coerceAtMost(n)

        var bassSum = 0f
        for (i in 0 until bassEnd) bassSum += magnitudes[i]
        val bass = (bassSum / bassEnd).coerceIn(0f, 1f)

        var midSum = 0f
        for (i in bassEnd until midEnd) midSum += magnitudes[i]
        val mid = (midSum / (midEnd - bassEnd).coerceAtLeast(1)).coerceIn(0f, 1f)

        var trebleSum = 0f
        for (i in midEnd until n) trebleSum += magnitudes[i]
        val treble = (trebleSum / (n - midEnd).coerceAtLeast(1)).coerceIn(0f, 1f)

        val bassDelta = (bass - prevBass).coerceAtLeast(0f)
        prevBass = bass
        beatPulse = if (bassDelta > 0.08f) {
            (beatPulse + bassDelta * 1.8f).coerceIn(0f, 1f)
        } else {
            (beatPulse * 0.82f).let { if (it < 0.005f) 0f else it }
        }

        val targetEnv = (bass * 0.48f + mid * 0.34f + treble * 0.18f).coerceIn(0f, 1f)
        val envCoeff = if (targetEnv > energyEnvelope) 0.32f else 0.12f
        energyEnvelope = (energyEnvelope + (targetEnv - energyEnvelope) * envCoeff).coerceIn(0f, 1f)

        _features.value = MusicVisualFeatures(
            bass = bass,
            mid = mid,
            treble = treble,
            rms = rms,
            beatPulse = beatPulse,
            energyEnvelope = energyEnvelope,
            isPlaying = playing,
            timestampMs = timestampMs
        )
    }

    private fun startWorker() {
        workerJob?.cancel()
        workerJob = scope.launch {
            while (isActive) {
                val loopStartMs = System.currentTimeMillis()
                val curMask = consumerMask.get()
                if (curMask == 0) break

                val onlyPassiveVisuals = hasOnlyPassiveVisualConsumers(curMask)
                val frameLimit = maxTargetFps.get().coerceIn(18, 60)
                val baseFps = targetFps.get().coerceIn(18, frameLimit)
                val effectiveFps = if (onlyPassiveVisuals && frameLimit <= 45) minOf(baseFps, 26) else baseFps
                val minimumFrameIntervalMs = if (frameLimit > 45) 16L else 22L
                val intervalMs = (1000L / effectiveFps).coerceAtLeast(minimumFrameIntervalMs)

                val bands = activeBandCount.get().coerceIn(8, MAX_BANDS)
                if (bands != lastBandCount) {
                    for (s in 0 until BUFFER_SLOTS) {
                        magSlots[s].fill(0f)
                        peakSlots[s].fill(0f)
                    }
                    lastBandCount = bands
                }

                val slot = nextSlot()
                val outMags = magSlots[slot]
                val outPeaks = peakSlots[slot]
                val outWave = waveSlots[slot]

                val wantLive = isPlaying.get() && (isEnabled.get() || onlyPassiveVisuals)
                if (!wantLive) {
                    val anyRemaining = processor.decay(bands, outMags, outPeaks, outWave)
                    for (i in bands until MAX_BANDS) {
                        outMags[i] = 0f
                        outPeaks[i] = 0f
                    }
                    val st = if (!isEnabled.get() && !onlyPassiveVisuals) VisualizerStatus.IDLE else VisualizerStatus.PAUSED
                    setStatus(st)
                    val rmsVal = if (anyRemaining) (energyEnvelope * 0.6f) else 0f
                    _frame.value = VisualizerFrame(
                        magnitudes = outMags,
                        peaks = outPeaks,
                        waveform = outWave,
                        bandCount = bands,
                        rms = rmsVal,
                        status = st,
                        frameTimestampMs = loopStartMs
                    )
                    publishFeatures(outMags, bands, rmsVal, playing = false, timestampMs = loopStartMs)
                    if (!anyRemaining && energyEnvelope < 0.005f) break
                } else {
                    val hasMain = mainRing.hasRecentAudio(loopStartMs)
                    val hasCross = crossfadeDeckActive.get() && crossfadeRing.hasRecentAudio(loopStartMs)
                    val w = crossfadeWeight

                    if (hasMain || hasCross) {
                        val sampleRate: Int = when {
                            hasMain && hasCross && w > 0.02f -> {
                                val srMain = mainRing.copyLatestWindow(workWindow)
                                crossfadeRing.copyLatestWindow(crossfadeWorkWindow)
                                val mainGain = 1f - w
                                for (i in 0 until FFT_SIZE) {
                                    workWindow[i] = (workWindow[i] * mainGain + crossfadeWorkWindow[i] * w).coerceIn(-1f, 1f)
                                }
                                srMain
                            }
                            hasCross && w >= 0.5f -> crossfadeRing.copyLatestWindow(workWindow)
                            hasMain -> mainRing.copyLatestWindow(workWindow)
                            else -> crossfadeRing.copyLatestWindow(workWindow)
                        }

                        // Pass pre-allocated ping-pong buffers (zero per-frame FloatArray allocations!)
                        val spectrum = processor.process(
                            monoSamples = workWindow,
                            sampleRateHz = sampleRate,
                            bandCount = bands,
                            sensitivity = sensitivity,
                            outMagnitudes = outMags,
                            outPeaks = outPeaks,
                            outWaveform = outWave
                        )
                        for (i in bands until MAX_BANDS) {
                            outMags[i] = 0f
                            outPeaks[i] = 0f
                        }
                        val nextStatus = if (spectrum.hasEnergy) VisualizerStatus.ACTIVE else VisualizerStatus.WAITING_FOR_AUDIO
                        setStatus(nextStatus)
                        _frame.value = VisualizerFrame(
                            magnitudes = outMags,
                            peaks = outPeaks,
                            waveform = outWave,
                            bandCount = bands,
                            rms = spectrum.rms,
                            status = nextStatus,
                            frameTimestampMs = loopStartMs
                        )
                        publishFeatures(outMags, bands, spectrum.rms, playing = true, timestampMs = loopStartMs)
                    } else if (isOffloaded.get()) {
                        processor.decay(bands, outMags, outPeaks, outWave, factor = 0.85f)
                        setStatus(VisualizerStatus.OFFLOADED)
                        _frame.value = VisualizerFrame(
                            magnitudes = outMags,
                            peaks = outPeaks,
                            waveform = outWave,
                            bandCount = bands,
                            rms = 0f,
                            status = VisualizerStatus.OFFLOADED,
                            frameTimestampMs = loopStartMs
                        )
                        publishFeatures(outMags, bands, 0f, playing = false, timestampMs = loopStartMs)
                    } else {
                        processor.decay(bands, outMags, outPeaks, outWave, factor = 0.86f)
                        setStatus(VisualizerStatus.WAITING_FOR_AUDIO)
                        _frame.value = VisualizerFrame(
                            magnitudes = outMags,
                            peaks = outPeaks,
                            waveform = outWave,
                            bandCount = bands,
                            rms = 0f,
                            status = VisualizerStatus.WAITING_FOR_AUDIO,
                            frameTimestampMs = loopStartMs
                        )
                        publishFeatures(outMags, bands, 0f, playing = false, timestampMs = loopStartMs)
                    }
                }

                val elapsed = System.currentTimeMillis() - loopStartMs
                val sleepMs = (intervalMs - elapsed).coerceAtLeast(8L)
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
                    val hi = buf.get(pos + 1).toInt()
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
                    val b2 = buf.get(pos + 2).toInt()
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
        const val BUFFER_SLOTS = 4
    }
}
