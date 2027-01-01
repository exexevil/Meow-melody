package com.meowmelody.music.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeowMelodyBaselineProfile {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startupAndSongsNavigation() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true
    ) {
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), UI_TIMEOUT_MS)
        device.waitForIdle()

        // The default primary navigation includes Songs. Customized layouts may hide it;
        // startup is still captured and the profile journey does not fail on that layout.
        runCatching { device.findObject(By.text("Songs"))?.click() }
        device.waitForIdle()

        runCatching {
            val scrollable = device.findObject(By.scrollable(true))
            scrollable?.fling(Direction.DOWN)
            scrollable?.fling(Direction.UP)
        }
    }

    private companion object {
        const val TARGET_PACKAGE = "com.meowmelody.music"
        const val UI_TIMEOUT_MS = 5_000L
    }
}
