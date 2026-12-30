// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.app.AppUpdateManager
import com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.app.CommunityAutoEqProfile
import com.sniperoftdm.arbitalstar.app.CommunitySoundstagePreset
import com.sniperoftdm.arbitalstar.app.DemoTrackGenerator
import com.sniperoftdm.arbitalstar.app.HrtfDataset
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.app.RoomEnginePreset
import com.sniperoftdm.arbitalstar.app.SpatialRoomMode
import com.sniperoftdm.arbitalstar.app.WallMaterialPreset
import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.app.TrackTagOverride
import com.sniperoftdm.arbitalstar.engine.OutputDeviceType
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.extractors.AudioQualityExtractor
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParseState
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParser
import com.sniperoftdm.arbitalstar.extractors.TagWriteResult
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
import com.sniperoftdm.arbitalstar.extractors.WaveformData
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.playback.MediaSessionController
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.QueueManager
import com.sniperoftdm.arbitalstar.queue.QueueState
import com.sniperoftdm.arbitalstar.queue.RepeatMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Activity-scoped playback coordinator — the ONLY place that talks to
 * SpatialEngine + QueueManager for playback, checkpoint restore, and track completion.
 */
class PlaybackViewModel(
    private val spatialEngine: SpatialEngine,
    private val queueManager: QueueManager,
    private val libraryRepository: LibraryRepository,
    val artworkLoader: ArtworkLoader,
    private val demoTrackGenerator: DemoTrackGenerator,
    private val audioQualityExtractor: AudioQualityExtractor,
    private val waveformExtractor: WaveformExtractor,
    private val backgroundWaveformParser: BackgroundWaveformParser,
    val settingsStore: AppSettingsStore,
    val updateManager: AppUpdateManager,
    val extensionsManager: ArbitalExtensionsManager,
    val overridesStore: TrackOverridesStore,
    private val mediaSessionController: MediaSessionController,
    private val backgroundScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, err ->
            Log.e("PlaybackViewModel", "Unhandled background playback error", err)
        }
    )
) : ViewModel() {

    private val engineMutex = Mutex()
    private var loadTrackJob: Job? = null
    private var consecutiveLoadFailures = 0

    @Volatile
    private var isRestoringSession = false

    @Volatile
    private var lastLoadedUid: String? = null
    private var permissionBootstrapped = false

    private val trackMedia = PlaybackTrackMediaController(
        artworkLoader = artworkLoader,
        audioQualityExtractor = audioQualityExtractor,
        waveformExtractor = waveformExtractor,
        backgroundWaveformParser = backgroundWaveformParser,
        overridesStore = overridesStore,
        queueManager = queueManager,
        libraryRepository = libraryRepository,
        settingsStore = settingsStore,
        scope = viewModelScope
    )

    private val sleepTimerController = PlaybackSleepTimer(
        spatialEngine = spatialEngine,
        queueManager = queueManager,
        scope = viewModelScope
    )

    private val batchLyricsController = PlaybackBatchLyrics(
        libraryRepository = libraryRepository,
        overridesStore = overridesStore,
        queueManager = queueManager,
        scope = viewModelScope,
        onCurrentTrackLyricsUpdated = { trackMedia.updateCurrentLyrics(it) }
    )

    private val spatialDsp = PlaybackSpatialDspController(
        spatialEngine = spatialEngine,
        settingsStore = settingsStore,
        extensionsManager = extensionsManager,
        demoTrackGenerator = demoTrackGenerator,
        queueManager = queueManager,
        engineMutex = engineMutex,
        scope = viewModelScope,
        onTogglePlay = { togglePlay() },
        onPlayDemoShowcase = { playDemoShowcase() },
        onLoadTrackIntoEngine = { item, pos, auto -> loadTrackIntoEngine(item, pos, auto) }
    )

    private val gaplessPreloader = PlaybackGaplessPreloader(
        spatialEngine = spatialEngine,
        queueManager = queueManager,
        waveformExtractor = waveformExtractor,
        appSettings = settingsStore.settings,
        sleepTimer = sleepTimerController.state,
        isCalibrationPingActive = { spatialDsp.isCalibrationPingActive },
        engineMutex = engineMutex,
        backgroundScope = backgroundScope
    )

    private val mediaSessionBridge = PlaybackMediaSessionBridge(
        mediaSessionController = mediaSessionController,
        spatialEngine = spatialEngine,
        queueManager = queueManager,
        currentArtwork = trackMedia.currentArtwork,
        backgroundScope = backgroundScope
    )

    val queueState: StateFlow<QueueState> = queueManager.state
    val currentItem: StateFlow<QueueItem?> = queueManager.currentItem
    val isPlaying: StateFlow<Boolean> = spatialEngine.isPlaying
    val positionMs: StateFlow<Long> = spatialEngine.positionMs
    val durationMs: StateFlow<Long> = spatialEngine.durationMs
    val isHrtfEnabled: StateFlow<Boolean> = spatialEngine.isEnabled
    val outputDeviceType: StateFlow<OutputDeviceType> = spatialEngine.outputDeviceType
    val allowSpeakerPreview: StateFlow<Boolean> = spatialEngine.allowSpeakerPreview
    val eqEnabled: StateFlow<Boolean> = spatialEngine.eqEnabled
    val audioBalance: StateFlow<Float> = spatialEngine.balance
    val playbackSpeed: StateFlow<Float> = spatialEngine.playbackSpeed
    val normalizationEnabled: StateFlow<Boolean> = spatialEngine.normalizationEnabled
    val audioGlazeEnabled: StateFlow<Boolean> = spatialEngine.audioGlazeEnabled
    val appSettings: StateFlow<AppSettings> = settingsStore.settings

    val shuffleEnabled: StateFlow<Boolean> = queueManager.state
        .map { it.shuffleEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, queueManager.state.value.shuffleEnabled)

    val repeatMode: StateFlow<RepeatMode> = queueManager.state
        .map { it.repeatMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, queueManager.state.value.repeatMode)

    val favoriteTrackIds: StateFlow<Set<Long>> = libraryRepository.observeFavoriteTrackIds()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val isCurrentTrackFavorite: StateFlow<Boolean> = combine(
        currentItem,
        favoriteTrackIds
    ) { item, favIds ->
        item != null && favIds.contains(item.track.id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val currentArtwork: StateFlow<ArtworkResult> = trackMedia.currentArtwork
    val currentQuality: StateFlow<AudioQualityInfo?> = trackMedia.currentQuality
    val currentWaveform: StateFlow<WaveformData?> = trackMedia.currentWaveform
    val currentLyrics: StateFlow<TrackLyrics?> = trackMedia.currentLyrics

    private val _sessionInitialized = MutableStateFlow(false)
    val sessionInitialized: StateFlow<Boolean> = _sessionInitialized.asStateFlow()

    val showDemoPrompt: StateFlow<Boolean> = combine(
        _sessionInitialized,
        appSettings
    ) { initialized, settings ->
        initialized && !settings.hasVerifiedLocalLibrary
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _isLoadingTrack = MutableStateFlow(false)
    val isLoadingTrack: StateFlow<Boolean> = _isLoadingTrack.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    val sleepTimer: StateFlow<SleepTimerState> = sleepTimerController.state
    val batchLyrics: StateFlow<BatchLyricsState> = batchLyricsController.state
    val batchWaveforms: StateFlow<BackgroundWaveformParseState> = trackMedia.batchWaveforms

    init {
        spatialDsp.applyInitialEngineSettings()

        // Permanently mark this device as having local music once any real track is detected
        viewModelScope.launch {
            libraryRepository.observeTracks().collect { tracks ->
                if (tracks.isNotEmpty()) {
                    settingsStore.markDeviceHasLocalLibrary()
                }
            }
        }

        mediaSessionBridge.bind(
            onTogglePlay = { togglePlay() },
            onNext = { next() },
            onPrevious = { previous() },
            onSeekTo = { seekTo(it) }
        )

        spatialEngine.setOnGaplessAdvancedListener {
            backgroundScope.launch {
                engineMutex.withLock {
                    val expectedNext = gaplessPreloader.consumeMatchingPreloadedNext(lastLoadedUid)
                        ?: return@withLock
                    lastLoadedUid = expectedNext.uid
                    queueManager.next(userInitiated = false)
                    mediaSessionBridge.syncPlaybackState(
                        isPlaying = spatialEngine.isPlaying.value,
                        positionMs = spatialEngine.getPositionMs()
                    )
                }
            }
        }

        spatialEngine.setOnTrackCompletedListener {
            backgroundScope.launch {
                if (spatialDsp.isCalibrationPingActive) {
                    engineMutex.withLock {
                        spatialEngine.seekTo(0L)
                        spatialEngine.start()
                    }
                    return@launch
                }
                if (sleepTimerController.consumeStopAfterTrackIfArmed()) {
                    return@launch
                }
                val prevUid = queueManager.currentItem.value?.uid
                val nextItem = queueManager.next(userInitiated = false)
                if (nextItem == null) {
                    engineMutex.withLock {
                        spatialEngine.pause()
                        spatialEngine.seekTo(0L)
                    }
                    queueManager.savePositionNow(0L)
                    mediaSessionBridge.syncPlaybackState(isPlaying = false, positionMs = 0L)
                } else if (nextItem.uid == prevUid) {
                    engineMutex.withLock {
                        spatialEngine.seekTo(0L)
                        spatialEngine.start()
                    }
                    mediaSessionBridge.syncPlaybackState(isPlaying = true, positionMs = 0L)
                }
            }
        }

        // Observe queue currentItem changes and load tracks into OboeSpatialEngine (runs on backgroundScope)
        backgroundScope.launch {
            queueManager.currentItem.collect { item ->
                if (item == null) {
                    lastLoadedUid = null
                    trackMedia.clearCurrentMedia()
                    if (!isRestoringSession && permissionBootstrapped) {
                        engineMutex.withLock {
                            withContext(Dispatchers.IO) { spatialEngine.stop() }
                        }
                    }
                    return@collect
                }

                trackMedia.onTrackSelected(item.track, this)

                if (isRestoringSession || item.uid == lastLoadedUid) {
                    return@collect
                }

                lastLoadedUid = item.uid
                loadTrackJob?.cancel()
                loadTrackJob = backgroundScope.launch {
                    loadTrackIntoEngine(item = item, startPositionMs = 0L, autoPlay = true)
                }
            }
        }

        // Periodic ~5 s checkpoint save while playing
        backgroundScope.launch {
            while (isActive) {
                delay(CHECKPOINT_SAVE_INTERVAL_MS)
                if (spatialEngine.isPlaying.value && queueManager.currentItem.value != null) {
                    queueManager.savePosition(spatialEngine.positionMs.value)
                }
            }
        }

        gaplessPreloader.observePreloadTriggers(positionMs, durationMs, queueState)
    }

    fun setProgressBarStyle(style: ProgressBarStyle) = trackMedia.setProgressBarStyle(style)
    fun saveTrackLyrics(track: Track, rawLyrics: String): Boolean = trackMedia.saveTrackLyrics(track, rawLyrics)
    fun clearTrackLyrics(track: Track) = trackMedia.clearTrackLyrics(track)
    suspend fun saveTrackTags(track: Track, override: TrackTagOverride): TagWriteResult = trackMedia.saveTrackTags(track, override)
    fun saveCustomTrackCover(track: Track, imageBytes: ByteArray) = trackMedia.saveCustomTrackCover(track, imageBytes)
    fun restoreDefaultTrackCover(track: Track) = trackMedia.restoreDefaultTrackCover(track)
    fun removeTrackCover(track: Track) = trackMedia.removeTrackCover(track)

    fun toggleFavoriteCurrentTrack() {
        val track = queueManager.currentItem.value?.track ?: return
        viewModelScope.launch { libraryRepository.toggleFavorite(track.id) }
    }

    fun startSleepTimer(durationMinutes: Int, fadeOut: Boolean = sleepTimer.value.fadeOutEnabled) =
        sleepTimerController.start(durationMinutes, fadeOut)
    fun setSleepTimerEndOfTrack() = sleepTimerController.setEndOfTrack()
    fun setSleepTimerFadeOut(enabled: Boolean) = sleepTimerController.setFadeOut(enabled)
    fun cancelSleepTimer() = sleepTimerController.cancel()

    fun startBatchAutoFetchLyrics() = batchLyricsController.start()
    fun cancelBatchAutoFetchLyrics() = batchLyricsController.cancel()
    fun startBatchParseWaveforms() = trackMedia.startBatchParseWaveforms()
    fun cancelBatchParseWaveforms() = trackMedia.cancelBatchParseWaveforms()
    fun clearSavedWaveforms() = trackMedia.clearSavedWaveforms()
    fun refreshWaveformStats() = trackMedia.refreshWaveformStats()

    fun onPermissionGranted() {
        val alreadyBootstrapped = permissionBootstrapped
        permissionBootstrapped = true

        viewModelScope.launch {
            engineMutex.withLock {
                withContext(Dispatchers.IO) { spatialEngine.initialize() }
            }
            libraryRepository.rescan()
            if (alreadyBootstrapped) {
                _sessionInitialized.value = true
                return@launch
            }

            if (queueManager.state.value.isEmpty) {
                isRestoringSession = true
                try {
                    val restored = queueManager.restore { ids -> libraryRepository.getTracksByIds(ids) }
                    val restoredItem = restored?.queueState?.currentItem
                    if (restored != null && restoredItem != null) {
                        if (restoredItem.track.id >= 0L) settingsStore.markDeviceHasLocalLibrary()
                        lastLoadedUid = restoredItem.uid
                        trackMedia.loadArtworkNow(restoredItem.track)
                        loadTrackIntoEngine(restoredItem, restored.resumePositionMs, autoPlay = false)
                    }
                } finally {
                    isRestoringSession = false
                }
            } else {
                queueManager.currentItem.value?.let { existing ->
                    lastLoadedUid = existing.uid
                    trackMedia.loadArtworkNow(existing.track)
                }
            }

            _sessionInitialized.value = true
        }
    }

    fun playPickedAudioUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appCtx = context.applicationContext
        viewModelScope.launch {
            engineMutex.withLock {
                withContext(Dispatchers.IO) { spatialEngine.initialize() }
            }
            val pickedTracks = trackMedia.extractTracksFromUris(appCtx, uris)
            if (pickedTracks.isNotEmpty()) {
                _sessionInitialized.value = true
                play(pickedTracks, 0)
            }
        }
    }

    fun play(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        if (tracks.any { it.id >= 0L }) settingsStore.markDeviceHasLocalLibrary()
        gaplessPreloader.clearFailedUids()
        _playbackError.value = null
        queueManager.setQueue(tracks, startIndex)
    }

    fun playDemoShowcase() {
        viewModelScope.launch {
            _isLoadingTrack.value = true
            _playbackError.value = null
            val demoTracks = runCatching { demoTrackGenerator.ensureDemoTracks() }
                .onFailure { _playbackError.value = "Failed to generate demo track" }
                .getOrDefault(emptyList())
            if (demoTracks.isEmpty()) {
                _isLoadingTrack.value = false
                return@launch
            }
            queueManager.setRepeatMode(RepeatMode.ALL)
            queueManager.setQueue(demoTracks, startIndex = 0)
        }
    }

    fun clearPlaybackError() { _playbackError.value = null }

    fun retryCurrentTrack() {
        val current = queueManager.currentItem.value ?: return
        lastLoadedUid = current.uid
        loadTrackJob?.cancel()
        loadTrackJob = backgroundScope.launch { loadTrackIntoEngine(item = current, startPositionMs = 0L, autoPlay = true) }
    }

    private suspend fun loadTrackIntoEngine(item: QueueItem, startPositionMs: Long, autoPlay: Boolean) {
        if (queueManager.currentItem.value?.uid != item.uid) return
        _isLoadingTrack.value = true
        val ok = engineMutex.withLock {
            if (queueManager.currentItem.value?.uid != item.uid) return
            withContext(Dispatchers.IO) {
                spatialEngine.loadTrack(item.track.contentUri, startPositionMs, autoPlay)
            }
        }
        if (queueManager.currentItem.value?.uid != item.uid) return
        _isLoadingTrack.value = false
        if (ok) {
            consecutiveLoadFailures = 0
            _playbackError.value = null
        } else {
            lastLoadedUid = null
            consecutiveLoadFailures++
            val fileMissing = item.track.filePath.isNotBlank() && !File(item.track.filePath).exists()
            if (fileMissing) backgroundScope.launch { libraryRepository.rescan() }
            val queueSize = queueManager.state.value.items.size
            val canAutoSkip = autoPlay && queueSize > 1 && consecutiveLoadFailures < queueSize.coerceAtMost(5)
            if (canAutoSkip) {
                _playbackError.value = if (fileMissing) {
                    "\"${item.track.title}\" moved or removed — rescanning library"
                } else {
                    "Skipped unplayable track \"${item.track.title}\""
                }
                queueManager.next(userInitiated = false)
            } else {
                consecutiveLoadFailures = 0
                _playbackError.value = if (fileMissing) {
                    "\"${item.track.title}\" was moved or removed — library updated"
                } else {
                    "Couldn't play \"${item.track.title}\""
                }
            }
        }
    }

    fun togglePlay() {
        val current = queueManager.currentItem.value ?: return
        if (spatialEngine.isPlaying.value) {
            spatialEngine.pause()
            queueManager.savePosition(spatialEngine.getPositionMs())
        } else {
            val dur = spatialEngine.durationMs.value
            val pos = spatialEngine.positionMs.value
            if (lastLoadedUid != current.uid) {
                lastLoadedUid = current.uid
                loadTrackJob?.cancel()
                loadTrackJob = backgroundScope.launch {
                    loadTrackIntoEngine(current, pos.coerceAtLeast(0L), autoPlay = true)
                }
            } else {
                if (dur > 0L && pos >= dur - 350L) spatialEngine.seekTo(0L)
                spatialEngine.start()
            }
        }
    }

    fun next() { gaplessPreloader.clearGaplessPreloadAsync(); queueManager.next(userInitiated = true) }

    fun previous() {
        if (spatialEngine.positionMs.value > PREVIOUS_RESTART_THRESHOLD_MS) {
            spatialEngine.seekTo(0L)
            queueManager.savePosition(0L)
        } else {
            gaplessPreloader.clearGaplessPreloadAsync()
            queueManager.previous()
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        spatialEngine.seekTo(clamped)
        queueManager.savePosition(clamped)
        mediaSessionBridge.syncPlaybackState(spatialEngine.isPlaying.value, clamped)
    }

    fun jumpTo(index: Int) { gaplessPreloader.clearGaplessPreloadAsync(); queueManager.jumpTo(index) }
    fun addNext(track: Track) { queueManager.addNext(track); gaplessPreloader.invalidateStaleGaplessPreload() }
    fun enqueue(tracks: List<Track>) { queueManager.enqueue(tracks); gaplessPreloader.invalidateStaleGaplessPreload() }
    fun removeAt(index: Int) { queueManager.removeAt(index); gaplessPreloader.invalidateStaleGaplessPreload() }
    fun move(fromIndex: Int, toIndex: Int) { queueManager.move(fromIndex, toIndex); gaplessPreloader.invalidateStaleGaplessPreload() }
    fun toggleShuffle() { queueManager.toggleShuffle(); gaplessPreloader.invalidateStaleGaplessPreload() }
    fun cycleRepeat() { queueManager.cycleRepeatMode(); gaplessPreloader.invalidateStaleGaplessPreload() }

    fun setAudioBalance(balance: Float) = spatialDsp.setAudioBalance(balance)
    fun setPlaybackSpeed(speed: Float) = spatialDsp.setPlaybackSpeed(speed)
    fun setNormalizationEnabled(enabled: Boolean) = spatialDsp.setNormalizationEnabled(enabled)
    fun setAudioGlazeEnabled(enabled: Boolean) = spatialDsp.setAudioGlazeEnabled(enabled)
    fun setHrtfEarProfile(profile: HrtfEarProfile) = spatialDsp.setHrtfEarProfile(profile)
    fun previewHrtfPinnaScale(scale: Float) = spatialDsp.previewHrtfPinnaScale(scale)
    fun restorePersistedEarProfile() = spatialDsp.restorePersistedEarProfile()
    fun resetHrtfEarProfileToDefault() = spatialDsp.resetHrtfEarProfileToDefault()
    fun setHrtfDataset(dataset: HrtfDataset) = spatialDsp.setHrtfDataset(dataset)
    fun setWideStereoSpatial(enabled: Boolean) = spatialDsp.setWideStereoSpatial(enabled)
    fun setStereoSpreadDeg(spreadDeg: Float) = spatialDsp.setStereoSpreadDeg(spreadDeg)
    fun setSpatialRoomMode(mode: SpatialRoomMode) = spatialDsp.setSpatialRoomMode(mode)
    fun setRoomSize(size: Float) = spatialDsp.setRoomSize(size)
    fun setRoomDamping(damping: Float) = spatialDsp.setRoomDamping(damping)
    fun setRoomPreset(preset: RoomEnginePreset) = spatialDsp.setRoomPreset(preset)
    fun setWallMaterial(material: WallMaterialPreset) = spatialDsp.setWallMaterial(material)
    fun setRoomRt60Sec(rt60: Float) = spatialDsp.setRoomRt60Sec(rt60)
    fun setRoomSizeMeters(meters: Float) = spatialDsp.setRoomSizeMeters(meters)
    fun setRoomMixTimeMs(mixMs: Float) = spatialDsp.setRoomMixTimeMs(mixMs)
    fun setWallDamping3Band(low: Float, mid: Float, high: Float) = spatialDsp.setWallDamping3Band(low, mid, high)
    fun setRoomDryWetRatio(ratio: Float) = spatialDsp.setRoomDryWetRatio(ratio)
    fun setRoomAirAbsorption(airAbs: Float) = spatialDsp.setRoomAirAbsorption(airAbs)
    fun setRoomListenerOffsetX(offsetX: Float) = spatialDsp.setRoomListenerOffsetX(offsetX)
    fun setEarlyReflectionHrtf(enabled: Boolean) = spatialDsp.setEarlyReflectionHrtf(enabled)
    fun setDopplerEnabled(enabled: Boolean) = spatialDsp.setDopplerEnabled(enabled)
    fun setMinPhaseHrirEnabled(enabled: Boolean) = spatialDsp.setMinPhaseHrirEnabled(enabled)
    fun setMagnitudeItdInterpEnabled(enabled: Boolean) = spatialDsp.setMagnitudeItdInterpEnabled(enabled)
    fun setNearFieldHrtfEnabled(enabled: Boolean) = spatialDsp.setNearFieldHrtfEnabled(enabled)
    fun setPinnaNotchEnabled(enabled: Boolean) = spatialDsp.setPinnaNotchEnabled(enabled)
    fun setElevationEqEnabled(enabled: Boolean) = spatialDsp.setElevationEqEnabled(enabled)
    fun setFrontBackEqEnabled(enabled: Boolean) = spatialDsp.setFrontBackEqEnabled(enabled)
    fun auditExternalHrtfPack(path: String): FloatArray = spatialDsp.auditExternalHrtfPack(path)
    fun normalizeActiveHrtfDiffuseFieldEq(): Boolean = spatialDsp.normalizeActiveHrtfDiffuseFieldEq()
    fun setTargetLufs(targetLufs: Float) = spatialDsp.setTargetLufs(targetLufs)
    fun setDynamicLoudnessEnabled(enabled: Boolean) = spatialDsp.setDynamicLoudnessEnabled(enabled)
    fun setDynamicEqEnabled(enabled: Boolean) = spatialDsp.setDynamicEqEnabled(enabled)
    fun setWsolaVarispeedEnabled(enabled: Boolean) = spatialDsp.setWsolaVarispeedEnabled(enabled)
    fun setGaplessCrossfadeMs(ms: Float) = spatialDsp.setGaplessCrossfadeMs(ms)
    fun setHrtfLongCrossfadeEnabled(enabled: Boolean) = spatialDsp.setHrtfLongCrossfadeEnabled(enabled)
    fun getDspTelemetry(): FloatArray = spatialDsp.getDspTelemetry()
    fun setBassAnchorEnabled(enabled: Boolean) = spatialDsp.setBassAnchorEnabled(enabled)
    fun activateExternalHrtf(path: String, displayName: String): Boolean = spatialDsp.activateExternalHrtf(path, displayName)
    fun useBuiltInKemarHrtf() = spatialDsp.useBuiltInKemarHrtf()
    fun previewExternalHrtfTemp(path: String): Boolean = spatialDsp.previewExternalHrtfTemp(path)
    fun restorePersistedHrtf() = spatialDsp.restorePersistedHrtf()
    fun setSpatialEnabled(enabled: Boolean) = spatialDsp.setSpatialEnabled(enabled)
    fun setAllowSpeakerPreview(allow: Boolean) = spatialDsp.setAllowSpeakerPreview(allow)
    fun setSpatialEnhancedElevation(enhanced: Boolean) = spatialDsp.setSpatialEnhancedElevation(enhanced)
    fun setSpatialSourceSpherical(azimuthDeg: Float, elevationDeg: Float, distanceM: Float) =
        spatialDsp.setSpatialSourceSpherical(azimuthDeg, elevationDeg, distanceM)
    fun startAuditionDomeSweep() = spatialDsp.startAuditionDomeSweep()
    fun stopAuditionSweep() = spatialDsp.stopAuditionSweep()
    fun ensureAudioPlayingForAudition() = spatialDsp.ensureAudioPlayingForAudition()
    fun startCalibrationPingSession(useOwnMusic: Boolean = false) = spatialDsp.startCalibrationPingSession(useOwnMusic)
    fun stopCalibrationPingSession() = spatialDsp.stopCalibrationPingSession()
    fun applyCommunityAutoEq(profile: CommunityAutoEqProfile) = spatialDsp.applyCommunityAutoEq(profile)
    fun applySoundstagePreset(preset: CommunitySoundstagePreset) = spatialDsp.applySoundstagePreset(preset)
    fun applySlowedAnd8D() = spatialDsp.applySlowedAnd8D()
    fun applySpatialPreset(preset: SpatialPreset) = spatialDsp.applySpatialPreset(preset)
    fun saveCustomSpatialPreset(preset: SpatialPreset) = spatialDsp.saveCustomSpatialPreset(preset)
    fun resetSoundTuning() = spatialDsp.resetSoundTuning()

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        settingsStore.setGaplessPlaybackEnabled(enabled)
        spatialEngine.setGaplessEnabled(enabled)
        if (!enabled) gaplessPreloader.clearGaplessPreloadAsync()
    }

    /** Synchronous exact-millisecond flush for Activity.onStop(). */
    fun savePositionNow() {
        if (queueManager.currentItem.value != null) {
            queueManager.savePositionNow(spatialEngine.getPositionMs())
        }
    }

    override fun onCleared() {
        savePositionNow()
        super.onCleared()
    }

    companion object {
        private const val CHECKPOINT_SAVE_INTERVAL_MS = 5_000L
        private const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
    }
}
