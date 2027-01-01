package com.meowmelody.music.audio

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Schedules analysis only when Android reports that the device is idle and charging.
 * No foreground service, notification, network constraint or wake lock is requested.
 */
object BassAnalysisScheduler {
    private const val PERIODIC_WORK_NAME = "meow_bass_ai_periodic"
    private const val ONE_TIME_WORK_NAME = "meow_bass_ai_idle_queue"

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
        .setRequiresDeviceIdle(true)
        .setRequiresCharging(true)
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .build()

    fun ensureScheduled(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)

        val oneTime = OneTimeWorkRequestBuilder<BassAnalysisWorker>()
            .setConstraints(constraints())
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        manager.enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            oneTime
        )

        val periodic = PeriodicWorkRequestBuilder<BassAnalysisWorker>(
            12,
            TimeUnit.HOURS
        )
            .setConstraints(constraints())
            .build()
        manager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
    }

    fun enqueueWhenPlaybackStops(context: Context) {
        val request = OneTimeWorkRequestBuilder<BassAnalysisWorker>()
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    internal fun enqueueContinuation(context: Context) {
        val request = OneTimeWorkRequestBuilder<BassAnalysisWorker>()
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}
