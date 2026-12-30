// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.extractors.LrcLibClient
import com.sniperoftdm.arbitalstar.extractors.LrcLibOutcome
import com.sniperoftdm.arbitalstar.extractors.LyricsExtractor
import com.sniperoftdm.arbitalstar.extractors.TrackLyrics
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.TrackSort
import com.sniperoftdm.arbitalstar.queue.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BatchLyricsState(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val skipped: Int = 0,
    val currentTitle: String = "",
    val finishedSummary: String? = null
)

internal class PlaybackBatchLyrics(
    private val libraryRepository: LibraryRepository,
    private val overridesStore: TrackOverridesStore,
    private val queueManager: QueueManager,
    private val scope: CoroutineScope,
    private val onCurrentTrackLyricsUpdated: (TrackLyrics?) -> Unit
) {
    private val _state = MutableStateFlow(BatchLyricsState())
    val state: StateFlow<BatchLyricsState> = _state.asStateFlow()

    private var batchLyricsJob: Job? = null
    private val batchLyricsCheckedIds = mutableSetOf<Long>()

    fun start() {
        if (_state.value.isRunning) return
        batchLyricsJob?.cancel()
        batchLyricsJob = scope.launch {
            val allTracks = libraryRepository.observeTracks(TrackSort.TITLE, SortDirection.ASCENDING).first()
            if (allTracks.isEmpty()) {
                _state.value = BatchLyricsState(finishedSummary = "No local songs found in library")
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

            _state.value = BatchLyricsState(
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
                    _state.value = _state.value.copy(processed = processed, skipped = skipped)
                    continue
                }

                _state.value = _state.value.copy(currentTitle = track.title)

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
                        is LrcLibOutcome.Found -> {
                            consecutiveNetFailures = 0
                            batchLyricsCheckedIds.add(track.id)
                            val best = outcome.result.bestLyrics
                            if (!best.isNullOrBlank()) {
                                withContext(Dispatchers.IO) {
                                    overridesStore.saveCustomLyrics(track, best)
                                }
                                found++
                                if (queueManager.currentItem.value?.track?.id == track.id) {
                                    onCurrentTrackLyricsUpdated(LyricsExtractor.parseLrc(best))
                                }
                            }
                            delay(240L)
                        }
                        is LrcLibOutcome.NotFound -> {
                            consecutiveNetFailures = 0
                            batchLyricsCheckedIds.add(track.id)
                            delay(240L)
                        }
                        is LrcLibOutcome.RateLimited -> {
                            // Back off politely instead of hammering LRCLib or draining battery
                            delay(outcome.retryAfterSec.coerceIn(2, 20) * 1_000L)
                            continue
                        }
                        else -> {
                            consecutiveNetFailures++
                            if (consecutiveNetFailures >= 3) {
                                pausedForNetwork = when (outcome) {
                                    is LrcLibOutcome.CaptivePortal ->
                                        "Paused · Captive Wi-Fi portal detected ($processed/${allTracks.size} — tap to resume)"
                                    is LrcLibOutcome.Timeout ->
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
                _state.value = _state.value.copy(
                    processed = processed,
                    found = found,
                    skipped = skipped
                )
            }

            if (pausedForNetwork == null && isActive && processed >= allTracks.size) {
                batchLyricsCheckedIds.clear()
            }

            _state.value = BatchLyricsState(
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

    fun cancel() {
        batchLyricsJob?.cancel()
        batchLyricsJob = null
        val cur = _state.value
        _state.value = cur.copy(
            isRunning = false,
            finishedSummary = "Stopped · ${cur.found} fetched so far (${cur.processed}/${cur.total})"
        )
    }
}
