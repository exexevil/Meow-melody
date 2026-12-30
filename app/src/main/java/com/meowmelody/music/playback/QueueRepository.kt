package com.meowmelody.music.playback

import com.meowmelody.music.data.AppDatabase
import com.meowmelody.music.data.SavedQueueEntity
import com.meowmelody.music.domain.NamedQueue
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
                sourceLabel = queue.sourceLabel
            )
        )
    }

    suspend fun deleteQueue(id: String) = withContext(Dispatchers.IO) {
        if (id == "default_queue") return@withContext
        database.queueDao().deleteQueue(id)
    }

    private fun SavedQueueEntity.toDomain(): NamedQueue {
        val ids = runCatching { json.decodeFromString<List<Long>>(trackIdsJson) }.getOrDefault(emptyList())
        val orig = runCatching { json.decodeFromString<List<Long>>(originalTrackIdsJson) }.getOrDefault(ids)
        return NamedQueue(
            id = id,
            name = name,
            trackIds = ids,
            originalTrackIds = orig,
            currentIndex = currentIndex.coerceIn(0, (ids.size - 1).coerceAtLeast(0)),
            currentPositionMs = currentPositionMs,
            isShuffled = isShuffled,
            sourceLabel = sourceLabel
        )
    }
}
