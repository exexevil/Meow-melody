package com.meowmelody.music.data

import android.content.Context
import android.net.Uri
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PlaylistExporter(private val context: Context) {

    companion object {
        private const val MAX_PLAYLIST_BYTES = 8 * 1024 * 1024
    }

    suspend fun exportM3u8ToUri(uri: Uri, playlistName: String, tracks: List<Track>): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = LibraryLogic.exportM3u8(playlistName, tracks)
                val out = context.contentResolver.openOutputStream(uri)
                    ?: error("Unable to open output stream for playlist export")
                out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                "Exported ${tracks.size} tracks to M3U8"
            }
        }

    suspend fun importM3uFromUri(uri: Uri, allTracks: List<Track>): Result<List<Long>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Unable to read selected playlist file")
                val text = input.use { stream ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read <= 0) break
                        total += read
                        require(total <= MAX_PLAYLIST_BYTES) {
                            "Playlist file exceeds 8 MB safety limit"
                        }
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toString(Charsets.UTF_8.name())
                }
                val entries = LibraryLogic.parseM3uEntries(text)
                val byUri = allTracks.associateBy { it.contentUri }
                val byFile = allTracks.associateBy { it.fileName.lowercase() }
                entries.mapNotNull { entry ->
                    byUri[entry]
                        ?: byFile[entry.substringAfterLast('/').substringAfterLast('\\').lowercase()]
                }.map { it.id }.distinct()
            }
        }
}
