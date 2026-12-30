// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.queue

import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

class DefaultQueueManager(
    private val checkpointStore: PlaybackCheckpointStore,
    private val scope: CoroutineScope,
    private val random: Random = Random.Default
) : QueueManager {

    private val _state = MutableStateFlow(QueueState())
    override val state: StateFlow<QueueState> = _state.asStateFlow()

    override val currentItem: StateFlow<QueueItem?> = _state
        .map { it.currentItem }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _restoredPositionMs = MutableStateFlow(0L)
    override val restoredPositionMs: StateFlow<Long> = _restoredPositionMs.asStateFlow()

    // Preserves unshuffled queue order so disabling shuffle restores the original sequence.
    private var unshuffledOrder: List<QueueItem> = emptyList()
    private var lastSavedPositionMs: Long = 0L
    private var pendingSaveJob: Job? = null

    override fun setQueue(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) {
            clear()
            return
        }

        val items = tracks.map { QueueItem(track = it) }
        val clampedStart = startIndex.coerceIn(0, items.lastIndex)
        unshuffledOrder = items

        val current = _state.value
        val (activeItems, activeIndex) = if (current.shuffleEnabled) {
            shuffleKeepingCurrentFirst(items, clampedStart) to 0
        } else {
            items to clampedStart
        }

        _state.value = current.copy(items = activeItems, currentIndex = activeIndex)
        lastSavedPositionMs = 0L
        _restoredPositionMs.value = 0L
        schedulePersist(persistQueueList = true, positionMs = 0L)
    }

    override fun addNext(track: Track) {
        val current = _state.value
        val newItem = QueueItem(track = track)

        if (current.isEmpty) {
            unshuffledOrder = listOf(newItem)
            _state.value = current.copy(items = listOf(newItem), currentIndex = 0)
        } else {
            val insertIdx = (current.currentIndex + 1).coerceIn(0, current.items.size)
            val updated = current.items.toMutableList().apply { add(insertIdx, newItem) }
            unshuffledOrder = unshuffledOrder + newItem
            _state.value = current.copy(items = updated)
        }
        schedulePersist(persistQueueList = true, positionMs = lastSavedPositionMs)
    }

    override fun enqueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val current = _state.value
        val newItems = tracks.map { QueueItem(track = it) }

        val updated = current.items + newItems
        unshuffledOrder = unshuffledOrder + newItems
        val newIndex = if (current.currentIndex < 0) 0 else current.currentIndex
        _state.value = current.copy(items = updated, currentIndex = newIndex)
        schedulePersist(persistQueueList = true, positionMs = lastSavedPositionMs)
    }

    override fun removeAt(index: Int) {
        val current = _state.value
        if (index !in current.items.indices) return

        val removed = current.items[index]
        val updated = current.items.toMutableList().apply { removeAt(index) }
        unshuffledOrder = unshuffledOrder.filterNot { it.uid == removed.uid }

        val newIndex = when {
            updated.isEmpty() -> -1
            index < current.currentIndex -> current.currentIndex - 1
            index == current.currentIndex -> current.currentIndex.coerceAtMost(updated.lastIndex)
            else -> current.currentIndex
        }

        _state.value = current.copy(items = updated, currentIndex = newIndex)
        schedulePersist(persistQueueList = true, positionMs = lastSavedPositionMs)
    }

    override fun move(fromIndex: Int, toIndex: Int) {
        val current = _state.value
        if (fromIndex !in current.items.indices || toIndex !in current.items.indices || fromIndex == toIndex) {
            return
        }

        val updated = current.items.toMutableList()
        val moved = updated.removeAt(fromIndex)
        updated.add(toIndex, moved)

        val newCurrentIndex = when {
            current.currentIndex == fromIndex -> toIndex
            fromIndex < current.currentIndex && toIndex >= current.currentIndex -> current.currentIndex - 1
            fromIndex > current.currentIndex && toIndex <= current.currentIndex -> current.currentIndex + 1
            else -> current.currentIndex
        }

        if (!current.shuffleEnabled) {
            unshuffledOrder = updated
        }

        _state.value = current.copy(items = updated, currentIndex = newCurrentIndex)
        schedulePersist(persistQueueList = true, positionMs = lastSavedPositionMs)
    }

    override fun updateTrackMetadata(updated: Track) {
        val current = _state.value
        val newItems = current.items.map { item ->
            if (item.track.id == updated.id) item.copy(track = updated) else item
        }
        unshuffledOrder = unshuffledOrder.map { item ->
            if (item.track.id == updated.id) item.copy(track = updated) else item
        }
        _state.value = current.copy(items = newItems)
    }

    override fun clear() {
        unshuffledOrder = emptyList()
        lastSavedPositionMs = 0L
        _restoredPositionMs.value = 0L
        _state.value = _state.value.copy(items = emptyList(), currentIndex = -1)
        pendingSaveJob?.cancel()
        scope.launch { checkpointStore.clear() }
    }

    override fun jumpTo(index: Int): QueueItem? {
        val current = _state.value
        if (index !in current.items.indices) return null
        _state.value = current.copy(currentIndex = index)
        lastSavedPositionMs = 0L
        schedulePersist(persistQueueList = false, positionMs = 0L)
        return current.items[index]
    }

    override fun next(userInitiated: Boolean): QueueItem? {
        val current = _state.value
        if (current.isEmpty) return null

        val safeCurrent = current.currentIndex.coerceIn(0, current.items.lastIndex)
        val targetIndex = when {
            !userInitiated && current.repeatMode == RepeatMode.ONE -> safeCurrent
            safeCurrent + 1 < current.items.size -> safeCurrent + 1
            current.repeatMode == RepeatMode.ALL -> 0
            else -> return null
        }

        _state.value = current.copy(currentIndex = targetIndex)
        lastSavedPositionMs = 0L
        schedulePersist(persistQueueList = false, positionMs = 0L)
        return current.items[targetIndex]
    }

    override fun previous(): QueueItem? {
        val current = _state.value
        if (current.isEmpty) return null

        val safeCurrent = current.currentIndex.coerceIn(0, current.items.lastIndex)
        val targetIndex = when {
            safeCurrent - 1 >= 0 -> safeCurrent - 1
            current.repeatMode == RepeatMode.ALL -> current.items.lastIndex
            else -> 0
        }

        _state.value = current.copy(currentIndex = targetIndex)
        lastSavedPositionMs = 0L
        schedulePersist(persistQueueList = false, positionMs = 0L)
        return current.items[targetIndex]
    }

    override fun setShuffleEnabled(enabled: Boolean) {
        val current = _state.value
        if (current.shuffleEnabled == enabled) return

        val playingItem = current.currentItem
        val (newItems, newIndex) = if (enabled) {
            if (current.items.isEmpty()) {
                emptyList<QueueItem>() to -1
            } else {
                val baseIdx = current.currentIndex.coerceIn(0, current.items.lastIndex)
                shuffleKeepingCurrentFirst(current.items, baseIdx) to 0
            }
        } else {
            val restored = if (unshuffledOrder.isNotEmpty()) unshuffledOrder else current.items
            val idx = playingItem?.let { p -> restored.indexOfFirst { it.uid == p.uid } }
                ?.takeIf { it >= 0 }
                ?: if (restored.isEmpty()) -1 else 0
            restored to idx
        }

        _state.value = current.copy(
            items = newItems,
            currentIndex = newIndex,
            shuffleEnabled = enabled
        )
        schedulePersist(persistQueueList = true, positionMs = lastSavedPositionMs)
    }

    override fun toggleShuffle() {
        setShuffleEnabled(!_state.value.shuffleEnabled)
    }

    override fun setRepeatMode(mode: RepeatMode) {
        if (_state.value.repeatMode == mode) return
        _state.value = _state.value.copy(repeatMode = mode)
        schedulePersist(persistQueueList = false, positionMs = lastSavedPositionMs)
    }

    override fun cycleRepeatMode() {
        val nextMode = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(nextMode)
    }

    override fun savePosition(positionMs: Long) {
        lastSavedPositionMs = positionMs.coerceAtLeast(0L)
        schedulePersist(persistQueueList = false, positionMs = lastSavedPositionMs)
    }

    override fun savePositionNow(positionMs: Long) {
        pendingSaveJob?.cancel()
        val current = _state.value
        val clamped = positionMs.coerceAtLeast(0L)
        lastSavedPositionMs = clamped
        checkpointStore.saveCheckpointSync(
            trackId = current.currentItem?.track?.id ?: -1L,
            queueIndex = current.currentIndex,
            positionMs = clamped,
            shuffleEnabled = current.shuffleEnabled,
            repeatMode = current.repeatMode
        )
    }

    override suspend fun restore(
        resolveTracks: suspend (List<Long>) -> List<Track>
    ): RestoredPlaybackSession? {
        val checkpoint = checkpointStore.readCheckpoint() ?: return null
        val savedRecords = checkpointStore.loadSavedQueueRecords()
        if (savedRecords.isEmpty()) return null

        val trackIds = savedRecords.map { it.trackId }.distinct()
        val resolvedMap = resolveTracks(trackIds).associateBy { it.id }

        val restoredItems = savedRecords.mapNotNull { rec ->
            resolvedMap[rec.trackId]?.let { track ->
                QueueItem(uid = rec.queueItemUid, track = track)
            }
        }
        if (restoredItems.isEmpty()) return null

        // Prefer exact saved (index, trackId) first so duplicate tracks in a queue keep their exact slot,
        // then fall back to matching track ID (survives deleted items), then clamped index.
        val resolvedIndex = if (restoredItems.getOrNull(checkpoint.queueIndex)?.track?.id == checkpoint.trackId) {
            checkpoint.queueIndex
        } else {
            restoredItems.indexOfFirst { it.track.id == checkpoint.trackId }
                .takeIf { it >= 0 }
                ?: checkpoint.queueIndex.coerceIn(0, restoredItems.lastIndex)
        }

        val currentTrackDuration = restoredItems[resolvedIndex].track.durationMs
        val resumePos = if (currentTrackDuration > 0L) {
            checkpoint.positionMs.coerceIn(0L, currentTrackDuration)
        } else {
            checkpoint.positionMs.coerceAtLeast(0L)
        }

        unshuffledOrder = restoredItems
        lastSavedPositionMs = resumePos
        _restoredPositionMs.value = resumePos

        val restoredState = QueueState(
            items = restoredItems,
            currentIndex = resolvedIndex,
            shuffleEnabled = checkpoint.shuffleEnabled,
            repeatMode = checkpoint.repeatMode
        )
        _state.value = restoredState
        return RestoredPlaybackSession(restoredState, resumePos)
    }

    private fun shuffleKeepingCurrentFirst(items: List<QueueItem>, currentIndex: Int): List<QueueItem> {
        if (items.size <= 1) return items
        val current = items[currentIndex]
        val rest = items.filterIndexed { idx, _ -> idx != currentIndex }.shuffled(random)
        return listOf(current) + rest
    }

    private fun schedulePersist(persistQueueList: Boolean, positionMs: Long) {
        pendingSaveJob?.cancel()
        pendingSaveJob = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            val snap = _state.value
            checkpointStore.save(
                items = snap.items,
                currentIndex = snap.currentIndex,
                positionMs = positionMs,
                shuffleEnabled = snap.shuffleEnabled,
                repeatMode = snap.repeatMode,
                persistQueueList = persistQueueList
            )
        }
    }

    companion object {
        private const val SAVE_DEBOUNCE_MS = 400L
    }
}
