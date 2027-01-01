package com.meowmelody.music

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.meowmelody.music.core.AppContainer
import com.meowmelody.music.core.DevicePerformance
import com.meowmelody.music.domain.PerformanceMode

class MeowMelodyApp : Application(), ImageLoaderFactory {
    private val containerDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppContainer(this) }
    val container: AppContainer
        get() = containerDelegate.value

    override fun newImageLoader(): ImageLoader {
        val profile = DevicePerformance.resolveProfile(this, PerformanceMode.AUTO)
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(profile.memoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("artwork_cache"))
                    .maxSizeBytes(profile.diskCacheBytes)
                    .build()
            }
            .bitmapConfig(if (profile.allowRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowRgb565(profile.allowRgb565)
            .respectCacheHeaders(false)
            .crossfade(profile.crossfadeArtMs > 0)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // A memory callback can arrive before any Activity has requested the dependency
        // container. Do not initialize the database/audio stack just to handle that callback.
        if (level >= TRIM_MEMORY_BACKGROUND && containerDelegate.isInitialized()) {
            runCatching { container.visualizerEngine.clearBuffers() }
        }
    }

    override fun onTerminate() {
        if (containerDelegate.isInitialized()) {
            runCatching { container.scanner.unregisterObserver() }
            runCatching { container.visualizerEngine.stop() }
            runCatching { container.audioEffectsManager.release() }
            runCatching { container.playbackController.release() }
        }
        super.onTerminate()
    }
}
