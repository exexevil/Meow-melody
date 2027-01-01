package com.meowmelody.music.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.meowmelody.music.domain.AudioOutputTarget
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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
    fun nonSpeakerRoutesPassFloatSamplesUnchanged() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val processor = DefaultSoundEnhancementProcessor().apply {
            setOutputTarget(AudioOutputTarget.WIRED)
        }
        assertArrayEquals(samples, renderFloat(processor, samples), 0f)
    }

    @Test
    fun speakerVirtualBassAddsBoundedSecondAndThirdHarmonics() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val processor = DefaultSoundEnhancementProcessor().apply {
            setOutputTarget(AudioOutputTarget.SPEAKER)
        }
        val output = renderFloat(processor, samples)

        assertTrue(output.all { it.isFinite() && abs(it) <= 1f })
        assertTrue(amplitudeAt(output, 110.0, 48_000) > 0.006)
        assertTrue(amplitudeAt(output, 165.0, 48_000) > 0.0005)
    }

    @Test
    fun eqBassMixReducesButDoesNotDisableVirtualBass() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val full = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.SPEAKER)
                setEqBassMix(1f)
            }, samples
        )
        val eqActive = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.SPEAKER)
                setEqBassMix(0.55f)
            }, samples
        )

        val fullSecondHarmonic = amplitudeAt(full, 110.0, 48_000)
        val eqSecondHarmonic = amplitudeAt(eqActive, 110.0, 48_000)
        assertTrue(fullSecondHarmonic > eqSecondHarmonic)
        assertTrue(eqSecondHarmonic > 0.002)
    }

    @Test
    fun cachedAnalysisStrengthControlsVirtualBassWithoutDisablingIt() {
        val samples = sineWave(48_000, 55.0, 0.38f)
        val strongProfile = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.SPEAKER)
                setAnalysisStrength(0.68f)
            }, samples
        )
        val conservativeProfile = renderFloat(
            DefaultSoundEnhancementProcessor().apply {
                setOutputTarget(AudioOutputTarget.SPEAKER)
                setAnalysisStrength(0.08f)
            }, samples
        )

        val strongHarmonic = amplitudeAt(strongProfile, 110.0, 48_000)
        val conservativeHarmonic = amplitudeAt(conservativeProfile, 110.0, 48_000)
        assertTrue(strongHarmonic > conservativeHarmonic)
        assertTrue(conservativeHarmonic > 0.0005)
    }

    @Test
    fun highFrequencyOnlyInputDoesNotCreateSignificantBassHarmonics() {
        val samples = sineWave(48_000, 1_000.0, 0.30f)
        val output = renderFloat(DefaultSoundEnhancementProcessor(), samples)
        val addedEnergy = sqrt(
            output.indices.sumOf { index ->
                val difference = (output[index] - samples[index]).toDouble()
                difference * difference
            } / output.size
        )
        assertTrue(addedEnergy < 0.002)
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

    private fun amplitudeAt(samples: FloatArray, frequencyHz: Double, sampleRate: Int): Double {
        val start = sampleRate / 5
        val count = (sampleRate * 4) / 5
        var real = 0.0
        var imaginary = 0.0
        for (offset in 0 until count) {
            val phase = 2.0 * PI * frequencyHz * offset / sampleRate
            val sample = samples[start + offset].toDouble()
            real += sample * cos(phase)
            imaginary -= sample * sin(phase)
        }
        return 2.0 * sqrt(real * real + imaginary * imaginary) / count
    }
}
