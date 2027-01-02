package com.meowmelody.music.library

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.room.withTransaction
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.PreferencesRepository
import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.domain.LibraryScanState
import com.meowmelody.music.domain.SyncLogic
import com.meowmelody.music.domain.SyncVolumeState
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.withContext

/**
 * Multi-volume, bounded-memory incremental MediaStore scanner backed by Room transactions.
 *
 * Key upgrades:
 * - Bounded RAM: flushes Room upserts every [UPSERT_BATCH_SIZE] rows while iterating the cursor
 *   instead of buffering an entire 10,000+ track library in memory.
 * - Multi-volume safe identity: stores `volumeName` and derives deterministic collision-free IDs
 *   via [SyncLogic.stableTrackId] (keeping `external_primary` IDs unchanged so all existing user
 *   playlists, favorites, ratings, notes, bookmarks, lyrics, and history stay intact).
 * - Unmounted storage protection: only reconciles stale deletions within currently mounted volumes
 *   so tracks from a temporarily ejected SD card or USB drive are preserved.
 * - SQLite-safe batched deletion chunks (<= 450 IDs).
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

    suspend fun syncIfNeeded(): Result<Int> = scanLibrary(forceFullRescan = false)

    suspend fun scanLibrary(forceFullRescan: Boolean = false): Result<Int> =
        PerformanceTiming.measureSuspend("Meow.Library.mediaStoreScan") {
            withContext(Dispatchers.IO) {
        // Do not silently drop a requested full rescan when another incremental scan is active.
        // In particular, folder-filter changes do not alter MediaStore generations.
        scanMutex.lock()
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
        } catch (cancelled: CancellationException) {
            // Preserve structured concurrency: cancellation must reach the caller.
            throw cancelled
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
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun syncApi30Plus(
        forceFullRescan: Boolean,
        cachedTrackCount: Int,
        previousStates: Map<String, SyncVolumeState>,
        excludedPrefixes: Set<String>
    ): Result<Int> {
        val mountedVolumes = MediaStore.getExternalVolumeNames(context)
        if (mountedVolumes.isEmpty()) {
            return Result.success(0)
        }

        val nowMs = System.currentTimeMillis()
        val nextStates = ArrayList<SyncVolumeState>(previousStates.size + mountedVolumes.size)
        // Preserve previous sync metadata for volumes that are currently unmounted
        previousStates.forEach { (vol, st) ->
            if (vol !in mountedVolumes) nextStates.add(st)
        }

        var anyFullScanNeeded = false
        var anyIncrementalNeeded = false

        val volumePlans = mountedVolumes.map { vol ->
            val version = runCatching { MediaStore.getVersion(context, vol) }.getOrDefault("")
            val generation = runCatching { MediaStore.getGeneration(context, vol) }.getOrDefault(0L)
            val prev = previousStates[vol]
            val volCachedCount = database.trackDao().getTrackCountByVolume(vol)
            val plan = SyncLogic.planVolumeSync(
                forceFullRescan = forceFullRescan,
                cachedTrackCount = volCachedCount,
                previousState = prev,
                currentVersion = version,
                currentGeneration = generation
            )
            if (plan == SyncLogic.SyncPlan.FULL_SCAN) anyFullScanNeeded = true
            if (plan == SyncLogic.SyncPlan.INCREMENTAL_GENERATION) anyIncrementalNeeded = true
            Triple(vol, Triple(version, generation, prev?.lastGeneration ?: 0L), plan)
        }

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
        var removedTotal = 0
        val artworkBaseUri = Uri.parse("content://media/external/audio/albumart")
        val projection = buildProjectionApi30()

        for ((vol, meta, plan) in volumePlans) {
            val (version, currentGen, prevGen) = meta
            val collection = MediaStore.Audio.Media.getContentUri(vol)

            when (plan) {
                SyncLogic.SyncPlan.SKIP_UNCHANGED -> {
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
                SyncLogic.SyncPlan.INCREMENTAL_GENERATION -> {
                    val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0 AND " +
                        "(${MediaStore.Audio.Media.GENERATION_ADDED} > ? OR ${MediaStore.Audio.Media.GENERATION_MODIFIED} > ?)"
                    val args = arrayOf(prevGen.toString(), prevGen.toString())
                    upsertedTotal += queryTracksBatched(
                        volumeName = vol,
                        collection = collection,
                        projection = projection,
                        selection = sel,
                        selectionArgs = args,
                        artworkBaseUri = artworkBaseUri,
                        excludedPrefixes = excludedPrefixes,
                        outActiveIds = null
                    )
                    // Per-volume stale check: protects tracks on unmounted SD cards!
                    val activeOnVol = HashSet<Long>()
                    collectVolumeActiveIds(vol, collection, excludedPrefixes, activeOnVol)
                    val cachedOnVol = database.trackDao().getTrackIdsByVolume(vol)
                    val staleOnVol = SyncLogic.findStaleTrackIdsForVolume(cachedOnVol, activeOnVol)
                    if (staleOnVol.isNotEmpty()) {
                        deleteStaleChunked(staleOnVol)
                        removedTotal += staleOnVol.size
                    }
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
                SyncLogic.SyncPlan.FULL_SCAN -> {
                    val activeOnVol = HashSet<Long>()
                    val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
                    upsertedTotal += queryTracksBatched(
                        volumeName = vol,
                        collection = collection,
                        projection = projection,
                        selection = sel,
                        selectionArgs = null,
                        artworkBaseUri = artworkBaseUri,
                        excludedPrefixes = excludedPrefixes,
                        outActiveIds = activeOnVol
                    )
                    val cachedOnVol = database.trackDao().getTrackIdsByVolume(vol)
                    val staleOnVol = SyncLogic.findStaleTrackIdsForVolume(cachedOnVol, activeOnVol)
                    if (staleOnVol.isNotEmpty()) {
                        deleteStaleChunked(staleOnVol)
                        removedTotal += staleOnVol.size
                    }
                    nextStates.add(SyncVolumeState(vol, version, currentGen, nowMs))
                }
            }
        }

        preferences.saveSyncVolumeStates(nextStates)
        val finalCount = database.trackDao().getTrackCount()
        _scanState.value = LibraryScanState(
            isScanning = false,
            scannedCount = finalCount,
            totalCount = finalCount,
            statusMessage = if (upsertedTotal == 0 && removedTotal == 0) {
                "Library up to date ($finalCount tracks)"
            } else {
                "Synced $upsertedTotal updated, $removedTotal removed ($finalCount total)"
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

        // Android 10 introduced a synthetic VOLUME_EXTERNAL view containing every attached
        // external volume. Query each concrete volume separately so MediaStore IDs remain
        // volume-scoped and cannot overwrite tracks from another storage device.
        val mountedVolumes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.getExternalVolumeNames(context).sorted()
        } else {
            listOf(SyncLogic.PRIMARY_VOLUME)
        }
        if (mountedVolumes.isEmpty()) {
            _scanState.value = LibraryScanState(
                isScanning = false,
                scannedCount = cachedTrackCount,
                totalCount = cachedTrackCount,
                statusMessage = "No mounted audio storage available; cached tracks were preserved."
            )
            return Result.success(0)
        }

        val artworkBaseUri = Uri.parse("content://media/external/audio/albumart")
        val projection = buildProjectionLegacy()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        var upsertedCount = 0

        mountedVolumes.forEachIndexed { volumeIndex, volumeName ->
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(volumeName)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            // Snapshot this specific volume before writes so stale reconciliation never
            // removes tracks on another volume or loses IDs during batched upserts.
            val cachedTrackRows = database.trackDao().getTrackTimestampsByVolume(volumeName)
            val cachedTrackSnapshot = SyncLogic.LegacyScanSnapshot.capture(cachedTrackRows.map { it.id })
            val existingTimestamps = if (forceFullRescan) {
                emptyMap()
            } else {
                cachedTrackRows.associate { it.id to it.dateModifiedSec }
            }

            val batch = ArrayList<TrackEntity>(UPSERT_BATCH_SIZE)
            val activeIds = HashSet<Long>(existingTimestamps.size.coerceAtLeast(128))
            val scanCursor = context.contentResolver.query(collection, projection, selection, null, null)
                ?: throw IllegalStateException("MediaStore returned no cursor while scanning volume $volumeName")

            scanCursor.use { cursor ->
                val cols = CursorCols.from(cursor)
                val total = cursor.count
                var idx = 0
                while (cursor.moveToNext()) {
                    idx++
                    val rawId = cursor.getLong(cols.id)
                    val stableId = SyncLogic.stableTrackId(volumeName, rawId)
                    val folderPath = resolveFolderPath(cursor, cols)
                    if (SyncLogic.isFolderExcluded(folderPath, excludedPrefixes)) continue
                    activeIds.add(stableId)

                    val modified = if (cols.modified >= 0) cursor.getLong(cols.modified) else 0L
                    if (!forceFullRescan && existingTimestamps[stableId] == modified) continue

                    batch.add(
                        mapCursorRow(
                            cursor = cursor,
                            cols = cols,
                            collection = collection,
                            artworkBaseUri = artworkBaseUri,
                            rawMediaId = rawId,
                            stableId = stableId,
                            volumeName = volumeName,
                            folderPath = folderPath,
                            modifiedSec = modified
                        )
                    )
                    if (batch.size >= UPSERT_BATCH_SIZE) {
                        upsertBatch(batch)
                        upsertedCount += batch.size
                        batch.clear()
                    }
                    if (idx % 120 == 0 || idx == total) {
                        _scanState.value = LibraryScanState(
                            isScanning = true,
                            scannedCount = idx,
                            totalCount = total,
                            statusMessage = "Indexed $idx of $total audio files on storage ${volumeIndex + 1}/${mountedVolumes.size}…"
                        )
                    }
                }
            }

            if (batch.isNotEmpty()) {
                upsertBatch(batch)
                upsertedCount += batch.size
            }

            val staleIds = cachedTrackSnapshot.findStaleIds(activeIds)
            if (staleIds.isNotEmpty()) {
                deleteStaleChunked(staleIds)
            }
        }

        val finalCount = database.trackDao().getTrackCount()
        _scanState.value = LibraryScanState(
            isScanning = false,
            scannedCount = finalCount,
            totalCount = finalCount,
            statusMessage = "Library ready ($finalCount tracks)",
            lastSyncWasIncremental = !forceFullRescan && cachedTrackCount > 0
        )
        return Result.success(upsertedCount)
    }

    private suspend fun upsertBatch(batch: List<TrackEntity>) {
        if (batch.isEmpty()) return
        database.withTransaction {
            database.trackDao().upsertTracks(batch)
        }
    }

    private suspend fun deleteStaleChunked(staleIds: List<Long>) {
        database.withTransaction {
            SyncLogic.chunkIdsForDelete(staleIds).forEach { chunk ->
                database.trackDao().deleteTracksByIds(chunk)
            }
        }
    }

    private fun collectVolumeActiveIds(
        volumeName: String,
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
        val activeCursor = context.contentResolver.query(collection, projection, selection, null, null)
            ?: throw IllegalStateException("MediaStore returned no cursor while reconciling volume $volumeName")
        activeCursor.use { cursor ->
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
                    outActiveIds.add(SyncLogic.stableTrackId(volumeName, cursor.getLong(idCol)))
                }
            }
        }
    }

    private suspend fun queryTracksBatched(
        volumeName: String,
        collection: Uri,
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>?,
        artworkBaseUri: Uri,
        excludedPrefixes: Set<String>,
        outActiveIds: MutableSet<Long>?
    ): Int {
        val batch = ArrayList<TrackEntity>(UPSERT_BATCH_SIZE)
        var upserted = 0
        val scanCursor = context.contentResolver.query(collection, projection, selection, selectionArgs, null)
            ?: throw IllegalStateException("MediaStore returned no cursor while indexing volume $volumeName")
        scanCursor.use { cursor ->
            val cols = CursorCols.from(cursor)
            val total = cursor.count
            var index = 0
            while (cursor.moveToNext()) {
                index++
                val rawId = cursor.getLong(cols.id)
                val stableId = SyncLogic.stableTrackId(volumeName, rawId)
                val folderPath = resolveFolderPath(cursor, cols)
                if (SyncLogic.isFolderExcluded(folderPath, excludedPrefixes)) continue
                outActiveIds?.add(stableId)
                val modified = if (cols.modified >= 0) cursor.getLong(cols.modified) else 0L
                batch.add(
                    mapCursorRow(
                        cursor = cursor,
                        cols = cols,
                        collection = collection,
                        artworkBaseUri = artworkBaseUri,
                        rawMediaId = rawId,
                        stableId = stableId,
                        volumeName = volumeName,
                        folderPath = folderPath,
                        modifiedSec = modified
                    )
                )
                if (batch.size >= UPSERT_BATCH_SIZE) {
                    upsertBatch(batch)
                    upserted += batch.size
                    batch.clear()
                }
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
        if (batch.isNotEmpty()) {
            upsertBatch(batch)
            upserted += batch.size
            batch.clear()
        }
        return upserted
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
        rawMediaId: Long,
        stableId: Long,
        volumeName: String,
        folderPath: String,
        modifiedSec: Long
    ): TrackEntity {
        val contentUri = ContentUris.withAppendedId(collection, rawMediaId).toString()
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
            id = stableId,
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
            volumeName = volumeName
        )
    }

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

    companion object {
        private const val UPSERT_BATCH_SIZE = 200
    }
}
