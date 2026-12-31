package com.meowmelody.music.playback

import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.SavedQueueEntity
import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class QueueRepository(private val database: AppDatabase) {

    private val json = Json { ignoreUnknownKeys = true }

    val queuesFlow: Flow<List<NamedQueue>> = database.queueDao().observeQueues().map { entities ->
        entities.map { entity -> entity.toDomain() }
    }

    suspend fun getAllQueues(): List<NamedQueue> = withContext(Dispatchers.IO) {
        database.queueDao().getAllQueues().map { it.toDomain() }
    }

    suspend fun getQueueById(id: String): NamedQueue? = withContext(Dispatchers.IO) {
        database.queueDao().getQueueById(id)?.toDomain()
    }

    suspend fun getActiveSnapshot(): NamedQueue? = getQueueById(ACTIVE_QUEUE_ID)

    suspend fun clearActiveSnapshot() = withContext(Dispatchers.IO) {
        database.queueDao().deleteQueue(ACTIVE_QUEUE_ID)
    }

    suspend fun saveActiveSnapshot(
        trackIds: List<Long>,
        currentIndex: Int,
        currentPositionMs: Long,
        isShuffled: Boolean,
        repeatMode: RepeatMode,
        sourceLabel: String = "Active Queue"
    ) {
        if (trackIds.isEmpty()) {
            clearActiveSnapshot()
            return
        }
        val safeIdx = currentIndex.coerceIn(0, trackIds.lastIndex)
        saveQueue(
            NamedQueue(
                id = ACTIVE_QUEUE_ID,
                name = "Last Playing Queue",
                trackIds = trackIds,
                originalTrackIds = trackIds,
                currentIndex = safeIdx,
                currentPositionMs = currentPositionMs.coerceAtLeast(0L),
                isShuffled = isShuffled,
                repeatMode = repeatMode,
                sourceLabel = sourceLabel
            )
        )
    }

    suspend fun saveQueue(queue: NamedQueue) = withContext(Dispatchers.IO) {
        database.queueDao().upsertQueue(
            SavedQueueEntity(
                id = queue.id,
                name = queue.name,
                trackIdsJson = json.encodeToString(queue.trackIds),
                originalTrackIdsJson = json.encodeToString(queue.originalTrackIds),
                currentIndex = queue.currentIndex,
                currentPositionMs = queue.currentPositionMs,
                isShuffled = queue.isShuffled,
                repeatMode = queue.repeatMode.name,
                sourceLabel = queue.sourceLabel
            )
        )
    }

    suspend fun deleteQueue(id: String) = withContext(Dispatchers.IO) {
        if (id == ACTIVE_QUEUE_ID) return@withContext
        database.queueDao().deleteQueue(id)
    }

    private fun SavedQueueEntity.toDomain(): NamedQueue {
        val ids = runCatching { json.decodeFromString<List<Long>>(trackIdsJson) }.getOrDefault(emptyList())
        val orig = runCatching { json.decodeFromString<List<Long>>(originalTrackIdsJson) }.getOrDefault(ids)
        val parsedRepeat = runCatching { RepeatMode.valueOf(repeatMode) }.getOrDefault(RepeatMode.OFF)
        return NamedQueue(
            id = id,
            name = name,
            trackIds = ids,
            originalTrackIds = orig,
            currentIndex = currentIndex.coerceIn(0, (ids.size - 1).coerceAtLeast(0)),
            currentPositionMs = currentPositionMs.coerceAtLeast(0L),
            isShuffled = isShuffled,
            repeatMode = parsedRepeat,
            sourceLabel = sourceLabel
        )
    }

    companion object {
        const val ACTIVE_QUEUE_ID = "default_queue"
    }
}
