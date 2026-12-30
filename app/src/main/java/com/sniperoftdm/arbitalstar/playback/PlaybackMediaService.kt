// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.sniperoftdm.arbitalstar.ArbitalStarApp
import com.sniperoftdm.arbitalstar.MainActivity
import com.sniperoftdm.arbitalstar.R
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground media playback service that posts the native lock screen & notification shade
 * media card linked to MediaSession, keeping audio alive smoothly in the background.
 */
class PlaybackMediaService : Service() {

    private val controller: MediaSessionController
        get() = (application as ArbitalStarApp).container.mediaSessionController

    private data class NotificationSignature(
        val trackId: Long,
        val title: String,
        val artist: String,
        val album: String,
        val isPlaying: Boolean,
        val artIdentity: Int
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, err ->
            Log.e("PlaybackMediaService", "Unhandled service coroutine error", err)
        }
    )
    private var isForeground = false
    private var lastPostedSignature: NotificationSignature? = null
    private var lastNotifyElapsedMs: Long = 0L
    private var pendingRefreshRunnable: Runnable? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        wakeLock = runCatching {
            val pm = getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ArbitalStar:PlaybackWakeLock")?.apply {
                setReferenceCounted(false)
            }
        }.getOrNull()
        activeInstance = this
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 12-14 strictly requires startForeground() within 5s whenever launched via startForegroundService().
        // Promote immediately BEFORE inspecting actions or track state so a race with stop/null track can never crash.
        val startedAsForeground = intent?.getBooleanExtra(
            MediaSessionController.EXTRA_STARTED_FOREGROUND,
            false
        ) == true
        if (startedAsForeground && !isForeground) {
            promoteToForegroundImmediately()
        }

        if (intent == null && controller.currentTrack == null) {
            restoreFromCheckpointOrStop()
            return START_NOT_STICKY
        }

        val action = intent?.action
        when (action) {
            MediaSessionController.ACTION_PLAY_PAUSE,
            MediaSessionController.ACTION_NEXT,
            MediaSessionController.ACTION_PREV -> {
                controller.dispatchAction(action)
                return START_NOT_STICKY
            }
            MediaSessionController.ACTION_STOP -> {
                controller.dispatchAction(action)
                stopForegroundCompat(removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val isPlaying = intent?.getBooleanExtra(
            MediaSessionController.EXTRA_IS_PLAYING,
            controller.currentIsPlaying
        ) ?: controller.currentIsPlaying

        refreshNotificationOnMain(isPlaying)
        return if (isPlaying) START_STICKY else START_NOT_STICKY
    }

    private fun promoteToForegroundImmediately() {
        val track = controller.currentTrack
        val notification = if (track != null) {
            buildMediaNotification(
                title = track.title,
                artist = track.artistName,
                album = track.albumName,
                isPlaying = controller.currentIsPlaying
            )
        } else {
            buildFallbackForegroundNotification()
        }
        startForegroundCompat(notification)
    }

    private fun buildFallbackForegroundNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.icon)
            .setContentTitle("ArbitalStar")
            .setContentText("Preparing audio playback")
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun startForegroundCompat(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForeground = true
            true
        }.getOrDefault(false)
    }

    /**
     * Updates the active media notification directly in-place without calling
     * startForegroundService() again (which Android 12+ blocks from background).
     */
    fun refreshNotification(isPlaying: Boolean) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            refreshNotificationOnMain(isPlaying)
        } else {
            mainHandler.post { refreshNotificationOnMain(isPlaying) }
        }
    }

    private fun refreshNotificationOnMain(isPlaying: Boolean) {
        val track = controller.currentTrack
        if (track == null) {
            cancelPendingRefresh()
            lastPostedSignature = null
            stopForegroundCompat(removeNotification = true)
            stopSelf()
            return
        }

        val art = controller.currentArtBitmap
        val sig = NotificationSignature(
            trackId = track.id,
            title = track.title,
            artist = track.artistName,
            album = track.albumName,
            isPlaying = isPlaying,
            artIdentity = if (art != null && !art.isRecycled) System.identityHashCode(art) else 0
        )

        val needsForegroundStart = isPlaying && !isForeground
        if (!needsForegroundStart && sig == lastPostedSignature && isForeground == isPlaying) {
            return
        }

        val now = SystemClock.elapsedRealtime()
        val sinceLastMs = now - lastNotifyElapsedMs
        if (!needsForegroundStart && sinceLastMs < MIN_NOTIFY_INTERVAL_MS) {
            cancelPendingRefresh()
            val delayMs = (MIN_NOTIFY_INTERVAL_MS - sinceLastMs).coerceAtLeast(16L)
            val runnable = Runnable {
                pendingRefreshRunnable = null
                refreshNotificationOnMain(controller.currentIsPlaying)
            }
            pendingRefreshRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
            return
        }

        cancelPendingRefresh()
        lastPostedSignature = sig
        lastNotifyElapsedMs = now

        val notification = buildMediaNotification(
            title = track.title,
            artist = track.artistName,
            album = track.albumName,
            isPlaying = isPlaying
        )

        if (isPlaying) {
            acquireWakeLockSafe()
            if (isForeground) {
                notifySafe(notification)
            } else if (!startForegroundCompat(notification)) {
                notifySafe(notification)
            }
        } else {
            releaseWakeLockSafe()
            if (isForeground) {
                stopForegroundCompat(removeNotification = false)
            }
            notifySafe(notification)
        }
    }

    private fun cancelPendingRefresh() {
        pendingRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRefreshRunnable = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        runCatching {
            val container = (application as ArbitalStarApp).container
            container.queueManager.savePosition(container.spatialEngine.getPositionMs())
        }
        if (!controller.currentIsPlaying) {
            stopForegroundCompat(removeNotification = true)
            stopSelf()
        }
    }

    private fun restoreFromCheckpointOrStop() {
        serviceScope.launch {
            val container = (application as? ArbitalStarApp)?.container
            if (container == null) {
                stopForegroundCompat(removeNotification = true)
                stopSelf()
                return@launch
            }
            val restored = runCatching {
                container.queueManager.restore { ids ->
                    container.libraryRepository.getTracksByIds(ids)
                }
            }.getOrNull()
            val restoredTrack = restored?.queueState?.currentItem?.track
            if (restoredTrack != null) {
                controller.updatePlaybackState(
                    isPlaying = false,
                    positionMs = restored.resumePositionMs,
                    speed = container.spatialEngine.playbackSpeed.value
                )
                controller.updateMetadata(restoredTrack, restoredTrack.durationMs, null)
                refreshNotificationOnMain(isPlaying = false)
            } else {
                stopForegroundCompat(removeNotification = true)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        cancelPendingRefresh()
        releaseWakeLockSafe()
        lastPostedSignature = null
        if (activeInstance === this) {
            activeInstance = null
        }
        runCatching { controller.deactivateIfIdle() }
        stopForegroundCompat(removeNotification = true)
        super.onDestroy()
    }

    private fun acquireWakeLockSafe() {
        runCatching {
            // Rolling 60-minute timeout (re-extended on track/state updates) prevents Bluetooth Doze dropouts without ever leaking
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLockSafe() {
        runCatching {
            val wl = wakeLock
            if (wl != null && wl.isHeld) {
                wl.release()
            }
        }
    }

    private fun buildMediaNotification(
        title: String,
        artist: String,
        album: String,
        isPlaying: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Previous",
            actionPendingIntent(MediaSessionController.ACTION_PREV, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            ),
            if (isPlaying) "Pause" else "Play",
            actionPendingIntent(MediaSessionController.ACTION_PLAY_PAUSE, 2)
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            actionPendingIntent(MediaSessionController.ACTION_NEXT, 3)
        ).build()

        val style = Notification.MediaStyle()
            .setMediaSession(controller.mediaSession.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.icon)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText(album.takeIf { it.isNotBlank() })
            .setContentIntent(contentPendingIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(style)

        val art = controller.currentArtBitmap
        if (art != null && !art.isRecycled) {
            builder.setLargeIcon(art)
        }

        return builder.build()
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PlaybackMediaService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Now Playing",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock screen & notification playback controls"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun notifySafe(notification: Notification) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat(removeNotification: Boolean) {
        if (!isForeground) return
        runCatching {
            val flag = if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH
            stopForeground(flag)
        }
        isForeground = false
    }

    companion object {
        @Volatile
        var activeInstance: PlaybackMediaService? = null
            private set

        private const val CHANNEL_ID = "arbital_now_playing"
        private const val NOTIFICATION_ID = 4201
        private const val MIN_NOTIFY_INTERVAL_MS = 220L
        private const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L
    }
}
