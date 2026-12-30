// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.queue.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SleepTimerState(
    val remainingMs: Long = 0L,
    val fadeOutEnabled: Boolean = true,
    val stopAfterCurrentTrack: Boolean = false
) {
    val isActive: Boolean get() = remainingMs > 0L || stopAfterCurrentTrack
}

internal class PlaybackSleepTimer(
    private val spatialEngine: SpatialEngine,
    private val queueManager: QueueManager,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var sleepTimerJob: Job? = null

    fun start(durationMinutes: Int, fadeOut: Boolean = _state.value.fadeOutEnabled) {
        sleepTimerJob?.cancel()
        spatialEngine.setVolume(1.0f)
        val totalMs = durationMinutes.coerceAtLeast(1) * 60_000L
        val endTimeMs = System.currentTimeMillis() + totalMs
        _state.value = SleepTimerState(
            remainingMs = totalMs,
            fadeOutEnabled = fadeOut,
            stopAfterCurrentTrack = false
        )

        sleepTimerJob = scope.launch {
            while (isActive) {
                val remaining = (endTimeMs - System.currentTimeMillis()).coerceAtLeast(0L)
                val fadeEnabled = _state.value.fadeOutEnabled
                _state.value = _state.value.copy(remainingMs = remaining)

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
                    _state.value = SleepTimerState(fadeOutEnabled = fadeEnabled)
                    break
                }
                delay(250L)
            }
        }
    }

    fun setEndOfTrack() {
        sleepTimerJob?.cancel()
        spatialEngine.setVolume(1.0f)
        _state.value = _state.value.copy(
            remainingMs = 0L,
            stopAfterCurrentTrack = true
        )
    }

    fun setFadeOut(enabled: Boolean) {
        _state.value = _state.value.copy(fadeOutEnabled = enabled)
        if (!enabled) {
            spatialEngine.setVolume(1.0f)
        }
    }

    fun cancel() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        spatialEngine.setVolume(1.0f)
        _state.value = SleepTimerState(fadeOutEnabled = _state.value.fadeOutEnabled)
    }

    fun consumeStopAfterTrackIfArmed(): Boolean {
        if (!_state.value.stopAfterCurrentTrack) return false
        _state.value = _state.value.copy(stopAfterCurrentTrack = false)
        spatialEngine.pause()
        spatialEngine.setVolume(1.0f)
        queueManager.savePosition(0L)
        return true
    }

    companion object {
        private const val SLEEP_FADE_DURATION_MS = 10_000L
    }
}
