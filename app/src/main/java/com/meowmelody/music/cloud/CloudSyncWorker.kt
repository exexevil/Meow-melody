package com.meowmelody.music.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.meowmelody.music.MeowMelodyApp

class CloudSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MeowMelodyApp).container
        if (!container.cloudAccount.isConfigured || container.cloudAccount.accessToken() == null) {
            return Result.success()
        }
        val result = container.cloudSyncRepository.syncNow()
        return if (result.isSuccess) Result.success() else Result.retry()
    }
}
