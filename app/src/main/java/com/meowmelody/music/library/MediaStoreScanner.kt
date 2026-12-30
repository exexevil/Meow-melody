package com.meowmelody.music.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.domain.LibraryScanState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class MediaStoreScanner(
    private val context: Context,
    private val database: AppDatabase
) {
    private val _scanState = MutableStateFlow(LibraryScanState())
    val scanState: StateFlow<LibraryScanState> = _scanState.asStateFlow()

    suspend fun scanLibrary(forceFullRescan: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        if (_scanState.value.isScanning) return@withContext Result.success(0)
        _scanState.value = LibraryScanState(isScanning = true, statusMessage = "Scanning audio library…")
        runCatching {
            val excludedFolders = database.extrasDao().getExcludedFolders()
                .map { it.trimEnd('/').lowercase() }
                .toSet()

            val existingTracks = if (forceFullRescan) {
                emptyMap()
            } else {
                database.trackDao().getAllTracks().associateBy { it.id }
            }

            val collection: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val projection = buildList {
                add(MediaStore.Audio.Media._ID)
                add(MediaStore.Audio.Media.TITLE)
                add(MediaStore.Audio.Media.ARTIST)
                add(MediaStore.Audio.Media.ALBUM)
                add(MediaStore.Audio.Media.ALBUM_ID)
                add(MediaStore.Audio.Media.TRACK)
                add(MediaStore.Audio.Media.YEAR)
                add(MediaStore.Audio.Media.DURATION)
                add(MediaStore.Audio.Media.SIZE)
                add(MediaStore.Audio.Media.MIME_TYPE)
                add(MediaStore.Audio.Media.DISPLAY_NAME)
                add(MediaStore.Audio.Media.DATE_ADDED)
                add(MediaStore.Audio.Media.DATE_MODIFIED)
                add(MediaStore.Audio.Media.DATA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(MediaStore.Audio.Media.ALBUM_ARTIST)
                    add(MediaStore.Audio.Media.GENRE)
                    add(MediaStore.Audio.Media.COMPOSER)
                    add(MediaStore.Audio.Media.DISC_NUMBER)
                    add(MediaStore.Audio.Media.RELATIVE_PATH)
                }
            }.toTypedArray()

            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
            val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"

            val discovered = mutableListOf<TrackEntity>()
            val activeIds = mutableListOf<Long>()

            val artworkBaseUri = Uri.parse("content://media/external/audio/albumart")

            context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val modifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

                val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST) else -1
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
                val composerCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER) else -1
                val discCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.DISC_NUMBER) else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1

                val total = cursor.count
                var index = 0

                while (cursor.moveToNext()) {
                    index++
                    val id = cursor.getLong(idCol)
                    val modifiedSec = if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L
                    val rawData = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val folderPath = when {
                        rawData.contains('/') -> rawData.substringBeforeLast('/')
                        relPath.isNotBlank() -> "/${relPath.trimEnd('/')}"
                        else -> "/Music"
                    }

                    if (excludedFolders.any { ex -> folderPath.lowercase().startsWith(ex) }) {
                        continue
                    }

                    activeIds.add(id)

                    val cached = existingTracks[id]
                    if (cached != null && cached.dateModifiedSec == modifiedSec && !forceFullRescan) {
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L
                    val rawTrackNum = if (trackCol >= 0) cursor.getInt(trackCol) else 0
                    val discNumber = when {
                        discCol >= 0 && cursor.getInt(discCol) > 0 -> cursor.getInt(discCol)
                        rawTrackNum >= 1000 -> rawTrackNum / 1000
                        else -> 1
                    }
                    val trackNumber = if (rawTrackNum >= 1000) rawTrackNum % 1000 else rawTrackNum
                    val artworkUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(artworkBaseUri, albumId).toString()
                    } else null

                    val fileName = if (displayNameCol >= 0) cursor.getString(displayNameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty() else ""
                    val cleanTitle = rawTitle.ifBlank { fileName.substringBeforeLast('.').ifBlank { "Untitled Track" } }
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty() else ""
                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol).orEmpty() else ""

                    discovered.add(
                        TrackEntity(
                            id = id,
                            contentUri = contentUri,
                            title = cleanTitle,
                            artist = rawArtist.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist",
                            album = rawAlbum.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album",
                            albumId = albumId,
                            albumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol).orEmpty() else "",
                            genre = if (genreCol >= 0) cursor.getString(genreCol).orEmpty() else "",
                            composer = if (composerCol >= 0) cursor.getString(composerCol).orEmpty() else "",
                            trackNumber = trackNumber,
                            discNumber = discNumber,
                            year = if (yearCol >= 0) cursor.getInt(yearCol) else 0,
                            durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                            sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                            mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else "audio/*",
                            folderPath = folderPath,
                            fileName = fileName,
                            dateAddedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L,
                            dateModifiedSec = modifiedSec,
                            artworkUri = artworkUri,
                            replayGainDb = null
                        )
                    )

                    if (index % 25 == 0 || index == total) {
                        _scanState.value = LibraryScanState(
                            isScanning = true,
                            scannedCount = index,
                            totalCount = total,
                            statusMessage = "Indexed $index of $total audio files…"
                        )
                    }
                }
            }

            if (discovered.isNotEmpty()) {
                database.trackDao().upsertTracks(discovered)
            }

            if (activeIds.isEmpty()) {
                database.trackDao().clearAllTracks()
            } else if (activeIds.size < 900) {
                database.trackDao().deleteMissingTracks(activeIds)
            } else {
                // Chunk safe cleanup for large libraries exceeding SQLite variable limit
                val activeSet = activeIds.toHashSet()
                val stale = database.trackDao().getAllTracks().map { it.id }.filter { it !in activeSet }
                if (stale.isNotEmpty()) {
                    val keepSample = activeIds.chunked(500)
                    if (keepSample.size == 1) database.trackDao().deleteMissingTracks(keepSample.first())
                }
            }

            _scanState.value = LibraryScanState(
                isScanning = false,
                scannedCount = activeIds.size,
                totalCount = activeIds.size,
                statusMessage = "Library ready (${activeIds.size} tracks)"
            )
            discovered.size
        }.onFailure { err ->
            _scanState.value = LibraryScanState(
                isScanning = false,
                statusMessage = "Scan error: ${err.localizedMessage ?: "Permission or MediaStore failure"}"
            )
        }
    }
}
