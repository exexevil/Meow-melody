package com.meowmelody.music.cloud

import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.EqualizerProfile
import com.meowmelody.music.domain.FullCustomizationState
import kotlinx.serialization.Serializable

@Serializable
data class CloudBackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val playlists: List<CloudPlaylistRecord> = emptyList(),
    val tracks: List<CloudTrackMetadata> = emptyList(),
    val customization: FullCustomizationState = FullCustomizationState(),
    val customPresets: List<AppearancePreset> = emptyList(),
    val equalizerProfiles: List<EqualizerProfile> = emptyList()
)

@Serializable
data class CloudPlaylistRecord(
    val cloudId: String,
    val name: String,
    val description: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val trackKeys: List<String>
)

@Serializable
data class CloudTrackMetadata(
    val trackKey: String,
    val isFavorite: Boolean = false,
    val rating: Int = 0,
    val notes: String = "",
    val personalTags: String = "",
    val customTitle: String? = null,
    val customArtist: String? = null,
    val customAlbum: String? = null,
    val customGenre: String? = null,
    val customYear: Int? = null,
    val musicBrainzRecordingId: String? = null,
    val musicBrainzReleaseId: String? = null,
    val remoteArtworkUrl: String? = null
)

@Serializable
data class CloudSyncEnvelope(
    val found: Boolean = false,
    val revision: Long = 0L,
    val updatedAt: String? = null,
    val payload: CloudBackupPayload? = null
)

@Serializable
data class CloudPushRequest(
    val expectedRevision: Long,
    val payload: CloudBackupPayload
)

@Serializable
data class CloudPushResponse(
    val saved: Boolean = false,
    val conflict: Boolean = false,
    val revision: Long = 0L,
    val updatedAt: String? = null,
    val error: String? = null
)
