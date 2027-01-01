package com.meowmelody.music.audio

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic private-app cache. Profiles are deliberately stored outside Room so this feature
 * does not need to alter or migrate the user's music-library database.
 */
class BassProfileStore(context: Context) {
    private val directory = File(context.applicationContext.filesDir, "bass_analysis_profiles")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        directory.mkdirs()
    }

    /**
     * Reads a matching record, including an unavailable marker used by the worker's
     * retry cooldown. This is not necessarily a profile that may affect playback.
     */
    fun readCached(trackId: Long, modifiedSec: Long, sizeBytes: Long): BassAnalysisProfile? {
        if (trackId <= 0L) return null
        val baseFile = File(directory, "$trackId.json")
        if (!baseFile.isFile) return null

        return runCatching {
            AtomicFile(baseFile).openRead().bufferedReader(Charsets.UTF_8).use { reader ->
                json.decodeFromString<BassAnalysisProfile>(reader.readText())
            }.takeIf { profile ->
                profile.trackId == trackId &&
                    profile.trackModifiedSec == modifiedSec &&
                    profile.trackSizeBytes == sizeBytes &&
                    profile.algorithmVersion == BassAnalysisProfile.CURRENT_ALGORITHM_VERSION
            }
        }.getOrNull()
    }

    /** Only successful analysis may influence playback output. */
    fun readValid(trackId: Long, modifiedSec: Long, sizeBytes: Long): BassAnalysisProfile? =
        readCached(trackId, modifiedSec, sizeBytes)?.takeIf { it.analysisAvailable }

    fun write(profile: BassAnalysisProfile) {
        require(profile.trackId > 0L)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create bass profile cache directory")
        }

        val atomicFile = AtomicFile(File(directory, "${profile.trackId}.json"))
        val output = atomicFile.startWrite()
        try {
            output.write(json.encodeToString(profile).toByteArray(Charsets.UTF_8))
            output.flush()
            atomicFile.finishWrite(output)
        } catch (error: Throwable) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    fun delete(trackId: Long) {
        if (trackId > 0L) {
            runCatching { AtomicFile(File(directory, "$trackId.json")).delete() }
        }
    }
}
