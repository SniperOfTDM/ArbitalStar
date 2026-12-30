// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library.model

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

data class Track(
    val id: Long,
    val contentUri: String,
    val filePath: String,
    val title: String,
    val artistId: Long,
    val artistName: String,
    val albumArtistName: String?,
    val albumId: Long,
    val albumName: String,
    val trackNumber: Int,
    val discNumber: Int,
    val year: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val genre: String?,
    val artworkUri: String?
) {
    val effectiveAlbumArtist: String
        get() = albumArtistName?.takeIf { it.isNotBlank() } ?: artistName

    companion object {
        fun albumArtUriFor(albumId: Long): String {
            return ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                albumId
            ).toString()
        }

        fun mediaContentUriFor(trackId: Long): String {
            return ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                trackId
            ).toString()
        }
    }
}

data class Album(
    val id: Long,
    val name: String,
    val artistId: Long,
    val artistName: String,
    val albumArtistName: String?,
    val year: Int,
    val artworkUri: String?,
    val tracks: List<Track>
) {
    val trackCount: Int get() = tracks.size
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs }
    val dateAddedSec: Long get() = tracks.minOfOrNull { it.dateAddedSec } ?: 0L
}

data class Artist(
    val id: Long,
    val name: String,
    val isAlbumArtist: Boolean,
    val albums: List<Album>,
    val tracks: List<Track>
) {
    val albumCount: Int get() = albums.size
    val trackCount: Int get() = tracks.size
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs }
}

data class Playlist(
    val id: Long,
    val name: String,
    val description: String? = null,
    val customArtworkUri: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val tracks: List<Track> = emptyList()
) {
    val trackCount: Int get() = tracks.size
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs }
}

enum class SortDirection { ASCENDING, DESCENDING }

enum class TrackSort { TITLE, ARTIST, ALBUM, DURATION, YEAR, DATE_ADDED, TRACK_NUMBER }

enum class AlbumSort { NAME, ARTIST, YEAR, TRACK_COUNT, DATE_ADDED }

enum class ArtistSort { NAME, ALBUM_COUNT, TRACK_COUNT }

data class LibraryFilter(
    val minDurationMs: Long = 10_000L,
    val includedPathPrefixes: Set<String> = emptySet(),
    val excludedPathPrefixes: Set<String> = emptySet(),
    val ignoreLeadingArticles: Boolean = true
)

data class LibrarySearchResult(
    val query: String,
    val tracks: List<Track>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val playlists: List<Playlist>
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}
