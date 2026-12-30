// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library

import com.sniperoftdm.arbitalstar.app.TrackOverridesStore
import com.sniperoftdm.arbitalstar.extractors.CollectionExtractors
import com.sniperoftdm.arbitalstar.extractors.PlaylistCodec
import com.sniperoftdm.arbitalstar.library.db.PlaylistDao
import com.sniperoftdm.arbitalstar.library.db.PlaylistRecord
import com.sniperoftdm.arbitalstar.library.db.PlaylistTrackRecord
import com.sniperoftdm.arbitalstar.library.db.PlaylistWithTrackRecords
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
import com.sniperoftdm.arbitalstar.library.scanner.MediaStoreScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

class DefaultLibraryRepository(
    private val scanner: MediaStoreScanner,
    private val playlistDao: PlaylistDao,
    scope: CoroutineScope,
    initialFilter: LibraryFilter = LibraryFilter(),
    private val overridesStore: TrackOverridesStore? = null
) : LibraryRepository {

    private val filterFlow = MutableStateFlow(initialFilter)
    private val manualRescanTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _scanState = MutableStateFlow(LibraryScanState())
    override val scanState: StateFlow<LibraryScanState> = _scanState.asStateFlow()

    private val scannedTracks: StateFlow<List<Track>> = combine(
        scanner.observeChanges(),
        filterFlow,
        manualRescanTrigger.onStart { emit(Unit) }
    ) { _, filter, _ ->
        _scanState.value = LibraryScanState(isScanning = true, scannedCount = 0)
        try {
            scanner.scanTracks(filter) { count ->
                _scanState.value = LibraryScanState(isScanning = true, scannedCount = count)
            }
        } finally {
            _scanState.value = _scanState.value.copy(isScanning = false)
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val rawTracks: StateFlow<List<Track>> = if (overridesStore != null) {
        combine(scannedTracks, overridesStore.revision) { list, _ ->
            list.map { overridesStore.applyTagOverride(it) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    } else {
        scannedTracks
    }

    override fun observeTracks(sort: TrackSort, direction: SortDirection): Flow<List<Track>> {
        return combine(rawTracks, filterFlow) { tracks, filter ->
            CollectionExtractors.sortTracks(tracks, sort, direction, filter.ignoreLeadingArticles)
        }
    }

    override fun observeAlbums(sort: AlbumSort, direction: SortDirection): Flow<List<Album>> {
        return combine(rawTracks, filterFlow) { tracks, filter ->
            CollectionExtractors.extractAlbums(tracks, sort, direction, filter.ignoreLeadingArticles)
        }
    }

    override fun observeArtists(
        byAlbumArtist: Boolean,
        sort: ArtistSort,
        direction: SortDirection
    ): Flow<List<Artist>> {
        return combine(rawTracks, filterFlow) { tracks, filter ->
            CollectionExtractors.extractArtists(tracks, byAlbumArtist, sort, direction, filter.ignoreLeadingArticles)
        }
    }

    override fun observePlaylists(): Flow<List<Playlist>> {
        return combine(playlistDao.observePlaylistsWithTracks(), rawTracks) { records, tracks ->
            val trackMap = tracks.associateBy { it.id }
            records.map { it.toDomain(trackMap) }
        }
    }

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> {
        return combine(playlistDao.observePlaylistWithTracks(playlistId), rawTracks) { record, tracks ->
            val trackMap = tracks.associateBy { it.id }
            record?.toDomain(trackMap)
        }
    }

    override fun observeFavoriteTrackIds(): Flow<Set<Long>> {
        return playlistDao.observePlaylistsWithTracks().map { lists ->
            val fav = lists.firstOrNull { it.playlist.name.equals(FAVORITES_PLAYLIST_NAME, ignoreCase = true) }
            fav?.trackRecords?.map { it.trackId }?.toSet() ?: emptySet()
        }
    }

    override suspend fun toggleFavorite(trackId: Long): Boolean {
        val all = playlistDao.observePlaylistsWithTracks().first()
        val existing = all.firstOrNull { it.playlist.name.equals(FAVORITES_PLAYLIST_NAME, ignoreCase = true) }
        if (existing == null) {
            createPlaylist(
                name = FAVORITES_PLAYLIST_NAME,
                initialTrackIds = listOf(trackId),
                description = "Your hearted favorite tracks"
            )
            return true
        }
        val alreadyFav = existing.trackRecords.any { it.trackId == trackId }
        if (alreadyFav) {
            removeTrackFromPlaylist(existing.playlist.id, trackId)
            return false
        } else {
            addTracksToPlaylist(existing.playlist.id, listOf(trackId))
            return true
        }
    }

    override fun search(query: String): Flow<LibrarySearchResult> {
        val trimmed = query.trim()
        return combine(rawTracks, observePlaylists()) { tracks, playlists ->
            if (trimmed.isEmpty()) {
                LibrarySearchResult(trimmed, emptyList(), emptyList(), emptyList(), emptyList())
            } else {
                val matchingTracks = CollectionExtractors.filterTracks(tracks, trimmed)
                val allAlbums = CollectionExtractors.extractAlbums(tracks)
                val matchingAlbums = allAlbums.filter { album ->
                    album.name.contains(trimmed, ignoreCase = true) ||
                        album.artistName.contains(trimmed, ignoreCase = true)
                }
                val allArtists = CollectionExtractors.extractArtists(tracks)
                val matchingArtists = allArtists.filter { artist ->
                    artist.name.contains(trimmed, ignoreCase = true)
                }
                val matchingPlaylists = playlists.filter { playlist ->
                    playlist.name.contains(trimmed, ignoreCase = true)
                }
                LibrarySearchResult(
                    query = trimmed,
                    tracks = matchingTracks,
                    albums = matchingAlbums,
                    artists = matchingArtists,
                    playlists = matchingPlaylists
                )
            }
        }
    }

    override fun updateFilter(filter: LibraryFilter) {
        filterFlow.value = filter
    }

    override suspend fun rescan() {
        manualRescanTrigger.emit(Unit)
    }

    override suspend fun getTrackById(trackId: Long): Track? {
        return currentTracksOrScan().firstOrNull { it.id == trackId }
    }

    override suspend fun getTracksByIds(trackIds: List<Long>): List<Track> {
        if (trackIds.isEmpty()) return emptyList()
        val map = currentTracksOrScan().associateBy { it.id }
        return trackIds.mapNotNull { map[it] }
    }

    override suspend fun createPlaylist(
        name: String,
        initialTrackIds: List<Long>,
        description: String?
    ): Long {
        val id = playlistDao.insertPlaylist(
            PlaylistRecord(
                name = name.trim(),
                description = description
            )
        )
        if (initialTrackIds.isNotEmpty()) {
            addTracksToPlaylist(id, initialTrackIds)
        }
        return id
    }

    override suspend fun renamePlaylist(playlistId: Long, newName: String) {
        playlistDao.renamePlaylist(playlistId, newName.trim())
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylist(playlistId)
    }

    override suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val startPos = playlistDao.maxTrackPosition(playlistId) + 1
        val records = trackIds.mapIndexed { offset, trackId ->
            PlaylistTrackRecord(
                playlistId = playlistId,
                trackId = trackId,
                position = startPos + offset
            )
        }
        playlistDao.insertPlaylistTracks(records)
        playlistDao.touchPlaylist(playlistId)
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
        playlistDao.touchPlaylist(playlistId)
    }

    override suspend fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<Long>) {
        playlistDao.replacePlaylistTracks(playlistId, orderedTrackIds)
    }

    override suspend fun importM3uPlaylist(name: String, m3uContent: String): Long {
        val entries = PlaylistCodec.parseM3u(m3uContent)
        val matched = PlaylistCodec.matchEntriesToTracks(entries, currentTracksOrScan())
        return createPlaylist(name, matched.map { it.id })
    }

    override suspend fun exportPlaylistToM3u(playlistId: Long): String? {
        val record = playlistDao.getPlaylistWithTracks(playlistId) ?: return null
        val trackMap = currentTracksOrScan().associateBy { it.id }
        val playlist = record.toDomain(trackMap)
        return PlaylistCodec.formatM3u(playlist.tracks)
    }

    private suspend fun currentTracksOrScan(): List<Track> {
        val cached = rawTracks.value
        return cached.ifEmpty { scanner.scanTracks(filterFlow.value) }
    }

    private fun PlaylistWithTrackRecords.toDomain(trackMap: Map<Long, Track>): Playlist {
        val resolvedTracks = trackRecords
            .sortedBy { it.position }
            .mapNotNull { trackMap[it.trackId] }
        return Playlist(
            id = playlist.id,
            name = playlist.name,
            description = playlist.description,
            customArtworkUri = playlist.customArtworkUri,
            createdAtMs = playlist.createdAtMs,
            updatedAtMs = playlist.updatedAtMs,
            tracks = resolvedTracks
        )
    }

    companion object {
        const val FAVORITES_PLAYLIST_NAME = "Favorites"
    }
}
