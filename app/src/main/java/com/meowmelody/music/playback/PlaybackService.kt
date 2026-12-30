package com.meowmelody.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.meowmelody.music.MainActivity
import com.meowmelody.music.MeowMelodyApp
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.data.PlayHistoryEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.domain.PlaybackPrefs
import com.meowmelody.music.domain.SleepTimerMode
import com.meowmelody.music.widgets.BaseMeowMelodyWidgetProvider
import com.meowmelody.music.widgets.WidgetSnapshot
import com.meowmelody.music.widgets.WidgetStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Singleton background playback engine built on Jetpack Media3 MediaLibraryService + ExoPlayer.
 *
 * Key upgrades:
 * - Injects Media3 [TeeAudioProcessor] into BOTH main ExoPlayer and crossfade deck via
 *   [DefaultRenderersFactory.buildAudioSink] for zero-RECORD_AUDIO live PCM visualization.
 * - Dynamically toggles [TrackSelectionParameters.AudioOffloadPreferences]: disables offload
 *   only while the visualizer is actively consuming PCM, preserving battery when hidden.
 * - Routes dominant crossfade deck energy smoothly to [AudioVisualizerEngine].
 * - Preserves gapless playback, sleep timer, Bluetooth/headphone disconnect handling,
 *   Android Auto browse tree, audio effects, and home-screen widget updates.
 */
