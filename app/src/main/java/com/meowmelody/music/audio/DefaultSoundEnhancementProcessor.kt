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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Conservative speaker-only psychoacoustic bass enhancement.
 *
 * The original programme remains the dry signal. A low-frequency analysis branch creates
 * very low-level, band-limited second/third-harmonic content and mixes it back in. This
 * improves bass perception on small speakers without applying a fixed tonal EQ to every route.
 *
 * The app EQ remains independent and may stay enabled at the same time. EQ bass boost is
 * reflected in [eqBassMix] so the virtual-bass layer backs off instead of stacking blindly.
 * The final guard is a sample-peak soft guard, not a true-peak limiter.
 */
@OptIn(UnstableApi::class)
class DefaultSoundEnhancementProcessor : BaseAudioProcessor() {

    @Volatile private var enabled = true
    @Volatile private var outputTarget = AudioOutputTarget.SPEAKER
    @Volatile private var eqBassMix = 1f
    @Volatile private var analysisStrength = 0.55f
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

    /**
     * Reduces the virtual-bass contribution when the active app EQ already boosts bass.
     * 1f means no EQ-related reduction; the value is intentionally bounded by the caller.
     */
    fun setEqBassMix(value: Float) {
        val safe = if (value.isFinite()) value.coerceIn(0.55f, 1f) else 1f
        if (abs(eqBassMix - safe) > 0.0001f) {
            // Scalar gain changes do not require resetting filter history.
            eqBassMix = safe
        }
    }

    /** Updates a pre-analysed per-track recommendation; this is a constant-time control update. */
    fun setAnalysisStrength(value: Float) {
        val safe = if (value.isFinite()) value.coerceIn(0.08f, 0.68f) else 0.55f
        if (abs(analysisStrength - safe) > 0.0001f) {
            // Applying a cached profile must not reset live filter state or click.
            analysisStrength = safe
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

        // Headphones and external outputs retain their unmodified PCM here. Their own EQ
        // profile, if enabled, is still handled by AudioEffectsManager on the audio session.
        if (!enabled || outputTarget != AudioOutputTarget.SPEAKER || channels.isEmpty()) {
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
        val mix = eqBassMix
        val analysis = analysisStrength

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT -> {
                val frames = remaining / (channelCount * Float.SIZE_BYTES)
                repeat(frames) {
                    repeat(channelCount) { channel ->
                        output.putFloat(channels[channel].process(inputBuffer.float, mix, analysis))
                    }
                }
            }
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / (channelCount * Short.SIZE_BYTES)
                repeat(frames) {
                    repeat(channelCount) { channel ->
                        val sample = inputBuffer.short.toFloat() / 32768f
                        val processed = channels[channel].process(sample, mix, analysis).coerceIn(-1f, 1f)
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
        private val bassHighPass = Biquad.highPass(sampleRate, 28.0, 0.707)
        private val bassLowPass = Biquad.lowPass(sampleRate, 105.0, 0.707)

        // Keep generated harmonics in a restrained audible band; reject DC and sub-bass residue.
        private val secondHighPass = Biquad.highPass(sampleRate, 48.0, 0.707)
        private val secondLowPass = Biquad.lowPass(sampleRate, 230.0, 0.707)
        private val thirdHighPass = Biquad.highPass(sampleRate, 78.0, 0.707)
        private val thirdLowPass = Biquad.lowPass(sampleRate, 300.0, 0.707)

        private val envelopeAttack = (1.0 - exp(-1.0 / (sampleRate * 0.004))).toFloat()
        private val envelopeRelease = (1.0 - exp(-1.0 / (sampleRate * 0.080))).toFloat()
        private var bassPowerEnvelope = 0f

        fun reset() {
            bassHighPass.reset()
            bassLowPass.reset()
            secondHighPass.reset()
            secondLowPass.reset()
            thirdHighPass.reset()
            thirdLowPass.reset()
            bassPowerEnvelope = 0f
        }

        fun process(sample: Float, eqMix: Float, analysisMix: Float): Float {
            val input = if (sample.isFinite()) sample else 0f
            val bass = bassLowPass.process(bassHighPass.process(input))
            val bassPower = bass * bass
            val envelopeCoefficient = if (bassPower > bassPowerEnvelope) {
                envelopeAttack
            } else {
                envelopeRelease
            }
            bassPowerEnvelope += (bassPower - bassPowerEnvelope) * envelopeCoefficient

            // Squared low-band content supplies a phase-coherent octave component. Removing
            // its running mean prevents DC from being mixed into the programme.
            val secondRaw = bassPower - bassPowerEnvelope
            val secondHarmonic = secondLowPass.process(secondHighPass.process(secondRaw))

            // For a sinusoidal component, this cubic residual suppresses most of its
            // fundamental term and leaves a restrained third-harmonic component.
            val thirdRaw = bass * bassPower - (1.5f * bassPowerEnvelope * bass)
            val thirdHarmonic = thirdLowPass.process(thirdHighPass.process(thirdRaw))

            val bassRms = sqrt(bassPowerEnvelope.coerceAtLeast(0f))
            val contentGate = ((bassRms - 0.008f) / 0.055f).coerceIn(0f, 1f)
            val generated = (secondHarmonic * 0.34f + thirdHarmonic * 0.26f) *
                contentGate * eqMix * analysisMix

            // Bound the added signal relative to the analysed bass level. This keeps quiet
            // material quiet and prevents a strong bass passage from dominating the mix.
            val harmonicLimit = bassRms * 0.18f
            val harmonic = generated.coerceIn(-harmonicLimit, harmonicLimit)
            return samplePeakSoftGuard(input + harmonic)
        }

        private fun samplePeakSoftGuard(sample: Float): Float {
            val magnitude = abs(sample)
            if (magnitude <= 0.96f) return sample
            val normalizedOver = ((magnitude - 0.96f) / 0.08f).coerceAtLeast(0f)
            val limited = 0.96f + 0.04f * (1f - exp(-normalizedOver))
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

            fun highPass(sampleRate: Int, frequency: Double, q: Double): Biquad {
                val f = frequency.coerceAtMost(sampleRate * 0.40)
                val w = 2.0 * PI * f / sampleRate
                val c = cos(w)
                val alpha = sin(w) / (2.0 * q.coerceAtLeast(0.1))
                return normalized(
                    (1.0 + c) / 2.0, -(1.0 + c), (1.0 + c) / 2.0,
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
