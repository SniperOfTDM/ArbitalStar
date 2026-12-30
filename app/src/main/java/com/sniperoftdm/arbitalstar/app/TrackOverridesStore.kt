// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.extractors.AudioTagWriter
import com.sniperoftdm.arbitalstar.extractors.TagWriteResult
import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

enum class CoverOverrideMode {
    DEFAULT,
    CUSTOM_FILE,
    REMOVED
}

@Immutable
data class TrackTagOverride(
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val composer: String? = null,
    val conductor: String? = null,
    val publisher: String? = null
)

@Immutable
data class TrackCoverOverride(
    val mode: CoverOverrideMode = CoverOverrideMode.DEFAULT,
    val filePath: String? = null
)

/**
 * Local persistent store for user-edited tags (Title, Album, Artist, AlbumArtist,
 * Composer, Conductor, Publisher), custom/removed cover art, and custom/embedded LRC lyrics.
 */
class TrackOverridesStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val coversDir = File(appContext.filesDir, "custom_covers").apply { mkdirs() }
    private val lyricsDir = File(appContext.filesDir, "custom_lyrics").apply { mkdirs() }

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun getTagOverride(trackId: Long): TrackTagOverride? {
        val raw = prefs.getString(tagKey(trackId), null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            TrackTagOverride(
                title = obj.optString("title", "").ifBlank { null },
                album = obj.optString("album", "").ifBlank { null },
                artist = obj.optString("artist", "").ifBlank { null },
                albumArtist = obj.optString("albumArtist", "").ifBlank { null },
                composer = obj.optString("composer", "").ifBlank { null },
                conductor = obj.optString("conductor", "").ifBlank { null },
                publisher = obj.optString("publisher", "").ifBlank { null }
            )
        }.getOrNull()
    }

    fun writeTagsToFile(track: Track, override: TrackTagOverride): TagWriteResult {
        return AudioTagWriter.writeTags(appContext, track, override)
    }

    fun saveTagOverride(trackId: Long, override: TrackTagOverride) {
        val obj = JSONObject().apply {
            put("title", override.title.orEmpty())
            put("album", override.album.orEmpty())
            put("artist", override.artist.orEmpty())
            put("albumArtist", override.albumArtist.orEmpty())
            put("composer", override.composer.orEmpty())
            put("conductor", override.conductor.orEmpty())
            put("publisher", override.publisher.orEmpty())
        }
        prefs.edit().putString(tagKey(trackId), obj.toString()).apply()
        bumpRevision()
    }

    fun applyTagOverride(track: Track): Track {
        val ov = getTagOverride(track.id) ?: return track
        return track.copy(
            title = ov.title ?: track.title,
            albumName = ov.album ?: track.albumName,
            artistName = ov.artist ?: track.artistName,
            albumArtistName = ov.albumArtist ?: track.albumArtistName
        )
    }

    fun getCoverOverride(trackId: Long): TrackCoverOverride {
        val modeName = prefs.getString(coverModeKey(trackId), CoverOverrideMode.DEFAULT.name)
        val mode = runCatching { CoverOverrideMode.valueOf(modeName ?: CoverOverrideMode.DEFAULT.name) }
            .getOrDefault(CoverOverrideMode.DEFAULT)
        val path = prefs.getString(coverPathKey(trackId), null)
        if (mode == CoverOverrideMode.CUSTOM_FILE && (path.isNullOrBlank() || !File(path).isFile)) {
            return TrackCoverOverride(CoverOverrideMode.DEFAULT, null)
        }
        return TrackCoverOverride(mode, path)
    }

    fun saveCustomCoverBytes(trackId: Long, bytes: ByteArray): File? {
        if (coversDir.usableSpace < bytes.size.toLong() + MIN_FREE_STORAGE_BYTES) return null
        val outFile = File(coversDir, "cover_${trackId}_${System.currentTimeMillis()}.jpg")
        val tmpFile = File(coversDir, "cover_${trackId}.tmp")
        val ok = runCatching {
            tmpFile.writeBytes(bytes)
            if (!tmpFile.renameTo(outFile)) {
                outFile.writeBytes(bytes)
            }
            true
        }.getOrDefault(false)
        if (tmpFile.exists()) runCatching { tmpFile.delete() }
        if (!ok) {
            runCatching { outFile.delete() }
            return null
        }
        // Remove previous custom cover file only after the new one is safely on disk
        getCoverOverride(trackId).filePath?.let { old ->
            if (old != outFile.absolutePath) runCatching { File(old).delete() }
        }
        prefs.edit()
            .putString(coverModeKey(trackId), CoverOverrideMode.CUSTOM_FILE.name)
            .putString(coverPathKey(trackId), outFile.absolutePath)
            .apply()
        bumpRevision()
        return outFile
    }

    fun setCoverRemoved(trackId: Long) {
        getCoverOverride(trackId).filePath?.let { old ->
            runCatching { File(old).delete() }
        }
        prefs.edit()
            .putString(coverModeKey(trackId), CoverOverrideMode.REMOVED.name)
            .remove(coverPathKey(trackId))
            .apply()
        bumpRevision()
    }

    fun restoreDefaultCover(trackId: Long) {
        getCoverOverride(trackId).filePath?.let { old ->
            runCatching { File(old).delete() }
        }
        prefs.edit()
            .remove(coverModeKey(trackId))
            .remove(coverPathKey(trackId))
            .apply()
        bumpRevision()
    }

    fun isLyricsCleared(trackId: Long): Boolean {
        return prefs.getBoolean(lyricsClearedKey(trackId), false)
    }

    fun getCustomLyricsRaw(trackId: Long): String? {
        if (isLyricsCleared(trackId)) return null
        val file = File(lyricsDir, "lyrics_$trackId.lrc")
        if (!file.isFile) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Saves lyrics in app storage (always reliable on Scoped Storage) and also writes
     * an adjacent `.lrc` sidecar file beside the audio file when storage permissions allow.
     */
    fun saveCustomLyrics(track: Track, rawLyrics: String): Boolean {
        val trimmed = rawLyrics.trim()
        val internalFile = File(lyricsDir, "lyrics_${track.id}.lrc")
        if (trimmed.isEmpty()) {
            clearCustomLyrics(track)
            return false
        }

        if (lyricsDir.usableSpace < MIN_FREE_STORAGE_BYTES) return false
        val tmpInternal = File(lyricsDir, "lyrics_${track.id}.tmp")
        val wroteInternal = runCatching {
            tmpInternal.writeText(trimmed, Charsets.UTF_8)
            if (!tmpInternal.renameTo(internalFile)) {
                internalFile.writeText(trimmed, Charsets.UTF_8)
            }
            true
        }.getOrDefault(false)
        if (tmpInternal.exists()) runCatching { tmpInternal.delete() }
        if (!wroteInternal) return false

        prefs.edit().remove(lyricsClearedKey(track.id)).apply()

        // Best-effort sidecar write alongside local file
        var wroteSidecar = false
        if (track.filePath.isNotBlank()) {
            runCatching {
                val sidecar = File(track.filePath.substringBeforeLast('.') + ".lrc")
                sidecar.writeText(trimmed, Charsets.UTF_8)
                wroteSidecar = true
            }
        }
        bumpRevision()
        return wroteSidecar
    }

    fun clearCustomLyrics(track: Track) {
        runCatching { File(lyricsDir, "lyrics_${track.id}.lrc").delete() }
        // Persist a tombstone so mismatched sidecar/online lyrics do not silently reappear after clearing
        prefs.edit().putBoolean(lyricsClearedKey(track.id), true).apply()
        bumpRevision()
    }

    private fun bumpRevision() {
        _revision.value = _revision.value + 1L
    }

    private fun tagKey(trackId: Long) = "tags_$trackId"
    private fun coverModeKey(trackId: Long) = "cover_mode_$trackId"
    private fun coverPathKey(trackId: Long) = "cover_path_$trackId"
    private fun lyricsClearedKey(trackId: Long) = "lyrics_cleared_$trackId"

    companion object {
        private const val PREFS_NAME = "arbiter_track_overrides"
        private const val MIN_FREE_STORAGE_BYTES = 2L * 1024L * 1024L
    }
}
