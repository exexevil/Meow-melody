package com.meowmelody.music.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.meowmelody.music.domain.AppearancePreset
import com.meowmelody.music.domain.LyricsBackupEntry
import com.meowmelody.music.domain.MeowMelodyBackup
import com.meowmelody.music.domain.Playlist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }
}

internal object BackupLyricsLogic {
    fun entriesForRestore(
        lyricsCache: Map<Long, LyricsBackupEntry>,
        legacyOverrides: Map<Long, String>
    ): Map<Long, LyricsBackupEntry> {
        val legacyEntries = legacyOverrides.mapValues { (_, rawText) ->
            LyricsBackupEntry(rawText = rawText, sourceLabel = "Restored")
        }
        // Merge partial/mixed backups too; detailed v3 entries override their legacy raw-only form.
        return legacyEntries + lyricsCache
    }
}

internal object BackupNameLogic {
    fun uniqueRestoredPlaylistName(name: String, existingNames: Set<String>): String {
        val baseName = name.ifBlank { "Restored Playlist" }
        if (baseName !in existingNames) return baseName

        var suffix = 1
        while (true) {
            val candidate = if (suffix == 1) {
                "$baseName (Restored)"
            } else {
                "$baseName (Restored $suffix)"
            }
            if (candidate !in existingNames) return candidate
            suffix++
        }
    }
}

class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val preferences: PreferencesRepository
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun exportBackupToUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val customization = preferences.getCustomization()
            val presets = preferences.customPresetsFlow.first()
            val eqProfiles = preferences.equalizerProfilesFlow.first()
            val userMeta = database.trackDao().getAllUserMeta()
            val playlists = database.playlistDao().getAllPlaylists().map { pl ->
                val entries = database.playlistDao().getEntries(pl.id)
                Playlist(
                    id = pl.id,
                    name = pl.name,
                    description = pl.description,
                    createdAtMs = pl.createdAtMs,
                    updatedAtMs = pl.updatedAtMs,
                    trackIds = entries.map { it.trackId }
                )
            }
            val lyrics = database.extrasDao().getAllLyrics().associate { entry ->
                entry.trackId to LyricsBackupEntry(
                    rawText = entry.rawText,
                    offsetMs = entry.offsetMs,
                    sourceLabel = entry.sourceLabel,
                    updatedAtMs = entry.updatedAtMs
                )
            }
            val excluded = database.extrasDao().getExcludedFolders()

            val backup = MeowMelodyBackup(
                version = CURRENT_BACKUP_VERSION,
                exportedAtMs = System.currentTimeMillis(),
                customization = customization,
                customPresets = presets,
                playlists = playlists,
                favoriteTrackIds = userMeta.filter { it.isFavorite }.map { it.trackId },
                ratings = userMeta.filter { it.rating > 0 }.associate { it.trackId to it.rating },
                notes = userMeta.filter { it.notes.isNotBlank() }.associate { it.trackId to it.notes },
                tags = userMeta.filter { it.personalTags.isNotBlank() }.associate { it.trackId to it.personalTags },
                lyricsCache = lyrics,
                equalizerProfiles = eqProfiles,
                excludedFolders = excluded
            )

            val output = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open destination file for backup")
            output.use { stream ->
                stream.write(json.encodeToString(backup).toByteArray(Charsets.UTF_8))
            }
            "Backup v$CURRENT_BACKUP_VERSION exported (${playlists.size} playlists, ${backup.favoriteTrackIds.size} favorites)"
        }
    }

    suspend fun restoreBackupFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected backup file")
            val content = input.use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read <= 0) break
                    total += read
                    require(total <= MAX_BACKUP_BYTES) {
                        "Backup file exceeds 16 MB safety limit"
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toString(Charsets.UTF_8.name())
            }
            require(content.isNotBlank()) { "Selected backup file is empty" }
            val backup = json.decodeFromString<MeowMelodyBackup>(content)
            require(backup.version in 1..CURRENT_BACKUP_VERSION) {
                "Unsupported backup version (${backup.version})"
            }

            // Apply all database changes atomically so partial imports can never corrupt data
            database.withTransaction {
                val trackDao = database.trackDao()
                val allIds = (backup.favoriteTrackIds + backup.ratings.keys + backup.notes.keys + backup.tags.keys).toSet()
                for (trackId in allIds) {
                    val existing = trackDao.getUserMeta(trackId) ?: TrackUserMetaEntity(trackId = trackId)
                    trackDao.upsertUserMeta(
                        existing.copy(
                            isFavorite = if (trackId in backup.favoriteTrackIds) true else existing.isFavorite,
                            rating = backup.ratings[trackId]?.coerceIn(0, 5) ?: existing.rating,
                            notes = backup.notes[trackId] ?: existing.notes,
                            personalTags = backup.tags[trackId] ?: existing.personalTags
                        )
                    )
                }

                val playlistDao = database.playlistDao()
                val existingNames = playlistDao.getAllPlaylists().mapTo(mutableSetOf()) { it.name }
                for (pl in backup.playlists) {
                    val targetName = BackupNameLogic.uniqueRestoredPlaylistName(pl.name, existingNames)
                    existingNames.add(targetName)
                    val newId = playlistDao.insertPlaylist(
                        PlaylistEntity(
                            name = targetName,
                            description = pl.description,
                            createdAtMs = pl.createdAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    playlistDao.replacePlaylistTracks(newId, pl.trackIds, System.currentTimeMillis())
                }

                val extrasDao = database.extrasDao()
                BackupLyricsLogic.entriesForRestore(backup.lyricsCache, backup.lyricsOverrides)
                    .forEach { (trackId, entry) ->
                        if (entry.rawText.isNotBlank()) {
                            extrasDao.upsertLyrics(
                                LyricsCacheEntity(
                                    trackId = trackId,
                                    rawText = entry.rawText,
                                    offsetMs = entry.offsetMs,
                                    sourceLabel = entry.sourceLabel.ifBlank { "Restored" },
                                    updatedAtMs = entry.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                backup.excludedFolders.forEach { path ->
                    if (path.isNotBlank()) {
                        extrasDao.excludeFolder(ExcludedFolderEntity(path))
                    }
                }
            }

            // Persist preferences after database transaction succeeds
            preferences.saveCustomization(backup.customization)
            backup.customPresets.forEach { preset -> preferences.saveCustomPreset(preset) }
            if (backup.equalizerProfiles.isNotEmpty()) {
                preferences.saveEqualizerProfiles(backup.equalizerProfiles)
            }

            "Restored v${backup.version} backup (${backup.playlists.size} playlists, ${backup.customPresets.size} presets)"
        }
    }

    suspend fun exportPresetToUri(uri: Uri, preset: AppearancePreset): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open export file")
            stream.use { it.write(json.encodeToString(preset).toByteArray(Charsets.UTF_8)) }
            "Exported preset \"${preset.name}\""
        }
    }

    suspend fun importPresetFromUri(uri: Uri): Result<AppearancePreset> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open preset file")
            val content = stream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    require(total <= MAX_PRESET_BYTES) {
                        "Preset file exceeds 1 MB safety limit"
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toString(Charsets.UTF_8.name())
            }
            require(content.isNotBlank()) { "Selected preset file is empty" }
            val parsed = json.decodeFromString<AppearancePreset>(content)
            val unique = parsed.copy(id = "imported_${System.currentTimeMillis()}", isBuiltIn = false)
            preferences.saveCustomPreset(unique)
            unique
        }
    }

    companion object {
        const val CURRENT_BACKUP_VERSION = 3
        private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
        private const val MAX_PRESET_BYTES = 1024 * 1024
    }
}
