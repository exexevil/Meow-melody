package com.meowmelody.music.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.domain.PlaybackMetadataState
import com.meowmelody.music.domain.PlaybackProgressState
import com.meowmelody.music.domain.RepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lifecycle-safe MediaController client communicating with [PlaybackService].
 *
 * Splits low-frequency [metadataState] from high-frequency [progressState] so 300ms
 * seek-bar ticks NEVER recompose library lists, navigation bars, or the root scaffold.
 * Also pauses the progress polling coroutine automatically whenever playback pauses
 * or zero UI subscribers are observing progress.
 */
class PlaybackController(
    private val context: Context,
    private val visualizerEngine: AudioVisualizerEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var attachedListener: Player.Listener? = null
    private var progressJob: Job? = null
    private var cachedTrackMap: Map<Long, Track> = emptyMap()
    private var lastVisualizerCommandActive: Boolean? = null

    private val _metadataState = MutableStateFlow(PlaybackMetadataState())
    val metadataState: StateFlow<PlaybackMetadataState> = _metadataState.asStateFlow()

    private val _progressState = MutableStateFlow(PlaybackProgressState())
    val progressState: StateFlow<PlaybackProgressState> = _progressState.asStateFlow()

    init {
        scope.launch {
            PlaybackServiceBridge.sleepTimerState.collect { st ->
                val current = _metadataState.value
                if (current.sleepTimerMode != st.mode ||
                    current.sleepTimerRemainingMs != st.remainingMs ||
                    current.sleepTimerTracksRemaining != st.tracksRemaining
                ) {
                    _metadataState.value = current.copy(
                        sleepTimerMode = st.mode,
                        sleepTimerRemainingMs = st.remainingMs,
                        sleepTimerTracksRemaining = st.tracksRemaining
                    )
                }
            }
        }
        scope.launch {
            PlaybackServiceBridge.audioSessionId.collect { id ->
                if (_metadataState.value.audioSessionId != id) {
                    _metadataState.value = _metadataState.value.copy(audioSessionId = id)
                }
            }
        }
        scope.launch {
            visualizerEngine.status.collect { st ->
                if (_metadataState.value.visualizerStatus != st) {
                    _metadataState.value = _metadataState.value.copy(visualizerStatus = st)
                }
            }
        }
        // Automatically pause/resume the progress ticker based on active UI collectors
        scope.launch {
            _progressState.subscriptionCount.collect { count ->
                if (count > 0 && controller?.isPlaying == true) {
                    ensureProgressTicker()
                } else if (count == 0) {
                    stopProgressTicker()
                }
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val mediaController = future.get()
                    controller = mediaController
                    attachListener(mediaController)
                    syncMetadataAndProgress()
                    lastVisualizerCommandActive?.let { sendVisualizerActiveCommand(it) }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun updateTrackCatalog(tracks: List<Track>) {
        cachedTrackMap = tracks.associateBy { it.id }
        if (controller != null) {
            syncMetadataAndProgress()
        }
    }

    private var foregroundVisualizerWanted = false
    private var globalBackgroundWanted = false

    fun setVisualizerActive(active: Boolean) {
        foregroundVisualizerWanted = active
        visualizerEngine.setConsumerActive(
            com.meowmelody.music.audio.VisualizerConsumer.FOREGROUND_VISUALIZER,
            active
        )
        dispatchCombinedVisualizerDemand()
    }

    fun setGlobalBackgroundConsumerActive(active: Boolean) {
        globalBackgroundWanted = active
        visualizerEngine.setConsumerActive(
            com.meowmelody.music.audio.VisualizerConsumer.GLOBAL_BACKGROUND,
            active
        )
        dispatchCombinedVisualizerDemand()
    }

    private fun dispatchCombinedVisualizerDemand() {
        val anyNeeded = foregroundVisualizerWanted || globalBackgroundWanted
        if (lastVisualizerCommandActive == anyNeeded) return
        lastVisualizerCommandActive = anyNeeded
        sendVisualizerActiveCommand(anyNeeded)
    }

    private fun sendVisualizerActiveCommand(active: Boolean) {
        val player = controller ?: return
        val args = Bundle().apply { putBoolean(PlaybackService.EXTRA_VISUALIZER_ACTIVE, active) }
        player.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_VISUALIZER_ACTIVE, Bundle.EMPTY), args)
    }

    private fun attachListener(player: Player) {
        attachedListener?.let { player.removeListener(it) }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                syncMetadataAndProgress()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                visualizerEngine.setPlaying(isPlaying)
                if (isPlaying && _progressState.subscriptionCount.value > 0) {
                    ensureProgressTicker()
                } else {
                    stopProgressTicker()
                    syncProgressOnly()
                }
            }
        }
        attachedListener = listener
        player.addListener(listener)
    }

    private fun ensureProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val player = controller
                if (player == null || !player.isPlaying || _progressState.subscriptionCount.value == 0) {
                    break
                }
                syncProgressOnly()
                delay(300L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun syncProgressOnly() {
        val player = controller ?: return
        val currentTrackDuration = _metadataState.value.currentTrack?.durationMs ?: 0L
        val nextPos = player.currentPosition.coerceAtLeast(0L)
        val nextDur = player.duration.coerceAtLeast(currentTrackDuration)
        val cur = _progressState.value
        if (cur.positionMs != nextPos || cur.durationMs != nextDur) {
            _progressState.value = PlaybackProgressState(positionMs = nextPos, durationMs = nextDur)
        }
    }

    private fun syncMetadataAndProgress() {
        val player = controller ?: return
        val count = player.mediaItemCount
        val queue = ArrayList<Track>(count)
        for (idx in 0 until count) {
            val id = player.getMediaItemAt(idx).mediaId.toLongOrNull()
            if (id != null) {
                cachedTrackMap[id]?.let { queue.add(it) }
            }
        }
        val currentIdx = player.currentMediaItemIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        val currentTrack = player.currentMediaItem?.mediaId?.toLongOrNull()?.let { cachedTrackMap[it] }
            ?: queue.getOrNull(currentIdx)

        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }

        val prev = _metadataState.value
        val next = prev.copy(
            currentTrack = currentTrack,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            repeatMode = repeatMode,
            isShuffled = player.shuffleModeEnabled,
            playbackSpeed = player.playbackParameters.speed,
            queue = queue,
            currentQueueIndex = currentIdx
        )
        if (next != prev) {
            _metadataState.value = next
        }
        syncProgressOnly()

        if (player.isPlaying && _progressState.subscriptionCount.value > 0) {
            ensureProgressTicker()
        } else {
            stopProgressTicker()
        }
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val player = controller ?: run {
            connect()
            return
        }
        val items = tracks.map { it.toMediaItem() }
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.shuffleModeEnabled = shuffle
        player.prepare()
        player.play()
        syncMetadataAndProgress()
    }

    fun playSingleUri(uri: Uri, title: String) {
        val player = controller ?: return
        val item = MediaItem.Builder()
            .setMediaId("external_${uri.hashCode()}")
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    fun togglePlayPause() {
        val player = controller ?: return
        if (player.isPlaying) {
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_FADE_PAUSE, Bundle.EMPTY), Bundle.EMPTY)
        } else {
            player.prepare()
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        syncProgressOnly()
    }

    fun next() {
        val player = controller ?: return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        }
    }

    fun previous() {
        val player = controller ?: return
        if (player.currentPosition > 3000L) {
            player.seekTo(0L)
            syncProgressOnly()
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
        syncMetadataAndProgress()
    }

    fun cycleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncMetadataAndProgress()
    }

    fun addNext(track: Track) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) {
            playTracks(listOf(track))
        } else {
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(insertAt, track.toMediaItem())
            syncMetadataAndProgress()
        }
    }

    fun addToQueue(tracks: List<Track>) {
        val player = controller ?: return
        if (tracks.isEmpty()) return
        if (player.mediaItemCount == 0) {
            playTracks(tracks)
        } else {
            player.addMediaItems(tracks.map { it.toMediaItem() })
            syncMetadataAndProgress()
        }
    }

    fun removeFromQueue(index: Int) {
        val player = controller ?: return
        if (index in 0 until player.mediaItemCount) {
            player.removeMediaItem(index)
            syncMetadataAndProgress()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val player = controller ?: return
        if (fromIndex in 0 until player.mediaItemCount && toIndex in 0 until player.mediaItemCount) {
            player.moveMediaItem(fromIndex, toIndex)
            syncMetadataAndProgress()
        }
    }

    fun clearQueue() {
        controller?.clearMediaItems()
        syncMetadataAndProgress()
    }

    fun setPlaybackSpeed(speed: Float, preservePitch: Boolean) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.playbackParameters = PlaybackParameters(clamped, if (preservePitch) 1.0f else clamped)
        syncMetadataAndProgress()
    }

    fun setSleepTimerDuration(durationMs: Long) {
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.DURATION.name)
            putLong(PlaybackService.EXTRA_TIMER_DURATION_MS, durationMs)
        }
        controller?.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
    }

    fun setSleepTimerEndOfTrack() {
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.END_OF_TRACK.name)
        }
        controller?.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
    }

    fun setSleepTimerTrackCount(count: Int) {
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.TRACK_COUNT.name)
            putInt(PlaybackService.EXTRA_TIMER_TRACK_COUNT, count)
        }
        controller?.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
    }

    fun cancelSleepTimer() {
        controller?.sendCustomCommand(SessionCommand(PlaybackService.CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun release() {
        stopProgressTicker()
        attachedListener?.let { listener ->
            controller?.removeListener(listener)
        }
        attachedListener = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        scope.cancel()
    }

    private fun Track.toMediaItem(): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist.ifBlank { artist })
            .setArtworkUri(artworkUri?.let { Uri.parse(it) })
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(meta)
            .build()
    }
}
