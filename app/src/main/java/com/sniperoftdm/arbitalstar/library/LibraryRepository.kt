// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library

import com.sniperoftdm.arbitalstar.library.model.Album
import com.sniperoftdm.arbitalstar.library.model.AlbumSort
import com.sniperoftdm.arbitalstar.library.model.Artist
import com.sniperoftdm.arbitalstar.library.model.ArtistSort
import com.sniperoftdm.arbitalstar.library.model.LibraryFilter
import com.sniperoftdm.arbitalstar.library.model.LibrarySearchResult
import com.sniperoftdm.arbitalstar.library.model.Playlist
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.library.model.TrackSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class LibraryScanState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0
)

/**
 * Flow-based public API for accessing and managing the local music library.
 */
interface LibraryRepository {
    val scanState: StateFlow<LibraryScanState>
    fun observeTracks(
        sort: TrackSort = TrackSort.TITLE,
        direction: SortDirection = SortDirection.ASCENDING
    ): Flow<List<Track>>

    fun observeAlbums(
        sort: AlbumSort = AlbumSort.NAME,
        direction: SortDirection = SortDirection.ASCENDING
    ): Flow<List<Album>>

    fun observeArtists(
        byAlbumArtist: Boolean = false,
        sort: ArtistSort = ArtistSort.NAME,
        direction: SortDirection = SortDirection.ASCENDING
    ): Flow<List<Artist>>

    fun observePlaylists(): Flow<List<Playlist>>

    fun observePlaylist(playlistId: Long): Flow<Playlist?>

    fun observeFavoriteTrackIds(): Flow<Set<Long>>
    suspend fun toggleFavorite(trackId: Long): Boolean

    fun search(query: String): Flow<LibrarySearchResult>

    fun updateFilter(filter: LibraryFilter)
    suspend fun rescan()

    suspend fun getTrackById(trackId: Long): Track?
    suspend fun getTracksByIds(trackIds: List<Long>): List<Track>

    suspend fun createPlaylist(name: String, initialTrackIds: List<Long> = emptyList(), description: String? = null): Long
    suspend fun renamePlaylist(playlistId: Long, newName: String)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>)
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)
    suspend fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<Long>)
    suspend fun importM3uPlaylist(name: String, m3uContent: String): Long
    suspend fun exportPlaylistToM3u(playlistId: Long): String?
}
