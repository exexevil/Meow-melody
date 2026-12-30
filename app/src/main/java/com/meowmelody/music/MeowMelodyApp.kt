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
    val container: AppContainer by lazy { AppContainer(this) }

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
        if (level >= TRIM_MEMORY_BACKGROUND) {
            container.visualizerEngine.clearBuffers()
        }
    }

    override fun onTerminate() {
        container.scanner.unregisterObserver()
        container.visualizerEngine.stop()
        container.audioEffectsManager.release()
        container.playbackController.release()
        super.onTerminate()
    }
}
