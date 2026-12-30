// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class OboeSpatialEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val bridge: SpatialBridge = OboeNativeSpatialBridge(),
    private val requireHeadphonesForSpatial: Boolean = true
) : SpatialEngine {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isEnabled = MutableStateFlow(false)
    override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _activeMode = MutableStateFlow(SpatialMode.MANUAL)
    override val activeMode: StateFlow<SpatialMode> = _activeMode.asStateFlow()

    private val _sourcePosition = MutableStateFlow(SpatialPosition.FRONT)
    override val sourcePosition: StateFlow<SpatialPosition> = _sourcePosition.asStateFlow()

    private val _outputDeviceType = MutableStateFlow(OutputDeviceType.SPEAKER)
    override val outputDeviceType: StateFlow<OutputDeviceType> = _outputDeviceType.asStateFlow()

    private val _allowSpeakerPreview = MutableStateFlow(false)
    override val allowSpeakerPreview: StateFlow<Boolean> = _allowSpeakerPreview.asStateFlow()

    private val _enhancedElevation = MutableStateFlow(false)
    override val enhancedElevation: StateFlow<Boolean> = _enhancedElevation.asStateFlow()

    private val _hrtfPinnaScale = MutableStateFlow(1.0f)
    override val hrtfPinnaScale: StateFlow<Float> = _hrtfPinnaScale.asStateFlow()

    private val _hrtfDatasetIndex = MutableStateFlow(0)
    override val hrtfDatasetIndex: StateFlow<Int> = _hrtfDatasetIndex.asStateFlow()

    private val _wideStereoEnabled = MutableStateFlow(true)
    override val wideStereoEnabled: StateFlow<Boolean> = _wideStereoEnabled.asStateFlow()

    private val _stereoSpreadDeg = MutableStateFlow(30f)
    override val stereoSpreadDeg: StateFlow<Float> = _stereoSpreadDeg.asStateFlow()

    private val _roomMode = MutableStateFlow(1)
    override val roomMode: StateFlow<Int> = _roomMode.asStateFlow()

    private val _roomSize = MutableStateFlow(1.0f)
    override val roomSize: StateFlow<Float> = _roomSize.asStateFlow()

    private val _roomDamping = MutableStateFlow(0.34f)
    override val roomDamping: StateFlow<Float> = _roomDamping.asStateFlow()

    private val _bassAnchorEnabled = MutableStateFlow(false)
    override val bassAnchorEnabled: StateFlow<Boolean> = _bassAnchorEnabled.asStateFlow()

    @Volatile
    private var pendingExternalHrtfPath: String? = null

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    override val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _eqEnabled = MutableStateFlow(false)
    override val eqEnabled: StateFlow<Boolean> = _eqEnabled.asStateFlow()

    override val eqBandFrequenciesHz: List<Float> = listOf(60f, 230f, 910f, 3600f, 14000f)

    private val _eqBandGainsDb = MutableStateFlow(List(eqBandFrequenciesHz.size) { 0f })
    override val eqBandGainsDb: StateFlow<List<Float>> = _eqBandGainsDb.asStateFlow()

    private val _balance = MutableStateFlow(0f)
    override val balance: StateFlow<Float> = _balance.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    override val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _normalizationEnabled = MutableStateFlow(false)
    override val normalizationEnabled: StateFlow<Boolean> = _normalizationEnabled.asStateFlow()

    private val _audioGlazeEnabled = MutableStateFlow(true)
    override val audioGlazeEnabled: StateFlow<Boolean> = _audioGlazeEnabled.asStateFlow()

    private val pfdLock = Any()
    private var currentPfd: ParcelFileDescriptor? = null
    private var preloadedPfd: ParcelFileDescriptor? = null
    private var algorithmicJob: Job? = null
    private var playbackPollJob: Job? = null
    private var onTrackCompleted: (() -> Unit)? = null
    private var onGaplessAdvanced: (() -> Unit)? = null
    private var completionNotified = false
    @Volatile
    private var initialized = false
    @Volatile
    private var released = false
    private var noisyReceiverRegistered = false
    private var resumeOnFocusGain = false
    private var isDucked = false
    private var userVolume = 1.0f

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (released || !initialized) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                isDucked = false
                bridge.setVolume(userVolume)
                pauseInternal(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_isPlaying.value) {
                    resumeOnFocusGain = true
                }
                isDucked = false
                bridge.setVolume(userVolume)
                pauseInternal(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                bridge.setVolume((userVolume * 0.30f).coerceIn(0f, 1f))
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                isDucked = false
                bridge.setVolume(userVolume)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    bridge.start()
                    _isPlaying.value = bridge.isPlaying()
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(audioFocusListener)
        .build()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (released || !initialized) return
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && _isPlaying.value) {
                resumeOnFocusGain = false
                pauseInternal(abandonFocus = true)
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            updateOutputDevice()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            updateOutputDevice()
        }
    }

    override fun initialize(): Boolean {
        if (initialized && !released) return true
        released = false
        bridge.create()
        val nativeSr = runCatching {
            audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        }.getOrNull() ?: 48000
        bridge.setNativeOutputSampleRate(nativeSr.coerceIn(8000, 192000))
        val hrtfLoaded = bridge.initHrtfAssets(context.assets)
        // Replay settings that may have been applied before the native engine existed
        bridge.setVolume(if (isDucked) (userVolume * 0.30f).coerceIn(0f, 1f) else userVolume)
        bridge.setBalance(_balance.value)
        bridge.setPlaybackSpeed(_playbackSpeed.value)
        bridge.setNormalizationEnabled(_normalizationEnabled.value)
        bridge.setAudioGlazeEnabled(_audioGlazeEnabled.value)
        bridge.setEnhancedElevationEnabled(_enhancedElevation.value)
        bridge.setHrtfPinnaScale(_hrtfPinnaScale.value)
        val extPath = pendingExternalHrtfPath
        if (!extPath.isNullOrBlank() && File(extPath).isFile && bridge.loadExternalHrtfFile(extPath)) {
            _hrtfDatasetIndex.value = 1
        } else {
            pendingExternalHrtfPath = null
            bridge.useBuiltInHrtf()
            _hrtfDatasetIndex.value = 0
        }
        bridge.setStereoSpreadDeg(_stereoSpreadDeg.value)
        bridge.setRoomMode(_roomMode.value)
        bridge.setRoomSize(_roomSize.value)
        bridge.setRoomDamping(_roomDamping.value)
        bridge.setBassAnchorEnabled(_bassAnchorEnabled.value)
        bridge.setEqEnabled(_eqEnabled.value)
        _eqBandGainsDb.value.forEachIndexed { idx, gain ->
            bridge.setEqBandLevel(idx, gain)
        }
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        if (!noisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
        updateOutputDevice()
        startPlaybackPoller()
        initialized = true
        return hrtfLoaded
    }

    override fun loadTrack(uri: String, startPositionMs: Long, autoPlay: Boolean): Boolean {
        if (released) return false
        if (!initialized) initialize()

        clearPreloadedNextTrack()
        bridge.consumeGaplessTransition() // Drain any last-millisecond flip flag before loading a new track
        closeCurrentPfd()
        completionNotified = false

        val pfd = openFileDescriptor(uri) ?: return false
        if (pfd.statSize == 0L) {
            runCatching { pfd.close() }
            return false
        }
        synchronized(pfdLock) {
            runCatching { currentPfd?.close() }
            currentPfd = pfd
        }

        val shouldAutoPlay = if (autoPlay) requestAudioFocus() else false
        val length = pfd.statSize.takeIf { it > 0L } ?: Long.MAX_VALUE
        val ok = bridge.load(pfd.fd, 0L, length, startPositionMs.coerceAtLeast(0L), shouldAutoPlay)
        if (ok) {
            _durationMs.value = bridge.getDurationMs()
            _positionMs.value = startPositionMs.coerceAtLeast(0L)
            _isPlaying.value = shouldAutoPlay
            bridge.setVolume(userVolume)
            bridge.setBalance(_balance.value)
            bridge.setPlaybackSpeed(_playbackSpeed.value)
            bridge.setNormalizationEnabled(_normalizationEnabled.value)
            bridge.setAudioGlazeEnabled(_audioGlazeEnabled.value)
            bridge.setHrtfPinnaScale(_hrtfPinnaScale.value)
            bridge.setStereoSpreadDeg(_stereoSpreadDeg.value)
            bridge.setRoomMode(_roomMode.value)
            bridge.setRoomSize(_roomSize.value)
            bridge.setRoomDamping(_roomDamping.value)
            bridge.setBassAnchorEnabled(_bassAnchorEnabled.value)
            syncNativeSpatialEnabled()
        } else {
            closeCurrentPfd()
            abandonAudioFocus()
            _isPlaying.value = false
        }
        return ok
    }

    override fun preloadNextTrack(uri: String): Boolean {
        if (released || !initialized) return false
        clearPreloadedNextTrack()
        val pfd = openFileDescriptor(uri) ?: return false
        if (pfd.statSize == 0L) {
            runCatching { pfd.close() }
            return false
        }
        val length = pfd.statSize.takeIf { it > 0L } ?: Long.MAX_VALUE
        val ok = bridge.preloadNext(pfd.fd, 0L, length)
        synchronized(pfdLock) {
            if (ok) {
                runCatching { preloadedPfd?.close() }
                preloadedPfd = pfd
            } else {
                runCatching { pfd.close() }
            }
        }
        return ok
    }

    override fun clearPreloadedNextTrack() {
        if (!released && initialized) {
            bridge.clearPreloadedNext()
        }
        synchronized(pfdLock) {
            runCatching { preloadedPfd?.close() }
            preloadedPfd = null
        }
    }

    override fun setGaplessEnabled(enabled: Boolean) {
        if (!released && initialized) {
            bridge.setGaplessEnabled(enabled)
        }
        if (!enabled) {
            synchronized(pfdLock) {
                runCatching { preloadedPfd?.close() }
                preloadedPfd = null
            }
        }
    }

    override fun start() {
        if (released || !initialized) return
        if (!requestAudioFocus()) return
        resumeOnFocusGain = false
        isDucked = false
        bridge.setVolume(userVolume)
        bridge.start()
        _isPlaying.value = bridge.isPlaying()
    }

    override fun pause() {
        resumeOnFocusGain = false
        pauseInternal(abandonFocus = true)
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        if (!released && initialized) {
            bridge.pause()
            _positionMs.value = bridge.getPositionMs()
        }
        _isPlaying.value = false
        if (abandonFocus) {
            abandonAudioFocus()
        }
    }

    override fun stop() {
        resumeOnFocusGain = false
        if (!released && initialized) {
            bridge.stop()
        }
        clearPreloadedNextTrack()
        closeCurrentPfd()
        abandonAudioFocus()
        _isPlaying.value = false
        _positionMs.value = 0L
        completionNotified = false
    }

    override fun seekTo(positionMs: Long) {
        if (released || !initialized) return
        val clamped = positionMs.coerceAtLeast(0L)
        completionNotified = false
        bridge.seekTo(clamped)
        _positionMs.value = clamped
    }

    override fun setVolume(volume: Float) {
        userVolume = volume.coerceIn(0f, 1f)
        val effective = if (isDucked) (userVolume * 0.30f).coerceIn(0f, 1f) else userVolume
        bridge.setVolume(effective)
    }

    override fun setBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        _balance.value = clamped
        bridge.setBalance(clamped)
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        bridge.setPlaybackSpeed(clamped)
    }

    override fun setNormalizationEnabled(enabled: Boolean) {
        _normalizationEnabled.value = enabled
        bridge.setNormalizationEnabled(enabled)
    }

    override fun setAudioGlazeEnabled(enabled: Boolean) {
        _audioGlazeEnabled.value = enabled
        bridge.setAudioGlazeEnabled(enabled)
    }

    override fun setEqEnabled(enabled: Boolean) {
        _eqEnabled.value = enabled
        bridge.setEqEnabled(enabled)
    }

    override fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in eqBandFrequenciesHz.indices) return
        val clamped = gainDb.coerceIn(-12f, 12f)
        val updated = _eqBandGainsDb.value.toMutableList()
        updated[bandIndex] = clamped
        _eqBandGainsDb.value = updated
        bridge.setEqBandLevel(bandIndex, clamped)
    }

    override fun resetEq() {
        eqBandFrequenciesHz.indices.forEach { setEqBandGain(it, 0f) }
    }

    override fun setSourcePosition(azimuthDeg: Float, elevationDeg: Float, distance: Float) {
        stopAlgorithmicPath()
        val cartesian = SphericalPosition(azimuthDeg, elevationDeg, distance).toCartesian()
        _sourcePosition.value = cartesian
        bridge.setSphericalPosition(azimuthDeg, elevationDeg, distance)
    }

    override fun setSourceCartesian(position: SpatialPosition) {
        stopAlgorithmicPath()
        _sourcePosition.value = position
        bridge.setPosition(position.x, position.y, position.z)
    }

    override fun setEnabled(enabled: Boolean) {
        _isEnabled.value = enabled
        syncNativeSpatialEnabled()
    }

    override fun setAllowSpeakerPreview(allow: Boolean) {
        _allowSpeakerPreview.value = allow
        syncNativeSpatialEnabled()
    }

    override fun setEnhancedElevation(enhanced: Boolean) {
        _enhancedElevation.value = enhanced
        bridge.setEnhancedElevationEnabled(enhanced)
    }

    override fun setHrtfPinnaScale(scale: Float) {
        val clamped = scale.coerceIn(0.80f, 1.25f)
        _hrtfPinnaScale.value = clamped
        bridge.setHrtfPinnaScale(clamped)
    }

    override fun setHrtfDataset(datasetIndex: Int) {
        val clamped = datasetIndex.coerceIn(0, 1)
        _hrtfDatasetIndex.value = clamped
        bridge.setHrtfDataset(clamped)
    }

    override fun setWideStereoEnabled(enabled: Boolean) {
        _wideStereoEnabled.value = enabled
        val spread = if (enabled) 30f else 0f
        _stereoSpreadDeg.value = spread
        bridge.setStereoSpreadDeg(spread)
    }

    override fun setStereoSpreadDeg(spreadDeg: Float) {
        val clamped = spreadDeg.coerceIn(0f, 60f)
        _stereoSpreadDeg.value = clamped
        _wideStereoEnabled.value = clamped >= 1f
        bridge.setStereoSpreadDeg(clamped)
    }

    override fun setRoomMode(roomMode: Int) {
        val clamped = roomMode.coerceIn(0, 2)
        _roomMode.value = clamped
        val defaultSize = when (clamped) {
            0 -> 0.85f
            1 -> 1.00f
            else -> 1.85f
        }
        val defaultDamp = when (clamped) {
            0 -> 0.38f
            1 -> 0.34f
            else -> 0.26f
        }
        _roomSize.value = defaultSize
        _roomDamping.value = defaultDamp
        bridge.setRoomMode(clamped)
    }

    override fun setRoomSize(sizeScale: Float) {
        val clamped = sizeScale.coerceIn(0.50f, 2.20f)
        _roomSize.value = clamped
        bridge.setRoomSize(clamped)
    }

    override fun setRoomDamping(dampingAlpha: Float) {
        val clamped = dampingAlpha.coerceIn(0.15f, 0.60f)
        _roomDamping.value = clamped
        bridge.setRoomDamping(clamped)
    }

    override fun setRoomPreset(presetIndex: Int) {
        bridge.setRoomPreset(presetIndex.coerceIn(0, 5))
    }

    override fun setWallMaterial(materialIndex: Int) {
        bridge.setWallMaterial(materialIndex.coerceIn(0, 5))
    }

    override fun setRoomRt60(rt60Seconds: Float) {
        bridge.setRoomRt60(rt60Seconds.coerceIn(0.2f, 8.0f))
    }

    override fun setRoomSizeMeters(sizeMeters: Float) {
        bridge.setRoomSizeMeters(sizeMeters.coerceIn(2.0f, 40.0f))
    }

    override fun setRoomMixTimeMs(mixTimeMs: Float) {
        bridge.setRoomMixTimeMs(mixTimeMs.coerceIn(10.0f, 120.0f))
    }

    override fun setRoomWallDamping3Band(low: Float, mid: Float, high: Float) {
        bridge.setRoomWallDamping3Band(low.coerceIn(0f, 1f), mid.coerceIn(0f, 1f), high.coerceIn(0f, 1f))
    }

    override fun setRoomDryWet(dryWetRatio: Float) {
        bridge.setRoomDryWet(dryWetRatio.coerceIn(0f, 1f))
    }

    override fun setRoomAirAbsorption(hfAirAbsorption: Float) {
        bridge.setRoomAirAbsorption(hfAirAbsorption.coerceIn(0f, 1f))
    }

    override fun setRoomListenerOffset(offsetXNorm: Float, offsetZNorm: Float) {
        bridge.setRoomListenerOffset(offsetXNorm.coerceIn(-0.4f, 0.4f), offsetZNorm.coerceIn(-0.4f, 0.4f))
    }

    override fun setEarlyReflectionHrtfEnabled(enabled: Boolean) {
        bridge.setEarlyReflectionHrtfEnabled(enabled)
    }

    override fun setHrirRepresentationMode(mode: Int) {
        bridge.setHrirRepresentationMode(if (mode == 1) 1 else 0)
    }

    override fun setHrtfInterpolationMode(mode: Int) {
        bridge.setHrtfInterpolationMode(if (mode == 1) 1 else 0)
    }

    override fun setNearFieldEnabled(enabled: Boolean) {
        bridge.setNearFieldEnabled(enabled)
    }

    override fun setPinnaNotchEnabled(enabled: Boolean) {
        bridge.setPinnaNotchEnabled(enabled)
    }

    override fun setElevationEqEnabled(enabled: Boolean) {
        bridge.setElevationEqEnabled(enabled)
    }

    override fun setFrontBackEqEnabled(enabled: Boolean) {
        bridge.setFrontBackEqEnabled(enabled)
    }

    override fun auditExternalHrtfPack(path: String): FloatArray =
        if (released || !initialized) FloatArray(14) else bridge.auditExternalHrtfPack(path)

    override fun normalizeActiveHrtfDiffuseFieldEq(): Boolean =
        if (released || !initialized) false else bridge.normalizeActiveHrtfDiffuseFieldEq()

    override fun setPhysicalDistanceRolloffEnabled(enabled: Boolean) {
        bridge.setPhysicalDistanceRolloffEnabled(enabled)
    }

    override fun setDistanceRolloffExponent(exponent: Float) {
        bridge.setDistanceRolloffExponent(exponent)
    }

    override fun setDopplerEnabled(enabled: Boolean) {
        bridge.setDopplerEnabled(enabled)
    }

    override fun setBassAnchorEnabled(enabled: Boolean) {
        _bassAnchorEnabled.value = enabled
        bridge.setBassAnchorEnabled(enabled)
    }

    override fun loadExternalHrtfFile(path: String): Boolean {
        if (!initialized) {
            pendingExternalHrtfPath = path
            return File(path).exists()
        }
        val ok = bridge.loadExternalHrtfFile(path)
        if (ok) {
            pendingExternalHrtfPath = path
            _hrtfDatasetIndex.value = 1
        }
        return ok
    }

    override fun useBuiltInHrtf() {
        pendingExternalHrtfPath = null
        _hrtfDatasetIndex.value = 0
        if (initialized) {
            bridge.useBuiltInHrtf()
        }
    }

    override fun setHeadTrackingEnabled(enabled: Boolean) {
        if (!released && initialized) {
            bridge.setHeadTrackingEnabled(enabled)
        }
    }

    override fun setHeadTrackingAnchor(anchorAzDeg: Float, anchorElDeg: Float, distanceM: Float) {
        if (!released && initialized) {
            bridge.setHeadTrackingAnchor(anchorAzDeg, anchorElDeg, distanceM)
        }
    }

    override fun submitHeadQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) {
        if (!released && initialized) {
            bridge.submitHeadQuaternion(qx, qy, qz, qw, timestampNs)
        }
    }

    override fun recenterHeadTracking() {
        if (!released && initialized) {
            bridge.recenterHeadTracking()
        }
    }

    override fun setMagnetometerDriftCorrectionEnabled(enabled: Boolean) {
        if (!released && initialized) {
            bridge.setMagnetometerDriftCorrectionEnabled(enabled)
        }
    }

    override fun submitMagnetometerQuaternion(qx: Float, qy: Float, qz: Float, qw: Float, timestampNs: Long) {
        if (!released && initialized) {
            bridge.submitMagnetometerQuaternion(qx, qy, qz, qw, timestampNs)
        }
    }

    override fun setSensorAgeHorizonCapEnabled(enabled: Boolean) {
        if (!released && initialized) {
            bridge.setSensorAgeHorizonCapEnabled(enabled)
        }
    }

    override fun setTargetLufs(targetLufs: Float) {
        if (!released && initialized) bridge.setTargetLufs(targetLufs)
    }

    override fun setDynamicLoudnessEnabled(enabled: Boolean) {
        if (!released && initialized) bridge.setDynamicLoudnessEnabled(enabled)
    }

    override fun setDynamicEqEnabled(enabled: Boolean) {
        if (!released && initialized) bridge.setDynamicEqEnabled(enabled)
    }

    override fun setDynamicEqParams(freqHz: Float, thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, q: Float) {
        if (!released && initialized) bridge.setDynamicEqParams(freqHz, thresholdDb, ratio, attackMs, releaseMs, q)
    }

    override fun setVarispeedMode(mode: Int) {
        if (!released && initialized) bridge.setVarispeedMode(mode)
    }

    override fun setGaplessCrossfadeMs(crossfadeMs: Float) {
        if (!released && initialized) bridge.setGaplessCrossfadeMs(crossfadeMs)
    }

    override fun setDatasetCrossfadeLongEnabled(enabled: Boolean) {
        if (!released && initialized) bridge.setDatasetCrossfadeLongEnabled(enabled)
    }

    override fun getDspTelemetry(): FloatArray =
        if (released || !initialized) FloatArray(26) else bridge.getDspTelemetry()

    override fun startAlgorithmicPath(path: SpatialPath) {
        stopAlgorithmicPath()
        _activeMode.value = SpatialMode.ALGORITHMIC

        algorithmicJob = scope.launch {
            val generator = SpatialPathGenerator(path.config)
            val keyframes = ArrayDeque<SpatialKeyframe>(path.keyframes.size.coerceAtLeast(16)).apply {
                addAll(path.keyframes)
            }
            var index = 0
            var direction = 1
            var prevPosition = _sourcePosition.value
            var elapsedMs = 0L
            var lastTickMs = android.os.SystemClock.elapsedRealtime()

            while (isActive) {
                // Park loop cheaply while paused or spatial is bypassed so background CPU stays near zero
                if (!_isPlaying.value) {
                    delay(120L)
                    lastTickMs = android.os.SystemClock.elapsedRealtime()
                    continue
                }

                if (path.loopBehavior == LoopBehavior.CONTINUE_GENERATING) {
                    while (keyframes.size - index < 5) {
                        val prev = keyframes.lastOrNull()
                        val beforePrev = keyframes.getOrNull(keyframes.size - 2)
                        keyframes.addLast(generator.generateNextStep(prev, beforePrev))
                    }
                    // O(1) ring pop from front — zero list-copy allocations over multi-hour runs
                    while (index > 5 && keyframes.size > 10) {
                        keyframes.removeFirst()
                        index--
                    }
                } else {
                    while (keyframes.size < path.config.stepCount && keyframes.size - index < 5) {
                        val prev = keyframes.lastOrNull()
                        val beforePrev = keyframes.getOrNull(keyframes.size - 2)
                        keyframes.addLast(generator.generateNextStep(prev, beforePrev))
                    }
                }

                if (index >= keyframes.size || index < 0) {
                    when (path.loopBehavior) {
                        LoopBehavior.LOOP -> if (keyframes.isNotEmpty()) {
                            index = 0
                            direction = 1
                        }
                        LoopBehavior.PING_PONG -> if (keyframes.isNotEmpty()) {
                            direction *= -1
                            index = (index + direction * 2).coerceIn(0, keyframes.lastIndex)
                        }
                        LoopBehavior.HOLD -> {
                            delay(66L)
                            lastTickMs = android.os.SystemClock.elapsedRealtime()
                            continue
                        }
                        LoopBehavior.CONTINUE_GENERATING -> Unit
                    }
                }

                val target = keyframes.getOrNull(index)
                if (target == null) {
                    delay(66L)
                    lastTickMs = android.os.SystemClock.elapsedRealtime()
                    continue
                }

                delay(20L)
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val dtMs = (nowMs - lastTickMs).coerceIn(1L, 120L)
                lastTickMs = nowMs
                elapsedMs += dtMs
                val t = (elapsedMs.toFloat() / target.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                val interpolated = interpolate(prevPosition, target.position, t, target.transitionProfile)

                _sourcePosition.value = interpolated
                // Always keep C++ spatializer position synced so toggling HRTF/preview never teleports
                bridge.setPosition(interpolated.x, interpolated.y, interpolated.z)

                if (t >= 1f) {
                    prevPosition = target.position
                    index += direction
                    elapsedMs = 0L
                }
            }
        }
    }

    override fun stopAlgorithmicPath() {
        algorithmicJob?.cancel()
        algorithmicJob = null
        _activeMode.value = SpatialMode.MANUAL
    }

    override fun getPositionMs(): Long = if (released || !initialized) _positionMs.value else bridge.getPositionMs()

    override fun getDurationMs(): Long = if (released || !initialized) _durationMs.value else bridge.getDurationMs()

    override fun getVisualizationState(): SpatialVisualizationState {
        if (released || !initialized) {
            val pos = _sourcePosition.value
            return SpatialVisualizationState(
                cartesian = pos,
                spherical = pos.toSpherical(),
                rmsLeft = 0f,
                rmsRight = 0f,
                isSpatialActive = false
            )
        }
        val metrics = bridge.getVisualizationMetrics()
        val pos = if (metrics.size >= 3) {
            SpatialPosition(metrics[0], metrics[1], metrics[2])
        } else {
            _sourcePosition.value
        }
        val rmsL = metrics.getOrElse(3) { 0f }
        val rmsR = metrics.getOrElse(4) { 0f }
        return SpatialVisualizationState(
            cartesian = pos,
            spherical = pos.toSpherical(),
            rmsLeft = rmsL,
            rmsRight = rmsR,
            isSpatialActive = isSpatialEffectivelyActive()
        )
    }

    override fun setOnTrackCompletedListener(listener: (() -> Unit)?) {
        onTrackCompleted = listener
    }

    override fun setOnGaplessAdvancedListener(listener: (() -> Unit)?) {
        onGaplessAdvanced = listener
    }

    override fun release() {
        if (released) return
        stopAlgorithmicPath()
        playbackPollJob?.cancel()
        playbackPollJob = null
        if (initialized) {
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        }
        if (noisyReceiverRegistered) {
            runCatching { context.unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        stop()
        released = true
        initialized = false
        bridge.destroy()
    }

    private fun requestAudioFocus(): Boolean {
        val result = runCatching { audioManager.requestAudioFocus(audioFocusRequest) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        if (result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
            resumeOnFocusGain = true
            return false
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        runCatching { audioManager.abandonAudioFocusRequest(audioFocusRequest) }
    }

    private fun startPlaybackPoller() {
        playbackPollJob?.cancel()
        playbackPollJob = scope.launch {
            while (isActive) {
                val playing = bridge.isPlaying()
                if (_isPlaying.value != playing) {
                    _isPlaying.value = playing
                }
                if (playing) {
                    if (bridge.consumeGaplessTransition()) {
                        // Promote preloaded FD to current FD and sync duration/position with zero audio pause
                        synchronized(pfdLock) {
                            runCatching { currentPfd?.close() }
                            currentPfd = preloadedPfd
                            preloadedPfd = null
                        }
                        _durationMs.value = bridge.getDurationMs()
                        _positionMs.value = bridge.getPositionMs()
                        completionNotified = false
                        onGaplessAdvanced?.invoke()
                    } else {
                        _positionMs.value = bridge.getPositionMs()
                        if (!completionNotified && bridge.isTrackFinished()) {
                            completionNotified = true
                            _isPlaying.value = false
                            onTrackCompleted?.invoke()
                        }
                    }
                }
                delay(100L)
            }
        }
    }

    private fun updateOutputDevice() {
        val previous = _outputDeviceType.value
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        var detected = OutputDeviceType.SPEAKER
        var hasBluetooth = false
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_ACCESSORY,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_LINE_DIGITAL,
                AudioDeviceInfo.TYPE_AUX_LINE -> {
                    detected = OutputDeviceType.WIRED_HEADPHONES
                    break
                }
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID -> {
                    hasBluetooth = true
                }
            }
        }
        if (detected == OutputDeviceType.SPEAKER && hasBluetooth) {
            detected = OutputDeviceType.BLUETOOTH_A2DP
        }
        _outputDeviceType.value = detected
        bridge.notifyOutputDeviceType(detected.toNativeInt())
        syncNativeSpatialEnabled()

        // Guard against speaker blast if headphones/BT disconnect before ACTION_AUDIO_BECOMING_NOISY arrives
        if (previous.isHeadphones && !detected.isHeadphones && _isPlaying.value) {
            resumeOnFocusGain = false
            pauseInternal(abandonFocus = true)
        }
    }

    private fun isSpatialEffectivelyActive(): Boolean {
        return _isEnabled.value && (
            !requireHeadphonesForSpatial ||
                _outputDeviceType.value.isHeadphones ||
                _allowSpeakerPreview.value
            )
    }

    private fun syncNativeSpatialEnabled() {
        bridge.setSpatialEnabled(isSpatialEffectivelyActive())
    }

    private fun openFileDescriptor(uri: String): ParcelFileDescriptor? {
        return runCatching {
            when {
                uri.startsWith("content://") ->
                    context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")
                uri.startsWith("file://") -> {
                    val path = Uri.parse(uri).path ?: uri.removePrefix("file://")
                    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                }
                else -> ParcelFileDescriptor.open(File(uri), ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }.getOrNull()
    }

    private fun closeCurrentPfd() {
        synchronized(pfdLock) {
            runCatching { currentPfd?.close() }
            currentPfd = null
        }
    }

    private fun interpolate(
        prev: SpatialPosition,
        target: SpatialPosition,
        t: Float,
        profile: TransitionProfile
    ): SpatialPosition {
        val factor = when (profile) {
            TransitionProfile.SNAP -> 1f
            TransitionProfile.GLIDE -> t * t * (3f - 2f * t)
            TransitionProfile.PULL -> t * t * t
        }
        return SpatialPosition(
            x = prev.x + (target.x - prev.x) * factor,
            y = prev.y + (target.y - prev.y) * factor,
            z = prev.z + (target.z - prev.z) * factor
        )
    }
}
