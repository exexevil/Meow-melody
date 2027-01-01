package com.meowmelody.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.meowmelody.music.domain.AudioOutputTarget
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Subtle default tonal finishing for Meow Melody's normal playback mode.
 *
 * The processor is bypassed whenever the app EQ is enabled, preventing stacked EQ.
 * Speaker-only virtual bass is intentionally restrained; headphone routes use tonal
 * correction only. The final guard is sample-peak protection, not a true-peak limiter.
 */
@OptIn(UnstableApi::class)
class DefaultSoundEnhancementProcessor : BaseAudioProcessor() {

    @Volatile private var enabled = true
    @Volatile private var outputTarget = AudioOutputTarget.SPEAKER
    @Volatile private var revision = 0

    private var appliedRevision = -1
    private var channels: Array<ChannelState> = emptyArray()

    fun setProcessingEnabled(value: Boolean) {
        if (enabled != value) {
            enabled = value
            revision++
        }
    }

    fun setOutputTarget(value: AudioOutputTarget) {
        if (outputTarget != value) {
            outputTarget = value
            revision++
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encodingSupported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!encodingSupported || inputAudioFormat.channelCount !in 1..2 ||
            inputAudioFormat.sampleRate < 16_000
        ) {
            channels = emptyArray()
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = Array(inputAudioFormat.channelCount) { ChannelState(inputAudioFormat.sampleRate) }
        appliedRevision = revision
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val output = replaceOutputBuffer(remaining)

        if (!enabled || channels.isEmpty()) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        if (appliedRevision != revision) {
            channels.forEach { it.reset() }
            appliedRevision = revision
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        output.order(ByteOrder.LITTLE_ENDIAN)
        val channelCount = inputAudioFormat.channelCount
        val speakerRoute = outputTarget == AudioOutputTarget.SPEAKER

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT -> {
                val frames = remaining / (channelCount * Float.SIZE_BYTES)
                repeat(frames) {
                    repeat(channelCount) { channel ->
                        output.putFloat(channels[channel].process(inputBuffer.float, speakerRoute))
                    }
                }
            }
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / (channelCount * Short.SIZE_BYTES)
                repeat(frames) {
                    repeat(channelCount) { channel ->
                        val sample = inputBuffer.short.toFloat() / 32768f
                        val processed = channels[channel].process(sample, speakerRoute)
                            .coerceIn(-1f, 1f)
                        output.putShort(
                            (processed * 32767f).roundToInt()
                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        )
                    }
                }
            }
        }

        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        output.flip()
    }

    private class ChannelState(sampleRate: Int) {
        private val lowShelf = Biquad.lowShelf(sampleRate, 92.0, 1.25)
        private val lowMid = Biquad.peaking(sampleRate, 230.0, 0.85, -0.55)
        private val presence = Biquad.peaking(sampleRate, 2_800.0, 0.90, 0.35)
        private val subBand = Biquad.lowPass(sampleRate, 78.0, 0.707)
        private var bassEnvelope = 0f

        fun reset() {
            lowShelf.reset()
            lowMid.reset()
            presence.reset()
            subBand.reset()
            bassEnvelope = 0f
        }

        fun process(sample: Float, virtualBass: Boolean): Float {
            val input = if (sample.isFinite()) sample else 0f
            var output = presence.process(lowMid.process(lowShelf.process(input)))

            if (virtualBass) {
                val sub = subBand.process(input)
                val magnitude = abs(sub)
                val smoothing = if (magnitude > bassEnvelope) 0.010f else 0.0018f
                bassEnvelope += (magnitude - bassEnvelope) * smoothing
                val adaptiveWeight = (0.95f - bassEnvelope * 1.25f).coerceIn(0.30f, 0.95f)
                output += sub * magnitude * (0.14f * adaptiveWeight)
            }
            return softPeakGuard(output)
        }

        private fun softPeakGuard(sample: Float): Float {
            val magnitude = abs(sample)
            if (magnitude <= 0.94f) return sample
            val normalizedOver = ((magnitude - 0.94f) / 0.18f).coerceAtLeast(0f)
            val limited = 0.94f + 0.06f * (1f - exp(-normalizedOver))
            return if (sample < 0f) -limited else limited
        }
    }

    private class Biquad(
        private val b0: Float, private val b1: Float, private val b2: Float,
        private val a1: Float, private val a2: Float
    ) {
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun process(input: Float): Float {
            val result = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = input
            y2 = y1
            y1 = if (result.isFinite()) result else 0f
            return y1
        }

        fun reset() {
            x1 = 0f; x2 = 0f; y1 = 0f; y2 = 0f
        }

        companion object {
            fun lowShelf(sampleRate: Int, frequency: Double, gainDb: Double): Biquad {
                val f = frequency.coerceAtMost(sampleRate * 0.40)
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2.0 * PI * f / sampleRate
                val c = cos(w); val s = sin(w)
                val slope = 0.85
                val alpha = s / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
                val beta = 2.0 * sqrt(a) * alpha
                val b0 = a * ((a + 1.0) - (a - 1.0) * c + beta)
                val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * c)
                val b2 = a * ((a + 1.0) - (a - 1.0) * c - beta)
                val a0 = (a + 1.0) + (a - 1.0) * c + beta
                val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * c)
                val a2 = (a + 1.0) + (a - 1.0) * c - beta
                return normalized(b0, b1, b2, a0, a1, a2)
            }

            fun peaking(sampleRate: Int, frequency: Double, q: Double, gainDb: Double): Biquad {
                val f = frequency.coerceAtMost(sampleRate * 0.40)
                val a = 10.0.pow(gainDb / 40.0)
                val w = 2.0 * PI * f / sampleRate
                val alpha = sin(w) / (2.0 * q.coerceAtLeast(0.1))
                val c = cos(w)
                return normalized(
                    1.0 + alpha * a, -2.0 * c, 1.0 - alpha * a,
                    1.0 + alpha / a, -2.0 * c, 1.0 - alpha / a
                )
            }

            fun lowPass(sampleRate: Int, frequency: Double, q: Double): Biquad {
                val f = frequency.coerceAtMost(sampleRate * 0.40)
                val w = 2.0 * PI * f / sampleRate
                val c = cos(w)
                val alpha = sin(w) / (2.0 * q.coerceAtLeast(0.1))
                return normalized(
                    (1.0 - c) / 2.0, 1.0 - c, (1.0 - c) / 2.0,
                    1.0 + alpha, -2.0 * c, 1.0 - alpha
                )
            }

            private fun normalized(
                b0: Double, b1: Double, b2: Double,
                a0: Double, a1: Double, a2: Double
            ) = Biquad(
                (b0 / a0).toFloat(), (b1 / a0).toFloat(), (b2 / a0).toFloat(),
                (a1 / a0).toFloat(), (a2 / a0).toFloat()
            )
        }
    }

}