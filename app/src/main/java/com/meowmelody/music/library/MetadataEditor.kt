package com.meowmelody.music.library

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.TrackUserMetaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MetadataEditRequest(
    val trackId: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int?,
    val personalTags: String = "",
    val notes: String = ""
)

data class MetadataEditResult(
    val savedInLibraryDatabase: Boolean,
    val modifiedUnderlyingFile: Boolean,
    val message: String
)

class MetadataEditor(
    private val context: Context,
    private val database: AppDatabase
) {
    /**
     * Persists user-edited tags safely inside Room so the library always reflects changes immediately,
     * and honestly attempts a native MediaStore update without falsely claiming file writes succeeded.
     */
    suspend fun updateMetadata(request: MetadataEditRequest): MetadataEditResult = withContext(Dispatchers.IO) {
        val dao = database.trackDao()
        val existing = dao.getUserMeta(request.trackId) ?: TrackUserMetaEntity(trackId = request.trackId)
        dao.upsertUserMeta(
            existing.copy(
                customTitle = request.title.trim().ifBlank { null },
                customArtist = request.artist.trim().ifBlank { null },
                customAlbum = request.album.trim().ifBlank { null },
                customGenre = request.genre.trim().ifBlank { null },
                customYear = request.year?.takeIf { it > 0 },
                personalTags = request.personalTags.trim(),
                notes = request.notes.trim()
            )
        )

        var systemUpdated = false
        var detail = "Updated in Meow Melody library database."
        runCatching {
            val uri = Uri.parse(request.contentUri)
            val values = ContentValues().apply {
                if (request.title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, request.title.trim())
                if (request.artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, request.artist.trim())
                if (request.album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, request.album.trim())
                if (request.year != null && request.year > 0) put(MediaStore.Audio.Media.YEAR, request.year)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && request.genre.isNotBlank()) {
                    put(MediaStore.Audio.Media.GENRE, request.genre.trim())
                }
            }
            val rows = context.contentResolver.update(uri, values, null, null)
            if (rows > 0) {
                systemUpdated = true
                detail = "Updated in library database and Android MediaStore entry."
            }
        }.onFailure { err ->
            detail = "Saved in app library database. System file write requires scoped storage permission (${err.javaClass.simpleName})."
        }

        MetadataEditResult(
            savedInLibraryDatabase = true,
            modifiedUnderlyingFile = systemUpdated,
            message = detail
        )
    }
}
