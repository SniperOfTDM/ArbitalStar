// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.sniperoftdm.arbitalstar.ui.viewmodel.EqViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibraryViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel

class AppViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(PlaybackViewModel::class.java) -> PlaybackViewModel(
                spatialEngine = container.spatialEngine,
                queueManager = container.queueManager,
                libraryRepository = container.libraryRepository,
                artworkLoader = container.artworkLoader,
                demoTrackGenerator = container.demoTrackGenerator,
                audioQualityExtractor = container.audioQualityExtractor,
                waveformExtractor = container.waveformExtractor,
                backgroundWaveformParser = container.backgroundWaveformParser,
                settingsStore = container.settingsStore,
                updateManager = container.updateManager,
                extensionsManager = container.extensionsManager,
                overridesStore = container.trackOverridesStore,
                mediaSessionController = container.mediaSessionController,
                backgroundScope = container.createBackgroundPlaybackScope()
            ) as T

            modelClass.isAssignableFrom(EqViewModel::class.java) -> EqViewModel(
                spatialEngine = container.spatialEngine,
                settingsStore = container.settingsStore
            ) as T

            modelClass.isAssignableFrom(SpatialViewModel::class.java) -> SpatialViewModel(
                spatialEngine = container.spatialEngine,
                sensorTracker = container.spatialSensorTracker
            ) as T

            modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(
                libraryRepository = container.libraryRepository,
                settingsStore = container.settingsStore,
                artistArtLoader = container.artistArtLoader
            ) as T

            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