class PlaybackService : MediaLibraryService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var visualizerEngine: AudioVisualizerEngine
    private var crossfadeDeckPlayer: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var sleepTimerManager: SleepTimerManager

    private var fadeJob: Job? = null
    private var crossfadeJob: Job? = null
    private var currentPrefs = PlaybackPrefs()
    private var sleepVolumeScale = 1f
    private var baseUserVolume = 1f
    private var isCrossfading = false
    private var visualizerRequestedActive = false

    private val becomingNoisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY &&
                currentPrefs.pauseOnHeadphoneDisconnect &&
                ::player.isInitialized &&
                player.isPlaying
            ) {
                player.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as MeowMelodyApp).container
        visualizerEngine = container.visualizerEngine

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this, createVisualizerRenderersFactory(visualizerEngine.mainBufferSink))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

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
                fadeOutAndPause()
            }
        )

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId > 0) {
                    container.audioEffectsManager.attachToSession(audioSessionId)
                    PlaybackServiceBridge.updateAudioSessionId(audioSessionId)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepTimerManager.notifyTrackTransition()
                }
                val trackId = mediaItem?.mediaId?.toLongOrNull()
                if (trackId != null) {
                    serviceScope.launch(Dispatchers.IO) {
                        val dao = container.database.trackDao()
                        val meta = dao.getUserMeta(trackId) ?: TrackUserMetaEntity(trackId = trackId)
                        val now = System.currentTimeMillis()
                        dao.upsertUserMeta(meta.copy(playCount = meta.playCount + 1, lastPlayedMs = now))
                        dao.insertPlayHistory(PlayHistoryEntity(trackId = trackId, playedAtMs = now))
                    }
                }
                updateWidgetsFromPlayer()
                scheduleCrossfadeMonitor()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                visualizerEngine.setPlaying(isPlaying)
                if (isPlaying && currentPrefs.fadeInOnPlayMs > 0 && !isCrossfading) {
                    animatePlayerVolume(from = 0.05f, to = 1f, durationMs = currentPrefs.fadeInOnPlayMs)
                }
                updateWidgetsFromPlayer()
                if (isPlaying) scheduleCrossfadeMonitor()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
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
                currentPrefs = state.playbackPrefs
                val speed = currentPrefs.playbackSpeed.coerceIn(0.5f, 2.0f)
                val targetParams = PlaybackParameters(
                    speed,
                    if (currentPrefs.preservePitch) 1.0f else speed
                )
                if (player.playbackParameters != targetParams) {
                    player.playbackParameters = targetParams
                }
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
     * Injects a read-only [TeeAudioProcessor] into ExoPlayer's audio sink pipeline so decoded PCM
     * frames reach [AudioVisualizerEngine] directly with zero audio modification and zero mic permission.
     */
    private fun createVisualizerRenderersFactory(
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
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(sink)))
                    .build()
            }
        }
    }

    /**
     * Disables compressed audio offload ONLY while the visualizer actively needs PCM frames.
     * Re-enables offload preference when visualizer UI is closed to maximize battery efficiency.
     */
    private fun applyAudioOffloadPreference(visualizerNeedsPcm: Boolean) {
        visualizerRequestedActive = visualizerNeedsPcm
        val offloadMode = if (visualizerNeedsPcm) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_PREFERRED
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

        visualizerEngine.setOffloadActive(!visualizerNeedsPcm)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_WIDGET_PLAY_PAUSE -> {
                if (player.isPlaying) fadeOutAndPause() else {
                    player.prepare()
                    player.play()
                }
            }
            ACTION_WIDGET_NEXT -> {
                if (player.hasNextMediaItem()) player.seekToNextMediaItem()
            }
            ACTION_WIDGET_PREV -> {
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
        crossfadeJob?.cancel()
        val fadeMs = currentPrefs.crossfadeDurationMs
        if (fadeMs <= 0 || !player.hasNextMediaItem()) return
        crossfadeJob = serviceScope.launch {
            while (player.isPlaying) {
                val duration = player.duration
                val pos = player.currentPosition
                if (duration > fadeMs + 1500L && pos > 0L) {
                    val remaining = duration - pos
                    if (remaining <= fadeMs && !isCrossfading) {
                        performCrossfadeToNext(fadeMs)
                        break
                    }
                }
                delay(300L)
            }
        }
    }

    private suspend fun performCrossfadeToNext(fadeMs: Int) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val nextItem = player.getMediaItemAt(nextIndex)
        isCrossfading = true

        val outgoing = crossfadeDeckPlayer ?: ExoPlayer.Builder(
            this,
            createVisualizerRenderersFactory(visualizerEngine.crossfadeBufferSink)
        ).build().also {
            crossfadeDeckPlayer = it
            if (visualizerRequestedActive) {
                applyAudioOffloadPreference(visualizerNeedsPcm = true)
            }
        }

        outgoing.setMediaItem(nextItem)
        outgoing.volume = 0f
        outgoing.playbackParameters = player.playbackParameters
        outgoing.prepare()
        outgoing.play()

        val steps = 20
        val stepDelay = (fadeMs / steps).coerceAtLeast(30).toLong()
        for (step in 1..steps) {
            val progress = step.toFloat() / steps.toFloat()
            player.volume = (1f - progress) * baseUserVolume * sleepVolumeScale
            outgoing.volume = progress * baseUserVolume * sleepVolumeScale
            visualizerEngine.setCrossfadeMix(progress)
            delay(stepDelay)
        }

        val handoffPos = outgoing.currentPosition
        outgoing.stop()
        visualizerEngine.setCrossfadeMix(0f)
        player.seekTo(nextIndex, handoffPos)
        player.volume = baseUserVolume * sleepVolumeScale
        isCrossfading = false
        scheduleCrossfadeMonitor()
    }

    private fun fadeOutAndPause() {
        val fadeMs = currentPrefs.fadeOutOnPauseMs
        if (fadeMs <= 0 || !player.isPlaying) {
            player.pause()
            return
        }
        fadeJob?.cancel()
        fadeJob = serviceScope.launch {
            val steps = 12
            val startVol = player.volume
            val delayMs = (fadeMs / steps).coerceAtLeast(16).toLong()
            for (i in 1..steps) {
                player.volume = startVol * (1f - i.toFloat() / steps.toFloat())
                delay(delayMs)
            }
            player.pause()
            applyEffectiveVolume()
        }
    }

    private fun animatePlayerVolume(from: Float, to: Float, durationMs: Int) {
        fadeJob?.cancel()
        fadeJob = serviceScope.launch {
            val steps = 12
            val stepDelay = (durationMs / steps).coerceAtLeast(16).toLong()
            for (i in 0..steps) {
                val p = i.toFloat() / steps.toFloat()
                val v = from + (to - from) * p
                player.volume = (v * baseUserVolume * sleepVolumeScale).coerceIn(0f, 1f)
                delay(stepDelay)
            }
        }
    }

    private fun applyEffectiveVolume() {
        player.volume = (baseUserVolume * sleepVolumeScale).coerceIn(0f, 1f)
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

    private inner class SessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(CMD_FADE_PAUSE, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_VISUALIZER_ACTIVE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_SET_SLEEP_TIMER -> {
                    val modeName = args.getString(EXTRA_TIMER_MODE, SleepTimerMode.DURATION.name)
                    when (runCatching { SleepTimerMode.valueOf(modeName) }.getOrDefault(SleepTimerMode.DURATION)) {
                        SleepTimerMode.DURATION -> {
                            val ms = args.getLong(EXTRA_TIMER_DURATION_MS, 0L)
                            sleepTimerManager.startDuration(ms)
                        }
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
                    visualizerEngine.setConsumerActive(active)
                    visualizerEngine.setPlaying(player.isPlaying)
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
            return Futures.immediateFuture(
                runCatching {
                    val items = when (parentId) {
                        ROOT_ID -> listOf(
                            browsableNode(NODE_SONGS, "Songs"),
                            browsableNode(NODE_FAVORITES, "Favorites"),
                            browsableNode(NODE_RECENT, "Recently Added")
                        )
                        else -> emptyList()
                    }
                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                }.getOrElse {
                    LibraryResult.ofItemList(ImmutableList.of(), params)
                }
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            return Futures.immediateFuture(mediaItems)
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
        crossfadeJob?.cancel()
        fadeJob?.cancel()
        sleepTimerManager.cancel()
        visualizerEngine.stop()
        crossfadeDeckPlayer?.release()
        crossfadeDeckPlayer = null
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ROOT_ID = "meow_root"
        const val NODE_SONGS = "meow_songs"
        const val NODE_FAVORITES = "meow_favorites"
        const val NODE_RECENT = "meow_recent"

        const val ACTION_WIDGET_PLAY_PAUSE = "com.meowmelody.music.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.meowmelody.music.WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.meowmelody.music.WIDGET_PREV"

        const val CMD_SET_SLEEP_TIMER = "com.meowmelody.music.CMD_SET_SLEEP_TIMER"
        const val CMD_CANCEL_SLEEP_TIMER = "com.meowmelody.music.CMD_CANCEL_SLEEP_TIMER"
        const val CMD_FADE_PAUSE = "com.meowmelody.music.CMD_FADE_PAUSE"
        const val CMD_SET_VISUALIZER_ACTIVE = "com.meowmelody.music.CMD_SET_VISUALIZER_ACTIVE"
        const val EXTRA_TIMER_MODE = "timer_mode"
        const val EXTRA_TIMER_DURATION_MS = "timer_duration_ms"
        const val EXTRA_TIMER_TRACK_COUNT = "timer_track_count"
        const val EXTRA_VISUALIZER_ACTIVE = "visualizer_active"
    }
}

object PlaybackServiceBridge {
    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState

    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId

    fun updateSleepTimerState(state: SleepTimerState) {
        _sleepTimerState.value = state
    }

    fun updateAudioSessionId(sessionId: Int) {
        _audioSessionId.value = sessionId
    }
}
