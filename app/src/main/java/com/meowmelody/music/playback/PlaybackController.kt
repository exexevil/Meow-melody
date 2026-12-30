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
import com.meowmelody.music.domain.PlaybackUiState
import com.meowmelody.music.domain.RepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single lifecycle-safe MediaController client communicating with PlaybackService.
 * Guarantees zero duplicate ExoPlayer instances inside Compose screens.
 */
class PlaybackController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var cachedTrackMap: Map<Long, Track> = emptyMap()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        scope.launch {
            PlaybackServiceBridge.sleepTimerState.collect { st ->
                _state.value = _state.value.copy(
                    sleepTimerMode = st.mode,
                    sleepTimerRemainingMs = st.remainingMs,
                    sleepTimerTracksRemaining = st.tracksRemaining
                )
            }
        }
        scope.launch {
            PlaybackServiceBridge.audioSessionId.collect { id ->
                _state.value = _state.value.copy(audioSessionId = id)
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
                    controller = future.get().also { attachListener(it) }
                    syncStateFromController()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun updateTrackCatalog(tracks: List<Track>) {
        cachedTrackMap = tracks.associateBy { it.id }
        syncStateFromController()
    }

    private fun attachListener(player: Player) {
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                syncStateFromController()
            }
        })
        startProgressTicker()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                val player = controller
                if (player != null && player.isPlaying) {
                    _state.value = _state.value.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = player.duration.coerceAtLeast(0L)
                    )
                }
                delay(250L)
            }
        }
    }

    private fun syncStateFromController() {
        val player = controller ?: return
        val count = player.mediaItemCount
        val queue = (0 until count).mapNotNull { idx ->
            val id = player.getMediaItemAt(idx).mediaId.toLongOrNull()
            id?.let { cachedTrackMap[it] }
        }
        val currentIdx = player.currentMediaItemIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        val currentTrack = player.currentMediaItem?.mediaId?.toLongOrNull()?.let { cachedTrackMap[it] }
            ?: queue.getOrNull(currentIdx)

        val repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }

        _state.value = _state.value.copy(
            currentTrack = currentTrack,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(currentTrack?.durationMs ?: 0L),
            repeatMode = repeatMode,
            isShuffled = player.shuffleModeEnabled,
            playbackSpeed = player.playbackParameters.speed,
            queue = queue,
            currentQueueIndex = currentIdx
        )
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
        syncStateFromController()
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
        syncStateFromController()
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
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
        syncStateFromController()
    }

    fun cycleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncStateFromController()
    }

    fun addNext(track: Track) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) {
            playTracks(listOf(track))
        } else {
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(insertAt, track.toMediaItem())
            syncStateFromController()
        }
    }

    fun addToQueue(tracks: List<Track>) {
        val player = controller ?: return
        if (tracks.isEmpty()) return
        if (player.mediaItemCount == 0) {
            playTracks(tracks)
        } else {
            player.addMediaItems(tracks.map { it.toMediaItem() })
            syncStateFromController()
        }
    }

    fun removeFromQueue(index: Int) {
        val player = controller ?: return
        if (index in 0 until player.mediaItemCount) {
            player.removeMediaItem(index)
            syncStateFromController()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val player = controller ?: return
        if (fromIndex in 0 until player.mediaItemCount && toIndex in 0 until player.mediaItemCount) {
            player.moveMediaItem(fromIndex, toIndex)
            syncStateFromController()
        }
    }

    fun clearQueue() {
        controller?.clearMediaItems()
        syncStateFromController()
    }

    fun setPlaybackSpeed(speed: Float, preservePitch: Boolean) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.playbackParameters = PlaybackParameters(clamped, if (preservePitch) 1.0f else clamped)
        syncStateFromController()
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
        progressJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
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
