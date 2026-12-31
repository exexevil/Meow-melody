package com.meowmelody.music.ui.lighting

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ArtworkGlowPalette(
    val primary: Color,
    val secondary: Color
)

/**
 * Thread-safe bounded LRU palette cache keyed by (artworkUri, darkBackdrop).
 * Decodes a tiny 64px software bitmap once per track cover so scrolling or reopening Now Playing
 * never re-runs Palette quantization on the same album art.
 */
object ArtworkPaletteCache {
    private val cache = object : LruCache<String, ArtworkGlowPalette>(48) {}

    suspend fun getOrExtract(
        context: Context,
        artworkUri: String?,
        darkBackdrop: Boolean
    ): ArtworkGlowPalette? {
        if (artworkUri.isNullOrBlank()) return null
        val key = "${if (darkBackdrop) 'D' else 'L'}|$artworkUri"
        cache.get(key)?.let { return it }

        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bmp: Bitmap = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val palette = Palette.from(bmp).maximumColorCount(8).generate()
                val raw1 = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return@runCatching null
                val raw2 = palette.mutedSwatch?.rgb ?: palette.darkVibrantSwatch?.rgb ?: raw1
                val clean1 = LightingMath.sanitizeGlowArgb(raw1, darkBackdrop)
                val clean2 = LightingMath.sanitizeGlowArgb(raw2, darkBackdrop)
                ArtworkGlowPalette(
                    primary = Color(clean1),
                    secondary = Color(clean2)
                )
            }.getOrNull()
        }
        if (extracted != null) {
            cache.put(key, extracted)
        }
        return extracted
    }

    fun clear() {
        cache.evictAll()
    }
}
