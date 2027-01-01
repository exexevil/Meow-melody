package com.meowmelody.music.cloud

import android.content.Context
import androidx.room.withTransaction
import com.meowmelody.music.BuildConfig
import com.meowmelody.music.core.AppContainer
import com.meowmelody.music.data.PlaylistEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

class CloudSyncRepository(
    context: Context,
    private val container: AppContainer
) {
    private val preferences = context.applicationContext.getSharedPreferences("meow_cloud_sync", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val baseUrl = BuildConfig.VERCEL_API_BASE.trimEnd('/')

    suspend fun syncNow(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(container.cloudAccount.isConfigured) { "Cloud account is not configured." }
            val token = container.cloudAccount.accessToken()
                ?: error("Sign in with Google before syncing.")
            val remote = request(
                path = "/api/sync/pull",
                method = "GET",
                token = token
            ).let { json.decodeFromString<CloudSyncEnvelope>(it) }

            val local = buildLocalSnapshot()
            val localTrackKeys = container.database.trackDao().getAllTracks().map(CloudTrackIdentity::key).toSet()
            val merged = if (remote.found && remote.payload != null) mergeSnapshots(remote.payload, local, localTrackKeys) else local
            var finalSnapshot = merged

            var revision = remote.revision
            var pushed = push(token, revision, merged)
            if (pushed.conflict) {
                val latest = request("/api/sync/pull", "GET", token)
                    .let { json.decodeFromString<CloudSyncEnvelope>(it) }
                val latestPayload = latest.payload ?: error("Cloud changed but returned no backup.")
                val retryLocal = buildLocalSnapshot()
                val retryTrackKeys = container.database.trackDao().getAllTracks().map(CloudTrackIdentity::key).toSet()
                val retrySnapshot = mergeSnapshots(latestPayload, retryLocal, retryTrackKeys)
                revision = latest.revision
                pushed = push(token, revision, retrySnapshot)
                if (pushed.conflict) error("Cloud data changed again on another device. Retry sync in a moment.")
                applySnapshot(retrySnapshot)
                finalSnapshot = retrySnapshot
            } else {
                applySnapshot(merged)
            }

            preferences.edit()
                .putLong("revision", pushed.revision)
                .putLong("last_sync_ms", System.currentTimeMillis())
                .putString("snapshot", json.encodeToString(finalSnapshot))
                .apply()
            "Cloud sync complete • revision ${pushed.revision}"
        }
    }

    private suspend fun push(token: String, revision: Long, payload: CloudBackupPayload): CloudPushResponse {
        val body = json.encodeToString(CloudPushRequest(revision, payload))
        val response = request("/api/sync/push", "POST", token, body)
        return json.decodeFromString(response)
    }

    private suspend fun buildLocalSnapshot(): CloudBackupPayload {
        val tracks = container.database.trackDao().getAllTracks()
        val trackById = tracks.associateBy { it.id }
        val metas = container.database.trackDao().getAllUserMeta().mapNotNull { meta ->
            val track = trackById[meta.trackId] ?: return@mapNotNull null
            CloudTrackMetadata(
                trackKey = CloudTrackIdentity.key(track),
                isFavorite = meta.isFavorite,
                rating = meta.rating.coerceIn(0, 5),
                notes = meta.notes,
                personalTags = meta.personalTags,
                customTitle = meta.customTitle,
                customArtist = meta.customArtist,
                customAlbum = meta.customAlbum,
                customGenre = meta.customGenre,
                customYear = meta.customYear,
                musicBrainzRecordingId = meta.musicBrainzRecordingId,
                musicBrainzReleaseId = meta.musicBrainzReleaseId,
                remoteArtworkUrl = meta.remoteArtworkUrl
            )
        }
        val playlists = container.database.playlistDao().getAllPlaylists().map { playlist ->
            val keys = container.database.playlistDao().getEntries(playlist.id).mapNotNull { entry ->
                trackById[entry.trackId]?.let(CloudTrackIdentity::key)
            }
            CloudPlaylistRecord(
                cloudId = playlist.cloudId,
                name = playlist.name,
                description = playlist.description,
                createdAtMs = playlist.createdAtMs,
                updatedAtMs = playlist.updatedAtMs,
                trackKeys = keys
            )
        }
        return CloudBackupPayload(
            exportedAtMs = System.currentTimeMillis(),
            playlists = playlists,
            tracks = metas,
            customization = container.preferences.getCustomization(),
            customPresets = container.preferences.customPresetsFlow.first(),
            equalizerProfiles = container.preferences.equalizerProfilesFlow.first()
        )
    }

    private fun mergeSnapshots(remote: CloudBackupPayload, local: CloudBackupPayload, localTrackKeys: Set<String>): CloudBackupPayload {
        val localPlaylists = local.playlists.associateBy { it.cloudId }
        val remotePlaylists = remote.playlists.associateBy { it.cloudId }
        val mergedPlaylists = (remotePlaylists.keys + localPlaylists.keys).mapNotNull { id ->
            val cloud = remotePlaylists[id]
            val device = localPlaylists[id]
            when {
                device == null -> cloud
                cloud == null -> device
                else -> device.copy(trackKeys = (device.trackKeys + cloud.trackKeys.filterNot { it in localTrackKeys }).distinct())
            }
        }
        val mergedTracks = (remote.tracks.associateBy { it.trackKey } + local.tracks.associateBy { it.trackKey })
            .values.toList()
        return local.copy(
            exportedAtMs = System.currentTimeMillis(),
            playlists = mergedPlaylists,
            tracks = mergedTracks,
            customPresets = (remote.customPresets.associateBy { it.id } + local.customPresets.associateBy { it.id }).values.toList(),
            equalizerProfiles = (remote.equalizerProfiles.associateBy { it.id } + local.equalizerProfiles.associateBy { it.id }).values.toList()
        )
    }

    private suspend fun applySnapshot(snapshot: CloudBackupPayload) {
        require(snapshot.schemaVersion == 1) { "Unsupported cloud backup version." }
        val localTracks = container.database.trackDao().getAllTracks()
        val tracksByKey = localTracks.associateBy(CloudTrackIdentity::key)
        container.database.withTransaction {
            snapshot.tracks.forEach { cloud ->
                val local = tracksByKey[cloud.trackKey] ?: return@forEach
                val old = container.database.trackDao().getUserMeta(local.id) ?: TrackUserMetaEntity(trackId = local.id)
                container.database.trackDao().upsertUserMeta(
                    old.copy(
                        isFavorite = cloud.isFavorite,
                        rating = cloud.rating.coerceIn(0, 5),
                        notes = cloud.notes,
                        personalTags = cloud.personalTags,
                        customTitle = cloud.customTitle,
                        customArtist = cloud.customArtist,
                        customAlbum = cloud.customAlbum,
                        customGenre = cloud.customGenre,
                        customYear = cloud.customYear,
                        musicBrainzRecordingId = cloud.musicBrainzRecordingId,
                        musicBrainzReleaseId = cloud.musicBrainzReleaseId,
                        remoteArtworkUrl = cloud.remoteArtworkUrl
                    )
                )
            }

            val playlistDao = container.database.playlistDao()
            val existing = playlistDao.getAllPlaylists().associateBy { it.cloudId }
            snapshot.playlists.forEach { cloud ->
                val current = existing[cloud.cloudId]
                val playlistId = if (current == null) {
                    playlistDao.insertPlaylist(
                        PlaylistEntity(
                            cloudId = cloud.cloudId,
                            name = cloud.name,
                            description = cloud.description,
                            createdAtMs = cloud.createdAtMs,
                            updatedAtMs = cloud.updatedAtMs
                        )
                    )
                } else {
                    playlistDao.updatePlaylist(current.id, cloud.name, cloud.description, cloud.updatedAtMs)
                    current.id
                }
                val resolvedTrackIds = cloud.trackKeys.mapNotNull { tracksByKey[it]?.id }
                playlistDao.replacePlaylistTracks(playlistId, resolvedTrackIds, cloud.updatedAtMs)
            }
        }
        container.preferences.saveCustomization(snapshot.customization)
        snapshot.customPresets.forEach { container.preferences.saveCustomPreset(it) }
        if (snapshot.equalizerProfiles.isNotEmpty()) {
            container.preferences.saveEqualizerProfiles(snapshot.equalizerProfiles)
        }
    }

    private fun request(path: String, method: String, token: String, body: String? = null): String {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299 && status != 409) {
                val message = runCatching { org.json.JSONObject(text).optString("error") }.getOrNull()
                error(message?.takeIf { it.isNotBlank() } ?: "Cloud API returned HTTP $status.")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }
}
