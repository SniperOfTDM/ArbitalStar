// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.queue

import com.sniperoftdm.arbitalstar.library.model.Track
import java.util.UUID

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class QueueItem(
    val uid: String = UUID.randomUUID().toString(),
    val track: Track
)

data class QueueState(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF
) {
    val size: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()

    val currentItem: QueueItem?
        get() = items.getOrNull(currentIndex)

    val nextItem: QueueItem?
        get() = when {
            items.isEmpty() || currentIndex !in items.indices -> null
            repeatMode == RepeatMode.ONE -> items[currentIndex]
            currentIndex + 1 < items.size -> items[currentIndex + 1]
            repeatMode == RepeatMode.ALL -> items.first()
            else -> null
        }

    val previousItem: QueueItem?
        get() = when {
            items.isEmpty() || currentIndex !in items.indices -> null
            currentIndex - 1 >= 0 -> items[currentIndex - 1]
            repeatMode == RepeatMode.ALL -> items.last()
            else -> null
        }
}

/**
 * Persisted playback checkpoint capturing the exact track, queue index,
 * and millisecond timestamp so playback resumes at the exact minute and second after app close.
 */
data class PlaybackCheckpoint(
    val trackId: Long,
    val queueIndex: Int,
    val positionMs: Long,
    val shuffleEnabled: Boolean,
    val repeatMode: RepeatMode,
    val savedAtMs: Long
) {
    val totalSeconds: Long get() = (positionMs / 1000L).coerceAtLeast(0L)
    val minutes: Long get() = totalSeconds / 60L
    val seconds: Long get() = totalSeconds % 60L

    fun formattedTime(): String {
        val hours = totalSeconds / 3600L
        val mins = (totalSeconds % 3600L) / 60L
        val secs = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }
}

data class RestoredPlaybackSession(
    val queueState: QueueState,
    val resumePositionMs: Long
)
