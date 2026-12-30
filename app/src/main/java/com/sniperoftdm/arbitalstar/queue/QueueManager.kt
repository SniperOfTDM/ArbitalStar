// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.queue

import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * UI-free queue state machine with shuffle, repeat, reordering, and exact-timestamp persistence.
 */
interface QueueManager {
    val state: StateFlow<QueueState>
    val currentItem: StateFlow<QueueItem?>
    val restoredPositionMs: StateFlow<Long>

    fun setQueue(tracks: List<Track>, startIndex: Int = 0)
    fun addNext(track: Track)
    fun enqueue(tracks: List<Track>)
    fun removeAt(index: Int)
    fun move(fromIndex: Int, toIndex: Int)
    fun updateTrackMetadata(updated: Track)
    fun clear()

    fun jumpTo(index: Int): QueueItem?
    fun next(userInitiated: Boolean = true): QueueItem?
    fun previous(): QueueItem?

    fun setShuffleEnabled(enabled: Boolean)
    fun toggleShuffle()
    fun setRepeatMode(mode: RepeatMode)
    fun cycleRepeatMode()

    /** Debounced save suitable for periodic playback ticker updates. */
    fun savePosition(positionMs: Long)

    /** Immediate synchronous save for Activity.onStop() / Service.onTaskRemoved(). */
    fun savePositionNow(positionMs: Long)

    /** Restores saved queue + exact minute:second resume timestamp on app launch. */
    suspend fun restore(resolveTracks: suspend (List<Long>) -> List<Track>): RestoredPlaybackSession?
}
