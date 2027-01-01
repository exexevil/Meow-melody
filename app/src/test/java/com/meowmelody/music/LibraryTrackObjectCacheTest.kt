package com.meowmelody.music

import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.ui.LibraryTrackObjectCache
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTrackObjectCacheTest {

    @Test
    fun unchangedRowsReuseTrackObjectsWhenOneMetadataRowChanges() {
        val cache = LibraryTrackObjectCache()
        val rows = listOf(track(1L), track(2L))

        val first = cache.materialize(rows, emptyMap())
        val updated = cache.materialize(
            rows,
            mapOf(1L to TrackUserMetaEntity(trackId = 1L, isFavorite = true))
        )

        assertNotSame(first[0], updated[0])
        assertSame(first[1], updated[1])
        assertTrue(updated[0].isFavorite)
    }

    @Test
    fun changedMediaStoreRowRebuildsOnlyThatTrackObject() {
        val cache = LibraryTrackObjectCache()
        val originalRows = listOf(track(1L), track(2L))
        val first = cache.materialize(originalRows, emptyMap())

        val changedRows = listOf(track(1L), track(2L, title = "Updated title"))
        val updated = cache.materialize(changedRows, emptyMap())

        assertSame(first[0], updated[0])
        assertNotSame(first[1], updated[1])
    }

    @Test
    fun deletedRowsAreEvictedAndCanBeRematerialized() {
        val cache = LibraryTrackObjectCache()
        val row = track(7L)

        val first = cache.materialize(listOf(row), emptyMap()).single()
        cache.materialize(emptyList(), emptyMap())
        val afterReinsert = cache.materialize(listOf(row), emptyMap()).single()

        assertNotSame(first, afterReinsert)
    }

    private fun track(id: Long, title: String = "Track $id") = TrackEntity(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = title,
        artist = "Artist",
        album = "Album",
        albumId = 1L,
        albumArtist = "Artist",
        genre = "Pop",
        composer = "",
        trackNumber = id.toInt(),
        discNumber = 1,
        year = 2024,
        durationMs = 180_000L,
        sizeBytes = 4_000_000L,
        mimeType = "audio/mpeg",
        folderPath = "/Music",
        fileName = "$title.mp3",
        dateAddedSec = 1_700_000_000L,
        dateModifiedSec = 1_700_000_000L,
        artworkUri = null
    )
}
