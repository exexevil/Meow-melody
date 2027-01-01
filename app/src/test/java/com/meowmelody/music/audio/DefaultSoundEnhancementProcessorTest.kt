package com.meowmelody.music.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.meowmelody.music.domain.AudioOutputTarget
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSoundEnhancementProcessorTest {

    @Test
    fun disabledProcessorPassesFloatSamplesUnchanged() {
        val samples = FloatArray(4096) { index -> sin(index * 0.071).toFloat() * 0.42f }
        val processor = DefaultSoundEnhancementProcessor().apply {
            setProcessingEnabled(false)
        }
        assertArrayEquals(samples, renderFloat(processor, samples), 0f)
    }

    @Test
    fun defaultSpeakerProfileAddsLowFrequencyEnergyWithoutClipping() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val processor = DefaultSoundEnhancementProcessor().apply {
            setOutputTarget(AudioOutputTarget.SPEAKER)
        }
        val output = renderFloat(processor, samples)
        assertTrue(rms(output) > rms(samples) * 1.03)
        assertTrue(output.all { it.isFinite() && abs(it) <= 1f })
    }

    @Test
    fun headphoneRouteDoesNotUseSpeakerVirtualBassLayer() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val speaker = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.SPEAKER)
            }, samples
        )
        val headphones = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.BLUETOOTH)
            }, samples
        )
        val difference = speaker.indices.sumOf { abs(speaker[it] - headphones[it]).toDouble() }
        assertTrue(difference > 0.01)
    }

    @Test
    fun int16OutputRemainsWithinPcmRange() {
        val processor = DefaultSoundEnhancementProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val input = ByteBuffer.allocateDirect(4 * 2048).order(ByteOrder.LITTLE_ENDIAN)
        repeat(2048) {
            input.putShort(30_000.toShort())
            input.putShort((-30_000).toShort())
        }
        input.flip()
        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        while (output.remaining() >= Short.SIZE_BYTES) {
            val sample = output.short.toInt()
            assertTrue(sample in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt())
        }
    }

    private fun renderFloat(
        processor: DefaultSoundEnhancementProcessor,
        samples: FloatArray
    ): FloatArray {
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        val input = ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(input::putFloat)
        input.flip()
        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(output.remaining() / Float.SIZE_BYTES) { output.float }
    }

    private fun sineWave(sampleRate: Int, frequencyHz: Double, amplitude: Float) =
        FloatArray(sampleRate) { index ->
            (sin(2.0 * PI * frequencyHz * index / sampleRate) * amplitude).toFloat()
        }

    private fun rms(samples: FloatArray): Double =
        sqrt(samples.sumOf { it.toDouble() * it.toDouble() } / samples.size)
}
