package com.meowmelody.music.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.meowmelody.music.data.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * An idle-only worker. Each run analyses at most two tracks; unfinished work is appended
 * as another constrained request so no single worker monopolises the device.
 */
class BassAnalysisWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!BassAnalysisRuntimeGate.tryAcquireWorker()) return Result.retry()
        return try {
            doWorkExclusively()
        } finally {
            BassAnalysisRuntimeGate.releaseWorker()
        }
    }

    private suspend fun doWorkExclusively(): Result {
        if (!hasAudioPermission()) return Result.success()
        if (BassAnalysisRuntimeGate.playbackActive || isAppVisible() || isThermallyConstrained()) {
            return Result.retry()
        }

        val database = AppDatabase.getInstance(applicationContext)
        val store = BassProfileStore(applicationContext)
        val allTracks = withContext(Dispatchers.IO) { database.trackDao().getAllTracks() }
        if (allTracks.isEmpty()) return Result.success()

        val hiddenIds = withContext(Dispatchers.IO) {
            database.trackDao().getAllUserMeta()
                .asSequence()
                .filter { it.isHidden }
                .map { it.trackId }
                .toHashSet()
        }

        val candidates = allTracks.filter { track ->
            track.id > 0L &&
                track.durationMs >= MIN_TRACK_DURATION_MS &&
                track.id !in hiddenIds &&
                (track.contentUri.startsWith("content://") || track.contentUri.startsWith("file://"))
        }

        var processed = 0
        for (track in candidates) {
            if (!shouldContinue()) {
                if (!isStopped && (BassAnalysisRuntimeGate.playbackActive || isAppVisible())) {
                    return Result.retry()
                }
                throw CancellationException("Idle analysis stopped")
            }

            val cached = withContext(Dispatchers.IO) {
                store.readValid(track.id, track.dateModifiedSec)
            }
            if (cached != null) continue

            val profile = try {
                withContext(Dispatchers.IO) {
                    LocalAudioBassDecoder.analyze(applicationContext, track) {
                        shouldContinue()
                    }
                } ?: BassAnalysisProfile.unavailable(track.id, track.dateModifiedSec)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                BassAnalysisProfile.unavailable(track.id, track.dateModifiedSec)
            }

            if (!shouldContinue()) {
                if (!isStopped && (BassAnalysisRuntimeGate.playbackActive || isAppVisible())) {
                    return Result.retry()
                }
                throw CancellationException("Idle analysis stopped before profile commit")
            }

            withContext(Dispatchers.IO) {
                store.write(profile)
            }
            processed++
            if (processed >= MAX_TRACKS_PER_RUN) break
        }

        val hasPendingProfiles = withContext(Dispatchers.IO) {
            candidates.any { store.readValid(it.id, it.dateModifiedSec) == null }
        }
        if (hasPendingProfiles && processed > 0) {
            BassAnalysisScheduler.enqueueContinuation(applicationContext)
        }

        return Result.success()
    }

    private fun shouldContinue(): Boolean =
        !isStopped &&
            !BassAnalysisRuntimeGate.playbackActive &&
            !isAppVisible()

    private fun isAppVisible(): Boolean = runCatching {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }.getOrDefault(false)

    private fun isThermallyConstrained(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val powerManager = applicationContext.getSystemService(PowerManager::class.java)
            ?: return false
        // Do not add decode/analysis load when the device is already warm or hot.
        return powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }

    private fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(
            applicationContext,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val MAX_TRACKS_PER_RUN = 2
        const val MIN_TRACK_DURATION_MS = 5_000L
    }
}
