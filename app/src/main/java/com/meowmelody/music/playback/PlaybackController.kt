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
import com.meowmelody.music.audio.VisualizerConsumer
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.domain.AudioOutputTarget
import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.PlaybackHelpers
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
 * Lifecycle-safe, command-queued MediaController client communicating with [PlaybackService].
 *
 * Guarantees:
 * - Commands issued while connecting (e.g. cold-launch ACTION_VIEW or rapid taps) are queued
 *   in [PlaybackHelpers.PlaybackCommandQueue] with sequence tokens so stale requests never
 *   overwrite newer ones.
 * - Failed connection futures are cleared and retried cleanly instead of getting stuck.
 * - External URIs produce valid [Track] metadata entries so Now Playing and controls work.
 * - Playback errors surfaced from [PlaybackServiceBridge] are exposed via [metadataState].
 * - Low-frequency [metadataState] stays strictly separated from 300ms [progressState] ticks.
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
    private var externalTrackCache: Track? = null
    private var connectAttemptGeneration = 0L

    private val commandQueue = PlaybackHelpers.PlaybackCommandQueue()

    private var foregroundVisualizerWanted = false
    private var globalBackgroundWanted = false
    private var appParticlesWanted = false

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
            PlaybackServiceBridge.errorMessage.collect { msg ->
                if (msg != _metadataState.value.errorMessage) {
                    _metadataState.value = _metadataState.value.copy(errorMessage = msg)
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
        if (controller != null) return
        if (controllerFuture != null) return
        val attemptId = ++connectAttemptGeneration
        val connectTiming = PerformanceTiming.startAsync("Meow.Playback.controllerConnect")
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (attemptId != connectAttemptGeneration) {
                    PerformanceTiming.finish(connectTiming, "superseded")
                    return@addListener
                }
                val mediaController = try {
                    future.get()
                } catch (t: Throwable) {
                    PerformanceTiming.finish(connectTiming, "failed")
                    controllerFuture = null
                    controller = null
                    PlaybackServiceBridge.postError("Could not connect to playback service. Tap play to retry.")
                    return@addListener
                }
                controller = mediaController
                attachListener(mediaController)
                syncMetadataAndProgress()
                lastVisualizerCommandActive?.let { sendVisualizerActiveCommand(it) }
                flushPendingCommands()
                PerformanceTiming.finish(connectTiming)
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun ensureConnectedAndRun(tag: String, action: (MediaController) -> Unit) {
        val player = controller
        if (player != null) {
            action(player)
        } else {
            commandQueue.enqueueAction(tag) {
                controller?.let(action)
            }
            connect()
        }
    }

    private fun flushPendingCommands() {
        val player = controller ?: return
        val pending = commandQueue.drain()
        for (cmd in pending) {
            when (cmd) {
                is PlaybackHelpers.PendingCommand.PlayTracks -> {
                    val indexedTracks = cmd.trackIds.mapIndexedNotNull { index, id ->
                        cachedTrackMap[id]?.let { index to it }
                    }
                    if (indexedTracks.isNotEmpty()) {
                        val startEntry = indexedTracks.indexOfFirst { it.first >= cmd.startIndex }
                            .takeIf { it >= 0 } ?: indexedTracks.lastIndex
                        executePlayTracks(
                            player,
                            indexedTracks.map { it.second },
                            startEntry,
                            cmd.shuffle
                        )
                    }
                }
                is PlaybackHelpers.PendingCommand.PlaySingleUri -> {
                    executePlaySingleUri(player, Uri.parse(cmd.uri), cmd.title, cmd.artist)
                }
                is PlaybackHelpers.PendingCommand.RestoreQueue -> {
                    sendRestoreQueueCommand(player, cmd.queueId, cmd.autoPlay)
                }
                is PlaybackHelpers.PendingCommand.Action -> {
                    cmd.block()
                }
            }
        }
    }

    fun updateTrackCatalog(tracks: List<Track>) {
        cachedTrackMap = tracks.associateBy { it.id }
        if (controller != null) {
            syncMetadataAndProgress()
        }
    }

    fun dismissError() {
        PlaybackServiceBridge.clearError()
        if (_metadataState.value.errorMessage != null) {
            _metadataState.value = _metadataState.value.copy(errorMessage = null)
        }
    }

    fun setVisualizerActive(active: Boolean) {
        foregroundVisualizerWanted = active
        visualizerEngine.setConsumerActive(VisualizerConsumer.FOREGROUND_VISUALIZER, active)
        dispatchCombinedVisualizerDemand()
    }

    fun setGlobalBackgroundConsumerActive(active: Boolean) {
        globalBackgroundWanted = active
        visualizerEngine.setConsumerActive(VisualizerConsumer.GLOBAL_BACKGROUND, active)
        dispatchCombinedVisualizerDemand()
    }

    fun setAppParticlesConsumerActive(active: Boolean) {
        appParticlesWanted = active
        visualizerEngine.setConsumerActive(VisualizerConsumer.APP_PARTICLES, active)
        dispatchCombinedVisualizerDemand()
    }

    private fun dispatchCombinedVisualizerDemand() {
        val anyNeeded = foregroundVisualizerWanted || globalBackgroundWanted || appParticlesWanted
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
        val rawDur = player.duration
        val nextDur = if (rawDur > 0L) rawDur else currentTrackDuration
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
            val item = player.getMediaItemAt(idx)
            val id = item.mediaId.toLongOrNull()
            val resolved = if (id != null) {
                cachedTrackMap[id] ?: itemToFallbackTrack(item, id)
            } else {
                externalTrackCache?.takeIf { item.mediaId.startsWith("external_") }
                    ?: itemToFallbackTrack(item, item.mediaId.hashCode().toLong())
            }
            queue.add(resolved)
        }
        val currentItem = player.currentMediaItem
        val currentIdx = player.currentMediaItemIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        val currentTrack = when {
            currentItem == null -> null
            currentItem.mediaId.toLongOrNull() != null -> {
                val cid = currentItem.mediaId.toLong()
                cachedTrackMap[cid] ?: queue.getOrNull(currentIdx) ?: itemToFallbackTrack(currentItem, cid)
            }
            currentItem.mediaId.startsWith("external_") -> {
                externalTrackCache ?: itemToFallbackTrack(currentItem, currentItem.mediaId.hashCode().toLong())
            }
            else -> queue.getOrNull(currentIdx)
        }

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

    private fun itemToFallbackTrack(item: MediaItem, syntheticId: Long): Track {
        val meta = item.mediaMetadata
        return Track(
            id = syntheticId,
            contentUri = item.localConfiguration?.uri?.toString().orEmpty(),
            title = meta.title?.toString().orEmpty().ifBlank { "Audio File" },
            artist = meta.artist?.toString().orEmpty().ifBlank { "External Audio" },
            album = meta.albumTitle?.toString().orEmpty().ifBlank { "External" },
            albumId = -1L,
            artworkUri = meta.artworkUri?.toString()
        )
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false, sourceLabel: String = "Library") {
        if (tracks.isEmpty()) return
        val player = controller
        if (player == null) {
            commandQueue.enqueuePlayTracks(
                trackIds = tracks.map { it.id },
                startIndex = startIndex,
                shuffle = shuffle,
                sourceLabel = sourceLabel
            )
            connect()
            return
        }
        executePlayTracks(player, tracks, startIndex, shuffle)
    }

    private fun executePlayTracks(player: MediaController, tracks: List<Track>, startIndex: Int, shuffle: Boolean) =
        PerformanceTiming.measure("Meow.Playback.installTrackQueue") {
            externalTrackCache = null
            dismissError()
            val items = tracks.map { it.toMediaItem() }
            val safeIdx = startIndex.coerceIn(0, items.lastIndex)
            player.setMediaItems(items, safeIdx, 0L)
            player.shuffleModeEnabled = shuffle
            player.prepare()
            player.play()
            syncMetadataAndProgress()
        }

    fun playSingleUri(uri: Uri, title: String, artist: String = "External Audio") {
        val player = controller
        if (player == null) {
            commandQueue.enqueuePlaySingleUri(uri.toString(), title, artist)
            connect()
            return
        }
        executePlaySingleUri(player, uri, title, artist)
    }

    private fun executePlaySingleUri(player: MediaController, uri: Uri, title: String, artist: String) {
        dismissError()
        val idStr = "external_${uri.toString().hashCode()}"
        externalTrackCache = Track(
            id = idStr.hashCode().toLong(),
            contentUri = uri.toString(),
            title = title.ifBlank { "Audio File" },
            artist = artist,
            album = "External Audio",
            albumId = -1L
        )
        val item = MediaItem.Builder()
            .setMediaId(idStr)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.ifBlank { "Audio File" })
                    .setArtist(artist)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
        syncMetadataAndProgress()
    }

    fun restoreQueue(queue: NamedQueue, autoPlay: Boolean = false) {
        val player = controller
        if (player == null) {
            commandQueue.enqueueRestoreQueue(queue.id, autoPlay)
            connect()
            return
        }
        val indexedTracks = queue.trackIds.mapIndexedNotNull { index, id ->
            cachedTrackMap[id]?.let { index to it }
        }
        if (indexedTracks.isEmpty()) {
            sendRestoreQueueCommand(player, queue.id, autoPlay)
            return
        }
        externalTrackCache = null
        dismissError()
        val startEntry = indexedTracks.indexOfFirst { it.first >= queue.currentIndex }
            .takeIf { it >= 0 } ?: indexedTracks.lastIndex
        val startOriginalIndex = indexedTracks[startEntry].first
        val startPositionMs = if (startOriginalIndex == queue.currentIndex) {
            queue.currentPositionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        val items = indexedTracks.map { it.second.toMediaItem() }
        player.setMediaItems(items, startEntry, startPositionMs)
        player.shuffleModeEnabled = queue.isShuffled
        player.repeatMode = when (queue.repeatMode) {
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        }
        player.prepare()
        if (autoPlay) player.play() else player.pause()
        syncMetadataAndProgress()
    }

    fun restoreLastQueueIfIdle() {
        val player = controller
        if (player == null) {
            commandQueue.enqueueRestoreQueue(QueueRepository.ACTIVE_QUEUE_ID, autoPlay = false)
            connect()
            return
        }
        if (player.mediaItemCount == 0) {
            sendRestoreQueueCommand(player, QueueRepository.ACTIVE_QUEUE_ID, autoPlay = false)
        }
    }

    private fun sendRestoreQueueCommand(player: MediaController, queueId: String, autoPlay: Boolean) {
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_QUEUE_ID, queueId)
            putBoolean(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
        }
        player.sendCustomCommand(SessionCommand(PlaybackService.CMD_RESTORE_QUEUE, Bundle.EMPTY), args)
    }

    fun togglePlayPause() {
        ensureConnectedAndRun("togglePlayPause") { player ->
            if (player.isPlaying) {
                player.sendCustomCommand(SessionCommand(PlaybackService.CMD_FADE_PAUSE, Bundle.EMPTY), Bundle.EMPTY)
            } else {
                if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    player.prepare()
                }
                player.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.let {
            it.seekTo(positionMs.coerceAtLeast(0L))
            syncProgressOnly()
        }
    }

    fun next() {
        ensureConnectedAndRun("next") { player ->
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.play()
            }
        }
    }

    fun previous() {
        ensureConnectedAndRun("previous") { player ->
            if (player.currentPosition > 3000L) {
                player.seekTo(0L)
                syncProgressOnly()
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            } else {
                player.seekTo(0L)
            }
        }
    }

    fun toggleShuffle() {
        ensureConnectedAndRun("toggleShuffle") { player ->
            player.shuffleModeEnabled = !player.shuffleModeEnabled
            syncMetadataAndProgress()
        }
    }

    fun cycleRepeatMode() {
        ensureConnectedAndRun("cycleRepeatMode") { player ->
            player.repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            syncMetadataAndProgress()
        }
    }

    fun addNext(track: Track) {
        ensureConnectedAndRun("addNext") { player ->
            if (player.mediaItemCount == 0) {
                executePlayTracks(player, listOf(track), startIndex = 0, shuffle = false)
            } else {
                val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
                player.addMediaItem(insertAt, track.toMediaItem())
                syncMetadataAndProgress()
            }
        }
    }

    fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        ensureConnectedAndRun("addToQueue") { player ->
            if (player.mediaItemCount == 0) {
                executePlayTracks(player, tracks, startIndex = 0, shuffle = false)
            } else {
                player.addMediaItems(tracks.map { it.toMediaItem() })
                syncMetadataAndProgress()
            }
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
        externalTrackCache = null
        syncMetadataAndProgress()
    }

    fun setPlaybackSpeed(speed: Float, preservePitch: Boolean) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.playbackParameters = PlaybackParameters(clamped, if (preservePitch) 1.0f else clamped)
        syncMetadataAndProgress()
    }

    fun setDefaultSoundEnhancement(
        enabled: Boolean,
        outputTarget: AudioOutputTarget,
        eqBassMix: Float = 1f
    ) {
        ensureConnectedAndRun("defaultSoundEnhancement") { player ->
            val args = Bundle().apply {
                putBoolean(PlaybackService.EXTRA_DEFAULT_SOUND_ENHANCEMENT_ENABLED, enabled)
                putString(PlaybackService.EXTRA_DEFAULT_SOUND_ENHANCEMENT_OUTPUT, outputTarget.name)
                putFloat(PlaybackService.EXTRA_DEFAULT_SOUND_ENHANCEMENT_EQ_BASS_MIX, eqBassMix.coerceIn(0.55f, 1f))
            }
            player.sendCustomCommand(
                SessionCommand(PlaybackService.CMD_SET_DEFAULT_SOUND_ENHANCEMENT, Bundle.EMPTY),
                args
            )
        }
    }

    fun setBalanceAndMono(balance: Float, monoAudio: Boolean) {
        ensureConnectedAndRun("balanceMono") { player ->
            val args = Bundle().apply {
                putFloat(PlaybackService.EXTRA_STEREO_BALANCE, balance.coerceIn(-1f, 1f))
                putBoolean(PlaybackService.EXTRA_MONO_AUDIO, monoAudio)
            }
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_AUDIO_BALANCE, Bundle.EMPTY), args)
        }
    }

    fun setSleepTimerDuration(durationMs: Long) {
        ensureConnectedAndRun("sleepDuration") { player ->
            val args = Bundle().apply {
                putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.DURATION.name)
                putLong(PlaybackService.EXTRA_TIMER_DURATION_MS, durationMs)
            }
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
        }
    }

    fun setSleepTimerEndOfTrack() {
        ensureConnectedAndRun("sleepEot") { player ->
            val args = Bundle().apply {
                putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.END_OF_TRACK.name)
            }
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
        }
    }

    fun setSleepTimerTrackCount(count: Int) {
        ensureConnectedAndRun("sleepCount") { player ->
            val args = Bundle().apply {
                putString(PlaybackService.EXTRA_TIMER_MODE, SleepTimerMode.TRACK_COUNT.name)
                putInt(PlaybackService.EXTRA_TIMER_TRACK_COUNT, count)
            }
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
        }
    }

    fun cancelSleepTimer() {
        ensureConnectedAndRun("sleepCancel") { player ->
            player.sendCustomCommand(SessionCommand(PlaybackService.CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY), Bundle.EMPTY)
        }
    }

    fun release() {
        connectAttemptGeneration += 1L
        stopProgressTicker()
        commandQueue.clear()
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
