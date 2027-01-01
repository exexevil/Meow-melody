package com.meowmelody.music.cloud

import com.meowmelody.music.data.TrackEntity
import java.security.MessageDigest
import java.util.Locale

object CloudTrackIdentity {
    fun key(track: TrackEntity): String = key(
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs
    )

    fun key(title: String, artist: String, album: String, durationMs: Long): String {
        fun normalize(value: String): String =
            value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val canonical = listOf(
            normalize(title),
            normalize(artist),
            normalize(album),
            (durationMs / 1000L).toString()
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
