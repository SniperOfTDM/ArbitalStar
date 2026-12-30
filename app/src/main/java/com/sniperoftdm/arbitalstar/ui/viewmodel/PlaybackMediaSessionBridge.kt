// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.compose.ui.graphics.asAndroidBitmap
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.playback.MediaSessionController
import com.sniperoftdm.arbitalstar.queue.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal class PlaybackMediaSessionBridge(
    private val mediaSessionController: MediaSessionController,
    private val spatialEngine: SpatialEngine,
    private val queueManager: QueueManager,
    private val currentArtwork: StateFlow<ArtworkResult>,
    private val backgroundScope: CoroutineScope
) {
    fun bind(
        onTogglePlay: () -> Unit,
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onSeekTo: (Long) -> Unit
    ) {
        mediaSessionController.bindCallbacks(object : MediaSessionController.Callbacks {
            override fun onPlay() {
                if (!spatialEngine.isPlaying.value) onTogglePlay()
            }

            override fun onPause() {
                if (spatialEngine.isPlaying.value) onTogglePlay()
            }

            override fun onTogglePlayPause() {
                onTogglePlay()
            }

            override fun onNext() {
                onNext()
            }

            override fun onPrevious() {
                onPrevious()
            }

            override fun onSeekTo(positionMs: Long) {
                onSeekTo(positionMs)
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
            combine(queueManager.currentItem, spatialEngine.durationMs, currentArtwork) { item, dur, art ->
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
    }

    fun syncPlaybackState(isPlaying: Boolean, positionMs: Long) {
        mediaSessionController.updatePlaybackState(
            isPlaying = isPlaying,
            positionMs = positionMs,
            speed = spatialEngine.playbackSpeed.value
        )
    }
}
