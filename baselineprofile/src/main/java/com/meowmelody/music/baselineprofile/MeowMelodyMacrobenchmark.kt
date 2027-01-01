package com.meowmelody.music.baselineprofile

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeowMelodyMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 7,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() }
    ) {
        startActivityAndWait()
    }

    @Test
    fun songsNavigationAndAvailableListScrollFrames() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = { startActivityAndWait() }
    ) {
        // Home always provides a LazyColumn, even on a clean emulator with no audio files.
        // This gives the CI smoke benchmark a deterministic scroll workload.
        val homeList = device.wait(Until.findObject(By.scrollable(true)), UI_TIMEOUT_MS)
        assertNotNull("Home screen must expose scrollable content", homeList)
        device.waitForIdle()
        repeat(2) { checkNotNull(device.findObject(By.scrollable(true))).fling(Direction.DOWN) }
        repeat(2) { checkNotNull(device.findObject(By.scrollable(true))).fling(Direction.UP) }

        val songsTab = device.wait(Until.findObject(By.text("Songs")), UI_TIMEOUT_MS)
        assertNotNull("Songs navigation item must be visible", songsTab)
        songsTab.click()
        device.waitForIdle()

        // A physical device with a populated library also exercises actual Songs rows.
        // A clean CI emulator can have no indexed audio, so keep the empty-library route valid.
        val songsList = device.wait(Until.findObject(By.scrollable(true)), 2_000L)
        if (songsList != null) {
            repeat(2) { checkNotNull(device.findObject(By.scrollable(true))).fling(Direction.DOWN) }
            repeat(2) { checkNotNull(device.findObject(By.scrollable(true))).fling(Direction.UP) }
        }
    }

    private companion object {
        const val TARGET_PACKAGE = "com.meowmelody.music"
        const val UI_TIMEOUT_MS = 10_000L
    }
}
