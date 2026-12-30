package com.meowmelody.music.playback

import com.meowmelody.music.domain.SleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val remainingMs: Long = 0L,
    val tracksRemaining: Int = 0
)

class SleepTimerManager(
    private val scope: CoroutineScope,
    private val onVolumeScaleChanged: (Float) -> Unit,
    private val onTimerExpired: () -> Unit
) {
    private var timerJob: Job? = null
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startDuration(durationMs: Long) {
        cancel()
        if (durationMs <= 0L) return
        _state.value = SleepTimerState(mode = SleepTimerMode.DURATION, remainingMs = durationMs)
        timerJob = scope.launch {
            var remaining = durationMs
            val fadeWindowMs = 10_000L
            while (remaining > 0L) {
                delay(500L)
                remaining = (remaining - 500L).coerceAtLeast(0L)
                _state.value = SleepTimerState(mode = SleepTimerMode.DURATION, remainingMs = remaining)
                if (remaining <= fadeWindowMs) {
                    onVolumeScaleChanged((remaining.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f))
                } else {
                    onVolumeScaleChanged(1f)
                }
            }
            _state.value = SleepTimerState()
            onTimerExpired()
            onVolumeScaleChanged(1f)
        }
    }

    fun extendDuration(extraMs: Long) {
        val current = _state.value
        if (current.mode == SleepTimerMode.DURATION) {
            startDuration(current.remainingMs + extraMs)
        } else {
            startDuration(extraMs)
        }
    }

    fun startEndOfTrack() {
        cancel()
        _state.value = SleepTimerState(mode = SleepTimerMode.END_OF_TRACK, tracksRemaining = 1)
    }

    fun startTrackCount(count: Int) {
        cancel()
        if (count <= 0) return
        _state.value = SleepTimerState(mode = SleepTimerMode.TRACK_COUNT, tracksRemaining = count)
    }

    fun notifyTrackTransition() {
        val current = _state.value
        when (current.mode) {
            SleepTimerMode.END_OF_TRACK -> {
                _state.value = SleepTimerState()
                onTimerExpired()
            }
            SleepTimerMode.TRACK_COUNT -> {
                val left = current.tracksRemaining - 1
                if (left <= 0) {
                    _state.value = SleepTimerState()
                    onTimerExpired()
                } else {
                    _state.value = current.copy(tracksRemaining = left)
                }
            }
            else -> Unit
        }
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState()
        onVolumeScaleChanged(1f)
    }
}
