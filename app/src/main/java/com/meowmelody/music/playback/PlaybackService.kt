package com.meowmelody.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.meowmelody.music.MainActivity
import com.meowmelody.music.MeowMelodyApp
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.audio.DefaultSoundEnhancementProcessor
import com.meowmelody.music.audio.BassAnalysisRuntimeGate
import com.meowmelody.music.audio.BassAnalysisScheduler
import com.meowmelody.music.audio.BassProfileStore
import com.meowmelody.music.ai.SmartLocalSearchParser
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.data.toDomain
import com.meowmelody.music.audio.BalanceAndMonoAudioProcessor
import com.meowmelody.music.domain.AudioOutputTarget
import com.meowmelody.music.domain.PlaybackHelpers
import com.meowmelody.music.domain.PlaybackPrefs
import com.meowmelody.music.domain.PlaybackVolumeMath
import com.meowmelody.music.domain.RepeatMode
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.widgets.BaseMeowMelodyWidgetProvider
import com.meowmelody.music.widgets.WidgetSnapshot
import com.meowmelody.music.widgets.WidgetStateStore
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

/**
 * Singleton background playback engine built on Jetpack Media3 MediaLibraryService + ExoPlayer.
 *
 * Architecture highlights:
 * - Zero volume normalization / ReplayGain: outputs faithful audio with optional user EQ/effects.
 * - Real [BalanceAndMonoAudioProcessor] + read-only [TeeAudioProcessor] in both decks.
 * - Preserves battery-friendly audio offload only when neither PCM visualization nor speaker VBE needs PCM.
 * - Explicit [PlaybackHelpers.CrossfadeStateMachine] with cancellation-safe `finally` cleanup.
 * - Meaningful listening threshold via [PlaybackHelpers.PlayCountTracker] (ignores rapid skips).
 * - Media3 playback resumption with saved-queue restoration and offline voice-search resolution.
 * - Bounded-retry error handling with user-friendly error messages via [PlaybackServiceBridge].
 * - Debounced active queue snapshot persistence in Room.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // Library queue generation runs on a dedicated low-priority worker, never the playback/UI thread.
    private val endlessQueueDispatcher = Executors.newSingleThreadExecutor { task ->
        Thread(task, "Meow-EndlessQueue").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
        }
    }.asCoroutineDispatcher()

    private lateinit var appContainer: com.meowmelody.music.core.AppContainer
    private lateinit var player: ExoPlayer
    private lateinit var visualizerEngine: AudioVisualizerEngine
    private lateinit var queueRepository: QueueRepository
    private val mainBalanceProcessor = BalanceAndMonoAudioProcessor()
    private val crossfadeBalanceProcessor = BalanceAndMonoAudioProcessor()
    private val mainSoundEnhancementProcessor = DefaultSoundEnhancementProcessor()
    private val crossfadeSoundEnhancementProcessor = DefaultSoundEnhancementProcessor()
    private val bassProfileStore by lazy { BassProfileStore(applicationContext) }
    private var crossfadeDeckPlayer: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var sleepTimerManager: SleepTimerManager

    private val crossfadeMachine = PlaybackHelpers.CrossfadeStateMachine()
    private val playCountTracker = PlaybackHelpers.PlayCountTracker()

    private var fadeJob: Job? = null
    private var crossfadeMonitorJob: Job? = null
    private var activeCrossfadeJob: Job? = null
    private var playCountTickerJob: Job? = null
    private var snapshotSaveJob: Job? = null
    private var queuePositionSnapshotJob: Job? = null

    private var currentPrefs = PlaybackPrefs()
    private var playbackPrefsLoaded = false
    private var isEndlessQueue = false
    private var endlessInternalPlaylistMutation = false
    private var endlessRestorePending = false
    private var endlessManagedQueueIds: List<String>? = null
    private var endlessRequestGeneration = 0L
    private var endlessSeedTargetMediaId: String? = null
    private var endlessSeedJob: Job? = null
    private var endlessRefreshJob: Job? = null
    private var endlessQueueTimerJob: Job? = null
    private var preparedEndlessQueue: List<MediaItem>? = null
    private var endlessQueueRefreshDue = false
    private var endlessQueueElapsedMs = 0L
    private var sleepVolumeScale = 1f
    private var baseUserVolume = 1f
    private var fadeVolumeScale = 1f
    private var visualizerRequestedActive = false
    private var defaultSoundEnhancementEnabled = true
    private var defaultSoundEnhancementOutput = AudioOutputTarget.SPEAKER
    private var hasPausedOnceThisSession = false
    private var consecutiveErrorCount = 0
    private var lastRetriedMediaId: String? = null

    private val becomingNoisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY &&
                currentPrefs.pauseOnHeadphoneDisconnect &&
                ::player.isInitialized
            ) {
                cancelActiveCrossfade("noisy_disconnect")
                if (player.isPlaying) {
                    player.pause()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as MeowMelodyApp).container
        appContainer = container
        visualizerEngine = container.visualizerEngine
        queueRepository = container.queueRepository

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(
            this,
            createAudioRenderersFactory(
                mainBalanceProcessor,
                mainSoundEnhancementProcessor,
                visualizerEngine.mainBufferSink
            )
        )
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        PlaybackServiceBridge.updatePlaybackVolume(baseUserVolume)

        // Default to battery-friendly audio offload preference until visualizer UI opens
        applyAudioOffloadPreference(visualizerNeedsPcm = false)

        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        sleepTimerManager = SleepTimerManager(
            scope = serviceScope,
            onVolumeScaleChanged = { scale ->
                sleepVolumeScale = scale
                applyEffectiveVolume()
            },
            onTimerExpired = {
                cancelActiveCrossfade("sleep_timer")
                fadeOutAndPause()
            }
        )

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId > 0) {
                    container.audioEffectsManager.attachToSession(audioSessionId)
                    PlaybackServiceBridge.updateAudioSessionId(audioSessionId)
                } else {
                    container.audioEffectsManager.detachFromSession()
                    PlaybackServiceBridge.updateAudioSessionId(0)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateMainBassProfile(mediaItem)
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    cancelActiveCrossfade("manual_transition")
                }
                // A repeat transition is still a completed track boundary: end-of-track
                // and track-count sleep timers must advance even in repeat-one/repeat-all mode.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                ) {
                    sleepTimerManager.notifyTrackTransition()
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    // When gapless is explicitly disabled, perform a crisp reset fade boundary
                    if (!currentPrefs.gaplessPlayback && currentPrefs.crossfadeDurationMs <= 0 && !crossfadeMachine.isActive) {
                        animatePlayerVolume(from = 0.0f, to = 1f, durationMs = 220)
                    }
                }
                consecutiveErrorCount = 0
                // A retry is scoped to one playback of one track; allow a fresh retry after
                // the queue advances or the same track is intentionally played again.
                lastRetriedMediaId = null
                val trackId = mediaItem?.mediaId?.toLongOrNull()
                if (trackId != null) {
                    val durMs = player.duration.takeIf { it > 0L } ?: 0L
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                        playCountTracker.onTrackRepeated(trackId, durMs)
                    } else {
                        playCountTracker.onTrackStarted(trackId, durMs)
                    }
                } else {
                    playCountTracker.clear()
                }
                updateWidgetsFromPlayer()
                scheduleCrossfadeMonitor()
                scheduleQueueSnapshotSave()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && crossfadeMachine.isActive) {
                    cancelActiveCrossfade("user_seek")
                }
                if (reason == Player.DISCONTINUITY_REASON_REMOVE || reason == Player.DISCONTINUITY_REASON_SKIP) {
                    scheduleQueueSnapshotSave()
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return

                if (crossfadeMachine.isActive) {
                    cancelActiveCrossfade("queue_replaced")
                }

                when {
                    endlessInternalPlaylistMutation -> Unit
                    endlessRestorePending -> {
                        // Reconcile the restored snapshot with the full library before playback.
                        // The saved elapsed counter remains intact during this expansion.
                        endlessRestorePending = false
                        if (isEndlessQueue && currentPrefs.endlessPlayback && player.mediaItemCount > 0) {
                            beginEndlessQueueFromCurrentPlaylist(preserveElapsed = true)
                        } else if (player.mediaItemCount == 0) {
                            resetEndlessQueueState(clearPersistedElapsed = false)
                        }
                    }
                    isEndlessQueue && endlessManagedQueueIds == currentQueueMediaIds() -> Unit
                    else -> handleExternalPlaylistChange()
                }
                scheduleQueueSnapshotSave()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                crossfadeDeckPlayer?.repeatMode = repeatMode
                if (isEndlessQueue && currentPrefs.endlessPlayback) {
                    val canFinishCurrentQueue = PlaybackHelpers.hasPreparedEndlessQueue(
                        refreshDue = endlessQueueRefreshDue,
                        preparedTrackCount = preparedEndlessQueue?.size ?: 0
                    )
                    val requiredMode = when {
                        canFinishCurrentQueue -> Player.REPEAT_MODE_OFF
                        player.mediaItemCount <= 1 -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_ALL
                    }
                    if (repeatMode != requiredMode) player.repeatMode = requiredMode
                }
                scheduleCrossfadeMonitor()
                scheduleQueueSnapshotSave()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                crossfadeDeckPlayer?.shuffleModeEnabled = shuffleModeEnabled
                scheduleCrossfadeMonitor()
                scheduleQueueSnapshotSave()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    val resumePlayback = player.playWhenReady
                    val sleepState = sleepTimerManager.state.value
                    val sleepTimerExpiresAtBoundary = when (sleepState.mode) {
                        SleepTimerMode.END_OF_TRACK -> true
                        SleepTimerMode.TRACK_COUNT -> sleepState.tracksRemaining <= 1
                        else -> false
                    }
                    sleepTimerManager.notifyTrackTransition()
                    cancelActiveCrossfade("playback_ended")
                    stopPlayCountTicker()

                    if (isEndlessQueue && currentPrefs.endlessPlayback &&
                        !sleepTimerExpiresAtBoundary && player.mediaItemCount > 0
                    ) {
                        val canInstallPreparedQueue = PlaybackHelpers.hasPreparedEndlessQueue(
                            refreshDue = endlessQueueRefreshDue,
                            preparedTrackCount = preparedEndlessQueue?.size ?: 0
                        )
                        if (canInstallPreparedQueue) {
                            replaceEndlessQueueAfterCompletion(resumePlayback)
                        } else {
                            // Keep the current queue cycling if the successor is not ready yet.
                            player.repeatMode = if (player.mediaItemCount <= 1) {
                                Player.REPEAT_MODE_ONE
                            } else {
                                Player.REPEAT_MODE_ALL
                            }
                            player.seekToDefaultPosition(0)
                            if (endlessQueueRefreshDue) prepareNextEndlessQueue()
                            if (resumePlayback) player.play() else player.pause()
                        }
                        updateWidgetsFromPlayer()
                        return
                    }
                } else if (playbackState == Player.STATE_IDLE) {
                    cancelActiveCrossfade("playback_stopped")
                    stopPlayCountTicker()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                visualizerEngine.setPlaying(isPlaying)
                BassAnalysisRuntimeGate.playbackActive = isPlaying
                if (!isPlaying) {
                    endlessQueueTimerJob?.cancel()
                    endlessQueueTimerJob = null
                    if (isEndlessQueue) persistEndlessQueueElapsed(endlessQueueElapsedMs)
                    serviceScope.launch(Dispatchers.IO) {
                        runCatching {
                            BassAnalysisScheduler.enqueueWhenPlaybackStops(this@PlaybackService)
                        }
                    }
                    hasPausedOnceThisSession = true
                    cancelActiveCrossfade("paused")
                    stopPlayCountTicker()
                    stopQueuePositionSnapshotTicker()
                    scheduleQueueSnapshotSave()
                } else {
                    PlaybackServiceBridge.clearError()
                    val fadeMs = if (hasPausedOnceThisSession) {
                        currentPrefs.fadeInOnResumeMs
                    } else {
                        currentPrefs.fadeInOnPlayMs
                    }
                    if (fadeMs > 0 && !crossfadeMachine.isActive) {
                        animatePlayerVolume(from = 0.08f, to = 1f, durationMs = fadeMs)
                    }
                    startPlayCountTicker(container)
                    startQueuePositionSnapshotTicker()
                    if (isEndlessQueue) startEndlessQueueTimer()
                    scheduleCrossfadeMonitor()
                }
                updateWidgetsFromPlayer()
            }

            override fun onPlayerError(error: PlaybackException) {
                cancelActiveCrossfade("player_error")
                val currentItem = player.currentMediaItem
                val title = currentItem?.mediaMetadata?.title?.toString().orEmpty()
                val classified = PlaybackHelpers.classifyPlaybackError(
                    errorCode = error.errorCode,
                    trackTitle = title,
                    message = error.message
                )
                PlaybackServiceBridge.postError(classified.userMessage)

                val mediaId = currentItem?.mediaId
                if (classified.retryable && mediaId != null && mediaId != lastRetriedMediaId && consecutiveErrorCount < 1) {
                    lastRetriedMediaId = mediaId
                    consecutiveErrorCount += 1
                    player.prepare()
                    player.play()
                    return
                }

                consecutiveErrorCount += 1
                if (classified.shouldSkipToNext && consecutiveErrorCount <= MAX_CONSECUTIVE_ERRORS && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    player.stop()
                    stopPlayCountTicker()
                }
            }
        })

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, SessionCallback())
            .setSessionActivity(sessionActivityIntent)
            .build()

        serviceScope.launch {
            container.preferences.customizationFlow.collect { state ->
                val wasEndlessEnabled = currentPrefs.endlessPlayback
                currentPrefs = state.playbackPrefs
                playbackPrefsLoaded = true
                if (!currentPrefs.endlessPlayback) {
                    if (isEndlessQueue || endlessSeedJob?.isActive == true) {
                        disableEndlessQueue()
                    }
                } else if (!wasEndlessEnabled || !isEndlessQueue) {
                    if (player.mediaItemCount > 0) {
                        beginEndlessQueueFromCurrentPlaylist()
                    }
                } else if (isEndlessQueue) {
                    startEndlessQueueTimer()
                }
                mainBalanceProcessor.updateSettings(currentPrefs.stereoBalance, currentPrefs.monoAudio)
                crossfadeBalanceProcessor.updateSettings(currentPrefs.stereoBalance, currentPrefs.monoAudio)

                val speed = currentPrefs.playbackSpeed.coerceIn(0.5f, 2.0f)
                val targetParams = PlaybackParameters(
                    speed,
                    if (currentPrefs.preservePitch) 1.0f else speed
                )
                if (player.playbackParameters != targetParams) {
                    player.playbackParameters = targetParams
                }
                crossfadeDeckPlayer?.playbackParameters = targetParams
                scheduleCrossfadeMonitor()
            }
        }

        serviceScope.launch {
            val sid = player.audioSessionId
            if (sid > 0) {
                container.audioEffectsManager.attachToSession(sid)
                PlaybackServiceBridge.updateAudioSessionId(sid)
            }
        }

        serviceScope.launch {
            sleepTimerManager.state.collect { st ->
                PlaybackServiceBridge.updateSleepTimerState(st)
            }
        }
    }

    /**
     * A selected song, album, folder, search result, or playlist keeps its original order.
     * Endless Playback appends every other visible local track exactly once, using the
     * player's existing shuffle state without enabling or regenerating shuffle itself.
     */
    private fun handleExternalPlaylistChange() {
        val singleMediaId = player.currentMediaItem?.mediaId
        if (player.mediaItemCount == 1 &&
            singleMediaId != null &&
            endlessSeedTargetMediaId == singleMediaId &&
            endlessSeedJob?.isActive == true
        ) return

        endlessRequestGeneration++
        endlessSeedJob?.cancel()
        endlessRefreshJob?.cancel()
        endlessSeedTargetMediaId = null
        preparedEndlessQueue = null
        endlessQueueRefreshDue = false

        if (isEndlessQueue) {
            resetEndlessQueueState(clearPersistedElapsed = true, updatePlayerRepeatMode = true)
        }
        if (currentPrefs.endlessPlayback && player.mediaItemCount > 0) {
            beginEndlessQueueFromCurrentPlaylist()
        }
    }

    private fun beginEndlessQueueFromCurrentPlaylist(preserveElapsed: Boolean = false) {
        if (!::player.isInitialized || !currentPrefs.endlessPlayback || player.mediaItemCount == 0) return

        val queuedIdsAtStart = currentQueueMediaIds()
        if (isEndlessQueue && endlessManagedQueueIds == queuedIdsAtStart) {
            startEndlessQueueTimer()
            if (endlessQueueRefreshDue) prepareNextEndlessQueue()
            return
        }

        endlessRequestGeneration++
        val generation = endlessRequestGeneration
        endlessSeedJob?.cancel()
        endlessRefreshJob?.cancel()
        endlessQueueTimerJob?.cancel()
        endlessSeedTargetMediaId = player.currentMediaItem?.mediaId
            .takeIf { player.mediaItemCount == 1 }
        preparedEndlessQueue = null

        if (!preserveElapsed) {
            endlessQueueRefreshDue = false
            endlessQueueElapsedMs = 0L
            persistEndlessQueueElapsed(0L)
        }

        isEndlessQueue = true
        endlessManagedQueueIds = queuedIdsAtStart
        // A one-item queue repeats safely while the library is scanned; larger source queues
        // keep playing in order while their missing library tracks are appended in the background.
        player.repeatMode = if (player.mediaItemCount <= 1) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_ALL
        }

        val queuedUrisAtStart = currentQueueMediaUris()
        endlessSeedJob = serviceScope.launch {
            val libraryItems = try {
                PerformanceTiming.measureSuspend("Meow.Playback.endlessSeed") {
                    withContext(endlessQueueDispatcher) { buildVisibleLibraryMediaItems() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }

            if (generation != endlessRequestGeneration ||
                !currentPrefs.endlessPlayback ||
                currentQueueMediaIds() != queuedIdsAtStart
            ) return@launch

            val additionalIds = PlaybackHelpers.additionalLibraryTrackIds(
                currentQueueTrackIds = queuedIdsAtStart,
                libraryTrackIds = libraryItems.map { it.mediaId }
            ).toHashSet()
            val additions = libraryItems.filter { item ->
                val itemUri = item.localConfiguration?.uri?.toString()
                item.mediaId in additionalIds &&
                    (itemUri == null || itemUri !in queuedUrisAtStart)
            }.distinctBy { it.mediaId }

            if (additions.isNotEmpty()) {
                endlessInternalPlaylistMutation = true
                try {
                    player.addMediaItems(additions)
                } finally {
                    endlessInternalPlaylistMutation = false
                }
            }

            endlessManagedQueueIds = currentQueueMediaIds()
            endlessSeedTargetMediaId = null
            player.repeatMode = if (player.mediaItemCount <= 1) {
                Player.REPEAT_MODE_ONE
            } else {
                Player.REPEAT_MODE_ALL
            }
            startEndlessQueueTimer()
            if (endlessQueueRefreshDue) prepareNextEndlessQueue()
            scheduleQueueSnapshotSave()
        }
    }

    private suspend fun buildVisibleLibraryMediaItems(): List<MediaItem> {
        val dao = appContainer.database.trackDao()
        val items = ArrayList<MediaItem>()
        var offset = 0

        while (true) {
            val page = dao.getVisibleTracksPage(ENDLESS_LIBRARY_PAGE_SIZE, offset)
            if (page.isEmpty()) break
            val metadataById = dao.getUserMetaByTrackIds(page.map { it.id })
                .associateBy { it.trackId }

            for (entity in page) {
                val track = entity.toDomain(metadataById[entity.id])
                if (!track.isHidden && track.contentUri.isNotBlank()) {
                    items += entity.toEndlessMediaItem(track)
                }
            }

            offset += page.size
            if (page.size < ENDLESS_LIBRARY_PAGE_SIZE) break
            // Let other background work run between database pages on large libraries.
            yield()
        }
        return items.distinctBy { it.mediaId }
    }

    private fun com.meowmelody.music.data.TrackEntity.toEndlessMediaItem(
        track: com.meowmelody.music.domain.Track
    ): MediaItem {
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setAlbumArtist(track.albumArtist.ifBlank { track.artist })
                    .setGenre(track.genre)
                    .setArtworkUri(track.artworkUri?.let(Uri::parse))
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private fun currentQueueMediaIds(): List<String> {
        if (!::player.isInitialized || player.mediaItemCount == 0) return emptyList()
        return List(player.mediaItemCount) { index -> player.getMediaItemAt(index).mediaId }
    }

    private fun currentQueueMediaUris(): Set<String> {
        if (!::player.isInitialized || player.mediaItemCount == 0) return emptySet()
        val uris = HashSet<String>(player.mediaItemCount)
        repeat(player.mediaItemCount) { index ->
            player.getMediaItemAt(index).localConfiguration?.uri?.toString()?.let(uris::add)
        }
        return uris
    }

    private fun startEndlessQueueTimer() {
        if (!isEndlessQueue || !currentPrefs.endlessPlayback ||
            !player.isPlaying || endlessQueueTimerJob?.isActive == true
        ) return
        if (player.mediaItemCount <= 1) return

        endlessQueueTimerJob = serviceScope.launch {
            var lastTickMs = SystemClock.elapsedRealtime()
            var lastPersistedMs = endlessQueueElapsedMs
            while (isActive && isEndlessQueue && currentPrefs.endlessPlayback) {
                delay(5_000L)
                val now = SystemClock.elapsedRealtime()
                if (player.isPlaying) {
                    endlessQueueElapsedMs += (now - lastTickMs).coerceAtLeast(0L)
                }
                lastTickMs = now

                if (!endlessQueueRefreshDue &&
                    endlessQueueElapsedMs >= ENDLESS_QUEUE_REFRESH_INTERVAL_MS
                ) {
                    endlessQueueRefreshDue = true
                    prepareNextEndlessQueue()
                }

                if (endlessQueueElapsedMs - lastPersistedMs >= ENDLESS_QUEUE_PERSIST_INTERVAL_MS) {
                    persistEndlessQueueElapsed(endlessQueueElapsedMs)
                    lastPersistedMs = endlessQueueElapsedMs
                }
            }
        }
    }

    private fun prepareNextEndlessQueue() {
        if (!isEndlessQueue || !currentPrefs.endlessPlayback ||
            !endlessQueueRefreshDue || preparedEndlessQueue != null ||
            endlessRefreshJob?.isActive == true
        ) return

        val generation = endlessRequestGeneration
        endlessRefreshJob = serviceScope.launch {
            val items = runCatching {
                PerformanceTiming.measureSuspend("Meow.Playback.endlessRefresh") {
                    withContext(endlessQueueDispatcher) { buildVisibleLibraryMediaItems() }
                }
            }.getOrDefault(emptyList())

            if (generation != endlessRequestGeneration ||
                !isEndlessQueue || !currentPrefs.endlessPlayback
            ) return@launch

            if (items.isNotEmpty()) {
                preparedEndlessQueue = items
                // End the current cycle naturally once a successor is ready. This also
                // turns off REPEAT_ONE for a single-track source queue.
                player.repeatMode = Player.REPEAT_MODE_OFF
            }
            // If no visible music remains, keep the existing repeat queue running.
        }
    }

    private fun replaceEndlessQueueAfterCompletion(resumePlayback: Boolean) {
        val nextItems = preparedEndlessQueue
            ?.takeIf {
                PlaybackHelpers.hasPreparedEndlessQueue(endlessQueueRefreshDue, it.size)
            }
            ?: return

        val keepShuffle = player.shuffleModeEnabled
        endlessQueueElapsedMs = 0L
        endlessQueueRefreshDue = false
        preparedEndlessQueue = null
        endlessRefreshJob = null

        endlessInternalPlaylistMutation = true
        try {
            PerformanceTiming.measure("Meow.Playback.endlessCycleInstall") {
                // The prior queue is already at STATE_ENDED. Install the next library cycle
                // at its default position, rather than seeking a just-started repeated track.
                player.setMediaItems(nextItems, 0, C.TIME_UNSET)
                player.shuffleModeEnabled = keepShuffle
                endlessManagedQueueIds = currentQueueMediaIds()
                player.repeatMode = if (player.mediaItemCount <= 1) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_ALL
                }
                player.prepare()
                if (resumePlayback) player.play() else player.pause()
            }
        } finally {
            endlessInternalPlaylistMutation = false
        }

        endlessSeedTargetMediaId = null
        persistEndlessQueueElapsed(0L)
        scheduleQueueSnapshotSave()
    }

    private fun persistEndlessQueueElapsed(elapsedMs: Long) {
        serviceScope.launch(Dispatchers.IO) {
            runCatching { appContainer.preferences.saveEndlessQueueElapsedMs(elapsedMs) }
        }
    }

    private fun resetEndlessQueueState(
        clearPersistedElapsed: Boolean,
        updatePlayerRepeatMode: Boolean = false
    ) {
        endlessRequestGeneration++
        endlessSeedJob?.cancel()
        endlessRefreshJob?.cancel()
        endlessQueueTimerJob?.cancel()
        endlessSeedTargetMediaId = null
        preparedEndlessQueue = null
        endlessQueueRefreshDue = false
        endlessQueueElapsedMs = 0L
        endlessManagedQueueIds = null
        isEndlessQueue = false
        endlessRestorePending = false

        if (updatePlayerRepeatMode && ::player.isInitialized &&
            (player.repeatMode == Player.REPEAT_MODE_ALL || player.repeatMode == Player.REPEAT_MODE_ONE)
        ) {
            player.repeatMode = Player.REPEAT_MODE_OFF
        }
        if (clearPersistedElapsed) persistEndlessQueueElapsed(0L)
    }

    private fun disableEndlessQueue() {
        resetEndlessQueueState(
            clearPersistedElapsed = true,
            updatePlayerRepeatMode = true
        )
    }

    private fun startPlayCountTicker(container: com.meowmelody.music.core.AppContainer) {
        if (playCountTickerJob?.isActive == true) return
        playCountTickerJob = serviceScope.launch {
            var lastMs = System.currentTimeMillis()
            while (isActive && player.isPlaying) {
                delay(1_000L)
                val now = System.currentTimeMillis()
                val delta = (now - lastMs).coerceAtLeast(0L)
                lastMs = now
                if (!player.isPlaying) break
                val dur = player.duration.takeIf { it > 0L } ?: 0L
                // If duration arrived late from decoder, keep tracker aware
                val trackId = player.currentMediaItem?.mediaId?.toLongOrNull()
                if (trackId != null && !playCountTracker.isCounted()) {
                    val thresholdHitId = playCountTracker.onPlayingTick(delta)
                    if (thresholdHitId != null) {
                        serviceScope.launch(Dispatchers.IO) {
                            container.database.trackDao().recordVerifiedPlay(thresholdHitId, now)
                        }
                    }
                } else if (trackId == null && dur >= 0L) {
                    playCountTracker.clear()
                }
            }
        }
    }

    private fun stopPlayCountTicker() {
        playCountTickerJob?.cancel()
        playCountTickerJob = null
    }

    private fun startQueuePositionSnapshotTicker() {
        if (queuePositionSnapshotJob?.isActive == true) return
        queuePositionSnapshotJob = serviceScope.launch {
            while (isActive && player.isPlaying) {
                delay(QUEUE_POSITION_SNAPSHOT_INTERVAL_MS)
                if (player.isPlaying) scheduleQueueSnapshotSave()
            }
        }
    }

    private fun stopQueuePositionSnapshotTicker() {
        queuePositionSnapshotJob?.cancel()
        queuePositionSnapshotJob = null
    }

    private fun scheduleQueueSnapshotSave() {
        snapshotSaveJob?.cancel()
        snapshotSaveJob = serviceScope.launch {
            delay(800L)
            if (!::player.isInitialized) return@launch

            val itemCount = player.mediaItemCount
            if (itemCount == 0) {
                queueRepository.clearActiveSnapshot()
                return@launch
            }

            val ids = ArrayList<Long>(itemCount)
            for (i in 0 until itemCount) {
                player.getMediaItemAt(i).mediaId.toLongOrNull()?.let(ids::add)
            }

            // A snapshot must represent the entire queue in the same index order.
            // Partial snapshots (e.g. external content URIs mixed with library tracks)
            // would otherwise restore a different queue and a wrong current-track index.
            if (ids.size != itemCount) {
                queueRepository.clearActiveSnapshot()
                return@launch
            }

            val idx = player.currentMediaItemIndex.coerceIn(0, ids.lastIndex)
            val pos = player.currentPosition.coerceAtLeast(0L)
            val shuffled = player.shuffleModeEnabled
            val repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            }
            val sourceLabel = if (isEndlessQueue) ENDLESS_QUEUE_SOURCE_LABEL else "Active Queue"
            launch(Dispatchers.IO) {
                queueRepository.saveActiveSnapshot(
                    trackIds = ids,
                    currentIndex = idx,
                    currentPositionMs = pos,
                    isShuffled = shuffled,
                    repeatMode = repeat,
                    sourceLabel = sourceLabel
                )
            }
        }
    }

    /**
     * Injects [BalanceAndMonoAudioProcessor] and read-only [TeeAudioProcessor] into ExoPlayer's
     * audio sink pipeline so mono/stereo balance and live PCM visualization both work cleanly
     * with zero RECORD_AUDIO permission and zero volume normalization.
     */
    private fun createAudioRenderersFactory(
        balanceProcessor: BalanceAndMonoAudioProcessor,
        soundEnhancementProcessor: DefaultSoundEnhancementProcessor,
        sink: TeeAudioProcessor.AudioBufferSink
    ): DefaultRenderersFactory {
        return object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(balanceProcessor, soundEnhancementProcessor, TeeAudioProcessor(sink)))
                    .build()
            }
        }
    }

    /**
     * Media3's AudioProcessor chain is PCM-only. Disable compressed offload while the
     * speaker virtual-bass processor or a visualizer needs PCM; retain offload for external
     * outputs when no PCM consumer is active.
     */
    private fun applyAudioOffloadPreference(visualizerNeedsPcm: Boolean) {
        visualizerRequestedActive = visualizerNeedsPcm
        val speakerEnhancementNeedsPcm = defaultSoundEnhancementEnabled &&
            defaultSoundEnhancementOutput == AudioOutputTarget.SPEAKER
        val pcmProcessingRequired = visualizerNeedsPcm || speakerEnhancementNeedsPcm
        val offloadMode = if (pcmProcessingRequired) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        }
        val offloadPrefs = player.trackSelectionParameters.audioOffloadPreferences
            .buildUpon()
            .setAudioOffloadMode(offloadMode)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(offloadPrefs)
            .build()

        crossfadeDeckPlayer?.let { deck ->
            deck.trackSelectionParameters = deck.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(offloadPrefs)
                .build()
        }

        visualizerEngine.setOffloadActive(!pcmProcessingRequired)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_WIDGET_PLAY_PAUSE -> {
                if (player.isPlaying) fadeOutAndPause() else {
                    if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                        player.prepare()
                    }
                    player.play()
                }
            }
            ACTION_WIDGET_NEXT -> {
                cancelActiveCrossfade("widget_next")
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.play()
                }
            }
            ACTION_WIDGET_PREV -> {
                cancelActiveCrossfade("widget_prev")
                if (player.currentPosition > 3000L) player.seekTo(0L)
                else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    private fun scheduleCrossfadeMonitor() {
        crossfadeMonitorJob?.cancel()
        val fadeMs = currentPrefs.crossfadeDurationMs
        val nextIndex = player.nextMediaItemIndex
        val firstPlaybackIndex = player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled)
        val wrapsEndlessQueue = isEndlessQueue && player.mediaItemCount > 1 &&
            nextIndex == firstPlaybackIndex
        if (fadeMs < 120 || !player.isPlaying || player.mediaItemCount <= 1 ||
            player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem() ||
            wrapsEndlessQueue
        ) {
            return
        }
        crossfadeMonitorJob = serviceScope.launch {
            while (isActive && player.isPlaying) {
                val duration = player.duration
                val pos = player.currentPosition
                if (duration > fadeMs + 1500L && pos > 0L) {
                    val remaining = duration - pos
                    if (remaining <= fadeMs && !crossfadeMachine.isActive && player.hasNextMediaItem()) {
                        startCrossfadeToNext(fadeMs)
                        break
                    }
                }
                delay(200L)
            }
        }
    }

    private fun cancelActiveCrossfade(@Suppress("UNUSED_PARAMETER") reason: String) {
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = null
        activeCrossfadeJob?.cancel()
        activeCrossfadeJob = null
        crossfadeMachine.cancel()
        crossfadeDeckPlayer?.let { deck ->
            runCatching {
                deck.stop()
                deck.clearMediaItems()
            }
        }
        visualizerEngine.setCrossfadeMix(0f)
        if (::player.isInitialized) {
            applyEffectiveVolume()
        }
    }

    private fun updateMainBassProfile(mediaItem: MediaItem?) {
        val mediaId = mediaItem?.mediaId
        mainSoundEnhancementProcessor.setAnalysisStrength(DEFAULT_BASS_ANALYSIS_STRENGTH)
        if (mediaId.isNullOrBlank()) return

        serviceScope.launch {
            val strength = readBassStrength(mediaId)
            if (::player.isInitialized && player.currentMediaItem?.mediaId == mediaId) {
                mainSoundEnhancementProcessor.setAnalysisStrength(strength)
            }
        }
    }

    /**
     * Reads only a compact app-private profile. Database/file I/O is kept off the playback
     * callback and the result is applied as a constant-time processor parameter update.
     */
    private suspend fun readBassStrength(mediaId: String?): Float {
        val trackId = mediaId?.toLongOrNull() ?: return DEFAULT_BASS_ANALYSIS_STRENGTH
        return withContext(Dispatchers.IO) {
            runCatching {
                val database = (application as MeowMelodyApp).container.database
                val track = database.trackDao().getTrackById(trackId)
                    ?: return@runCatching DEFAULT_BASS_ANALYSIS_STRENGTH
                bassProfileStore.readValid(trackId, track.dateModifiedSec, track.sizeBytes)?.recommendedStrength
                    ?: DEFAULT_BASS_ANALYSIS_STRENGTH
            }.getOrDefault(DEFAULT_BASS_ANALYSIS_STRENGTH)
        }
    }

    private fun startCrossfadeToNext(fadeMs: Int) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val schedule = PlaybackHelpers.computeCrossfadeSchedule(fadeMs)
        if (schedule.steps <= 0) return

        // A short play/resume fade must not leave the new crossfade at a permanently
        // attenuated gain if its job is interrupted by the crossfade transition.
        fadeJob?.cancel()
        fadeVolumeScale = 1f
        activeCrossfadeJob?.cancel()
        val token = crossfadeMachine.begin()

        activeCrossfadeJob = serviceScope.launch {
            var outgoing: ExoPlayer? = null
            try {
                val nextItem = player.getMediaItemAt(nextIndex)
                val deck = crossfadeDeckPlayer ?: ExoPlayer.Builder(
                    this@PlaybackService,
                    createAudioRenderersFactory(
                        crossfadeBalanceProcessor,
                        crossfadeSoundEnhancementProcessor,
                        visualizerEngine.crossfadeBufferSink
                    )
                ).build().also {
                    crossfadeDeckPlayer = it
                    applyAudioOffloadPreference(visualizerRequestedActive)
                }
                outgoing = deck
                crossfadeSoundEnhancementProcessor.setAnalysisStrength(DEFAULT_BASS_ANALYSIS_STRENGTH)
                deck.setMediaItem(nextItem)
                // Cache lookup must never delay the crossfade start. Apply the profile when
                // the background read completes, provided this deck still owns that track.
                serviceScope.launch {
                    val strength = readBassStrength(nextItem.mediaId)
                    if (crossfadeDeckPlayer === deck &&
                        deck.currentMediaItem?.mediaId == nextItem.mediaId
                    ) {
                        crossfadeSoundEnhancementProcessor.setAnalysisStrength(strength)
                    }
                }
                deck.volume = 0f
                deck.playbackParameters = player.playbackParameters
                deck.repeatMode = player.repeatMode
                deck.shuffleModeEnabled = player.shuffleModeEnabled
                deck.prepare()
                deck.play()

                if (!crossfadeMachine.markFading(token)) return@launch

                for (step in 1..schedule.steps) {
                    if (!isActive || !player.isPlaying || crossfadeMachine.generation != token) {
                        return@launch
                    }
                    val progress = step.toFloat() / schedule.steps.toFloat()
                    val targetVol = PlaybackVolumeMath.effectiveVolume(baseUserVolume, sleepVolumeScale, fadeVolumeScale)
                    player.volume = ((1f - progress) * targetVol).coerceIn(0f, 1f)
                    deck.volume = (progress * targetVol).coerceIn(0f, 1f)
                    visualizerEngine.setCrossfadeMix(progress)
                    delay(schedule.stepDelayMs)
                }

                if (!crossfadeMachine.markCompleting(token)) return@launch
                val handoffPos = deck.currentPosition.coerceAtLeast(0L)
                deck.stop()
                deck.clearMediaItems()
                visualizerEngine.setCrossfadeMix(0f)
                player.seekTo(nextIndex, handoffPos)
                applyEffectiveVolume()
                crossfadeMachine.finish(token)
                scheduleCrossfadeMonitor()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ensure main deck continues cleanly even if crossfade deck errors
                outgoing?.stop()
                outgoing?.clearMediaItems()
                visualizerEngine.setCrossfadeMix(0f)
                applyEffectiveVolume()
                crossfadeMachine.finish(token)
            } finally {
                if (crossfadeMachine.generation == token && crossfadeMachine.isActive) {
                    outgoing?.stop()
                    outgoing?.clearMediaItems()
                    visualizerEngine.setCrossfadeMix(0f)
                    applyEffectiveVolume()
                    crossfadeMachine.finish(token)
                }
            }
        }
    }

    private fun fadeOutAndPause() {
        cancelActiveCrossfade("fade_pause")
        val fadeMs = currentPrefs.fadeOutOnPauseMs
        if (fadeMs <= 0 || !player.isPlaying) {
            fadeJob?.cancel()
            fadeVolumeScale = 1f
            player.pause()
            applyEffectiveVolume()
            return
        }
        fadeJob?.cancel()
        fadeJob = serviceScope.launch {
            val steps = (fadeMs / 25).coerceIn(4, 16)
            val startScale = fadeVolumeScale
            val delayMs = (fadeMs.toLong() / steps.toLong()).coerceAtLeast(16L)
            for (i in 1..steps) {
                fadeVolumeScale = (startScale * (1f - i.toFloat() / steps.toFloat())).coerceIn(0f, 1f)
                applyEffectiveVolume()
                delay(delayMs)
            }
            player.pause()
            fadeVolumeScale = 1f
            applyEffectiveVolume()
        }
    }

    private fun animatePlayerVolume(from: Float, to: Float, durationMs: Int) {
        fadeJob?.cancel()
        fadeJob = serviceScope.launch {
            val steps = (durationMs / 25).coerceIn(4, 16)
            val stepDelay = (durationMs.toLong() / steps.toLong()).coerceAtLeast(16L)
            for (i in 0..steps) {
                if (!isActive || crossfadeMachine.isActive) break
                val p = i.toFloat() / steps.toFloat()
                fadeVolumeScale = (from + (to - from) * p).coerceIn(0f, 1f)
                applyEffectiveVolume()
                delay(stepDelay)
            }
        }
    }

    private fun applyEffectiveVolume() {
        player.volume = PlaybackVolumeMath.effectiveVolume(baseUserVolume, sleepVolumeScale, fadeVolumeScale)
    }

    private fun updateWidgetsFromPlayer() {
        val meta = player.mediaMetadata
        WidgetStateStore.write(
            this,
            WidgetSnapshot(
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                artworkUri = meta.artworkUri?.toString(),
                isPlaying = player.isPlaying
            )
        )
        BaseMeowMelodyWidgetProvider.broadcastUpdate(this)
    }

    private suspend fun buildMediaItemsForQueue(queueId: String): MediaSession.MediaItemsWithStartPosition? {
        val container = (application as MeowMelodyApp).container
        val saved = queueRepository.getQueueById(queueId) ?: return null
        if (saved.trackIds.isEmpty()) return null
        val trackDao = container.database.trackDao()
        val allTracks = trackDao.getAllTracks().associateBy { it.id }
        val userMeta = trackDao.getAllUserMeta().associateBy { it.trackId }
        val indexedItems = saved.trackIds.mapIndexedNotNull { index, id ->
            val entity = allTracks[id] ?: return@mapIndexedNotNull null
            val track = entity.toDomain(userMeta[entity.id])
            index to MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri(Uri.parse(track.contentUri))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setAlbumArtist(track.albumArtist.ifBlank { track.artist })
                        .setArtworkUri(track.artworkUri?.let { Uri.parse(it) })
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        }
        if (indexedItems.isEmpty()) return null

        // Missing tracks compact the restored list. Preserve the intended current track when
        // possible; otherwise resume from the next available item (or the last one) at position 0.
        val startEntry = indexedItems.indexOfFirst { it.first >= saved.currentIndex }
            .takeIf { it >= 0 } ?: indexedItems.lastIndex
        val startPositionMs = if (indexedItems[startEntry].first == saved.currentIndex) {
            saved.currentPositionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        return MediaSession.MediaItemsWithStartPosition(
            indexedItems.map { it.second },
            startEntry,
            startPositionMs
        )
    }

    private inner class SessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            // Keep standard media controls available to Android Auto, Bluetooth and
            // other legitimate media controllers, but reserve app-specific commands for
            // this application's own MediaController. In particular, third-party clients
            // must not be able to restore private saved queues or alter local playback DSP.
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .apply {
                    if (controller.packageName == packageName) {
                        add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                        add(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                        add(SessionCommand(CMD_FADE_PAUSE, Bundle.EMPTY))
                        add(SessionCommand(CMD_SET_VISUALIZER_ACTIVE, Bundle.EMPTY))
                        add(SessionCommand(CMD_SET_AUDIO_BALANCE, Bundle.EMPTY))
                        add(SessionCommand(CMD_SET_DEFAULT_SOUND_ENHANCEMENT, Bundle.EMPTY))
                        add(SessionCommand(CMD_SET_PLAYBACK_VOLUME, Bundle.EMPTY))
                        add(SessionCommand(CMD_RESTORE_QUEUE, Bundle.EMPTY))
                    }
                }
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                // Only mark a restore pending after a valid, non-empty queue payload exists.
                endlessRestorePending = false
                val restored = runCatching {
                    if (!playbackPrefsLoaded) {
                        currentPrefs = appContainer.preferences.getCustomization().playbackPrefs
                        playbackPrefsLoaded = true
                    }
                    val saved = queueRepository.getActiveSnapshot()
                    if (saved == null) {
                        if (!player.isPlaying && player.mediaItemCount == 0) {
                            resetEndlessQueueState(clearPersistedElapsed = false)
                        }
                        null
                    } else {
                        val payload = buildMediaItemsForQueue(saved.id)
                        if (payload == null || payload.mediaItems.isEmpty()) {
                            if (!player.isPlaying && player.mediaItemCount == 0) {
                                resetEndlessQueueState(clearPersistedElapsed = false)
                            }
                            null
                        } else {
                            val restoreEndless = currentPrefs.endlessPlayback &&
                                saved.sourceLabel == ENDLESS_QUEUE_SOURCE_LABEL
                            resetEndlessQueueState(clearPersistedElapsed = false)
                            if (restoreEndless) {
                                isEndlessQueue = true
                                endlessRestorePending = true
                                endlessManagedQueueIds = null
                                endlessQueueElapsedMs = appContainer.preferences.getEndlessQueueElapsedMs()
                                endlessQueueRefreshDue =
                                    endlessQueueElapsedMs >= ENDLESS_QUEUE_REFRESH_INTERVAL_MS
                            }

                            player.shuffleModeEnabled = saved.isShuffled
                            player.repeatMode = when {
                                restoreEndless && payload.mediaItems.size <= 1 -> Player.REPEAT_MODE_ONE
                                restoreEndless -> Player.REPEAT_MODE_ALL
                                saved.repeatMode == RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                                saved.repeatMode == RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                                else -> Player.REPEAT_MODE_OFF
                            }
                            payload
                        }
                    }
                }.getOrElse {
                    endlessRestorePending = false
                    if (!player.isPlaying && player.mediaItemCount == 0) {
                        resetEndlessQueueState(clearPersistedElapsed = false)
                    }
                    null
                }

                if (restored != null) {
                    future.set(restored)
                } else {
                    endlessRestorePending = false
                    future.set(MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET))
                }
            }
            return future
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (controller.packageName != packageName) {
                return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_PERMISSION_DENIED)
                )
            }
            when (customCommand.customAction) {
                CMD_SET_SLEEP_TIMER -> {
                    val modeName = args.getString(EXTRA_TIMER_MODE, SleepTimerMode.DURATION.name)
                    when (runCatching { SleepTimerMode.valueOf(modeName) }.getOrDefault(SleepTimerMode.DURATION)) {
                        SleepTimerMode.DURATION -> sleepTimerManager.startDuration(args.getLong(EXTRA_TIMER_DURATION_MS, 0L))
                        SleepTimerMode.END_OF_TRACK -> sleepTimerManager.startEndOfTrack()
                        SleepTimerMode.TRACK_COUNT -> sleepTimerManager.startTrackCount(args.getInt(EXTRA_TIMER_TRACK_COUNT, 1))
                        SleepTimerMode.OFF -> sleepTimerManager.cancel()
                    }
                }
                CMD_CANCEL_SLEEP_TIMER -> sleepTimerManager.cancel()
                CMD_FADE_PAUSE -> fadeOutAndPause()
                CMD_SET_VISUALIZER_ACTIVE -> {
                    val active = args.getBoolean(EXTRA_VISUALIZER_ACTIVE, false)
                    applyAudioOffloadPreference(visualizerNeedsPcm = active)
                    visualizerEngine.setPlaying(player.isPlaying)
                }
                CMD_SET_AUDIO_BALANCE -> {
                    val bal = args.getFloat(EXTRA_STEREO_BALANCE, currentPrefs.stereoBalance)
                    val mono = args.getBoolean(EXTRA_MONO_AUDIO, currentPrefs.monoAudio)
                    mainBalanceProcessor.updateSettings(bal, mono)
                    crossfadeBalanceProcessor.updateSettings(bal, mono)
                }
                CMD_SET_DEFAULT_SOUND_ENHANCEMENT -> {
                    val enabled = args.getBoolean(EXTRA_DEFAULT_SOUND_ENHANCEMENT_ENABLED, true)
                    val outputName = args.getString(EXTRA_DEFAULT_SOUND_ENHANCEMENT_OUTPUT)
                    val output = runCatching { AudioOutputTarget.valueOf(outputName.orEmpty()) }
                        .getOrDefault(AudioOutputTarget.SPEAKER)
                    val eqBassMix = args.getFloat(EXTRA_DEFAULT_SOUND_ENHANCEMENT_EQ_BASS_MIX, 1f)
                        .coerceIn(0.55f, 1f)
                    mainSoundEnhancementProcessor.setProcessingEnabled(enabled)
                    crossfadeSoundEnhancementProcessor.setProcessingEnabled(enabled)
                    mainSoundEnhancementProcessor.setOutputTarget(output)
                    crossfadeSoundEnhancementProcessor.setOutputTarget(output)
                    mainSoundEnhancementProcessor.setEqBassMix(eqBassMix)
                    crossfadeSoundEnhancementProcessor.setEqBassMix(eqBassMix)
                    defaultSoundEnhancementEnabled = enabled
                    defaultSoundEnhancementOutput = output
                    applyAudioOffloadPreference(visualizerNeedsPcm = visualizerRequestedActive)
                }
                CMD_SET_PLAYBACK_VOLUME -> {
                    baseUserVolume = PlaybackVolumeMath.clamp(
                        args.getFloat(EXTRA_PLAYBACK_VOLUME, baseUserVolume)
                    )
                    PlaybackServiceBridge.updatePlaybackVolume(baseUserVolume)
                    // During a two-deck fade, the crossfade loop owns both deck gains and
                    // reads baseUserVolume on its next step. Do not jump the outgoing deck
                    // back to full gain mid-transition.
                    if (!crossfadeMachine.isActive) applyEffectiveVolume()
                }
                CMD_RESTORE_QUEUE -> {
                    val qid = args.getString(EXTRA_QUEUE_ID, QueueRepository.ACTIVE_QUEUE_ID)
                    val autoPlay = args.getBoolean(EXTRA_AUTO_PLAY, false)
                    serviceScope.launch {
                        val saved = queueRepository.getQueueById(qid) ?: return@launch
                        val payload = buildMediaItemsForQueue(qid) ?: return@launch
                        // A user-selected saved queue starts a new queue context. If it has
                        // one track, the regular timeline handler can expand it automatically.
                        resetEndlessQueueState(clearPersistedElapsed = true)
                        player.setMediaItems(payload.mediaItems, payload.startIndex, payload.startPositionMs)
                        player.shuffleModeEnabled = saved.isShuffled
                        player.repeatMode = when (saved.repeatMode) {
                            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                        }
                        player.prepare()
                        if (autoPlay) player.play() else player.pause()
                        updateWidgetsFromPlayer()
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Meow Melody")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val trackDao = (application as MeowMelodyApp).container.database.trackDao()
                    val items = when (parentId) {
                        ROOT_ID -> listOf(
                            browsableNode(NODE_SONGS, "Songs"),
                            browsableNode(NODE_FAVORITES, "Favorites"),
                            browsableNode(NODE_RECENT, "Recently Added")
                        )
                        NODE_SONGS, NODE_FAVORITES, NODE_RECENT -> {
                            val safePageSize = pageSize.coerceIn(1, MAX_BROWSER_PAGE_SIZE)
                            val offset = page.coerceAtLeast(0).toLong() * safePageSize
                            if (offset > Int.MAX_VALUE) {
                                emptyList()
                            } else {
                                val pageTracks = when (parentId) {
                                    NODE_SONGS -> trackDao.getVisibleTracksPage(safePageSize, offset.toInt())
                                    NODE_FAVORITES -> trackDao.getFavoriteTracksPage(safePageSize, offset.toInt())
                                    else -> trackDao.getRecentlyAddedTracksPage(safePageSize, offset.toInt())
                                }
                                val metadataById: Map<Long, TrackUserMetaEntity> = if (pageTracks.isEmpty()) {
                                    emptyMap()
                                } else {
                                    trackDao.getUserMetaByTrackIds(pageTracks.map { it.id })
                                        .associateBy { it.trackId }
                                }
                                pageTracks.mapNotNull { entity ->
                                    val track = entity.toDomain(metadataById[entity.id])
                                    track.takeUnless { it.isHidden }?.let { entity.toMediaItem(it) }
                                }
                            }
                        }
                        else -> emptyList()
                    }
                    future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                } catch (error: Exception) {
                    future.setException(error)
                }
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    future.set(resolveRequestedMediaItems(mediaItems))
                } catch (error: Exception) {
                    future.setException(error)
                }
            }
            return future
        }

        /**
         * Media3 forwards legacy playFromSearch requests through onAddMediaItems with
         * RequestMetadata.searchQuery/extras. Resolve those requests from the already-indexed
         * Room library; never access the network or trigger a full MediaStore scan here.
         */
        private suspend fun resolveRequestedMediaItems(
            requestedItems: List<MediaItem>
        ): MutableList<MediaItem> {
            val trackDao = (application as MeowMelodyApp).container.database.trackDao()
            val resolved = mutableListOf<MediaItem>()

            for (requested in requestedItems) {
                val searchQuery = buildVoiceSearchQuery(requested)
                if (searchQuery.isNotBlank()) {
                    val entities = trackDao.getAllTracks()
                    val userMetaById = trackDao.getAllUserMeta().associateBy { it.trackId }
                    val visibleTracks = entities.mapNotNull { entity ->
                        entity.toDomain(userMetaById[entity.id]).takeUnless { it.isHidden }
                    }
                    val parsed = SmartLocalSearchParser.parse(searchQuery)
                    val evaluation = SmartLocalSearchParser.evaluate(searchQuery, visibleTracks)
                    val matches = if (parsed.keywords.isEmpty() && !parsed.hasStructuredFilters) {
                        visibleTracks.sortedWith(
                            compareByDescending<com.meowmelody.music.domain.Track> { it.lastPlayedMs }
                                .thenByDescending { it.dateAddedSec }
                        )
                    } else {
                        evaluation.matchedTracks
                    }
                    val entitiesById = entities.associateBy { it.id }
                    matches.take(MAX_VOICE_SEARCH_RESULTS).forEach { track ->
                        val entity = entitiesById[track.id] ?: return@forEach
                        resolved += entity.toMediaItem(track)
                    }
                    continue
                }

                // Items returned by our browse tree already carry a valid local URI; do not
                // reinterpret their display metadata as a fresh voice-search query.
                if (requested.localConfiguration != null) {
                    resolved += requested
                    continue
                }

                // A browser/controller may send a media ID without a playback URI.
                val mediaId = requested.mediaId.toLongOrNull()
                if (mediaId != null) {
                    val entity = trackDao.getTrackById(mediaId)
                    if (entity != null) {
                        val meta = trackDao.getUserMeta(mediaId)
                        if (meta?.isHidden != true) {
                            resolved += entity.toMediaItem(entity.toDomain(meta))
                        }
                    }
                    continue
                }

                // Legacy controllers may pass a URI only as request metadata; promote it to
                // the player URI when no local configuration was supplied.
                val requestedUri = requested.requestMetadata.mediaUri
                if (requestedUri != null) {
                    resolved += requested.buildUpon().setUri(requestedUri).build()
                }
            }

            return resolved
        }

        private fun buildVoiceSearchQuery(item: MediaItem): String {
            // Prefer Media3's original natural-language query. Combining it with structured
            // title/artist fields can duplicate keywords and unintentionally narrow the search.
            item.requestMetadata.searchQuery
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { return it }

            val extras = item.requestMetadata.extras
            val structuredQuery = listOfNotNull(
                extras?.getString(MediaStore.EXTRA_MEDIA_TITLE),
                extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
                extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
                extras?.getString(MediaStore.EXTRA_MEDIA_GENRE)
            )
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinct()
                .joinToString(" ")
            if (structuredQuery.isNotEmpty()) return structuredQuery

            // A numeric mediaId is an exact library lookup request, not a free-text search.
            // Prefer resolving it directly below rather than accidentally matching its title.
            if (item.mediaId.toLongOrNull() != null) return ""

            // Metadata on an already-playable item describes that item, not a search request.
            if (item.localConfiguration != null) return ""

            return listOfNotNull(
                item.mediaMetadata.title?.toString(),
                item.mediaMetadata.artist?.toString(),
                item.mediaMetadata.albumTitle?.toString()
            )
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinct()
                .joinToString(" ")
        }

        private fun com.meowmelody.music.data.TrackEntity.toMediaItem(
            track: com.meowmelody.music.domain.Track
        ): MediaItem {
            return MediaItem.Builder()
                .setMediaId(id.toString())
                .setUri(Uri.parse(contentUri))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setAlbumArtist(track.albumArtist.ifBlank { track.artist })
                        .setGenre(track.genre)
                        .setArtworkUri(track.artworkUri?.let { Uri.parse(it) })
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        }

        private fun browsableNode(id: String, title: String): MediaItem {
            return MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title)
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        cancelActiveCrossfade("service_destroy")
        fadeJob?.cancel()
        stopPlayCountTicker()
        stopQueuePositionSnapshotTicker()
        endlessSeedJob?.cancel()
        endlessRefreshJob?.cancel()
        endlessQueueTimerJob?.cancel()
        snapshotSaveJob?.cancel()
        sleepTimerManager.cancel()
        visualizerEngine.stop()
        BassAnalysisRuntimeGate.playbackActive = false
        (application as MeowMelodyApp).container.audioEffectsManager.detachFromSession()
        PlaybackServiceBridge.updateAudioSessionId(0)
        crossfadeDeckPlayer?.release()
        crossfadeDeckPlayer = null
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        player.release()
        serviceScope.cancel()
        endlessQueueDispatcher.close()
        super.onDestroy()
    }

    companion object {
        const val ROOT_ID = "meow_root"
        const val NODE_SONGS = "meow_songs"
        const val NODE_FAVORITES = "meow_favorites"
        const val NODE_RECENT = "meow_recent"

        const val MAX_CONSECUTIVE_ERRORS = 3
        private const val DEFAULT_BASS_ANALYSIS_STRENGTH = 0.30f
        private const val MAX_VOICE_SEARCH_RESULTS = 50
        private const val MAX_BROWSER_PAGE_SIZE = 100
        private const val QUEUE_POSITION_SNAPSHOT_INTERVAL_MS = 15_000L
        private const val ENDLESS_QUEUE_REFRESH_INTERVAL_MS = 60L * 60L * 1_000L
        private const val ENDLESS_QUEUE_PERSIST_INTERVAL_MS = 60_000L
        private const val ENDLESS_LIBRARY_PAGE_SIZE = 200
        private const val ENDLESS_QUEUE_SOURCE_LABEL = "Endless Playback"

        const val ACTION_WIDGET_PLAY_PAUSE = "com.meowmelody.music.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.meowmelody.music.WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.meowmelody.music.WIDGET_PREV"

        const val CMD_SET_SLEEP_TIMER = "com.meowmelody.music.CMD_SET_SLEEP_TIMER"
        const val CMD_CANCEL_SLEEP_TIMER = "com.meowmelody.music.CMD_CANCEL_SLEEP_TIMER"
        const val CMD_FADE_PAUSE = "com.meowmelody.music.CMD_FADE_PAUSE"
        const val CMD_SET_VISUALIZER_ACTIVE = "com.meowmelody.music.CMD_SET_VISUALIZER_ACTIVE"
        const val CMD_SET_AUDIO_BALANCE = "com.meowmelody.music.CMD_SET_AUDIO_BALANCE"
        const val CMD_SET_DEFAULT_SOUND_ENHANCEMENT = "com.meowmelody.music.CMD_SET_DEFAULT_SOUND_ENHANCEMENT"
        const val CMD_SET_PLAYBACK_VOLUME = "com.meowmelody.music.CMD_SET_PLAYBACK_VOLUME"
        const val CMD_RESTORE_QUEUE = "com.meowmelody.music.CMD_RESTORE_QUEUE"

        const val EXTRA_TIMER_MODE = "timer_mode"
        const val EXTRA_TIMER_DURATION_MS = "timer_duration_ms"
        const val EXTRA_TIMER_TRACK_COUNT = "timer_track_count"
        const val EXTRA_VISUALIZER_ACTIVE = "visualizer_active"
        const val EXTRA_STEREO_BALANCE = "stereo_balance"
        const val EXTRA_MONO_AUDIO = "mono_audio"
        const val EXTRA_DEFAULT_SOUND_ENHANCEMENT_ENABLED = "default_sound_enhancement_enabled"
        const val EXTRA_DEFAULT_SOUND_ENHANCEMENT_OUTPUT = "default_sound_enhancement_output"
        const val EXTRA_DEFAULT_SOUND_ENHANCEMENT_EQ_BASS_MIX = "default_sound_enhancement_eq_bass_mix"
        const val EXTRA_PLAYBACK_VOLUME = "playback_volume"
        const val EXTRA_QUEUE_ID = "queue_id"
        const val EXTRA_AUTO_PLAY = "auto_play"
    }
}

object PlaybackServiceBridge {
    private val _playbackVolume = MutableStateFlow(1f)
    val playbackVolume: StateFlow<Float> = _playbackVolume.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun updatePlaybackVolume(volume: Float) {
        _playbackVolume.value = PlaybackVolumeMath.clamp(volume)
    }

    fun updateSleepTimerState(state: SleepTimerState) {
        _sleepTimerState.value = state
    }

    fun updateAudioSessionId(sessionId: Int) {
        _audioSessionId.value = sessionId
    }

    fun postError(message: String) {
        _errorMessage.value = message
    }

    fun clearError() {
        _errorMessage.value = null
    }
}
