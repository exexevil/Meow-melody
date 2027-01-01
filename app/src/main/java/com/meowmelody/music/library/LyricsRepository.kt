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
import java.net.HttpURLConnection
import java.text.Normalizer
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/**
 * Scoped-storage-friendly local lyrics repository.
 *
 * Lookup priority:
 * 1. Cached / manually edited / imported lyrics in Room.
 * 2. Persisted SAF lyrics directory URI (via ContentResolver + DocumentsContract — zero MANAGE_EXTERNAL_STORAGE).
 * 3. Direct sidecar `.lrc`/`.txt` fallback when readable on legacy storage.
 */
data class OnlineLyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String?,
    val durationSeconds: Double?,
    val hasPlainLyrics: Boolean,
    val hasSyncedLyrics: Boolean
)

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

    /**
     * Fetches online lyrics only after the user opens the Lyrics panel or explicitly retries.
     * Existing Room, SAF and sidecar lyrics always take priority.
     */
    suspend fun loadOnlineLyricsForTrack(track: Track): TrackLyrics? = withContext(Dispatchers.IO) {
        val local = loadLyricsForTrack(track)
        if (local != null) return@withContext local

        val preferences = context.getSharedPreferences("remote_lyrics", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() < preferences.getLong("lrclib_retry_not_before_ms", 0L)) {
            return@withContext null
        }

        // Online confirmation is title-only; local track metadata is not required.
        val query = "?track=" + Uri.encode(track.title.trim())

        var connection: HttpURLConnection? = null
        try {
            connection = (URL("https://meow-melody.vercel.app/api/lyrics$query").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MEOW MELODY Android/1.0")
            }

            val status = connection.responseCode
            if (status == 429 || status == 503) {
                val retryAfter = connection.getHeaderField("Retry-After")
                val retryDelayMs = parseRetryAfterDelay(retryAfter)
                preferences.edit()
                    .putLong("lrclib_retry_not_before_ms", System.currentTimeMillis() + retryDelayMs)
                    .apply()
                return@withContext null
            }
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return@withContext null
            if (status != HttpURLConnection.HTTP_OK) return@withContext null

            val responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(responseText)
            if (!root.optBoolean("found", false)) return@withContext null
            val payload = root.optJSONObject("lyrics") ?: return@withContext null

            val synced = payload.optString("syncedLyrics", "")
                .takeIf { it.isNotBlank() && it != "null" }
            val plain = payload.optString("plainLyrics", "")
                .takeIf { it.isNotBlank() && it != "null" }
            val rawLyrics = synced ?: plain ?: return@withContext null
            val source = if (synced != null) "LRCLIB Synced" else "LRCLIB Plain"

            val cached = LyricsCacheEntity(
                trackId = track.id,
                rawText = rawLyrics,
                sourceLabel = source,
                updatedAtMs = System.currentTimeMillis()
            )
            database.extrasDao().upsertLyrics(cached)
            LibraryLogic.parseLyrics(track.id, rawLyrics, source)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }


    /**
     * Searches LRCLIB alternatives only after an explicit user action.
     * The Vercel endpoint caches provider responses and applies upstream retry handling.
     */
    suspend fun searchOnlineLyrics(track: Track): List<OnlineLyricsCandidate> = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences("remote_lyrics", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() < preferences.getLong("lrclib_retry_not_before_ms", 0L)) {
            return@withContext emptyList()
        }

        // Search with the title only so a missing/misread artist tag cannot hide lyrics.
        val query = Uri.encode(track.title.trim())
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("https://meow-melody.vercel.app/api/search?q=$query").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 9_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MEOW MELODY Android/1.1")
            }
            val status = connection.responseCode
            if (status == 429 || status == 503) {
                val retryDelay = parseRetryAfterDelay(connection.getHeaderField("Retry-After"))
                context.getSharedPreferences("remote_lyrics", Context.MODE_PRIVATE).edit()
                    .putLong("lrclib_retry_not_before_ms", System.currentTimeMillis() + retryDelay)
                    .apply()
                return@withContext emptyList()
            }
            if (status != HttpURLConnection.HTTP_OK) return@withContext emptyList()
            val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val results = root.optJSONArray("results") ?: return@withContext emptyList()
            val candidates = buildList {
                for (index in 0 until results.length()) {
                    val item = results.optJSONObject(index) ?: continue
                    val id = item.optLong("id", -1L)
                    if (id <= 0L) continue
                    add(
                        OnlineLyricsCandidate(
                            id = id,
                            trackName = item.optString("trackName", ""),
                            artistName = item.optString("artistName", ""),
                            albumName = item.optString("albumName").takeIf { it.isNotBlank() && it != "null" },
                            durationSeconds = item.optDouble("duration").takeIf { it.isFinite() && it > 0.0 },
                            hasPlainLyrics = item.optBoolean("hasPlainLyrics"),
                            hasSyncedLyrics = item.optBoolean("hasSyncedLyrics")
                        )
                    )
                }
            }
            val requestedTitle = normalizeLyricsTitle(track.title)
            candidates
                .distinctBy { it.id }
                .filter { it.trackName.isNotBlank() && (it.hasPlainLyrics || it.hasSyncedLyrics) }
                .sortedBy { if (normalizeLyricsTitle(it.trackName) == requestedTitle) 0 else 1 }
        } catch (_: Exception) {
            emptyList()
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Fetches a user-selected LRCLIB record by ID and caches it in Room.
     * A selected alternative intentionally replaces the current lyrics for this local track.
     */
    suspend fun loadOnlineLyricsById(track: Track, lyricsId: Long): TrackLyrics? = withContext(Dispatchers.IO) {
        if (lyricsId <= 0L) return@withContext null
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("https://meow-melody.vercel.app/api/lyrics?id=$lyricsId").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 9_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MEOW MELODY Android/1.1")
            }
            val status = connection.responseCode
            if (status == 429 || status == 503) {
                val retryDelay = parseRetryAfterDelay(connection.getHeaderField("Retry-After"))
                context.getSharedPreferences("remote_lyrics", Context.MODE_PRIVATE).edit()
                    .putLong("lrclib_retry_not_before_ms", System.currentTimeMillis() + retryDelay)
                    .apply()
                return@withContext null
            }
            if (status != HttpURLConnection.HTTP_OK) return@withContext null
            val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            if (!root.optBoolean("found", false)) return@withContext null
            val payload = root.optJSONObject("lyrics") ?: return@withContext null
            val synced = payload.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val plain = payload.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val raw = synced ?: plain ?: return@withContext null
            val source = if (synced != null) "LRCLIB Synced" else "LRCLIB Plain"
            database.extrasDao().upsertLyrics(
                LyricsCacheEntity(
                    trackId = track.id,
                    rawText = raw,
                    sourceLabel = source,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            LibraryLogic.parseLyrics(track.id, raw, source)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun normalizeLyricsTitle(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }

    private fun parseRetryAfterDelay(header: String?): Long {
        val maximumDelayMs = 6L * 60L * 60L * 1000L
        val seconds = header?.trim()?.toLongOrNull()
        if (seconds != null) return (seconds * 1_000L).coerceIn(1_000L, maximumDelayMs)

        val retryAt = runCatching {
            ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()
        }.getOrNull() ?: (System.currentTimeMillis() + 1_000L)

        return (retryAt - System.currentTimeMillis()).coerceIn(1_000L, maximumDelayMs)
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
