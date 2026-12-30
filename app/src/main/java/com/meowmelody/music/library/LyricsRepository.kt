package com.meowmelody.music.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.LyricsCacheEntity
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.Track
import com.meowmelody.music.domain.TrackLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Scoped-storage-friendly local lyrics repository.
 *
 * Lookup priority:
 * 1. Cached / manually edited / imported lyrics in Room.
 * 2. Persisted SAF lyrics directory URI (via ContentResolver + DocumentsContract — zero MANAGE_EXTERNAL_STORAGE).
 * 3. Direct sidecar `.lrc`/`.txt` fallback when readable on legacy storage.
 */
class LyricsRepository(
    private val context: Context,
    private val database: AppDatabase
) {
    @Volatile
    private var safTreeUri: Uri? = null

    fun setLyricsDirectoryUri(uri: Uri?) {
        safTreeUri = uri
    }

    fun persistDirectoryPermission(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
        safTreeUri = uri
    }

    suspend fun loadLyricsForTrack(track: Track): TrackLyrics? = withContext(Dispatchers.IO) {
        // 1. Check cached / manually edited lyrics in Room
        val cached = database.extrasDao().getLyrics(track.id)
        if (cached != null && cached.rawText.isNotBlank()) {
            return@withContext LibraryLogic.parseLyrics(track.id, cached.rawText, cached.sourceLabel)
                .copy(offsetMs = cached.offsetMs)
        }

        val baseName = track.fileName.substringBeforeLast('.').ifBlank { track.title }
        val candidatesLower = setOf("${baseName.lowercase()}.lrc", "${baseName.lowercase()}.txt")

        // 2. SAF persisted lyrics folder (works reliably on Android 11–15 scoped storage)
        val treeUri = safTreeUri
        if (treeUri != null) {
            val fromSaf = findInSafTree(treeUri, candidatesLower)
            if (fromSaf != null) {
                val (fileName, text) = fromSaf
                database.extrasDao().upsertLyrics(
                    LyricsCacheEntity(trackId = track.id, rawText = text, sourceLabel = fileName)
                )
                return@withContext LibraryLogic.parseLyrics(track.id, text, fileName)
            }
        }

        // 3. Best-effort legacy sidecar fallback when readable
        if (track.folderPath.isNotBlank() && track.fileName.isNotBlank()) {
            val candidates = listOf(
                File(track.folderPath, "$baseName.lrc"),
                File(track.folderPath, "$baseName.txt")
            )
            for (file in candidates) {
                if (runCatching { file.exists() && file.canRead() }.getOrDefault(false)) {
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

    private fun findInSafTree(treeUri: Uri, targetNamesLower: Set<String>): Pair<String, String>? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(mimeCol).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val displayName = cursor.getString(nameCol).orEmpty()
                    if (displayName.lowercase() in targetNamesLower) {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idCol))
                        val text = context.contentResolver.openInputStream(fileUri)?.use { stream ->
                            stream.readBytes().toString(Charsets.UTF_8)
                        }
                        if (!text.isNullOrBlank()) {
                            return@use displayName to text
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    suspend fun saveManualLyrics(
        trackId: Long,
        rawText: String,
        offsetMs: Long = 0L,
        sourceLabel: String = "Manual"
    ): TrackLyrics = withContext(Dispatchers.IO) {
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
