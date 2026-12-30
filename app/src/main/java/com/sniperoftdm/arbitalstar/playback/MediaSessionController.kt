// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.playback

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.sniperoftdm.arbitalstar.library.model.Track

/**
 * Coordinates Android's platform MediaSession for lock screen transport controls,
 * notification shade media cards, and Bluetooth / wired headset media key events.
 */
class MediaSessionController(context: Context) {

    interface Callbacks {
        fun onPlay()
        fun onPause()
        fun onTogglePlayPause()
        fun onNext()
        fun onPrevious()
        fun onSeekTo(positionMs: Long)
        fun onStop()
    }

    private val appContext = context.applicationContext
    private var callbacks: Callbacks? = null
    @Volatile private var lastMediaButtonCode: Int = -1
    @Volatile private var lastMediaButtonElapsedMs: Long = 0L

    val mediaSession: MediaSession = MediaSession(appContext, "ArbitalPlayerSession").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                callbacks?.onPlay()
            }

            override fun onPause() {
                callbacks?.onPause()
            }

            override fun onSkipToNext() {
                callbacks?.onNext()
            }

            override fun onSkipToPrevious() {
                callbacks?.onPrevious()
            }

            override fun onSeekTo(pos: Long) {
                callbacks?.onSeekTo(pos)
            }

            override fun onStop() {
                callbacks?.onStop()
            }

            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (event != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    val nowMs = SystemClock.elapsedRealtime()
                    if (event.keyCode == lastMediaButtonCode &&
                        (nowMs - lastMediaButtonElapsedMs) < MEDIA_BUTTON_DEBOUNCE_MS
                    ) {
                        return true
                    }
                    lastMediaButtonCode = event.keyCode
                    lastMediaButtonElapsedMs = nowMs
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            callbacks?.onPlay(); return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            callbacks?.onPause(); return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_HEADSETHOOK -> {
                            callbacks?.onTogglePlayPause(); return true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            callbacks?.onNext(); return true
                        }
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            callbacks?.onPrevious(); return true
                        }
                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            callbacks?.onStop(); return true
                        }
                    }
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        })
        isActive = false
    }

    @Volatile var currentTrack: Track? = null
        private set
    @Volatile var currentArtBitmap: Bitmap? = null
        private set
    @Volatile var currentIsPlaying: Boolean = false
        private set
    @Volatile var currentDurationMs: Long = 0L
        private set
    @Volatile private var currentSpeed: Float = 1f

    fun bindCallbacks(callbacks: Callbacks) {
        this.callbacks = callbacks
    }

    fun dispatchAction(action: String) {
        when (action) {
            ACTION_PLAY_PAUSE -> callbacks?.onTogglePlayPause()
            ACTION_NEXT -> callbacks?.onNext()
            ACTION_PREV -> callbacks?.onPrevious()
            ACTION_STOP -> callbacks?.onStop()
        }
    }

    fun updateMetadata(track: Track?, durationMs: Long, artworkBitmap: Bitmap?) {
        val previousTrackId = currentTrack?.id
        val safeArt = downscaleForNotification(artworkBitmap)
        currentTrack = track
        currentArtBitmap = safeArt
        currentDurationMs = durationMs

        if (track == null) {
            pushPlaybackStateOnly(isPlaying = false, positionMs = 0L, speed = 0f)
            mediaSession.setMetadata(null)
            mediaSession.isActive = false
            stopServiceSafe()
            return
        }

        // Always publish PlaybackState BEFORE MediaMetadata so lockscreen & BT controllers never read stale state
        if (previousTrackId == null || previousTrackId != track.id) {
            pushPlaybackStateOnly(isPlaying = currentIsPlaying, positionMs = 0L, speed = currentSpeed)
        }

        val resolvedDuration = if (durationMs > 0L) durationMs else track.durationMs
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.id.toString())
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artistName)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.albumName)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, resolvedDuration)
        if (safeArt != null && !safeArt.isRecycled) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, safeArt)
            builder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, safeArt)
        }
        mediaSession.setMetadata(builder.build())
        if (!mediaSession.isActive) {
            mediaSession.isActive = true
        }
        syncNotificationService(isPlaying = currentIsPlaying)
    }

    fun updatePlaybackState(isPlaying: Boolean, positionMs: Long, speed: Float) {
        currentIsPlaying = isPlaying
        currentSpeed = speed
        pushPlaybackStateOnly(isPlaying = isPlaying, positionMs = positionMs, speed = speed)

        if (currentTrack != null) {
            if (!mediaSession.isActive) mediaSession.isActive = true
            syncNotificationService(isPlaying = isPlaying)
        }
    }

    private fun pushPlaybackStateOnly(isPlaying: Boolean, positionMs: Long, speed: Float) {
        val stateCode = when {
            currentTrack == null -> PlaybackState.STATE_STOPPED
            isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(stateCode, positionMs.coerceAtLeast(0L), if (isPlaying) speed else 0f)
            .build()
        mediaSession.setPlaybackState(playbackState)
    }

    private fun syncNotificationService(isPlaying: Boolean) {
        // If PlaybackMediaService is already alive, update its notification directly in-place so
        // Android 12+ background ForegroundServiceStartNotAllowedException never blocks track updates.
        val activeService = PlaybackMediaService.activeInstance
        if (activeService != null) {
            activeService.refreshNotification(isPlaying)
            return
        }

        val intent = Intent(appContext, PlaybackMediaService::class.java).apply {
            action = ACTION_SYNC
            putExtra(EXTRA_IS_PLAYING, isPlaying)
            putExtra(EXTRA_STARTED_FOREGROUND, isPlaying)
        }
        runCatching {
            if (isPlaying) {
                ContextCompat.startForegroundService(appContext, intent)
            } else {
                appContext.startService(intent)
            }
        }
    }

    private fun downscaleForNotification(bitmap: Bitmap?): Bitmap? {
        if (bitmap == null || bitmap.isRecycled) return null
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= MAX_NOTIFICATION_ART_PX || maxDim <= 0) return bitmap
        val scale = MAX_NOTIFICATION_ART_PX.toFloat() / maxDim.toFloat()
        val dstW = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val dstH = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(bitmap, dstW, dstH, true) }.getOrDefault(bitmap)
    }

    private fun stopServiceSafe() {
        runCatching {
            appContext.stopService(Intent(appContext, PlaybackMediaService::class.java))
        }
    }

    fun deactivateIfIdle() {
        if (!currentIsPlaying) {
            pushPlaybackStateOnly(isPlaying = false, positionMs = 0L, speed = 0f)
            mediaSession.isActive = false
        }
    }

    fun release() {
        stopServiceSafe()
        mediaSession.isActive = false
        mediaSession.release()
    }

    companion object {
        const val ACTION_SYNC = "com.sniperoftdm.arbitalstar.action.SYNC_NOTIFICATION"
        const val ACTION_PLAY_PAUSE = "com.sniperoftdm.arbitalstar.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.sniperoftdm.arbitalstar.action.NEXT"
        const val ACTION_PREV = "com.sniperoftdm.arbitalstar.action.PREV"
        const val ACTION_STOP = "com.sniperoftdm.arbitalstar.action.STOP"
        const val EXTRA_IS_PLAYING = "extra_is_playing"
        const val EXTRA_STARTED_FOREGROUND = "extra_started_foreground"
        private const val MAX_NOTIFICATION_ART_PX = 512
        private const val MEDIA_BUTTON_DEBOUNCE_MS = 300L
    }
}
