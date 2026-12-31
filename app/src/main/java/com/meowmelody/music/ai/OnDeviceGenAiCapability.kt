package com.meowmelody.music.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * Honestly assesses device hardware & OS capability for Tier 1 deterministic vs Tier 2/3
 * foundation-model pathways without making network calls or downloading weights.
 */
object OnDeviceGenAiCapability {

    private const val TIER2_MIN_API_LEVEL = 34 // Android 14+ baseline for system AI runtimes
    private const val TIER2_MIN_RAM_BYTES = 6_979_321_856L // ~6.5 GiB physical RAM threshold

    fun detect(context: Context): GenAiCapabilityStatus {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        return assess(apiLevel = Build.VERSION.SDK_INT, totalRamBytes = memInfo.totalMem)
    }

    fun assess(apiLevel: Int, totalRamBytes: Long): GenAiCapabilityStatus {
        val ramGb = (totalRamBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(0.0)
        val ramFormatted = String.format(Locale.US, "%.1f GB", ramGb)
        val tier2Capable = apiLevel >= TIER2_MIN_API_LEVEL && totalRamBytes >= TIER2_MIN_RAM_BYTES

        return if (tier2Capable) {
            GenAiCapabilityStatus(
                tierLabel = "Tier 1 Active • Tier 2 Hardware Ready",
                isTier2Capable = true,
                apiLevel = apiLevel,
                totalRamGb = ramGb,
                summary = "Meow AI runs fast deterministic local engines (Android API $apiLevel, $ramFormatted RAM).",
                details = "All recommendations, smart search parsing, mood mixes, and library audits execute strictly offline using local MediaStore & Room data with zero cloud endpoints."
            )
        } else {
            val constraintReason = buildList {
                if (apiLevel < TIER2_MIN_API_LEVEL) add("Android API $apiLevel (< API 34)")
                if (totalRamBytes > 0L && totalRamBytes < TIER2_MIN_RAM_BYTES) add("$ramFormatted RAM (< 6.5 GB)")
            }.joinToString(" & ").ifBlank { "Device compatibility policy" }

            GenAiCapabilityStatus(
                tierLabel = "Tier 1 Deterministic On-Device AI",
                isTier2Capable = false,
                apiLevel = apiLevel,
                totalRamGb = ramGb,
                summary = "Optimized offline Tier 1 intelligence active ($constraintReason).",
                details = "Meow AI DJ, natural-language search, mood mixes, and the metadata/duplicate assistant run locally in milliseconds with low memory usage and zero cloud fallback or model downloads."
            )
        }
    }
}
