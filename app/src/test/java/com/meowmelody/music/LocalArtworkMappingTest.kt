package com.meowmelody.music

import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.data.toDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalArtworkMappingTest {
    @Test
    fun legacyRemoteArtworkUrlIsNeverUsedAsTrackArtwork() {
        val track = localTrack(artworkUri = null)
        val legacyMeta = TrackUserMetaEntity(
            trackId = track.id,
            remoteArtworkUrl = "https://example.invalid/remote-cover.jpg"
        )

        assertNull(track.toDomain(legacyMeta).artworkUri)
    }

    @Test
    fun localMediaStoreArtworkRemainsAvailable() {
        val localArtwork = "content://media/external/audio/albumart/42"
        val track = localTrack(artworkUri = localArtwork)
        val legacyMeta = TrackUserMetaEntity(
            trackId = track.id,
            remoteArtworkUrl = "https://example.invalid/remote-cover.jpg"
        )

        assertEquals(localArtwork, track.toDomain(legacyMeta).artworkUri)
    }

    private fun localTrack(artworkUri: String?) = TrackEntity(
        id = 42L,
        contentUri = "content://media/external/audio/media/42",
        title = "Local Track",
        artist = "Local Artist",
        album = "Local Album",
        albumId = 7L,
        albumArtist = "Local Artist",
        genre = "Test",
        composer = "",
        trackNumber = 1,
        discNumber = 1,
        year = 2025,
        durationMs = 180_000L,
        sizeBytes = 4_000_000L,
        mimeType = "audio/mpeg",
        folderPath = "/storage/emulated/0/Music",
        fileName = "local-track.mp3",
        dateAddedSec = 0L,
        dateModifiedSec = 0L,
        artworkUri = artworkUri,
        volumeName = "external_primary"
    )
}
