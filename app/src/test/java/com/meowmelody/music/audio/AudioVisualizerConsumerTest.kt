package com.meowmelody.music.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVisualizerConsumerTest {

    @Test
    fun appParticlesAndGlobalBackgroundArePassiveConsumers() {
        assertTrue(isPassiveVisualizerConsumerMask(VisualizerConsumer.APP_PARTICLES.mask))
        assertTrue(isPassiveVisualizerConsumerMask(VisualizerConsumer.GLOBAL_BACKGROUND.mask))
        assertTrue(
            isPassiveVisualizerConsumerMask(
                VisualizerConsumer.APP_PARTICLES.mask or VisualizerConsumer.GLOBAL_BACKGROUND.mask
            )
        )
    }

    @Test
    fun foregroundVisualizerIsNotTreatedAsPassive() {
        assertFalse(isPassiveVisualizerConsumerMask(VisualizerConsumer.FOREGROUND_VISUALIZER.mask))
        assertFalse(
            isPassiveVisualizerConsumerMask(
                VisualizerConsumer.FOREGROUND_VISUALIZER.mask or VisualizerConsumer.APP_PARTICLES.mask
            )
        )
        assertFalse(isPassiveVisualizerConsumerMask(0))
    }
}
