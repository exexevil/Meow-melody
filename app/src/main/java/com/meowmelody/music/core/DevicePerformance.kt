package com.meowmelody.music.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.meowmelody.music.domain.PerformanceMode

enum class DeviceTier {
    LOW_END,
    MID_RANGE,
    HIGH_END
}

data class PerformanceProfile(
    val tier: DeviceTier,
    val totalRamMb: Long,
    val isLowRamFlag: Boolean,
    val enableLiveBlur: Boolean,
    val allowRgb565: Boolean,
    val memoryCachePercent: Double,
    val diskCacheBytes: Long,
    val visualizerTargetFps: Int,
    val crossfadeArtMs: Int,
    val label: String,
    val fullPerformanceMode: Boolean = false
)

/**
 * Classifies hardware capability once at startup so low-RAM/entry-level Android devices
 * (e.g. realme C31 / Android 13 / <= 4 GB RAM) stay smooth without dropping visual polish.
 */
object DevicePerformance {

    fun detectHardwareTier(context: Context): Pair<DeviceTier, Pair<Long, Boolean>> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        val totalRamMb = runCatching {
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            info.totalMem / (1024L * 1024L)
        }.getOrDefault(4096L)

        val tier = when {
            isLowRam || totalRamMb in 1..4300 -> DeviceTier.LOW_END
            totalRamMb <= 6500 -> DeviceTier.MID_RANGE
            else -> DeviceTier.HIGH_END
        }
        return tier to (totalRamMb to isLowRam)
    }

    fun resolveProfile(context: Context, mode: PerformanceMode = PerformanceMode.AUTO): PerformanceProfile {
        val (hwTier, ramInfo) = detectHardwareTier(context)
        val (totalRamMb, isLowRam) = ramInfo
        val isMemoryConstrained = isLowRam || totalRamMb in 1..4300

        val fullPerformanceMode = mode == PerformanceMode.FULL_PERFORMANCE
        val effectiveTier = when (mode) {
            // Legacy values remain readable for existing saved preferences.
            PerformanceMode.AUTO -> hwTier
            PerformanceMode.QUALITY -> DeviceTier.HIGH_END
            PerformanceMode.FULL_PERFORMANCE -> hwTier
            PerformanceMode.BALANCED -> DeviceTier.MID_RANGE
            PerformanceMode.REDUCED_PERFORMANCE, PerformanceMode.LOW_POWER -> DeviceTier.LOW_END
        }

        val supportsHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        return when (effectiveTier) {
            DeviceTier.LOW_END -> PerformanceProfile(
                tier = effectiveTier,
                totalRamMb = totalRamMb,
                isLowRamFlag = isLowRam,
                enableLiveBlur = false,
                allowRgb565 = true,
                memoryCachePercent = 0.14,
                diskCacheBytes = 100L * 1024L * 1024L,
                visualizerTargetFps = if (fullPerformanceMode) 60 else 28,
                crossfadeArtMs = 0,
                label = when (mode) {
                    PerformanceMode.FULL_PERFORMANCE -> "Full Performance"
                    PerformanceMode.BALANCED -> "Balanced"
                    else -> "Reduced Performance"
                },
                fullPerformanceMode = fullPerformanceMode
            )
            DeviceTier.MID_RANGE -> PerformanceProfile(
                tier = effectiveTier,
                totalRamMb = totalRamMb,
                isLowRamFlag = isLowRam,
                enableLiveBlur = supportsHardwareBlur,
                allowRgb565 = true,
                memoryCachePercent = 0.20,
                diskCacheBytes = 120L * 1024L * 1024L,
                visualizerTargetFps = if (fullPerformanceMode) 60 else 36,
                crossfadeArtMs = 140,
                label = if (fullPerformanceMode) "Full Performance" else "Balanced",
                fullPerformanceMode = fullPerformanceMode
            )
            DeviceTier.HIGH_END -> PerformanceProfile(
                tier = effectiveTier,
                totalRamMb = totalRamMb,
                isLowRamFlag = isLowRam,
                enableLiveBlur = supportsHardwareBlur,
                // Full Performance raises rendering budgets but preserves a low-RAM
                // image/cache budget so opting in does not invite avoidable OOM crashes.
                allowRgb565 = fullPerformanceMode && isMemoryConstrained,
                memoryCachePercent = if (fullPerformanceMode && isMemoryConstrained) 0.14 else if (fullPerformanceMode) 0.28 else 0.24,
                diskCacheBytes = 160L * 1024L * 1024L,
                visualizerTargetFps = if (fullPerformanceMode) 60 else 45,
                crossfadeArtMs = if (fullPerformanceMode && isMemoryConstrained) 120 else 200,
                label = if (fullPerformanceMode) "Full Performance" else "Balanced",
                fullPerformanceMode = fullPerformanceMode
            )
        }
    }
}
