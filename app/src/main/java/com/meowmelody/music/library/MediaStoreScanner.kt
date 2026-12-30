package com.meowmelody.music.library

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.room.withTransaction
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.domain.LibraryScanState
import com.meowmelody.music.domain.SyncLogic
import com.meowmelody.music.domain.SyncVolumeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Incremental, generation-aware MediaStore scanner backed by Room transactions.
 *
 * Key improvements over full scans:
 * - API 30+: Checks [MediaStore.getVersion] and [MediaStore.getGeneration] per volume.
 *   Skips scanning completely on warm launches when nothing changed.
 * - API 30+: Queries only rows with `GENERATION_ADDED > lastGen OR GENERATION_MODIFIED > lastGen`.
 * - Lightweight `_ID`-only reconciliation deletes missing tracks in SQLite-safe chunks of 450
 *   (fixes the >900-track deletion bug completely).
 * - API 26-29: Diffs only `(id, dateModifiedSec)` timestamps instead of loading full track entities.
 * - Debounced [ContentObserver] (1.5s) reacts automatically to newly added/removed audio files.
 * - Protected by a [Mutex] so duplicate scans never race.
 */
class MediaStoreScanner(
    private val context: Context,
    private val database: AppDatabase,
    private val preferences: PreferencesRepository
) {
    private val _scanState = MutableStateFlow(LibraryScanState())
    val scanState: StateFlow<LibraryScanState> = _scanState.asStateFlow()

    private val scanMutex = Mutex()
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debounceJob: Job? = null
    private var registeredObserver: ContentObserver? = null

    /**
     * Lightweight launch entry point: reads MediaStore version/generation and skips scanning
     * entirely if Room cache is already up-to-date.
     */
    suspend fun syncIfNeeded(): Result<Int> = scanLibrary(forceFullRescan = false)

    /**
     * Scans device audio libraries incrementally (or fully when [forceFullRescan] is true).
     */
    suspend fun scanLibrary(forceFullRescan: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        if (!scanMutex.tryLock()) {
            return@withContext Result.success(0)
        }
        try {
            val excludedPrefixes = database.extrasDao().getExcludedFolders()
                .map { it.trimEnd('/').lowercase() }
                .filter { it.isNotBlank() }
                .toSet()

            val cachedTrackCount = database.trackDao().getTrackCount()
            val previousStates = if (forceFullRescan) {
                emptyMap()
            } else {
                preferences.getSyncVolumeStates().associateBy { it.volumeName }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                syncApi30Plus(forceFullRescan, cachedTrackCount, previousStates, excludedPrefixes)
            } else {
                syncLegacy(forceFullRescan, cachedTrackCount, excludedPrefixes)
            }
        } catch (err: Exception) {
            _scanState.value = LibraryScanState(
                isScanning = false,
                statusMessage = "Sync error: ${err.localizedMessage ?: "Permission or MediaStore failure"}"
            )
            Result.failure(err)
        } finally {
            scanMutex.unlock()
        }
    }

    private suspend fun syncApi30Plus(
        forceFullRescan: Boolean,
        cachedTrackCount: Int,
        previousStates: Map<String, SyncVolumeState>,
        excludedPrefixes: Set<String>
    ): Result<Int> {
        val volumes = MediaStore.getExternalVolumeNames(context)
        if (volumes.isEmpty()) {
            return Result.success(0)
        }

        val nowMs = System.currentTimeMillis()
        val nextStates = mutableListOf<SyncVolumeState>()
        var anyFullScanNeeded = false
        var anyIncrementalNeeded = false

        val volumePlans = volumes.map { vol ->
            val version = runCatching { MediaStore.getVersion(context, vol) }.getOrDefault("")
            val generation = runCatching { MediaStore.getGeneration(context, vol) }.getOrDefault(0L)
            val prev = previousStates[vol]
            val plan = SyncLogic.planVolumeSync(
                forceFullRescan = forceFullRescan,
                cachedTrackCount = cachedTrackCount,
                previousState = prev,
                currentVersion = version,
                currentGeneration = generation
            )
            if (plan == SyncLogic.SyncPlan.FULL_SCAN) anyFullScanNeeded = true
            if (plan == SyncLogic.SyncPlan.INCREMENTAL_GENERATION) anyIncrementalNeeded = true
            Triple(vol, Triple(version, generation, prev?.lastGeneration ?: 0L), plan)
        }

        // Fast path: nothing changed across any volume and Room already holds cached library
        if (!anyFullScanNeeded && !anyIncrementalNeeded && cachedTrackCount > 0) {
            _scanState.value = LibraryScanState(
                isScanning = false,
                scannedCount = cachedTrackCount,
                totalCount = cachedTrackCount,
                statusMessage = "Library up to date ($cachedTrackCount tracks)",
                lastSyncWasIncremental = true
            )
            return Result.success(0)
        }

        _scanState.value = LibraryScanState(
            isScanning = true,
            statusMessage = if (anyFullScanNeeded) "Indexing audio library…" else "Checking library changes…",
            lastSyncWasIncremental = !anyFullScanNeeded
        )

        var upsertedTotal = 0
        val activeIds = HashSet<Long>(cachedTrackCount.coerceAtLeast(128))
        val artworkBaseUri = Uri.parse("content://media/external/audio/albumart")
        val projection = buildProjectionApi30()

        for ((vol, meta, plan) in volumePlans) {
            val (version, currentGen, prevGen) = meta
            val collection = MediaStore.Audio.Media.getContentUri(vol)

            when (plan) {
                SyncLogic.SyncPlan.SKIP_UNCHANGED -> {
                    // Still collect active IDs for unified deletion reconciliation only if another volume ran full
                    collectVolumeActiveIds(collection, excludedPrefixes, activeIds)
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
                SyncLogic.SyncPlan.INCREMENTAL_GENERATION -> {
                    val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0 AND " +
                        "(${MediaStore.Audio.Media.GENERATION_ADDED} > ? OR ${MediaStore.Audio.Media.GENERATION_MODIFIED} > ?)"
                    val args = arrayOf(prevGen.toString(), prevGen.toString())
                    val batch = queryTracks(collection, projection, sel, args, artworkBaseUri, excludedPrefixes, null)
                    if (batch.isNotEmpty()) {
                        upsertChunked(batch)
                        upsertedTotal += batch.size
                    }
                    collectVolumeActiveIds(collection, excludedPrefixes, activeIds)
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
                SyncLogic.SyncPlan.FULL_SCAN -> {
                    val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
                    val batch = queryTracks(collection, projection, sel, null, artworkBaseUri, excludedPrefixes, activeIds)
                    if (batch.isNotEmpty()) {
                        upsertChunked(batch)
                        upsertedTotal += batch.size
                    }
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
            }
        }

        // Chunk-safe stale deletion reconciliation (fixes >900-track bug completely)
        val cachedIds = database.trackDao().getAllTrackIds()
        val staleIds = SyncLogic.findStaleTrackIds(cachedIds, activeIds)
        if (staleIds.isNotEmpty()) {
            database.withTransaction {
                SyncLogic.chunkIdsForDelete(staleIds).forEach { chunk ->
                    database.trackDao().deleteTracksByIds(chunk)
                }
            }
        }

        preferences.saveSyncVolumeStates(nextStates)
        val finalCount = activeIds.size
        _scanState.value = LibraryScanState(
            isScanning = false,
            scannedCount = finalCount,
            totalCount = finalCount,
            statusMessage = if (upsertedTotal == 0 && staleIds.isEmpty()) {
                "Library up to date ($finalCount tracks)"
            } else {
                "Synced $upsertedTotal updated, ${staleIds.size} removed ($finalCount total)"
            },
            lastSyncWasIncremental = !anyFullScanNeeded
        )
        return Result.success(upsertedTotal)
    }

    private suspend fun syncLegacy(
        forceFullRescan: Boolean,
        cachedTrackCount: Int,
        excludedPrefixes: Set<String>
    ): Result<Int> {
        _scanState.value = LibraryScanState(
            isScanning = true,
            statusMessage = if (forceFullRescan || cachedTrackCount == 0) "Indexing audio library…" else "Checking library changes…",
            lastSyncWasIncremental = !forceFullRescan && cachedTrackCount > 0
        )

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val artworkBaseUri = Uri.parse("content://media/external/audio/albumart")
        val existingTimestamps = if (forceFullRescan) {
            emptyMap()
        } else {
            database.trackDao().getAllTrackTimestamps().associate { it.id to it.dateModifiedSec }
        }

        val projection = buildProjectionLegacy()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        val discovered = ArrayList<TrackEntity>()
        val activeIds = HashSet<Long>(existingTimestamps.size.coerceAtLeast(128))

        context.contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
            val cols = CursorCols.from(cursor)
            val total = cursor.count
            var idx = 0
            while (cursor.moveToNext()) {
                idx++
                val id = cursor.getLong(cols.id)
                val folderPath = resolveFolderPath(cursor, cols)
                if (SyncLogic.isFolderExcluded(folderPath, excludedPrefixes)) continue
                activeIds.add(id)

                val modified = if (cols.modified >= 0) cursor.getLong(cols.modified) else 0L
                if (!forceFullRescan && existingTimestamps[id] == modified) continue

                discovered.add(mapCursorRow(cursor, cols, collection, artworkBaseUri, id, folderPath, modified))
                if (idx % 100 == 0 || idx == total) {
                    _scanState.value = LibraryScanState(
                        isScanning = true,
                        scannedCount = idx,
                        totalCount = total,
                        statusMessage = "Indexed $idx of $total audio files…"
                    )
                }
            }
        }

        if (discovered.isNotEmpty()) {
            upsertChunked(discovered)
        }

        val staleIds = SyncLogic.findStaleTrackIds(existingTimestamps.keys.ifEmpty { database.trackDao().getAllTrackIds() }, activeIds)
        if (staleIds.isNotEmpty()) {
            database.withTransaction {
                SyncLogic.chunkIdsForDelete(staleIds).forEach { chunk ->
                    database.trackDao().deleteTracksByIds(chunk)
                }
            }
        }

        val finalCount = activeIds.size
        _scanState.value = LibraryScanState(
            isScanning = false,
            scannedCount = finalCount,
            totalCount = finalCount,
            statusMessage = "Library ready ($finalCount tracks)",
            lastSyncWasIncremental = !forceFullRescan && cachedTrackCount > 0
        )
        return Result.success(discovered.size)
    }

    private suspend fun upsertChunked(tracks: List<TrackEntity>) {
        database.withTransaction {
            tracks.chunked(250).forEach { chunk ->
                database.trackDao().upsertTracks(chunk)
            }
        }
    }

    private fun collectVolumeActiveIds(
        collection: Uri,
        excludedPrefixes: Set<String>,
        outActiveIds: MutableSet<Long>
    ) {
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        context.contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            while (cursor.moveToNext()) {
                val rawData = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else ""
                val folderPath = when {
                    rawData.contains('/') -> rawData.substringBeforeLast('/')
                    relPath.isNotBlank() -> "/${relPath.trimEnd('/')}"
                    else -> "/Music"
                }
                if (!SyncLogic.isFolderExcluded(folderPath, excludedPrefixes)) {
                    outActiveIds.add(cursor.getLong(idCol))
                }
            }
        }
    }

    private fun queryTracks(
        collection: Uri,
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>?,
        artworkBaseUri: Uri,
        excludedPrefixes: Set<String>,
        outActiveIds: MutableSet<Long>?
    ): List<TrackEntity> {
        val result = ArrayList<TrackEntity>()
        context.contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
            val cols = CursorCols.from(cursor)
            val total = cursor.count
            var index = 0
            while (cursor.moveToNext()) {
                index++
                val id = cursor.getLong(cols.id)
                val folderPath = resolveFolderPath(cursor, cols)
                if (SyncLogic.isFolderExcluded(folderPath, excludedPrefixes)) continue
                outActiveIds?.add(id)
                val modified = if (cols.modified >= 0) cursor.getLong(cols.modified) else 0L
                result.add(mapCursorRow(cursor, cols, collection, artworkBaseUri, id, folderPath, modified))
                if (index % 150 == 0 || index == total) {
                    _scanState.value = _scanState.value.copy(
                        isScanning = true,
                        scannedCount = index,
                        totalCount = total,
                        statusMessage = "Indexed $index of $total audio files…"
                    )
                }
            }
        }
        return result
    }

    private fun resolveFolderPath(cursor: android.database.Cursor, cols: CursorCols): String {
        val rawData = if (cols.data >= 0) cursor.getString(cols.data).orEmpty() else ""
        val relPath = if (cols.relPath >= 0) cursor.getString(cols.relPath).orEmpty() else ""
        return when {
            rawData.contains('/') -> rawData.substringBeforeLast('/')
            relPath.isNotBlank() -> "/${relPath.trimEnd('/')}"
            else -> "/Music"
        }
    }

    private fun mapCursorRow(
        cursor: android.database.Cursor,
        cols: CursorCols,
        collection: Uri,
        artworkBaseUri: Uri,
        id: Long,
        folderPath: String,
        modifiedSec: Long
    ): TrackEntity {
        val contentUri = ContentUris.withAppendedId(collection, id).toString()
        val albumId = if (cols.albumId >= 0) cursor.getLong(cols.albumId) else 0L
        val rawTrackNum = if (cols.track >= 0) cursor.getInt(cols.track) else 0
        val discNumber = when {
            cols.disc >= 0 && cursor.getInt(cols.disc) > 0 -> cursor.getInt(cols.disc)
            rawTrackNum >= 1000 -> rawTrackNum / 1000
            else -> 1
        }
        val trackNumber = if (rawTrackNum >= 1000) rawTrackNum % 1000 else rawTrackNum
        val artworkUri = if (albumId > 0L) {
            ContentUris.withAppendedId(artworkBaseUri, albumId).toString()
        } else null

        val fileName = if (cols.displayName >= 0) cursor.getString(cols.displayName).orEmpty() else ""
        val rawTitle = if (cols.title >= 0) cursor.getString(cols.title).orEmpty() else ""
        val cleanTitle = rawTitle.ifBlank { fileName.substringBeforeLast('.').ifBlank { "Untitled Track" } }
        val rawArtist = if (cols.artist >= 0) cursor.getString(cols.artist).orEmpty() else ""
        val rawAlbum = if (cols.album >= 0) cursor.getString(cols.album).orEmpty() else ""

        return TrackEntity(
            id = id,
            contentUri = contentUri,
            title = cleanTitle,
            artist = rawArtist.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist",
            album = rawAlbum.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album",
            albumId = albumId,
            albumArtist = if (cols.albumArtist >= 0) cursor.getString(cols.albumArtist).orEmpty() else "",
            genre = if (cols.genre >= 0) cursor.getString(cols.genre).orEmpty() else "",
            composer = if (cols.composer >= 0) cursor.getString(cols.composer).orEmpty() else "",
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = if (cols.year >= 0) cursor.getInt(cols.year) else 0,
            durationMs = if (cols.duration >= 0) cursor.getLong(cols.duration) else 0L,
            sizeBytes = if (cols.size >= 0) cursor.getLong(cols.size) else 0L,
            mimeType = if (cols.mime >= 0) cursor.getString(cols.mime).orEmpty() else "audio/*",
            folderPath = folderPath,
            fileName = fileName,
            dateAddedSec = if (cols.added >= 0) cursor.getLong(cols.added) else 0L,
            dateModifiedSec = modifiedSec,
            artworkUri = artworkUri,
            replayGainDb = null
        )
    }

    /**
     * Registers a debounced [ContentObserver] so external file additions/deletions sync incrementally
     * without hammering Room or the UI thread.
     */
    fun registerObserver() {
        if (registeredObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                debounceJob?.cancel()
                debounceJob = observerScope.launch {
                    delay(1_500L)
                    syncIfNeeded()
                }
            }
        }
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        runCatching {
            context.contentResolver.registerContentObserver(uri, true, observer)
            registeredObserver = observer
        }
    }

    fun unregisterObserver() {
        debounceJob?.cancel()
        debounceJob = null
        registeredObserver?.let { obs ->
            runCatching { context.contentResolver.unregisterContentObserver(obs) }
        }
        registeredObserver = null
    }

    private fun buildProjectionLegacy(): Array<String> = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.TRACK,
        MediaStore.Audio.Media.YEAR,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.Audio.Media.DATE_MODIFIED,
        MediaStore.Audio.Media.DATA
    )

    private fun buildProjectionApi30(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.COMPOSER,
            MediaStore.Audio.Media.DISC_NUMBER,
            MediaStore.Audio.Media.RELATIVE_PATH
        )
    } else {
        buildProjectionLegacy()
    }

    private data class CursorCols(
        val id: Int,
        val title: Int,
        val artist: Int,
        val album: Int,
        val albumId: Int,
        val track: Int,
        val year: Int,
        val duration: Int,
        val size: Int,
        val mime: Int,
        val displayName: Int,
        val added: Int,
        val modified: Int,
        val data: Int,
        val albumArtist: Int,
        val genre: Int,
        val composer: Int,
        val disc: Int,
        val relPath: Int
    ) {
        companion object {
            fun from(cursor: android.database.Cursor): CursorCols = CursorCols(
                id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID),
                title = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE),
                artist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST),
                album = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM),
                albumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID),
                track = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK),
                year = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR),
                duration = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION),
                size = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE),
                mime = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE),
                displayName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME),
                added = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED),
                modified = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED),
                data = cursor.getColumnIndex(MediaStore.Audio.Media.DATA),
                albumArtist = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST) else -1,
                genre = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1,
                composer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER) else -1,
                disc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.DISC_NUMBER) else -1,
                relPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
            )
        }
    }
}
