package com.meowmelody.music.ui.lighting

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

data class SystemLightingConstraints(
    val isPowerSaveMode: Boolean = false,
    val systemAnimatorDisabled: Boolean = false
)

/**
 * Queries OS Battery Saver mode and global animator duration scale cleanly on lifecycle resume,
 * avoiding any background polling timers.
 */
@Composable
fun rememberSystemLightingConstraints(): SystemLightingConstraints {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun read(): SystemLightingConstraints {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return SystemLightingConstraints(
            isPowerSaveMode = powerSave,
            systemAnimatorDisabled = scale <= 0f
        )
    }

    var state by remember { mutableStateOf(read()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = read()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return state
}
