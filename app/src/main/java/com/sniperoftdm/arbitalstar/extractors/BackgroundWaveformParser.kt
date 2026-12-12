package com.sniperoftdm.arbitalstar.extractors

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.sniperoftdm.arbitalstar.R
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.library.model.TrackSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class BackgroundWaveformParseState(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val parsed: Int = 0,
    val skipped: Int = 0,
    val currentTitle: String = "",
    val finishedSummary: String? = null,
    val persistedStats: PersistedWaveformStats = PersistedWaveformStats()
)

/**
 * Application-scoped parallel background waveform parser.
 * - Survives leaving Settings or backgrounding the Activity (runs on AppContainer.appScope).
 * - Decodes up to 3 tracks concurrently on Dispatchers.IO for ~3-6x faster library pre-parsing.
 * - Posts a low-importance Android progress notification while active and clears it automatically.
 */
class BackgroundWaveformParser(
    private val context: Context,
    private val appScope: CoroutineScope,
    private val libraryRepository: LibraryRepository,
    private val waveformExtractor: WaveformExtractor
) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private val _state = MutableStateFlow(
        BackgroundWaveformParseState(persistedStats = waveformExtractor.persistedStats())
    )
    val state: StateFlow<BackgroundWaveformParseState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun refreshStats() {
        appScope.launch(Dispatchers.IO) {
            val stats = waveformExtractor.persistedStats()
            _state.value = _state.value.copy(persistedStats = stats)
        }
    }

    fun clearSaved(onCleared: () -> Unit = {}) {
        cancel()
        appScope.launch(Dispatchers.IO) {
            val removed = waveformExtractor.clearPersisted()
            val stats = waveformExtractor.persistedStats()
            _state.value = BackgroundWaveformParseState(
                finishedSummary = if (removed > 0) "Cleared $removed saved track bars" else "No saved bars to clear",
                persistedStats = stats
            )
            onCleared()
        }
    }

    fun start(onTrackParsed: (Track) -> Unit = {}) {
        if (_state.value.isRunning) return
        activeJob?.cancel()
        activeJob = appScope.launch(Dispatchers.IO) {
            val allTracks = libraryRepository
                .observeTracks(TrackSort.TITLE, SortDirection.ASCENDING)
                .first()

            if (allTracks.isEmpty()) {
                _state.value = BackgroundWaveformParseState(
                    finishedSummary = "No local songs found in library",
                    persistedStats = waveformExtractor.persistedStats()
                )
                return@launch
            }

            ensureChannel()

            val total = allTracks.size
            val nextIdx = AtomicInteger(0)
            val processed = AtomicInteger(0)
            val parsed = AtomicInteger(0)
            val skipped = AtomicInteger(0)
            val lowStorageHit = AtomicBoolean(false)
            val workerCount = MAX_CONCURRENT_DECODERS.coerceAtMost(total)
            val thermalYieldMs = if (total > 120) 15L else 0L

            _state.value = BackgroundWaveformParseState(
                isRunning = true,
                processed = 0,
                total = total,
                parsed = 0,
                skipped = 0,
                currentTitle = allTracks.first().title,
                persistedStats = waveformExtractor.persistedStats()
            )
            postProgressNotification(0, total, allTracks.first().title)

            try {
                coroutineScope {
                    repeat(workerCount) {
                        launch(Dispatchers.IO) {
                            while (isActive && !lowStorageHit.get()) {
                                val idx = nextIdx.getAndIncrement()
                                if (idx >= total) break
                                val track = allTracks[idx]

                                if (context.filesDir.usableSpace < MIN_FREE_STORAGE_BYTES) {
                                    lowStorageHit.set(true)
                                    break
                                }

                                val alreadySaved = waveformExtractor.hasPersisted(track)
                                if (alreadySaved) {
                                    skipped.incrementAndGet()
                                } else {
                                    val ok = waveformExtractor.extractAndPersist(track)
                                    if (ok) {
                                        parsed.incrementAndGet()
                                        onTrackParsed(track)
                                    }
                                    if (thermalYieldMs > 0L) {
                                        delay(thermalYieldMs)
                                    }
                                }
                                val done = processed.incrementAndGet()
                                val pNow = parsed.get()
                                val sNow = skipped.get()
                                _state.value = _state.value.copy(
                                    processed = done,
                                    parsed = pNow,
                                    skipped = sNow,
                                    currentTitle = track.title
                                )
                                // Throttle notification updates to avoid flooding SystemUI
                                if (done == total || done % 5 == 0) {
                                    postProgressNotification(done, total, track.title)
                                }
                            }
                        }
                    }
                }

                val finalStats = waveformExtractor.persistedStats()
                val pFinal = parsed.get()
                val sFinal = skipped.get()
                val summary = if (lowStorageHit.get()) {
                    "Stopped · Low device storage ($pFinal saved safely)"
                } else {
                    "Done · $pFinal parsed, $sFinal already saved ($total total)"
                }
                _state.value = BackgroundWaveformParseState(
                    isRunning = false,
                    processed = processed.get(),
                    total = total,
                    parsed = pFinal,
                    skipped = sFinal,
                    finishedSummary = summary,
                    persistedStats = finalStats
                )
            } finally {
                cancelProgressNotification()
            }
        }
    }

    fun cancel() {
        val wasRunning = _state.value.isRunning
        activeJob?.cancel()
        activeJob = null
        cancelProgressNotification()
        if (wasRunning) {
            val cur = _state.value
            appScope.launch(Dispatchers.IO) {
                _state.value = cur.copy(
                    isRunning = false,
                    finishedSummary = "Stopped · ${cur.parsed} saved so far (${cur.processed}/${cur.total})",
                    persistedStats = waveformExtractor.persistedStats()
                )
            }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = notificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Track Bar Analysis",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress while pre-analyzing persistent acoustic track bars"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun postProgressNotification(done: Int, total: Int, title: String) {
        val nm = notificationManager ?: return
        runCatching {
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.icon)
                .setContentTitle("Parsing track bars ($done/$total)")
                .setContentText(title)
                .setProgress(total, done, false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .build()
            nm.notify(NOTIF_ID, notif)
        }
    }

    private fun cancelProgressNotification() {
        runCatching { notificationManager?.cancel(NOTIF_ID) }
    }

    companion object {
        private const val MAX_CONCURRENT_DECODERS = 3
        private const val MIN_FREE_STORAGE_BYTES = 8L * 1024L * 1024L // 8 MB safety margin
        private const val CHANNEL_ID = "arbitalstar_waveform_parse"
        private const val NOTIF_ID = 4409
    }
}
