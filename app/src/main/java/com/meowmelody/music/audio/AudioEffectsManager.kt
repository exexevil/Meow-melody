package com.meowmelody.music.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import com.meowmelody.music.domain.AudioOutputTarget
import com.meowmelody.music.domain.EqualizerProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AudioEffectsHardwareState(
    val attachedSessionId: Int = 0,
    val equalizerSupported: Boolean = false,
    val bandCount: Int = 5,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bandCenterFreqHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val loudnessSupported: Boolean = false,
    val reverbSupported: Boolean = false,
    val currentOutput: AudioOutputTarget = AudioOutputTarget.SPEAKER
)

class AudioEffectsManager(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var presetReverb: PresetReverb? = null

    private var activeSessionId: Int = 0
    private var lastAppliedProfile: EqualizerProfile? = null

    private val _hardwareState = MutableStateFlow(AudioEffectsHardwareState())
    val hardwareState: StateFlow<AudioEffectsHardwareState> = _hardwareState.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDevice()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDevice()
        }
    }

    init {
        // Audio services and device callbacks are OEM-managed capabilities. If the service
        // is unavailable or registration fails, keep the player usable with speaker defaults.
        audioManager?.let { manager ->
            runCatching { manager.registerAudioDeviceCallback(deviceCallback, null) }
        }
        refreshOutputDevice()
    }

    fun attachToSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == activeSessionId) return
        releaseEffects()
        activeSessionId = sessionId

        var eqSupported = false
        var bands = 5
        var minMb = -1500
        var maxMb = 1500
        var freqs = listOf(60, 230, 910, 3600, 14000)

        runCatching {
            equalizer = Equalizer(0, sessionId).apply {
                eqSupported = true
                bands = numberOfBands.toInt().coerceAtLeast(1)
                val range = bandLevelRange
                minMb = range[0].toInt()
                maxMb = range[1].toInt()
                freqs = (0 until bands).map { getCenterFreq(it.toShort()) / 1000 }
            }
        }

        val bassOk = runCatching { bassBoost = BassBoost(0, sessionId) }.isSuccess
        val virtOk = runCatching { virtualizer = Virtualizer(0, sessionId) }.isSuccess
        val loudOk = runCatching { loudnessEnhancer = LoudnessEnhancer(sessionId) }.isSuccess
        val reverbOk = runCatching { presetReverb = PresetReverb(0, sessionId) }.isSuccess

        _hardwareState.value = _hardwareState.value.copy(
            attachedSessionId = sessionId,
            equalizerSupported = eqSupported,
            bandCount = bands,
            minLevelMb = minMb,
            maxLevelMb = maxMb,
            bandCenterFreqHz = freqs,
            bassBoostSupported = bassOk,
            virtualizerSupported = virtOk,
            loudnessSupported = loudOk,
            reverbSupported = reverbOk
        )

        lastAppliedProfile?.let { applyProfile(it) }
    }

    fun applyProfile(profile: EqualizerProfile) {
        lastAppliedProfile = profile
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = profile.enabled
                val hwBands = eq.numberOfBands.toInt()
                val minLevel = eq.bandLevelRange[0].toInt()
                val maxLevel = eq.bandLevelRange[1].toInt()
                for (i in 0 until hwBands) {
                    val mapped = if (profile.bandLevelsMb.size == hwBands) {
                        profile.bandLevelsMb[i]
                    } else if (profile.bandLevelsMb.isNotEmpty()) {
                        val ratio = i.toFloat() / (hwBands - 1).coerceAtLeast(1)
                        val srcIdx = (ratio * (profile.bandLevelsMb.size - 1)).toInt()
                        profile.bandLevelsMb[srcIdx]
                    } else {
                        0
                    }
                    eq.setBandLevel(i.toShort(), mapped.coerceIn(minLevel, maxLevel).toShort())
                }
            }
        }

        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = profile.enabled && profile.bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(profile.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
        }

        runCatching {
            virtualizer?.let { virt ->
                virt.enabled = profile.enabled && profile.virtualizerStrength > 0
                if (virt.strengthSupported) {
                    virt.setStrength(profile.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
            }
        }

        runCatching {
            loudnessEnhancer?.let { loud ->
                loud.enabled = profile.enabled && profile.loudnessGainMb != 0
                loud.setTargetGain(profile.loudnessGainMb.coerceIn(0, 1500))
            }
        }

        runCatching {
            presetReverb?.let { rev ->
                rev.enabled = profile.enabled && profile.reverbPreset > 0
                rev.preset = profile.reverbPreset.coerceIn(0, 6).toShort()
            }
        }
    }

    fun refreshOutputNow() {
        refreshOutputDevice()
        lastAppliedProfile?.let { profile ->
            if (activeSessionId > 0) applyProfile(profile)
        }
    }

    private fun refreshOutputDevice() {
        // Protect the complete OEM audio query, not just getDevices(): device metadata access
        // can also fail on vendor implementations during route changes or cold startup.
        val output = runCatching {
            val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            when {
                devices.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } -> AudioOutputTarget.BLUETOOTH
                devices.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                } -> AudioOutputTarget.WIRED
                else -> AudioOutputTarget.SPEAKER
            }
        }.getOrDefault(AudioOutputTarget.SPEAKER)
        _hardwareState.value = _hardwareState.value.copy(currentOutput = output)
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        runCatching { presetReverb?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
        presetReverb = null
    }

    /**
     * Detaches effects from the current ExoPlayer audio session without unregistering the
     * application-lifetime output-device callback. The manager can attach to a later session.
     */
    fun detachFromSession() {
        releaseEffects()
        activeSessionId = 0
        _hardwareState.value = _hardwareState.value.copy(
            attachedSessionId = 0,
            equalizerSupported = false,
            bassBoostSupported = false,
            virtualizerSupported = false,
            loudnessSupported = false,
            reverbSupported = false
        )
    }

    /** Final application-scope cleanup. Call only when the manager itself is no longer used. */
    fun release() {
        audioManager?.let { manager ->
            runCatching { manager.unregisterAudioDeviceCallback(deviceCallback) }
        }
        detachFromSession()
    }
}
