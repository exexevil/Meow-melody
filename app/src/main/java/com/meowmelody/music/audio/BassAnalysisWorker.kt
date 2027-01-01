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
        val trackDao = database.trackDao()
        val store = BassProfileStore(applicationContext)

        // Page the visible library instead of loading every TrackEntity and metadata row into
        // memory. This is important on low-RAM phones with large music libraries.
        var offset = 0
        var processed = 0
        var hasMorePages = true

        while (hasMorePages && processed < MAX_TRACKS_PER_RUN) {
            if (!shouldContinue()) {
                if (!isStopped && (BassAnalysisRuntimeGate.playbackActive || isAppVisible())) {
                    return Result.retry()
                }
                throw CancellationException("Idle analysis stopped")
            }

            val page = withContext(Dispatchers.IO) {
                trackDao.getVisibleTracksPage(PAGE_SIZE, offset)
            }
            hasMorePages = page.size == PAGE_SIZE
            if (page.isEmpty()) break
            offset += page.size

            var pageHasUnprocessedRows = false
            for ((pageIndex, track) in page.withIndex()) {
                if (!shouldContinue()) {
                    if (!isStopped && (BassAnalysisRuntimeGate.playbackActive || isAppVisible())) {
                        return Result.retry()
                    }
                    throw CancellationException("Idle analysis stopped")
                }

                if (track.id <= 0L ||
                    track.durationMs < MIN_TRACK_DURATION_MS ||
                    (!track.contentUri.startsWith("content://") &&
                        !track.contentUri.startsWith("file://"))
                ) {
                    continue
                }

                val cached = withContext(Dispatchers.IO) {
                    store.readCached(track.id, track.dateModifiedSec, track.sizeBytes)
                }
                // Successful profiles remain valid until the track changes. Failed decodes
                // are suppressed temporarily, then become eligible for a fresh idle retry.
                if (cached != null && !cached.isUnavailableRetryDue(System.currentTimeMillis())) {
                    continue
                }

                val profile = try {
                    withContext(Dispatchers.IO) {
                        LocalAudioBassDecoder.analyze(applicationContext, track) {
                            shouldContinue()
                        }
                    } ?: BassAnalysisProfile.unavailable(track.id, track.dateModifiedSec, track.sizeBytes)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    BassAnalysisProfile.unavailable(track.id, track.dateModifiedSec, track.sizeBytes)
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
                if (processed >= MAX_TRACKS_PER_RUN) {
                    pageHasUnprocessedRows = pageIndex < page.lastIndex
                    break
                }
            }
            if (processed >= MAX_TRACKS_PER_RUN) {
                hasMorePages = hasMorePages || pageHasUnprocessedRows
                break
            }
        }

        // Continue if this batch stopped inside a page or there is another page.
        if (processed >= MAX_TRACKS_PER_RUN && hasMorePages) {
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
        const val PAGE_SIZE = 64
        const val MIN_TRACK_DURATION_MS = 5_000L
    }
}
