package com.meowmelody.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight, allocation-free Media3 [BaseAudioProcessor] implementing real:
 * - Mono downmix (L+R averaged onto both channels)
 * - Stereo balance (-1f full left .. 0f center .. +1f full right)
 *
 * Supports PCM 16-bit and PCM Float stereo streams. When centered and stereo,
 * acts as a clean zero-overhead pass-through.
 */
@OptIn(UnstableApi::class)
class BalanceAndMonoAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var balance: Float = 0f

    @Volatile
    private var monoEnabled: Boolean = false

    fun updateSettings(stereoBalance: Float, monoAudio: Boolean) {
        balance = stereoBalance.coerceIn(-1f, 1f)
        monoEnabled = monoAudio
    }

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val supported = inputAudioFormat.channelCount == 2 &&
            (enc == C.ENCODING_PCM_16BIT || enc == C.ENCODING_PCM_FLOAT)
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val out = replaceOutputBuffer(remaining)
        val bal = balance
        val mono = monoEnabled

        // Fast pass-through when stereo & centered
        if (!mono && bal > -0.005f && bal < 0.005f) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val leftGain = if (bal > 0f) (1f - bal).coerceIn(0f, 1f) else 1f
        val rightGain = if (bal < 0f) (1f + bal).coerceIn(0f, 1f) else 1f

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
                out.order(ByteOrder.LITTLE_ENDIAN)
                val frameCount = remaining / 4
                for (i in 0 until frameCount) {
                    val rawL = inputBuffer.short.toInt()
                    val rawR = inputBuffer.short.toInt()
                    val l: Float
                    val r: Float
                    if (mono) {
                        val avg = (rawL + rawR) * 0.5f
                        l = avg * leftGain
                        r = avg * rightGain
                    } else {
                        l = rawL * leftGain
                        r = rawR * rightGain
                    }
                    out.putShort(l.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                    out.putShort(r.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
                out.order(ByteOrder.LITTLE_ENDIAN)
                val frameCount = remaining / 8
                for (i in 0 until frameCount) {
                    val rawL = inputBuffer.float
                    val rawR = inputBuffer.float
                    val l: Float
                    val r: Float
                    if (mono) {
                        val avg = (rawL + rawR) * 0.5f
                        l = avg * leftGain
                        r = avg * rightGain
                    } else {
                        l = rawL * leftGain
                        r = rawR * rightGain
                    }
                    out.putFloat(l.coerceIn(-1f, 1f))
                    out.putFloat(r.coerceIn(-1f, 1f))
                }
            }
            else -> {
                out.put(inputBuffer)
            }
        }
        // Advance input buffer position in case of trailing bytes
        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer)
        }
        out.flip()
    }
}
