// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.extractors.WaveformExtractor
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.QueueManager
import com.sniperoftdm.arbitalstar.queue.QueueState
import com.sniperoftdm.arbitalstar.queue.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PlaybackGaplessPreloader(
    private val spatialEngine: SpatialEngine,
    private val queueManager: QueueManager,
    private val waveformExtractor: WaveformExtractor,
    private val appSettings: StateFlow<AppSettings>,
    private val sleepTimer: StateFlow<SleepTimerState>,
    private val isCalibrationPingActive: () -> Boolean,
    private val engineMutex: Mutex,
    private val backgroundScope: CoroutineScope
) {
    private val preloadMutex = engineMutex
    private var preloadJob: Job? = null
    private var preloadedNextTrackId: Long = Long.MIN_VALUE

    @Volatile
    private var preloadedGaplessUid: String? = null

    @Volatile
    private var preloadGeneration: Long = 0L

    private val failedPreloadUids = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun clearFailedUids() {
        failedPreloadUids.clear()
    }

    /**
     * Checks whether the preloaded item still matches the queue's expected next item and consumes it.
     * Returns the advanced [QueueItem] if matched, or null otherwise.
     */
    fun consumeMatchingPreloadedNext(lastLoadedUid: String?): QueueItem? {
        val expectedUid = preloadedGaplessUid ?: return null
        val expectedNext = queueManager.state.value.nextItem
        return if (expectedNext != null &&
            expectedNext.uid == expectedUid &&
            lastLoadedUid != expectedUid
        ) {
            preloadedGaplessUid = null
            expectedNext
        } else {
            preloadedGaplessUid = null
            null
        }
    }

    fun observePreloadTriggers(
        positionMs: StateFlow<Long>,
        durationMs: StateFlow<Long>,
        queueState: StateFlow<QueueState>
    ) {
        backgroundScope.launch {
            combine(
                positionMs,
                durationMs,
                queueState,
                appSettings,
                sleepTimer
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
                    !isCalibrationPingActive() &&
                    nextItem != null &&
                    nextItem.uid != q.currentItem?.uid &&
                    activeDur > 0L

                if (nextItem != null &&
                    canGapless &&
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
                    !sleepTimer.value.stopAfterCurrentTrack &&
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
                    !sleepTimer.value.stopAfterCurrentTrack &&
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

    fun clearGaplessPreloadAsync() {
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

    fun invalidateStaleGaplessPreload() {
        val q = queueManager.state.value
        val nextUid = q.nextItem?.uid
        val valid = appSettings.value.gaplessPlaybackEnabled &&
            q.repeatMode != RepeatMode.ONE &&
            !sleepTimer.value.stopAfterCurrentTrack &&
            nextUid != null &&
            nextUid == preloadedGaplessUid
        if (!valid && preloadedGaplessUid != null) {
            clearGaplessPreloadAsync()
        }
    }

    companion object {
        private const val WAVEFORM_PRELOAD_WINDOW_MS = 30_000L
        private const val GAPLESS_PRELOAD_WINDOW_MS = 8_000L
    }
}
