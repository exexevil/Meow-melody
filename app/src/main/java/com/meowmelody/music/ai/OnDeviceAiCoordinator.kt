package com.meowmelody.music.ai

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.meowmelody.music.core.PerformanceTiming
import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.TrackUserMetaEntity
import com.meowmelody.music.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Lazy-initialized coordinator connecting offline AI engines with Room and Android ContentResolver.
 * Instantiated ONLY when the user opens Meow AI or triggers smart local search parsing.
 */
class OnDeviceAiCoordinator(
    private val context: Context,
    private val database: AppDatabase
) {
    fun inspectCapability(): GenAiCapabilityStatus = OnDeviceGenAiCapability.detect(context)

    suspend fun generateDjPlan(
        tracks: List<Track>,
        seedTrack: Track?,
        variationSeed: Int = 0
    ): DjSessionPlan = PerformanceTiming.measureSuspend("Meow.AI.djPlan") {
        withContext(Dispatchers.Default) {
            MeowAiDjEngine.buildSession(
                tracks = tracks,
                seedTrack = seedTrack,
                nowMs = System.currentTimeMillis(),
                limit = 25,
                variationSeed = variationSeed
            )
        }
    }

    suspend fun generateAllMoodMixes(tracks: List<Track>): List<MoodMixResult> =
        PerformanceTiming.measureSuspend("Meow.AI.moodMixes") {
            withContext(Dispatchers.Default) {
                MoodMixGenerator.generateAllMixes(
                    tracks = tracks,
                    nowMs = System.currentTimeMillis(),
                    limit = 25
                )
            }
        }

    suspend fun auditLibrary(tracks: List<Track>): LibraryAssistantReport =
        PerformanceTiming.measureSuspend("Meow.AI.libraryAudit") {
            withContext(Dispatchers.Default) {
                LibraryAssistantEngine.auditLibrary(tracks)
            }
        }

    /**
     * Optional user-triggered cancellable partial SHA-256 verification over candidate duplicate groups.
     * Hashes only the first 128 KB of each track via ContentResolver to avoid OOM on low-RAM devices.
     */
    suspend fun verifyDuplicatesWithPartialHash(
        groups: List<DuplicateAuditGroup>
    ): List<DuplicateAuditGroup> = withContext(Dispatchers.IO) {
        groups.map { group ->
            coroutineContext.ensureActive()
            val byHash = LinkedHashMap<String, MutableList<Track>>()
            for (track in group.tracks) {
                coroutineContext.ensureActive()
                val hash = runCatching {
                    val uri = Uri.parse(track.contentUri)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        LibraryAssistantEngine.computePartialSha256Hex(stream)
                    }
                }.getOrNull() ?: "unreadable_${track.id}"
                byHash.getOrPut(hash) { mutableListOf() }.add(track)
            }
            val exactHashMatch = byHash.values.any { it.size >= 2 }
            if (exactHashMatch) {
                val verifiedTracks = byHash.values.filter { it.size >= 2 }.flatten()
                group.copy(
                    matchKind = "Verified audio header hash",
                    confidenceLabel = "SHA-256 prefix match",
                    explanation = "First 128 KB audio payload bytes are byte-for-byte identical (${verifiedTracks.size} files)",
                    tracks = verifiedTracks,
                    hashedVerified = true
                )
            } else {
                group.copy(
                    confidenceLabel = "Tags match • different audio bytes",
                    explanation = "Title/artist match, but audio stream headers differ (likely different encodes/remasters)",
                    hashedVerified = true
                )
            }
        }
    }

    /**
     * Applies approved metadata fill proposals non-destructively inside a single Room transaction
     * and returns a complete undo snapshot restoring every modified row.
     */
    suspend fun applyProposalsWithUndo(
        proposals: List<TagCleanupProposal>
    ): LibraryAssistantUndoSnapshot = withContext(Dispatchers.IO) {
        if (proposals.isEmpty()) {
            return@withContext LibraryAssistantUndoSnapshot(
                appliedCount = 0,
                createdAtMs = System.currentTimeMillis(),
                description = "No changes applied",
                entries = emptyList()
            )
        }

        val snapshotEntries = mutableListOf<TrackOverrideSnapshotEntry>()
        database.withTransaction {
            val dao = database.trackDao()
            for (proposal in proposals) {
                val existing = dao.getUserMeta(proposal.trackId)
                val base = existing ?: TrackUserMetaEntity(trackId = proposal.trackId)
                snapshotEntries += TrackOverrideSnapshotEntry(
                    trackId = proposal.trackId,
                    hadRow = existing != null,
                    isFavorite = base.isFavorite,
                    isHidden = base.isHidden,
                    rating = base.rating,
                    playCount = base.playCount,
                    lastPlayedMs = base.lastPlayedMs,
                    personalTags = base.personalTags,
                    notes = base.notes,
                    customTitle = base.customTitle,
                    customArtist = base.customArtist,
                    customAlbum = base.customAlbum,
                    customGenre = base.customGenre,
                    customYear = base.customYear,
                    musicBrainzRecordingId = base.musicBrainzRecordingId,
                    musicBrainzReleaseId = base.musicBrainzReleaseId,
                    remoteArtworkUrl = base.remoteArtworkUrl
                )

                dao.upsertUserMeta(
                    base.copy(
                        customArtist = proposal.suggestedArtist ?: base.customArtist,
                        customAlbum = proposal.suggestedAlbum ?: base.customAlbum,
                        customGenre = proposal.suggestedGenre ?: base.customGenre,
                        customYear = proposal.suggestedYear ?: base.customYear
                    )
                )
            }
        }

        LibraryAssistantUndoSnapshot(
            appliedCount = snapshotEntries.size,
            createdAtMs = System.currentTimeMillis(),
            description = "Applied ${snapshotEntries.size} metadata suggestion(s)",
            entries = snapshotEntries
        )
    }

    suspend fun restoreUndoSnapshot(snapshot: LibraryAssistantUndoSnapshot): Int =
        withContext(Dispatchers.IO) {
            if (snapshot.entries.isEmpty()) return@withContext 0
            database.withTransaction {
                val dao = database.trackDao()
                for (entry in snapshot.entries) {
                    if (entry.hadRow) {
                        dao.upsertUserMeta(
                            TrackUserMetaEntity(
                                trackId = entry.trackId,
                                isFavorite = entry.isFavorite,
                                isHidden = entry.isHidden,
                                rating = entry.rating,
                                playCount = entry.playCount,
                                lastPlayedMs = entry.lastPlayedMs,
                                personalTags = entry.personalTags,
                                notes = entry.notes,
                                customTitle = entry.customTitle,
                                customArtist = entry.customArtist,
                                customAlbum = entry.customAlbum,
                                customGenre = entry.customGenre,
                                customYear = entry.customYear,
                                musicBrainzRecordingId = entry.musicBrainzRecordingId,
                                musicBrainzReleaseId = entry.musicBrainzReleaseId,
                                remoteArtworkUrl = entry.remoteArtworkUrl
                            )
                        )
                    } else {
                        dao.deleteUserMeta(entry.trackId)
                    }
                }
            }
            snapshot.entries.size
        }
}
