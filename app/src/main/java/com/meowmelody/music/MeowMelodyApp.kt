package com.meowmelody.music

import android.app.Application
import android.graphics.Bitmap
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.meowmelody.music.core.AppContainer
import com.meowmelody.music.core.DevicePerformance
import com.meowmelody.music.domain.PerformanceMode

class MeowMelodyApp : Application(), ImageLoaderFactory, Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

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
        if (level >= TRIM_MEMORY_BACKGROUND && containerDelegate.isInitialized()) {
            // AppContainer checks the visualizer's own lazy state; this callback never
            // allocates a previously unused audio engine merely to reclaim memory.
            containerDelegate.value.clearInitializedMemory()
        }
    }

    override fun onTerminate() {
        if (containerDelegate.isInitialized()) {
            containerDelegate.value.releaseInitializedComponents()
        }
        super.onTerminate()
    }
}
