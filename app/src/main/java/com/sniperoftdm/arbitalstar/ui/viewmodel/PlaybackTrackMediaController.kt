// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.app.TrackTagOverride
import com.sniperoftdm.arbitalstar.extractors.AudioQualityExtractor
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParseState
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParser
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.extractors.MetadataExtractor
import com.sniperoftdm.arbitalstar.extractors.TagWriteResult
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
import com.sniperoftdm.arbitalstar.extractors.WaveformData
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.queue.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PlaybackTrackMediaController(
    private val artworkLoader: ArtworkLoader,
    private val audioQualityExtractor: AudioQualityExtractor,
    private val waveformExtractor: WaveformExtractor,
    private val backgroundWaveformParser: BackgroundWaveformParser,
    private val overridesStore: TrackOverridesStore,
    private val queueManager: QueueManager,
    private val libraryRepository: LibraryRepository,
    private val settingsStore: AppSettingsStore,
    private val scope: CoroutineScope
) {
    private val _currentArtwork = MutableStateFlow(ArtworkResult())
    val currentArtwork: StateFlow<ArtworkResult> = _currentArtwork.asStateFlow()

    private val _currentQuality = MutableStateFlow<AudioQualityInfo?>(null)
    val currentQuality: StateFlow<AudioQualityInfo?> = _currentQuality.asStateFlow()

    private val _currentWaveform = MutableStateFlow<WaveformData?>(null)
    val currentWaveform: StateFlow<WaveformData?> = _currentWaveform.asStateFlow()

    private val _currentLyrics = MutableStateFlow<TrackLyrics?>(null)
    val currentLyrics: StateFlow<TrackLyrics?> = _currentLyrics.asStateFlow()

    val batchWaveforms: StateFlow<BackgroundWaveformParseState> = backgroundWaveformParser.state

    private var artworkJob: Job? = null
    private var qualityJob: Job? = null
    private var lyricsJob: Job? = null
    private var waveformJob: Job? = null

    fun clearCurrentMedia() {
        artworkJob?.cancel()
        qualityJob?.cancel()
        lyricsJob?.cancel()
        waveformJob?.cancel()
        _currentArtwork.value = ArtworkResult()
        _currentQuality.value = null
        _currentWaveform.value = null
        _currentLyrics.value = null
    }

    fun onTrackSelected(track: Track, collectorScope: CoroutineScope) {
        artworkJob?.cancel()
        qualityJob?.cancel()
        lyricsJob?.cancel()
        _currentArtwork.value = artworkLoader.getCached(track)
        artworkJob = collectorScope.launch {
            val loaded = artworkLoader.load(track)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = loaded
            }
        }
        qualityJob = collectorScope.launch {
            val quality = audioQualityExtractor.inspect(track)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentQuality.value = quality
            }
        }
        lyricsJob = collectorScope.launch {
            val lyrics = LyricsExtractor.loadForTrack(track, overridesStore)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentLyrics.value = lyrics
            }
        }
        loadWaveformForTrack(track)
    }

    suspend fun loadArtworkNow(track: Track) {
        _currentArtwork.value = artworkLoader.load(track)
    }

    fun updateCurrentLyrics(lyrics: TrackLyrics?) {
        _currentLyrics.value = lyrics
    }

    fun loadWaveformForTrack(track: Track) {
        waveformJob?.cancel()
        if (settingsStore.settings.value.progressBarStyle != ProgressBarStyle.ADAPTIVE_WAVEFORM) {
            return
        }
        val cached = waveformExtractor.getCached(track.id)
        if (cached != null) {
            _currentWaveform.value = cached
            return
        }
        waveformJob = scope.launch {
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

    fun saveTrackLyrics(track: Track, rawLyrics: String): Boolean {
        val wroteSidecar = overridesStore.saveCustomLyrics(track, rawLyrics)
        if (queueManager.currentItem.value?.track?.id == track.id) {
            scope.launch {
                _currentLyrics.value = LyricsExtractor.loadForTrack(track, overridesStore)
            }
        }
        return wroteSidecar
    }

    fun clearTrackLyrics(track: Track) {
        overridesStore.clearCustomLyrics(track)
        if (queueManager.currentItem.value?.track?.id == track.id) {
            scope.launch {
                _currentLyrics.value = LyricsExtractor.loadForTrack(track, overridesStore)
            }
        }
    }

    suspend fun saveTrackTags(track: Track, override: TrackTagOverride): TagWriteResult {
        val result = withContext(Dispatchers.IO) {
            overridesStore.writeTagsToFile(track, override)
        }
        if (result is TagWriteResult.FileUpdated) {
            overridesStore.saveTagOverride(track.id, override)
            val updated = overridesStore.applyTagOverride(track)
            queueManager.updateTrackMetadata(updated)
            libraryRepository.rescan()
        }
        return result
    }

    fun saveCustomTrackCover(track: Track, imageBytes: ByteArray) {
        scope.launch {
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
        scope.launch {
            overridesStore.restoreDefaultCover(track.id)
            artworkLoader.invalidate(track.id)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = artworkLoader.load(track, forceReload = true)
            }
        }
    }

    fun removeTrackCover(track: Track) {
        scope.launch {
            overridesStore.setCoverRemoved(track.id)
            artworkLoader.invalidate(track.id)
            if (queueManager.currentItem.value?.track?.id == track.id) {
                _currentArtwork.value = artworkLoader.load(track, forceReload = true)
            }
        }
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
            if (settingsStore.settings.value.progressBarStyle == ProgressBarStyle.ADAPTIVE_WAVEFORM) {
                queueManager.currentItem.value?.track?.let { loadWaveformForTrack(it) }
            }
        }
    }

    fun refreshWaveformStats() {
        backgroundWaveformParser.refreshStats()
    }

    suspend fun extractTracksFromUris(appCtx: Context, uris: List<Uri>): List<Track> {
        val nowSec = System.currentTimeMillis() / 1000L
        return withContext(Dispatchers.IO) {
            uris.mapIndexed { idx, uri ->
                val meta = runCatching {
                    MetadataExtractor.extractFromUri(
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
    }
}
