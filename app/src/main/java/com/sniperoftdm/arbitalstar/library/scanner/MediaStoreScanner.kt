// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library.scanner

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import com.sniperoftdm.arbitalstar.library.model.LibraryFilter
import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Scans device audio tracks from Android MediaStore and exposes change notifications as a Flow.
 */
class MediaStoreScanner(
    private val contentResolver: ContentResolver
) {
    fun observeChanges(debounceMs: Long = 500L): Flow<Unit> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val emitRunnable = Runnable { trySend(Unit) }

        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(emitRunnable)
                handler.postDelayed(emitRunnable, debounceMs)
            }
        }

        val audioUri = audioCollectionUri()
        val registered = runCatching {
            contentResolver.registerContentObserver(audioUri, true, observer)
            true
        }.getOrDefault(false)
        trySend(Unit)

        awaitClose {
            handler.removeCallbacks(emitRunnable)
            if (registered) {
                runCatching { contentResolver.unregisterContentObserver(observer) }
            }
        }
    }

    suspend fun scanTracks(
        filter: LibraryFilter = LibraryFilter(),
        onProgress: ((scannedCount: Int) -> Unit)? = null
    ): List<Track> = withContext(Dispatchers.IO) {
        // Keep library scanning at background priority so huge scans never stutter active audio playback
        val prevPriority = runCatching { Process.getThreadPriority(Process.myTid()) }.getOrNull()
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        try {
        val projection = buildProjection()
        val selection = buildString {
            append("${MediaStore.Audio.Media.IS_MUSIC} != 0")
            if (filter.minDurationMs > 0L) {
                append(" AND ${MediaStore.Audio.Media.DURATION} >= ${filter.minDurationMs}")
            }
        }

        val results = mutableListOf<Track>()
        val cursor = try {
            contentResolver.query(
                audioCollectionUri(),
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }

        cursor?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val dataIdx = c.getColumnIndex(MediaStore.Audio.Media.DATA)
            val titleIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST_ID)
            val artistIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumArtistIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            } else {
                -1
            }
            val albumIdIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val albumIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val trackIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val durationIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateAddedIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dateModifiedIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val genreIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                c.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else {
                -1
            }

            var scanned = 0
            while (c.moveToNext()) {
                scanned++
                if (scanned % 120 == 0) {
                    onProgress?.invoke(results.size)
                    yield()
                }
                val id = c.getLong(idIdx)
                val filePath = if (dataIdx >= 0) c.getString(dataIdx).orEmpty() else ""

                if (!passesPathFilter(filePath, filter)) continue

                val rawTrack = c.getInt(trackIdx)
                val discNumber = if (rawTrack >= 1000) rawTrack / 1000 else 1
                val trackNumber = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack

                val albumId = c.getLong(albumIdIdx)
                val title = c.getString(titleIdx).orEmpty().ifBlank {
                    filePath.substringAfterLast('/').substringBeforeLast('.')
                }
                val artist = c.getString(artistIdx).orEmpty().ifBlank { "Unknown Artist" }
                val album = c.getString(albumIdx).orEmpty().ifBlank { "Unknown Album" }
                val albumArtist = if (albumArtistIdx >= 0) c.getString(albumArtistIdx)?.takeIf { it.isNotBlank() } else null
                val genre = if (genreIdx >= 0) c.getString(genreIdx)?.takeIf { it.isNotBlank() } else null

                results.add(
                    Track(
                        id = id,
                        contentUri = Track.mediaContentUriFor(id),
                        filePath = filePath,
                        title = title,
                        artistId = c.getLong(artistIdIdx),
                        artistName = artist,
                        albumArtistName = albumArtist,
                        albumId = albumId,
                        albumName = album,
                        trackNumber = trackNumber.coerceAtLeast(0),
                        discNumber = discNumber.coerceAtLeast(1),
                        year = c.getInt(yearIdx).coerceAtLeast(0),
                        durationMs = c.getLong(durationIdx).coerceAtLeast(0L),
                        sizeBytes = c.getLong(sizeIdx).coerceAtLeast(0L),
                        dateAddedSec = c.getLong(dateAddedIdx),
                        dateModifiedSec = c.getLong(dateModifiedIdx),
                        genre = genre,
                        artworkUri = if (albumId > 0L) Track.albumArtUriFor(albumId) else null
                    )
                )
            }
        }
        onProgress?.invoke(results.size)
        results
        } finally {
            if (prevPriority != null) {
                runCatching { Process.setThreadPriority(prevPriority) }
            }
        }
    }

    private fun passesPathFilter(path: String, filter: LibraryFilter): Boolean {
        if (path.isEmpty()) return filter.includedPathPrefixes.isEmpty()
        if (filter.includedPathPrefixes.isNotEmpty() &&
            filter.includedPathPrefixes.none { path.startsWith(it, ignoreCase = true) }
        ) {
            return false
        }
        if (filter.excludedPathPrefixes.any { path.startsWith(it, ignoreCase = true) }) {
            return false
        }
        return true
    }

    private fun audioCollectionUri() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    private fun buildProjection(): Array<String> {
        val base = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            base.add(MediaStore.Audio.Media.ALBUM_ARTIST)
            base.add(MediaStore.Audio.Media.GENRE)
        }
        return base.toTypedArray()
    }
}
