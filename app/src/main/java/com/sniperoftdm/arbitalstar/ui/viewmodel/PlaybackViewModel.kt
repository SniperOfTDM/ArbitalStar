package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.app.DemoTrackGenerator
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.app.TrackTagOverride
import com.sniperoftdm.arbitalstar.engine.GeneratorConfig
import com.sniperoftdm.arbitalstar.engine.LoopBehavior
import com.sniperoftdm.arbitalstar.engine.PositionMode
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialKeyframe
import com.sniperoftdm.arbitalstar.engine.SpatialPath
import com.sniperoftdm.arbitalstar.engine.SphericalPosition
import com.sniperoftdm.arbitalstar.engine.TransitionProfile
import com.sniperoftdm.arbitalstar.extractors.AudioQualityExtractor
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParseState
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParser
import com.sniperoftdm.arbitalstar.extractors.LrcLibClient
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
import com.sniperoftdm.arbitalstar.extractors.WaveformData
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.library.model.TrackSort
import com.sniperoftdm.arbitalstar.playback.MediaSessionController
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.QueueManager
import com.sniperoftdm.arbitalstar.queue.QueueState
import com.sniperoftdm.arbitalstar.queue.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SleepTimerState(
    val remainingMs: Long = 0L,
    val fadeOutEnabled: Boolean = true,
    val stopAfterCurrentTrack: Boolean = false
) {
    val isActive: Boolean get() = remainingMs > 0L || stopAfterCurrentTrack
}

