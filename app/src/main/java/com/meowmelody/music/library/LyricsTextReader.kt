package com.meowmelody.music.library

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Streams UTF-8 lyrics without first allocating a full byte array.
 *
 * The default input-file ceiling is 500 MiB. A second heap-aware character budget prevents
 * a large text file from exhausting the app heap on memory-constrained Android devices.
 */
internal object LyricsTextReader {
    const val DEFAULT_MAX_BYTES: Long = 500L * 1024L * 1024L

    fun readUtf8(
        input: InputStream,
        maxBytes: Long = DEFAULT_MAX_BYTES,
        maxCharacters: Long = defaultCharacterBudget()
    ): String {
        require(maxBytes > 0L) { "Maximum lyrics file size must be positive." }
        require(maxCharacters > 0L) { "Maximum lyrics character budget must be positive." }

        val limitedInput = ByteLimitInputStream(input, maxBytes)
        val output = StringBuilder()
        val buffer = CharArray(8_192)
        InputStreamReader(limitedInput, StandardCharsets.UTF_8).use { reader ->
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                if (output.length.toLong() + count.toLong() > maxCharacters) {
                    throw IOException(
                        "Lyrics text exceeds the available-memory safety limit. " +
                            "The configured file-size ceiling is 500 MB."
                    )
                }
                output.append(buffer, 0, count)
            }
        }
        return output.toString()
    }

    private fun defaultCharacterBudget(): Long {
        val runtime = Runtime.getRuntime()
        val usedHeap = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val availableHeap = (runtime.maxMemory() - usedHeap).coerceAtLeast(0L)
        // A UTF-16 StringBuilder, Room binding, and parsed lyrics can coexist briefly.
        // Reserve most of the heap for playback, UI, and other app components.
        return minOf(DEFAULT_MAX_BYTES, (availableHeap / 16L).coerceAtLeast(64L * 1024L))
    }

    private class ByteLimitInputStream(
        input: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(input) {
        private var bytesRead = 0L

        override fun read(): Int {
            val value = super.read()
            if (value >= 0) countBytes(1L)
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val remainingWithProbe = (maxBytes - bytesRead + 1L).coerceAtLeast(1L)
            val requested = minOf(length.toLong(), remainingWithProbe).toInt()
            val count = super.read(buffer, offset, requested)
            if (count > 0) countBytes(count.toLong())
            return count
        }

        private fun countBytes(count: Long) {
            bytesRead += count
            if (bytesRead > maxBytes) {
                val limitMb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
                throw IOException(
                    "Lyrics file exceeds the configured ${limitMb} MB limit (500 MB default)."
                )
            }
        }
    }
}
