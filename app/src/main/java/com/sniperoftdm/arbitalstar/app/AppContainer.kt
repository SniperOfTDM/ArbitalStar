// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import android.util.Log
import com.sniperoftdm.arbitalstar.engine.OboeSpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialSensorTracker
import com.sniperoftdm.arbitalstar.export.OfflineExportService
import com.sniperoftdm.arbitalstar.extractors.AudioQualityExtractor
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParser
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.library.DefaultLibraryRepository
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.db.LibraryDatabase
import com.sniperoftdm.arbitalstar.library.scanner.MediaStoreScanner
import com.sniperoftdm.arbitalstar.playback.MediaSessionController
import com.sniperoftdm.arbitalstar.queue.DefaultQueueManager
import com.sniperoftdm.arbitalstar.queue.PlaybackCheckpointStore
import com.sniperoftdm.arbitalstar.queue.QueueManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

/**
 * Application-scoped dependency container holding the audio engine, library,
 * queue state machine, checkpoint store, and artwork loader.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("ArbitalStar", "Unhandled coroutine exception", throwable)
    }

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + scopeExceptionHandler)

    val libraryDatabase: LibraryDatabase = LibraryDatabase.create(appContext)
    val trackOverridesStore: TrackOverridesStore = TrackOverridesStore(appContext)
    val mediaStoreScanner: MediaStoreScanner = MediaStoreScanner(appContext.contentResolver)
    val libraryRepository: LibraryRepository = DefaultLibraryRepository(
        scanner = mediaStoreScanner,
        playlistDao = libraryDatabase.playlistDao(),
        scope = appScope,
        overridesStore = trackOverridesStore
    )
    val playbackCheckpointStore: PlaybackCheckpointStore = PlaybackCheckpointStore(
        context = appContext,
        queueEntryDao = libraryDatabase.queueEntryDao()
    )
    val queueManager: QueueManager = DefaultQueueManager(
        checkpointStore = playbackCheckpointStore,
        scope = appScope
    )
    val spatialEngine: SpatialEngine = OboeSpatialEngine(
        context = appContext,
        scope = appScope
    )
    val spatialSensorTracker: SpatialSensorTracker = SpatialSensorTracker(appContext)
    val artworkLoader: ArtworkLoader = ArtworkLoader(appContext, trackOverridesStore)
    val artistArtLoader: ArtistArtLoader = ArtistArtLoader(appContext)
    val demoTrackGenerator: DemoTrackGenerator = DemoTrackGenerator(appContext)
    val settingsStore: AppSettingsStore = AppSettingsStore(appContext)
    val updateManager: AppUpdateManager = AppUpdateManager(appContext, settingsStore)
    val extensionsManager: ArbitalExtensionsManager = ArbitalExtensionsManager(appContext)
    val audioQualityExtractor: AudioQualityExtractor = AudioQualityExtractor(appContext)
    val waveformExtractor: WaveformExtractor = WaveformExtractor(appContext)
    val backgroundWaveformParser: BackgroundWaveformParser = BackgroundWaveformParser(
        context = appContext,
        appScope = appScope,
        libraryRepository = libraryRepository,
        waveformExtractor = waveformExtractor
    )
    val mediaSessionController: MediaSessionController = MediaSessionController(appContext)
    val offlineExportService: OfflineExportService = OfflineExportService(appContext)

    // Keeps background queue-advance, gapless handoff, and notification sync alive even if Activity is destroyed.
    private var backgroundPlaybackJob: Job? = null

    fun createBackgroundPlaybackScope(): CoroutineScope {
        backgroundPlaybackJob?.cancel()
        val job = SupervisorJob(appScope.coroutineContext[Job])
        backgroundPlaybackJob = job
        return CoroutineScope(job + Dispatchers.Main.immediate + scopeExceptionHandler)
    }

    val viewModelFactory: AppViewModelFactory = AppViewModelFactory(this)
}