data class BatchLyricsState(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val skipped: Int = 0,
    val currentTitle: String = "",
    val finishedSummary: String? = null
)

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
    val updateManager: com.sniperoftdm.arbitalstar.app.AppUpdateManager,
    val extensionsManager: com.sniperoftdm.arbitalstar.app.ArbitalExtensionsManager,
    val overridesStore: TrackOverridesStore,
    private val mediaSessionController: MediaSessionController,
    private val backgroundScope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate)
) : ViewModel() {

    val queueState: StateFlow<QueueState> = queueManager.state
    val currentItem: StateFlow<QueueItem?> = queueManager.currentItem
    val isPlaying: StateFlow<Boolean> = spatialEngine.isPlaying
    val positionMs: StateFlow<Long> = spatialEngine.positionMs
    val durationMs: StateFlow<Long> = spatialEngine.durationMs
    val isHrtfEnabled: StateFlow<Boolean> = spatialEngine.isEnabled
    val outputDeviceType: StateFlow<com.sniperoftdm.arbitalstar.engine.OutputDeviceType> = spatialEngine.outputDeviceType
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

    private val _currentArtwork = MutableStateFlow(ArtworkResult())
    val currentArtwork: StateFlow<ArtworkResult> = _currentArtwork.asStateFlow()

    private val _currentQuality = MutableStateFlow<AudioQualityInfo?>(null)
    val currentQuality: StateFlow<AudioQualityInfo?> = _currentQuality.asStateFlow()

    private val _currentWaveform = MutableStateFlow<WaveformData?>(null)
    val currentWaveform: StateFlow<WaveformData?> = _currentWaveform.asStateFlow()

    private val _currentLyrics = MutableStateFlow<TrackLyrics?>(null)
    val currentLyrics: StateFlow<TrackLyrics?> = _currentLyrics.asStateFlow()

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

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _batchLyrics = MutableStateFlow(BatchLyricsState())
    val batchLyrics: StateFlow<BatchLyricsState> = _batchLyrics.asStateFlow()

    val batchWaveforms: StateFlow<BackgroundWaveformParseState> = backgroundWaveformParser.state

    private val engineMutex = Mutex()
    private val preloadMutex = Mutex()
    private var loadTrackJob: Job? = null
    private var preloadJob: Job? = null
    private var waveformJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var batchLyricsJob: Job? = null
    private val batchLyricsCheckedIds = mutableSetOf<Long>()
    private var preloadedNextTrackId: Long = Long.MIN_VALUE
    @Volatile
    private var preloadedGaplessUid: String? = null
    @Volatile
    private var preloadGeneration: Long = 0L
    private val failedPreloadUids = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var isCalibrationPingActive: Boolean = false
    private var savedBeforePingSpreadDeg: Float = 30f
    private var savedBeforePingRoomMode: Int = 1
    private var savedBeforePingEnhancedElev: Boolean = false
    private var savedBeforePingPosMs: Long = 0L
    private var savedBeforePingWasPlaying: Boolean = false
    private var consecutiveLoadFailures = 0
    @Volatile
    private var isRestoringSession = false
    @Volatile
    private var lastLoadedUid: String? = null
    private var permissionBootstrapped = false

    init {
        val initialSettings = settingsStore.settings.value
        spatialEngine.setBalance(initialSettings.audioBalance)
        spatialEngine.setPlaybackSpeed(initialSettings.playbackSpeed)
        spatialEngine.setNormalizationEnabled(initialSettings.normalizationEnabled)
        spatialEngine.setAudioGlazeEnabled(initialSettings.audioGlazeEnabled)
        spatialEngine.setHrtfPinnaScale(initialSettings.hrtfEarProfile.pinnaScale)
        val extPath = initialSettings.activeExternalHrtfPath
        if (!extPath.isNullOrBlank()) {
            val extFile = java.io.File(extPath)
            val loaded = extFile.isFile && extFile.length() >= 12L && spatialEngine.loadExternalHrtfFile(extPath)
            if (!loaded) {
                // Saved external HRTF file was deleted or corrupted on disk — quietly reset to built-in KEMAR
                settingsStore.setActiveExternalHrtf(null, null)
                spatialEngine.useBuiltInHrtf()
            }
        } else {
            spatialEngine.useBuiltInHrtf()
        }
        spatialEngine.setStereoSpreadDeg(initialSettings.stereoSpreadDeg)
        spatialEngine.setRoomMode(initialSettings.spatialRoomMode.nativeIndex)
        spatialEngine.setRoomSize(initialSettings.roomSize)
        spatialEngine.setRoomDamping(initialSettings.roomDamping)
        spatialEngine.setBassAnchorEnabled(initialSettings.bassAnchorEnabled)
        spatialEngine.setEqEnabled(initialSettings.eqEnabled)
        initialSettings.eqBandGainsDb.forEachIndexed { idx, gain ->
            if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                spatialEngine.setEqBandGain(idx, gain)
            }
        }
        spatialEngine.setGaplessEnabled(initialSettings.gaplessPlaybackEnabled)

        // Permanently mark this device as having local music once any real track is detected
        viewModelScope.launch {
            libraryRepository.observeTracks().collect { tracks ->
                if (tracks.isNotEmpty()) {
                    settingsStore.markDeviceHasLocalLibrary()
                }
            }
        }

        mediaSessionController.bindCallbacks(object : MediaSessionController.Callbacks {
            override fun onPlay() {
                if (!spatialEngine.isPlaying.value) togglePlay()
            }

            override fun onPause() {
                if (spatialEngine.isPlaying.value) togglePlay()
            }

            override fun onTogglePlayPause() {
                togglePlay()
            }

            override fun onNext() {
                next()
            }

            override fun onPrevious() {
                previous()
            }

            override fun onSeekTo(positionMs: Long) {
                seekTo(positionMs)
            }

            override fun onStop() {
                if (spatialEngine.isPlaying.value) {
                    spatialEngine.pause()
                    queueManager.savePosition(spatialEngine.getPositionMs())
                }
            }
        })

        // Keep lockscreen / notification metadata synced with active track, duration & artwork (survives Activity kill)
        backgroundScope.launch {
            combine(queueManager.currentItem, spatialEngine.durationMs, _currentArtwork) { item, dur, art ->
                Triple(item?.track, dur, art.imageBitmap)
            }.collect { (track, dur, bitmap) ->
                val androidBmp = runCatching { bitmap?.asAndroidBitmap() }.getOrNull()
                mediaSessionController.updateMetadata(track, dur, androidBmp)
            }
        }

        // Keep lockscreen / notification playback state & scrubber synced across play/pause, speed, and track changes
        backgroundScope.launch {
            combine(
                spatialEngine.isPlaying,
                spatialEngine.playbackSpeed,
                queueManager.currentItem,
                spatialEngine.durationMs
            ) { playing, speed, _, _ ->
                playing to speed
            }.collect { (playing, speed) ->
                mediaSessionController.updatePlaybackState(
                    isPlaying = playing,
                    positionMs = spatialEngine.getPositionMs(),
                    speed = speed
                )
            }
        }

        spatialEngine.setOnGaplessAdvancedListener {
            backgroundScope.launch {
                engineMutex.withLock {
                    val expectedUid = preloadedGaplessUid ?: return@withLock
                    val expectedNext = queueManager.state.value.nextItem
                    // Only advance if the queue still points to the exact preloaded item (prevents double-skip
                    // when the user taps Next during the exact last millisecond of the outgoing track).
                    if (expectedNext != null &&
                        expectedNext.uid == expectedUid &&
                        lastLoadedUid != expectedUid
                    ) {
                        lastLoadedUid = expectedNext.uid
                        preloadedGaplessUid = null
                        queueManager.next(userInitiated = false)
                        mediaSessionController.updatePlaybackState(
                            isPlaying = spatialEngine.isPlaying.value,
                            positionMs = spatialEngine.getPositionMs(),
                            speed = spatialEngine.playbackSpeed.value
                        )
                    } else {
                        preloadedGaplessUid = null
                    }
                }
            }
        }

        spatialEngine.setOnTrackCompletedListener {
            backgroundScope.launch {
                if (isCalibrationPingActive) {
                    engineMutex.withLock {
                        spatialEngine.seekTo(0L)
                        spatialEngine.start()
                    }
                    return@launch
                }
                if (_sleepTimer.value.stopAfterCurrentTrack) {
                    _sleepTimer.value = _sleepTimer.value.copy(stopAfterCurrentTrack = false)
                    spatialEngine.pause()
                    spatialEngine.setVolume(1.0f)
                    queueManager.savePosition(0L)
                    return@launch
                }
                val prevUid = queueManager.currentItem.value?.uid
                val nextItem = queueManager.next(userInitiated = false)
                if (nextItem == null) {
                    // End of queue (single track or last track with Repeat OFF): cleanly stop & reset position/notification
                    engineMutex.withLock {
                        spatialEngine.pause()
                        spatialEngine.seekTo(0L)
                    }
                    queueManager.savePositionNow(0L)
                    mediaSessionController.updatePlaybackState(
                        isPlaying = false,
                        positionMs = 0L,
                        speed = spatialEngine.playbackSpeed.value
                    )
                } else if (nextItem.uid == prevUid) {
                    // RepeatMode.ONE returns the exact same QueueItem so StateFlow will not re-emit
                    engineMutex.withLock {
                        spatialEngine.seekTo(0L)
                        spatialEngine.start()
                    }
                    mediaSessionController.updatePlaybackState(
                        isPlaying = true,
                        positionMs = 0L,
                        speed = spatialEngine.playbackSpeed.value
                    )
                }
            }
        }

        // Observe queue currentItem changes and load tracks into OboeSpatialEngine (runs on backgroundScope)
        backgroundScope.launch {
            queueManager.currentItem.collect { item ->
                if (item == null) {
                    lastLoadedUid = null
                    _currentArtwork.value = ArtworkResult()
                    _currentQuality.value = null
                    _currentWaveform.value = null
                    _currentLyrics.value = null
                    if (!isRestoringSession && permissionBootstrapped) {
                        engineMutex.withLock {
                            withContext(Dispatchers.IO) { spatialEngine.stop() }
                        }
                    }
                    return@collect
                }

                // Update artwork, audio quality badge, synced lyrics, and cached/extracted waveform
                launch {
                    _currentArtwork.value = artworkLoader.getCached(item.track)
                    _currentArtwork.value = artworkLoader.load(item.track)
                }
                launch {
                    _currentQuality.value = audioQualityExtractor.inspect(item.track)
                }
                launch {
                    _currentLyrics.value = LyricsExtractor.loadForTrack(item.track, overridesStore)
                }
                loadWaveformForTrack(item.track)

                // Guard against reloading during or right after cold session restore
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

        // Seamless next-track waveform + gapless preloader: reacts to position, queue edits, shuffle/repeat, and settings
        backgroundScope.launch {
            combine(
                positionMs,
                durationMs,
                queueState,
                appSettings,
                _sleepTimer
            ) { pos, dur, q, settings, sleep ->
                arrayOf(pos, dur, q, settings.gaplessPlaybackEnabled, settings.progressBarStyle, sleep.stopAfterCurrentTrack)
            }.collect { parts ->
                val pos = parts[0] as Long
                val dur = parts[1] as Long
                val q = parts[2] as QueueState
                val gaplessEnabled = parts[3] as Boolean
                val barStyle = parts[4] as ProgressBarStyle
                val stopAfterCurrent = parts[5] as Boolean

                val activeDur = if (dur > 0L) dur else q.currentItem?.track?.durationMs ?: 0L
                val remainingMs = activeDur - pos
                val nextTrack = q.nextItem?.track
                if (barStyle == ProgressBarStyle.ADAPTIVE_WAVEFORM &&
                    nextTrack != null &&
                    nextTrack.id != q.currentItem?.track?.id &&
                    activeDur > 0L &&
                    remainingMs in 0L..WAVEFORM_PRELOAD_WINDOW_MS &&
                    preloadedNextTrackId != nextTrack.id
                ) {
                    preloadedNextTrackId = nextTrack.id
                    launch {
                        waveformExtractor.preload(nextTrack)
                    }
                }

                // Sample-accurate gapless pre-decoder: pre-stage next track when <= 8s remain
                val nextItem = q.nextItem
                val canGapless = gaplessEnabled &&
                    q.repeatMode != RepeatMode.ONE &&
                    !stopAfterCurrent &&
                    !isCalibrationPingActive &&
                    nextItem != null &&
                    nextItem.uid != q.currentItem?.uid &&
                    activeDur > 0L

                if (canGapless &&
                    nextItem != null &&
                    remainingMs in 500L..GAPLESS_PRELOAD_WINDOW_MS &&
                    preloadedGaplessUid != nextItem.uid &&
                    !failedPreloadUids.contains(nextItem.uid)
                ) {
                    scheduleGaplessPreload(nextItem)
                } else if (preloadedGaplessUid != null && (nextItem == null || nextItem.uid != preloadedGaplessUid || !canGapless)) {
                    clearGaplessPreloadAsync()
                }
            }
        }
    }

    private fun loadWaveformForTrack(track: Track) {
        waveformJob?.cancel()
        if (appSettings.value.progressBarStyle != ProgressBarStyle.ADAPTIVE_WAVEFORM) {
            return
        }
        val cached = waveformExtractor.getCached(track.id)
        if (cached != null) {
            _currentWaveform.value = cached
            return
        }
        waveformJob = viewModelScope.launch {
            val extracted = waveformExtractor.extract(track)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentWaveform.value = extracted
            }
        }
    }

    fun setProgressBarStyle(style: ProgressBarStyle) {
        settingsStore.setProgressBarStyle(style)
        if (style == ProgressBarStyle.ADAPTIVE_WAVEFORM) {
            queueManager.currentItem.value?.track?.let { loadWaveformForTrack(it) }
        }
    }

    fun toggleFavoriteCurrentTrack() {
        val track = queueManager.currentItem.value?.track ?: return
        viewModelScope.launch {
            libraryRepository.toggleFavorite(track.id)
        }
    }

    fun saveTrackLyrics(track: Track, rawLyrics: String): Boolean {
        val wroteSidecar = overridesStore.saveCustomLyrics(track, rawLyrics)
        if (queueManager.currentItem.value?.track?.id == track.id) {
            viewModelScope.launch {
                _currentLyrics.value = LyricsExtractor.loadForTrack(track, overridesStore)
            }
        }
        return wroteSidecar
    }

    fun clearTrackLyrics(track: Track) {
        overridesStore.clearCustomLyrics(track)
        if (queueManager.currentItem.value?.track?.id == track.id) {
            viewModelScope.launch {
                _currentLyrics.value = LyricsExtractor.loadForTrack(track, overridesStore)
            }
        }
    }

    suspend fun saveTrackTags(track: Track, override: TrackTagOverride): com.sniperoftdm.arbitalstar.extractors.TagWriteResult {
        val result = withContext(Dispatchers.IO) {
            overridesStore.writeTagsToFile(track, override)
        }
        if (result is com.sniperoftdm.arbitalstar.extractors.TagWriteResult.FileUpdated) {
            overridesStore.saveTagOverride(track.id, override)
            val updated = overridesStore.applyTagOverride(track)
            queueManager.updateTrackMetadata(updated)
            libraryRepository.rescan()
        }
        return result
    }

    fun saveCustomTrackCover(track: Track, imageBytes: ByteArray) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                overridesStore.saveCustomCoverBytes(track.id, imageBytes)
            }
            artworkLoader.invalidate(track.id)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = artworkLoader.load(track, forceReload = true)
            }
        }
    }

    fun restoreDefaultTrackCover(track: Track) {
        viewModelScope.launch {
            overridesStore.restoreDefaultCover(track.id)
            artworkLoader.invalidate(track.id)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = artworkLoader.load(track, forceReload = true)
            }
        }
    }

    fun removeTrackCover(track: Track) {
        viewModelScope.launch {
            overridesStore.setCoverRemoved(track.id)
            artworkLoader.invalidate(track.id)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = artworkLoader.load(track, forceReload = true)
            }
        }
    }

    fun startSleepTimer(durationMinutes: Int, fadeOut: Boolean = _sleepTimer.value.fadeOutEnabled) {
        sleepTimerJob?.cancel()
        spatialEngine.setVolume(1.0f)
        val totalMs = durationMinutes.coerceAtLeast(1) * 60_000L
        val endTimeMs = System.currentTimeMillis() + totalMs
        _sleepTimer.value = SleepTimerState(
            remainingMs = totalMs,
            fadeOutEnabled = fadeOut,
            stopAfterCurrentTrack = false
        )

        sleepTimerJob = viewModelScope.launch {
            while (isActive) {
                val remaining = (endTimeMs - System.currentTimeMillis()).coerceAtLeast(0L)
                val fadeEnabled = _sleepTimer.value.fadeOutEnabled
                _sleepTimer.value = _sleepTimer.value.copy(remainingMs = remaining)

                if (fadeEnabled && remaining in 1L..SLEEP_FADE_DURATION_MS) {
                    val gain = (remaining.toFloat() / SLEEP_FADE_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                    spatialEngine.setVolume(gain)
                }

                if (remaining <= 0L) {
                    if (spatialEngine.isPlaying.value) {
                        spatialEngine.pause()
                        queueManager.savePosition(spatialEngine.getPositionMs())
                    }
                    spatialEngine.setVolume(1.0f)
                    _sleepTimer.value = SleepTimerState(fadeOutEnabled = fadeEnabled)
                    break
                }
                delay(250L)
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        spatialEngine.setVolume(1.0f)
        _sleepTimer.value = _sleepTimer.value.copy(
            remainingMs = 0L,
            stopAfterCurrentTrack = true
        )
    }

    fun setSleepTimerFadeOut(enabled: Boolean) {
        _sleepTimer.value = _sleepTimer.value.copy(fadeOutEnabled = enabled)
        if (!enabled) {
            spatialEngine.setVolume(1.0f)
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        spatialEngine.setVolume(1.0f)
        _sleepTimer.value = SleepTimerState(fadeOutEnabled = _sleepTimer.value.fadeOutEnabled)
    }

    fun startBatchAutoFetchLyrics() {
        if (_batchLyrics.value.isRunning) return
        batchLyricsJob?.cancel()
        batchLyricsJob = viewModelScope.launch {
            val allTracks = libraryRepository.observeTracks(TrackSort.TITLE, SortDirection.ASCENDING).first()
            if (allTracks.isEmpty()) {
                _batchLyrics.value = BatchLyricsState(finishedSummary = "No local songs found in library")
                return@launch
            }

            // If previous run finished every track, start a fresh pass; otherwise resume from unchecked tracks
            if (batchLyricsCheckedIds.size >= allTracks.size) {
                batchLyricsCheckedIds.clear()
            }

            var processed = 0
            var found = 0
            var skipped = 0
            var consecutiveNetFailures = 0
            var pausedForNetwork: String? = null

            _batchLyrics.value = BatchLyricsState(
                isRunning = true,
                processed = 0,
                total = allTracks.size,
                found = 0,
                skipped = 0,
                currentTitle = allTracks.first().title
            )

            for (track in allTracks) {
                if (!isActive) break
                if (batchLyricsCheckedIds.contains(track.id)) {
                    skipped++
                    processed++
                    _batchLyrics.value = _batchLyrics.value.copy(processed = processed, skipped = skipped)
                    continue
                }

                _batchLyrics.value = _batchLyrics.value.copy(currentTitle = track.title)

                val existing = withContext(Dispatchers.IO) {
                    LyricsExtractor.loadForTrack(track, overridesStore)
                }
                if (existing != null && existing.isSynced) {
                    batchLyricsCheckedIds.add(track.id)
                    skipped++
                } else {
                    val outcome = LrcLibClient.fetchLyricsWithStatus(
                        title = track.title,
                        artist = track.artistName,
                        album = track.albumName,
                        durationMs = track.durationMs
                    )
                    when (outcome) {
                        is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Found -> {
                            consecutiveNetFailures = 0
                            batchLyricsCheckedIds.add(track.id)
                            val best = outcome.result.bestLyrics
                            if (!best.isNullOrBlank()) {
                                withContext(Dispatchers.IO) {
                                    overridesStore.saveCustomLyrics(track, best)
                                }
                                found++
                                if (queueManager.currentItem.value?.track?.id == track.id) {
                                    _currentLyrics.value = LyricsExtractor.parseLrc(best)
                                }
                            }
                            delay(240L)
                        }
                        is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.NotFound -> {
                            consecutiveNetFailures = 0
                            batchLyricsCheckedIds.add(track.id)
                            delay(240L)
                        }
                        is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.RateLimited -> {
                            // Back off politely instead of hammering LRCLib or draining battery
                            delay(outcome.retryAfterSec.coerceIn(2, 20) * 1_000L)
                            continue
                        }
                        else -> {
                            consecutiveNetFailures++
                            if (consecutiveNetFailures >= 3) {
                                pausedForNetwork = when (outcome) {
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.CaptivePortal ->
                                        "Paused · Captive Wi-Fi portal detected ($processed/${allTracks.size} — tap to resume)"
                                    is com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome.Timeout ->
                                        "Paused · Network too slow ($processed/${allTracks.size} — tap to resume)"
                                    else ->
                                        "Paused · Offline ($processed/${allTracks.size} — tap to resume)"
                                }
                                break
                            }
                            delay(750L * consecutiveNetFailures)
                            continue
                        }
                    }
                }

                processed++
                _batchLyrics.value = _batchLyrics.value.copy(
                    processed = processed,
                    found = found,
                    skipped = skipped
                )
            }

            if (pausedForNetwork == null && isActive && processed >= allTracks.size) {
                batchLyricsCheckedIds.clear()
            }

            _batchLyrics.value = BatchLyricsState(
                isRunning = false,
                processed = processed,
                total = allTracks.size,
                found = found,
                skipped = skipped,
                finishedSummary = pausedForNetwork
                    ?: "Done · $found fetched, $skipped already synced (${allTracks.size} total)"
            )
        }
    }

    fun cancelBatchAutoFetchLyrics() {
        batchLyricsJob?.cancel()
        batchLyricsJob = null
        val cur = _batchLyrics.value
        _batchLyrics.value = cur.copy(
            isRunning = false,
            finishedSummary = "Stopped · ${cur.found} fetched so far (${cur.processed}/${cur.total})"
        )
    }

    fun startBatchParseWaveforms() {
        backgroundWaveformParser.start { parsedTrack ->
            if (queueManager.currentItem.value?.track?.id == parsedTrack.id) {
                waveformExtractor.getCached(parsedTrack.id)?.let { _currentWaveform.value = it }
            }
        }
    }

    fun cancelBatchParseWaveforms() {
        backgroundWaveformParser.cancel()
    }

    fun clearSavedWaveforms() {
        backgroundWaveformParser.clearSaved {
            _currentWaveform.value = null
            if (appSettings.value.progressBarStyle == ProgressBarStyle.ADAPTIVE_WAVEFORM) {
                queueManager.currentItem.value?.track?.let { loadWaveformForTrack(it) }
            }
        }
    }

    fun refreshWaveformStats() {
        backgroundWaveformParser.refreshStats()
    }

    /**
     * Triggered once audio storage permission is granted:
     * initializes the native engine, rescans MediaStore, and restores the saved queue + exact mm:ss paused.
     */
    fun onPermissionGranted() {
        val alreadyBootstrapped = permissionBootstrapped
        permissionBootstrapped = true

        viewModelScope.launch {
            engineMutex.withLock {
                withContext(Dispatchers.IO) {
                    spatialEngine.initialize()
                }
            }
            // Always rescan when permission is (re)granted from System Settings so no restart is needed
            libraryRepository.rescan()
            if (alreadyBootstrapped) {
                _sessionInitialized.value = true
                return@launch
            }

            // If a queue is already active (e.g., Activity recreation in same process), keep it
            if (queueManager.state.value.isEmpty) {
                isRestoringSession = true
                try {
                    val restored = queueManager.restore { ids ->
                        libraryRepository.getTracksByIds(ids)
                    }
                    val restoredItem = restored?.queueState?.currentItem
                    if (restored != null && restoredItem != null) {
                        if (restoredItem.track.id >= 0L) {
                            settingsStore.markDeviceHasLocalLibrary()
                        }
                        lastLoadedUid = restoredItem.uid
                        _currentArtwork.value = artworkLoader.load(restoredItem.track)
                        loadTrackIntoEngine(
                            item = restoredItem,
                            startPositionMs = restored.resumePositionMs,
                            autoPlay = false
                        )
                    }
                } finally {
                    isRestoringSession = false
                }
            } else {
                queueManager.currentItem.value?.let { existing ->
                    lastLoadedUid = existing.uid
                    _currentArtwork.value = artworkLoader.load(existing.track)
                }
            }

            _sessionInitialized.value = true
        }
    }

    fun playPickedAudioUris(context: android.content.Context, uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        val appCtx = context.applicationContext
        viewModelScope.launch {
            engineMutex.withLock {
                withContext(Dispatchers.IO) { spatialEngine.initialize() }
            }
            val nowSec = System.currentTimeMillis() / 1000L
            val pickedTracks = withContext(Dispatchers.IO) {
                uris.mapIndexed { idx, uri ->
                    val meta = runCatching {
                        com.sniperoftdm.arbitalstar.extractors.MetadataExtractor.extractFromUri(
                            context = appCtx,
                            uri = uri,
                            includeArtwork = false
                        )
                    }.getOrNull()
                    val fallbackName = uri.lastPathSegment
                        ?.substringAfterLast('/')
                        ?.substringBeforeLast('.')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Selected Audio ${idx + 1}"
                    val stableId = -10_000L - (uri.toString().hashCode().toLong() and 0x7FFF_FFFFL)
                    Track(
                        id = stableId,
                        contentUri = uri.toString(),
                        filePath = "",
                        title = meta?.title?.takeIf { it.isNotBlank() } ?: fallbackName,
                        artistId = -1L,
                        artistName = meta?.artist?.takeIf { it.isNotBlank() } ?: "Selected File",
                        albumArtistName = null,
                        albumId = -1L,
                        albumName = meta?.album?.takeIf { it.isNotBlank() } ?: "Selected Music",
                        trackNumber = idx + 1,
                        discNumber = 1,
                        year = meta?.year ?: 0,
                        durationMs = meta?.durationMs ?: 0L,
                        sizeBytes = 0L,
                        dateAddedSec = nowSec,
                        dateModifiedSec = nowSec,
                        genre = meta?.genre,
                        artworkUri = null
                    )
                }
            }
            if (pickedTracks.isNotEmpty()) {
                _sessionInitialized.value = true
                play(pickedTracks, 0)
            }
        }
    }

    fun play(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        if (tracks.any { it.id >= 0L }) {
            settingsStore.markDeviceHasLocalLibrary()
        }
        failedPreloadUids.clear()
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

    fun clearPlaybackError() {
        _playbackError.value = null
    }

    fun retryCurrentTrack() {
        val current = queueManager.currentItem.value ?: return
        lastLoadedUid = current.uid
        viewModelScope.launch {
            loadTrackIntoEngine(item = current, startPositionMs = 0L, autoPlay = true)
        }
    }

    private suspend fun loadTrackIntoEngine(
        item: QueueItem,
        startPositionMs: Long,
        autoPlay: Boolean
    ) {
        if (queueManager.currentItem.value?.uid != item.uid) return
        _isLoadingTrack.value = true
        val ok = engineMutex.withLock {
            // If user already skipped to another track while waiting for mutex, drop stale load
            if (queueManager.currentItem.value?.uid != item.uid) return
            withContext(Dispatchers.IO) {
                spatialEngine.loadTrack(
                    uri = item.track.contentUri,
                    startPositionMs = startPositionMs,
                    autoPlay = autoPlay
                )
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
            val fileMissing = item.track.filePath.isNotBlank() &&
                !java.io.File(item.track.filePath).exists()
            if (fileMissing) {
                backgroundScope.launch { libraryRepository.rescan() }
            }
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
                backgroundScope.launch {
                    loadTrackIntoEngine(
                        item = current,
                        startPositionMs = pos.coerceAtLeast(0L),
                        autoPlay = true
                    )
                }
            } else {
                if (dur > 0L && pos >= dur - 350L) {
                    spatialEngine.seekTo(0L)
                }
                spatialEngine.start()
            }
        }
    }

    private fun scheduleGaplessPreload(target: QueueItem) {
        val gen = ++preloadGeneration
        preloadedGaplessUid = target.uid
        preloadJob?.cancel()
        preloadJob = backgroundScope.launch {
            preloadMutex.withLock {
                if (gen != preloadGeneration) return@withLock
                val qNow = queueManager.state.value
                val stillValidBefore = appSettings.value.gaplessPlaybackEnabled &&
                    qNow.repeatMode != RepeatMode.ONE &&
                    !_sleepTimer.value.stopAfterCurrentTrack &&
                    qNow.nextItem?.uid == target.uid
                if (!stillValidBefore) {
                    if (preloadedGaplessUid == target.uid) preloadedGaplessUid = null
                    withContext(Dispatchers.IO) { spatialEngine.clearPreloadedNextTrack() }
                    return@withLock
                }

                val ok = withContext(Dispatchers.IO) {
                    spatialEngine.preloadNextTrack(target.track.contentUri)
                }
                if (!ok) {
                    // Avoid hammering a corrupt/unreadable next track every 100 ms; loadTrackIntoEngine will skip it cleanly at EOS
                    failedPreloadUids.add(target.uid)
                }

                // Re-verify queue/settings AFTER IO preroll in case shuffle, repeat, gapless, or queue order changed mid-load
                val qAfter = queueManager.state.value
                val stillValidAfter = ok &&
                    gen == preloadGeneration &&
                    appSettings.value.gaplessPlaybackEnabled &&
                    qAfter.repeatMode != RepeatMode.ONE &&
                    !_sleepTimer.value.stopAfterCurrentTrack &&
                    qAfter.nextItem?.uid == target.uid
                if (!stillValidAfter) {
                    if (preloadedGaplessUid == target.uid) preloadedGaplessUid = null
                    if (ok) {
                        withContext(Dispatchers.IO) { spatialEngine.clearPreloadedNextTrack() }
                    }
                }
            }
        }
    }

    private fun clearGaplessPreloadAsync() {
        val gen = ++preloadGeneration
        preloadedGaplessUid = null
        preloadJob?.cancel()
        preloadJob = backgroundScope.launch {
            preloadMutex.withLock {
                if (gen != preloadGeneration) return@withLock
                withContext(Dispatchers.IO) {
                    spatialEngine.clearPreloadedNextTrack()
                }
            }
        }
    }

    private fun invalidateStaleGaplessPreload() {
        val q = queueManager.state.value
        val nextUid = q.nextItem?.uid
        val valid = appSettings.value.gaplessPlaybackEnabled &&
            q.repeatMode != RepeatMode.ONE &&
            !_sleepTimer.value.stopAfterCurrentTrack &&
            nextUid != null &&
            nextUid == preloadedGaplessUid
        if (!valid && preloadedGaplessUid != null) {
            clearGaplessPreloadAsync()
        }
    }

    fun next() {
        clearGaplessPreloadAsync()
        queueManager.next(userInitiated = true)
    }

    fun previous() {
        if (spatialEngine.positionMs.value > PREVIOUS_RESTART_THRESHOLD_MS) {
            spatialEngine.seekTo(0L)
            queueManager.savePosition(0L)
        } else {
            clearGaplessPreloadAsync()
            queueManager.previous()
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        spatialEngine.seekTo(clamped)
        queueManager.savePosition(clamped)
        mediaSessionController.updatePlaybackState(
            isPlaying = spatialEngine.isPlaying.value,
            positionMs = clamped,
            speed = spatialEngine.playbackSpeed.value
        )
    }

    fun jumpTo(index: Int) {
        clearGaplessPreloadAsync()
        queueManager.jumpTo(index)
    }

    fun addNext(track: Track) {
        queueManager.addNext(track)
        invalidateStaleGaplessPreload()
    }

    fun enqueue(tracks: List<Track>) {
        queueManager.enqueue(tracks)
        invalidateStaleGaplessPreload()
    }

    fun removeAt(index: Int) {
        queueManager.removeAt(index)
        invalidateStaleGaplessPreload()
    }

    fun move(fromIndex: Int, toIndex: Int) {
        queueManager.move(fromIndex, toIndex)
        invalidateStaleGaplessPreload()
    }

    fun toggleShuffle() {
        queueManager.toggleShuffle()
        invalidateStaleGaplessPreload()
    }

    fun cycleRepeat() {
        queueManager.cycleRepeatMode()
        invalidateStaleGaplessPreload()
    }

    fun setAudioBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        settingsStore.setAudioBalance(clamped)
        spatialEngine.setBalance(clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        settingsStore.setPlaybackSpeed(clamped)
        spatialEngine.setPlaybackSpeed(clamped)
    }

    fun setNormalizationEnabled(enabled: Boolean) {
        settingsStore.setNormalizationEnabled(enabled)
        spatialEngine.setNormalizationEnabled(enabled)
    }

    fun setAudioGlazeEnabled(enabled: Boolean) {
        settingsStore.setAudioGlazeEnabled(enabled)
        spatialEngine.setAudioGlazeEnabled(enabled)
    }

    fun setHrtfEarProfile(profile: com.sniperoftdm.arbitalstar.app.HrtfEarProfile) {
        settingsStore.setHrtfEarProfile(profile)
        spatialEngine.setHrtfPinnaScale(profile.pinnaScale)
    }

    /** Live audition of a pinna scale during the 30-second ear test without saving a half-finished profile. */
    fun previewHrtfPinnaScale(scale: Float) {
        spatialEngine.setHrtfPinnaScale(scale.coerceIn(0.80f, 1.25f))
    }

    /** Restores the persisted ear profile scale (e.g. if the 30-second test is cancelled or abandoned). */
    fun restorePersistedEarProfile() {
        spatialEngine.setHrtfPinnaScale(settingsStore.settings.value.hrtfEarProfile.pinnaScale)
    }

    /** Resets the ear profile back to the nominal MIT KEMAR Balanced (1.00x) default. */
    fun resetHrtfEarProfileToDefault() {
        setHrtfEarProfile(com.sniperoftdm.arbitalstar.app.HrtfEarProfile.BALANCED)
    }

    fun setHrtfDataset(dataset: com.sniperoftdm.arbitalstar.app.HrtfDataset) {
        settingsStore.setHrtfDataset(dataset)
        spatialEngine.setHrtfDataset(dataset.nativeIndex)
    }

    fun setWideStereoSpatial(enabled: Boolean) {
        settingsStore.setWideStereoSpatial(enabled)
        spatialEngine.setWideStereoEnabled(enabled)
    }

    fun setStereoSpreadDeg(spreadDeg: Float) {
        settingsStore.setStereoSpreadDeg(spreadDeg)
        spatialEngine.setStereoSpreadDeg(spreadDeg)
    }

    fun setSpatialRoomMode(mode: com.sniperoftdm.arbitalstar.app.SpatialRoomMode) {
        settingsStore.setSpatialRoomMode(mode)
        spatialEngine.setRoomMode(mode.nativeIndex)
    }

    fun setRoomSize(size: Float) {
        settingsStore.setRoomSize(size)
        spatialEngine.setRoomSize(size)
    }

    fun setRoomDamping(damping: Float) {
        settingsStore.setRoomDamping(damping)
        spatialEngine.setRoomDamping(damping)
    }

    fun setBassAnchorEnabled(enabled: Boolean) {
        settingsStore.setBassAnchorEnabled(enabled)
        spatialEngine.setBassAnchorEnabled(enabled)
    }

    fun activateExternalHrtf(path: String, displayName: String): Boolean {
        val ok = spatialEngine.loadExternalHrtfFile(path)
        if (ok) {
            settingsStore.setActiveExternalHrtf(path, displayName)
            spatialEngine.setEnabled(true)
        }
        return ok
    }

    fun useBuiltInKemarHrtf() {
        spatialEngine.useBuiltInHrtf()
        settingsStore.setActiveExternalHrtf(null, null)
        settingsStore.setHrtfDataset(com.sniperoftdm.arbitalstar.app.HrtfDataset.MIT_KEMAR_DF)
    }

    /** Temporarily auditions a downloaded .bin pack without overwriting persisted user selection. */
    fun previewExternalHrtfTemp(path: String): Boolean {
        val ok = spatialEngine.loadExternalHrtfFile(path)
        if (ok) {
            spatialEngine.setEnabled(true)
        }
        return ok
    }

    /** Restores whatever HRTF pack the user permanently selected (or built-in MIT KEMAR) after closing temp previews. */
    fun restorePersistedHrtf() {
        val savedPath = settingsStore.settings.value.activeExternalHrtfPath
        if (!savedPath.isNullOrBlank()) {
            val savedFile = java.io.File(savedPath)
            val loaded = savedFile.isFile && savedFile.length() >= 12L && spatialEngine.loadExternalHrtfFile(savedPath)
            if (!loaded) {
                settingsStore.setActiveExternalHrtf(null, null)
                spatialEngine.useBuiltInHrtf()
            }
        } else {
            spatialEngine.useBuiltInHrtf()
        }
    }

    fun setSpatialEnabled(enabled: Boolean) {
        spatialEngine.setEnabled(enabled)
    }

    fun setAllowSpeakerPreview(allow: Boolean) {
        spatialEngine.setAllowSpeakerPreview(allow)
    }

    fun setSpatialEnhancedElevation(enhanced: Boolean) {
        spatialEngine.setEnhancedElevation(enhanced)
    }

    fun setSpatialSourceSpherical(azimuthDeg: Float, elevationDeg: Float, distanceM: Float) {
        spatialEngine.setSourcePosition(azimuthDeg, elevationDeg, distanceM)
    }

    /**
     * Smooth 3D Dome Orbit directly on spatialEngine (works from Spatial, Settings & Onboarding)
     * so users immediately hear azimuth width, front/back depth, AND overhead height during blind audition.
     */
    fun startAuditionDomeSweep() {
        spatialEngine.setEnabled(true)
        val steps = 36
        val keyframes = (0 until steps).map { idx ->
            val frac = idx.toFloat() / steps.toFloat()
            val az = frac * 360f
            val el = (kotlin.math.sin(frac * 2.0 * kotlin.math.PI) * 52.0 + 18.0).toFloat()
            SpatialKeyframe(
                position = SphericalPosition(az, el, 1.45f).toCartesian(),
                durationMs = 240L,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        spatialEngine.startAlgorithmicPath(
            SpatialPath(
                keyframes = keyframes,
                loopBehavior = LoopBehavior.LOOP,
                name = "Blind Audition 3D Dome",
                config = GeneratorConfig(
                    seed = 120L,
                    stepCount = steps,
                    positionMode = PositionMode.FREE_RANGE,
                    transitionProfile = TransitionProfile.GLIDE,
                    speedMultiplier = 1.0f
                )
            )
        )
    }

    fun stopAuditionSweep() {
        spatialEngine.stopAlgorithmicPath()
        spatialEngine.setSourcePosition(0f, 0f, 1.5f)
    }

    /**
     * Ensures audio is playing for live HRTF audition without destroying the user's real music queue.
     * - Already playing: keep playing their track
     * - Paused with a loaded track: resume their track
     * - Empty queue: fall back to the built-in 8D demo track
     */
    fun ensureAudioPlayingForAudition() {
        spatialEngine.setEnabled(true)
        if (spatialEngine.isPlaying.value) return
        if (queueManager.currentItem.value != null) {
            togglePlay()
        } else {
            playDemoShowcase()
        }
    }

    /**
     * Enters pinpoint Point-8D calibration mode with a crisp 48 kHz broadband 3D pinna-localization
     * ping stimulus WITHOUT modifying the user's queue.
     */
    fun startCalibrationPingSession(useOwnMusic: Boolean = false) {
        if (!isCalibrationPingActive) {
            savedBeforePingSpreadDeg = spatialEngine.stereoSpreadDeg.value
            savedBeforePingRoomMode = spatialEngine.roomMode.value
            savedBeforePingEnhancedElev = spatialEngine.enhancedElevation.value
            savedBeforePingPosMs = spatialEngine.getPositionMs()
            savedBeforePingWasPlaying = spatialEngine.isPlaying.value
        }
        spatialEngine.stopAlgorithmicPath()
        spatialEngine.setEnabled(true)
        spatialEngine.setStereoSpreadDeg(0f) // Pure Point 8D for razor-sharp Left/Front/Overhead/Behind/Right
        spatialEngine.setRoomMode(0)         // Dry acoustic room so reflections never blur direction
        spatialEngine.setEnhancedElevation(true)

        if (useOwnMusic && queueManager.currentItem.value != null) {
            isCalibrationPingActive = false
            if (!spatialEngine.isPlaying.value) togglePlay()
            return
        }

        isCalibrationPingActive = true
        viewModelScope.launch {
            val pingFile = runCatching { demoTrackGenerator.ensureCalibrationPingTrack() }.getOrNull()
                ?: return@launch
            engineMutex.withLock {
                withContext(Dispatchers.IO) {
                    spatialEngine.loadTrack(
                        uri = "file://${pingFile.absolutePath}",
                        startPositionMs = 0L,
                        autoPlay = true
                    )
                }
            }
        }
    }

    /** Exits calibration ping mode cleanly, restoring spread, room, elevation, and the user's previous song. */
    fun stopCalibrationPingSession() {
        val wasPing = isCalibrationPingActive
        isCalibrationPingActive = false
        spatialEngine.setStereoSpreadDeg(savedBeforePingSpreadDeg)
        spatialEngine.setRoomMode(savedBeforePingRoomMode)
        spatialEngine.setEnhancedElevation(savedBeforePingEnhancedElev)
        spatialEngine.setSourcePosition(0f, 0f, 1.5f)
        if (wasPing) {
            val prevItem = queueManager.currentItem.value
            viewModelScope.launch {
                if (prevItem != null) {
                    loadTrackIntoEngine(
                        item = prevItem,
                        startPositionMs = savedBeforePingPosMs.coerceAtLeast(0L),
                        autoPlay = savedBeforePingWasPlaying
                    )
                } else {
                    engineMutex.withLock {
                        withContext(Dispatchers.IO) { spatialEngine.stop() }
                    }
                }
            }
        }
    }

    fun applyCommunityAutoEq(profile: com.sniperoftdm.arbitalstar.app.CommunityAutoEqProfile) {
        spatialEngine.setEqEnabled(true)
        profile.gainsDb.forEachIndexed { idx, gain ->
            if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                spatialEngine.setEqBandGain(idx, gain)
            }
        }
        settingsStore.setEqProfile(enabled = true, gainsDb = profile.gainsDb, presetName = profile.name)
    }

    fun applySoundstagePreset(preset: com.sniperoftdm.arbitalstar.app.CommunitySoundstagePreset) {
        spatialEngine.setEnabled(true)
        setStereoSpreadDeg(preset.spreadDeg)
        val roomMode = com.sniperoftdm.arbitalstar.app.SpatialRoomMode.entries
            .firstOrNull { it.nativeIndex == preset.roomMode }
            ?: com.sniperoftdm.arbitalstar.app.SpatialRoomMode.STUDIO
        setSpatialRoomMode(roomMode)
        setRoomSize(preset.roomSize)
        setRoomDamping(preset.roomDamping)
        setBassAnchorEnabled(preset.bassAnchor)
        spatialEngine.setEnhancedElevation(preset.enhancedElevation)
        setAudioGlazeEnabled(preset.audioGlaze)
        if (preset.eqGainsDb.any { kotlin.math.abs(it) > 0.05f }) {
            spatialEngine.setEqEnabled(true)
            preset.eqGainsDb.forEachIndexed { idx, gain ->
                if (idx in spatialEngine.eqBandFrequenciesHz.indices) {
                    spatialEngine.setEqBandGain(idx, gain)
                }
            }
            settingsStore.setEqProfile(enabled = true, gainsDb = preset.eqGainsDb, presetName = preset.name)
        }
        // If user has the recommended HRTF pack installed, activate it automatically
        val installedPath = extensionsManager.installedPackPath(preset.recommendedHrtf)
        if (installedPath != null) {
            val installedName = extensionsManager.listInstalledHrtfPacks()
                .firstOrNull { it.id == preset.recommendedHrtf }?.name
                ?: preset.recommendedHrtf
            activateExternalHrtf(installedPath, installedName)
        }
    }

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        settingsStore.setGaplessPlaybackEnabled(enabled)
        spatialEngine.setGaplessEnabled(enabled)
        if (!enabled) {
            clearGaplessPreloadAsync()
        }
    }

    fun applySlowedAnd8D() {
        setPlaybackSpeed(0.85f)
        spatialEngine.setEnabled(true)
        val steps = 24
        val keyframes = (0 until steps).map { idx ->
            val az = (idx * 360f) / steps
            SpatialKeyframe(
                position = SphericalPosition(az, 0f, 1.85f).toCartesian(),
                durationMs = 460L,
                transitionProfile = TransitionProfile.GLIDE
            )
        }
        spatialEngine.startAlgorithmicPath(
            SpatialPath(
                keyframes = keyframes,
                loopBehavior = LoopBehavior.LOOP,
                name = "Slowed + 8D Orbit",
                config = GeneratorConfig(
                    seed = 85L,
                    stepCount = steps,
                    positionMode = PositionMode.FREE_RANGE,
                    transitionProfile = TransitionProfile.GLIDE,
                    speedMultiplier = 0.75f
                )
            )
        )
    }

    fun resetSoundTuning() {
        setAudioBalance(0f)
        setPlaybackSpeed(1f)
        setNormalizationEnabled(false)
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
        private const val WAVEFORM_PRELOAD_WINDOW_MS = 30_000L
        private const val GAPLESS_PRELOAD_WINDOW_MS = 8_000L
        private const val SLEEP_FADE_DURATION_MS = 10_000L
    }
}
