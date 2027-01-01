package com.meowmelody.music.core

import android.content.Context
import com.meowmelody.music.ai.OnDeviceAiCoordinator
import com.meowmelody.music.audio.AudioEffectsManager
import com.meowmelody.music.audio.AudioVisualizerEngine
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.BackupManager
import com.meowmelody.music.data.PlaylistExporter
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.domain.PerformanceMode
import com.meowmelody.music.library.LyricsRepository
import com.meowmelody.music.library.MediaStoreScanner
import com.meowmelody.music.library.MetadataEditor
import com.meowmelody.music.library.RemoteMetadataRepository
import com.meowmelody.music.cloud.CloudAccountRepository
import com.meowmelody.music.cloud.CloudSyncRepository
import com.meowmelody.music.playback.PlaybackController
import com.meowmelody.music.playback.QueueRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val preferences: PreferencesRepository by lazy { PreferencesRepository(appContext) }

    private val scannerDelegate = lazy { MediaStoreScanner(appContext, database, preferences) }
    val scanner: MediaStoreScanner get() = scannerDelegate.value

    val metadataEditor: MetadataEditor by lazy { MetadataEditor(appContext, database) }
    val remoteMetadataRepository: RemoteMetadataRepository by lazy { RemoteMetadataRepository(appContext, database) }
    val cloudAccount: CloudAccountRepository by lazy { CloudAccountRepository(appContext) }
    val cloudSyncRepository: CloudSyncRepository by lazy { CloudSyncRepository(appContext, this) }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository(appContext, database) }
    val queueRepository: QueueRepository by lazy { QueueRepository(database) }
    val backupManager: BackupManager by lazy { BackupManager(appContext, database, preferences) }
    val playlistExporter: PlaylistExporter by lazy { PlaylistExporter(appContext) }

    private val audioEffectsManagerDelegate = lazy { AudioEffectsManager(appContext) }
    val audioEffectsManager: AudioEffectsManager get() = audioEffectsManagerDelegate.value

    private val visualizerEngineDelegate = lazy { AudioVisualizerEngine() }
    val visualizerEngine: AudioVisualizerEngine get() = visualizerEngineDelegate.value

    private val playbackControllerDelegate = lazy { PlaybackController(appContext, visualizerEngine) }
    val playbackController: PlaybackController get() = playbackControllerDelegate.value

    // Strictly lazy-initialized so cold startup allocates zero AI state unless opened by the user
    val aiCoordinator: OnDeviceAiCoordinator by lazy { OnDeviceAiCoordinator(appContext, database) }

    val defaultPerformanceProfile: PerformanceProfile by lazy {
        DevicePerformance.resolveProfile(appContext, PerformanceMode.AUTO)
    }

    fun resolvePerformanceProfile(mode: PerformanceMode): PerformanceProfile {
        return DevicePerformance.resolveProfile(appContext, mode)
    }

    /**
     * Memory callbacks must never instantiate a resource just to clear it.
     * Only touch the visualizer if it was already created by normal app use.
     */
    fun clearInitializedMemory() {
        if (visualizerEngineDelegate.isInitialized()) {
            runCatching { visualizerEngineDelegate.value.clearBuffers() }
        }
    }

    /**
     * Process teardown is best-effort. Check each lazy delegate independently so cleanup
     * cannot create a scanner, audio engine, effect manager, or controller that was never used.
     */
    fun releaseInitializedComponents() {
        if (scannerDelegate.isInitialized()) {
            runCatching { scannerDelegate.value.unregisterObserver() }
        }
        if (playbackControllerDelegate.isInitialized()) {
            runCatching { playbackControllerDelegate.value.release() }
        }
        if (audioEffectsManagerDelegate.isInitialized()) {
            runCatching { audioEffectsManagerDelegate.value.release() }
        }
        if (visualizerEngineDelegate.isInitialized()) {
            runCatching { visualizerEngineDelegate.value.stop() }
        }
    }
}
