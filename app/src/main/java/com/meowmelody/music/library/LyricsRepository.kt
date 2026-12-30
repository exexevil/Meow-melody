package com.meowmelody.music.library

import android.content.Context
import android.net.Uri
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.LyricsCacheEntity
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LyricsRepository(
    private val context: Context,
    private val database: AppDatabase
) {
    suspend fun loadLyricsForTrack(track: Track): TrackLyrics? = withContext(Dispatchers.IO) {
        // 1. Check cached / manually edited lyrics in Room
        val cached = database.extrasDao().getLyrics(track.id)
        if (cached != null && cached.rawText.isNotBlank()) {
            return@withContext LibraryLogic.parseLyrics(track.id, cached.rawText, cached.sourceLabel)
                .copy(offsetMs = cached.offsetMs)
        }

        // 2. Check sidecar .lrc or .txt next to audio file if accessible
        if (track.folderPath.isNotBlank() && track.fileName.isNotBlank()) {
            val baseName = track.fileName.substringBeforeLast('.')
            val candidates = listOf(
                File(track.folderPath, "$baseName.lrc"),
                File(track.folderPath, "$baseName.txt")
            )
            for (file in candidates) {
                if (file.exists() && file.canRead()) {
                    val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        database.extrasDao().upsertLyrics(
                            LyricsCacheEntity(trackId = track.id, rawText = content, sourceLabel = file.name)
                        )
                        return@withContext LibraryLogic.parseLyrics(track.id, content, file.name)
                    }
                }
            }
        }
        null
    }

    suspend fun saveManualLyrics(trackId: Long, rawText: String, offsetMs: Long = 0L, sourceLabel: String = "Manual"): TrackLyrics =
        withContext(Dispatchers.IO) {
            database.extrasDao().upsertLyrics(
                LyricsCacheEntity(
                    trackId = trackId,
                    rawText = rawText,
                    offsetMs = offsetMs,
                    sourceLabel = sourceLabel,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            LibraryLogic.parseLyrics(trackId, rawText, sourceLabel).copy(offsetMs = offsetMs)
        }

    suspend fun updateOffset(trackId: Long, offsetMs: Long) = withContext(Dispatchers.IO) {
        val current = database.extrasDao().getLyrics(trackId) ?: return@withContext
        database.extrasDao().upsertLyrics(current.copy(offsetMs = offsetMs, updatedAtMs = System.currentTimeMillis()))
    }

    suspend fun importLyricsFromUri(trackId: Long, uri: Uri): Result<TrackLyrics> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected lyrics file")
            val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
            saveManualLyrics(trackId, text, offsetMs = 0L, sourceLabel = "Imported LRC")
        }
    }
}
