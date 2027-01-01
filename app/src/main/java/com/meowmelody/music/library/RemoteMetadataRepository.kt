package com.meowmelody.music.library

import android.content.Context
import android.net.Uri
import com.meowmelody.music.BuildConfig
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class RemoteMetadataSuggestion(
    val recordingMbid: String,
    val releaseMbid: String?,
    val title: String,
    val artist: String,
    val album: String,
    val year: Int?,
    val artworkUrl: String?
)

class RemoteMetadataRepository(
    context: Context,
    private val database: AppDatabase
) {
    private val appContext = context.applicationContext
    private val baseUrl = BuildConfig.VERCEL_API_BASE.trimEnd('/')

    suspend fun search(track: Track): List<RemoteMetadataSuggestion> = withContext(Dispatchers.IO) {
        val query = Uri.Builder()
            .appendQueryParameter("title", track.title)
            .appendQueryParameter("artist", track.artist)
            .appendQueryParameter("album", track.album)
            .build().encodedQuery.orEmpty()
        val root = JSONObject(get("/api/metadata/search?$query"))
        val results = root.optJSONArray("results") ?: JSONArray()
        buildList {
            for (index in 0 until results.length()) {
                val item = results.optJSONObject(index) ?: continue
                val recordingId = item.optString("recordingMbid").takeIf { it.isNotBlank() && it != "null" } ?: continue
                val releaseId = item.optString("releaseMbid").takeIf { it.isNotBlank() && it != "null" }
                val art = releaseId?.let { runCatching { JSONObject(get("/api/metadata/artwork?mbid=$it")).optString("medium") }.getOrNull() }
                add(
                    RemoteMetadataSuggestion(
                        recordingMbid = recordingId,
                        releaseMbid = releaseId,
                        title = item.optString("title", track.title),
                        artist = item.optString("artist", track.artist),
                        album = item.optString("album", track.album),
                        year = item.optInt("year").takeIf { it > 0 },
                        artworkUrl = art?.takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
    }

    suspend fun apply(track: Track, suggestion: RemoteMetadataSuggestion) = withContext(Dispatchers.IO) {
        val dao = database.trackDao()
        val current = dao.getUserMeta(track.id) ?: TrackUserMetaEntity(trackId = track.id)
        dao.upsertUserMeta(
            current.copy(
                customTitle = suggestion.title.takeIf { it.isNotBlank() },
                customArtist = suggestion.artist.takeIf { it.isNotBlank() },
                customAlbum = suggestion.album.takeIf { it.isNotBlank() },
                customYear = suggestion.year,
                musicBrainzRecordingId = suggestion.recordingMbid,
                musicBrainzReleaseId = suggestion.releaseMbid,
                remoteArtworkUrl = suggestion.artworkUrl
            )
        )
    }

    private fun get(path: String): String {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Meow Melody Android/1.1.0")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) error("Metadata API returned HTTP $status")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
