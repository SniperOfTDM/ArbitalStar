// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.queue

import android.content.Context
import com.sniperoftdm.arbitalstar.library.db.QueueEntryDao
import com.sniperoftdm.arbitalstar.library.db.QueueEntryRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persists the playback queue (Room) and the exact resume timestamp in milliseconds (SharedPreferences)
 * so closing or killing the app restores the exact track, queue order, and minute:second position.
 */
class PlaybackCheckpointStore(
    context: Context,
    private val queueEntryDao: QueueEntryDao
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun save(
        items: List<QueueItem>,
        currentIndex: Int,
        positionMs: Long,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode,
        persistQueueList: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val currentTrackId = items.getOrNull(currentIndex)?.track?.id ?: -1L
        saveCheckpointSync(
            trackId = currentTrackId,
            queueIndex = currentIndex,
            positionMs = positionMs.coerceAtLeast(0L),
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode
        )

        if (persistQueueList) {
            val records = items.mapIndexed { index, item ->
                QueueEntryRecord(
                    position = index,
                    trackId = item.track.id,
                    queueItemUid = item.uid
                )
            }
            queueEntryDao.replaceQueue(records)
        }
    }

    /**
     * Synchronous commit for lifecycle exit hooks (e.g. Activity.onStop / Service.onTaskRemoved)
     * so the exact playback millisecond is guaranteed to be flushed to disk before process death.
     */
    fun saveCheckpointSync(
        trackId: Long,
        queueIndex: Int,
        positionMs: Long,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode
    ) {
        prefs.edit()
            .putLong(KEY_TRACK_ID, trackId)
            .putInt(KEY_QUEUE_INDEX, queueIndex)
            .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
            .putBoolean(KEY_SHUFFLE, shuffleEnabled)
            .putString(KEY_REPEAT_MODE, repeatMode.name)
            .putLong(KEY_SAVED_AT_MS, System.currentTimeMillis())
            .commit()
    }

    fun readCheckpoint(): PlaybackCheckpoint? {
        val trackId = prefs.getLong(KEY_TRACK_ID, -1L)
        val queueIndex = prefs.getInt(KEY_QUEUE_INDEX, -1)
        if (trackId < 0L && queueIndex < 0) return null

        val repeatName = prefs.getString(KEY_REPEAT_MODE, RepeatMode.OFF.name)
        val repeatMode = runCatching { RepeatMode.valueOf(repeatName ?: RepeatMode.OFF.name) }
            .getOrDefault(RepeatMode.OFF)

        return PlaybackCheckpoint(
            trackId = trackId,
            queueIndex = queueIndex,
            positionMs = prefs.getLong(KEY_POSITION_MS, 0L).coerceAtLeast(0L),
            shuffleEnabled = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatMode = repeatMode,
            savedAtMs = prefs.getLong(KEY_SAVED_AT_MS, 0L)
        )
    }

    suspend fun loadSavedQueueRecords(): List<QueueEntryRecord> = withContext(Dispatchers.IO) {
        queueEntryDao.getQueueEntries()
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        prefs.edit().clear().commit()
        queueEntryDao.clearAll()
    }

    companion object {
        private const val PREFS_NAME = "arbiter_playback_checkpoint"
        private const val KEY_TRACK_ID = "track_id"
        private const val KEY_QUEUE_INDEX = "queue_index"
        private const val KEY_POSITION_MS = "position_ms"
        private const val KEY_SHUFFLE = "shuffle_enabled"
        private const val KEY_REPEAT_MODE = "repeat_mode"
        private const val KEY_SAVED_AT_MS = "saved_at_ms"
    }
}
