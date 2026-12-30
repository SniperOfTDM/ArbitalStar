// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.app.ArtistArtLoader
import com.sniperoftdm.arbitalstar.library.LibraryRepository
import com.sniperoftdm.arbitalstar.library.model.Album
import com.sniperoftdm.arbitalstar.library.model.Artist
import com.sniperoftdm.arbitalstar.library.model.LibrarySearchResult
import com.sniperoftdm.arbitalstar.library.model.Playlist
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.library.model.TrackSort
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class LibrarySortChip(
    val label: String,
    val sort: TrackSort,
    val direction: SortDirection
) {
    AZ("A–Z", TrackSort.TITLE, SortDirection.ASCENDING),
    RECENT("Recent", TrackSort.DATE_ADDED, SortDirection.DESCENDING),
    ARTIST("Artist", TrackSort.ARTIST, SortDirection.ASCENDING)
}

@Immutable
data class MusicFolder(
    val path: String,
    val name: String,
    val displayPath: String,
    val tracks: List<Track>
) {
    val trackCount: Int get() = tracks.size
}

sealed interface LibraryDetailTarget {
    data class AlbumDetail(val albumId: Long) : LibraryDetailTarget
    data class ArtistDetail(val artistId: Long) : LibraryDetailTarget
    data class PlaylistDetail(val playlistId: Long) : LibraryDetailTarget
    data class FolderDetail(val folderPath: String) : LibraryDetailTarget
}

sealed interface ResolvedLibraryDetail {
    val title: String
    val subtitle: String
    val tracks: List<Track>

    data class AlbumView(val album: Album) : ResolvedLibraryDetail {
        override val title: String get() = album.name
        override val subtitle: String
            get() = buildString {
                append(album.artistName)
                if (album.year > 0) append(" · ${album.year}")
                append(" · ${album.trackCount} ${if (album.trackCount == 1) "track" else "tracks"}")
            }
        override val tracks: List<Track> get() = album.tracks
    }

    data class ArtistView(val artist: Artist) : ResolvedLibraryDetail {
        override val title: String get() = artist.name
        override val subtitle: String
            get() = "Artist · ${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"} · ${artist.trackCount} ${if (artist.trackCount == 1) "track" else "tracks"}"
        override val tracks: List<Track> get() = artist.tracks
    }

    data class PlaylistView(val playlist: Playlist) : ResolvedLibraryDetail {
        override val title: String get() = playlist.name
        override val subtitle: String
            get() = "Playlist · ${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}"
        override val tracks: List<Track> get() = playlist.tracks
    }

    data class FolderView(val folder: MusicFolder) : ResolvedLibraryDetail {
        override val title: String get() = folder.name
        override val subtitle: String
            get() = "${folder.displayPath} · ${folder.trackCount} ${if (folder.trackCount == 1) "track" else "tracks"}"
        override val tracks: List<Track> get() = folder.tracks
    }
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsStore: AppSettingsStore,
    val artistArtLoader: ArtistArtLoader
) : ViewModel() {

    private val _sortChip = MutableStateFlow(LibrarySortChip.AZ)
    val sortChip: StateFlow<LibrarySortChip> = _sortChip.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _detailTarget = MutableStateFlow<LibraryDetailTarget?>(null)
    val detailTarget: StateFlow<LibraryDetailTarget?> = _detailTarget.asStateFlow()

    private val minDurationMsFlow = settingsStore.settings
        .map { it.minTrackDurationSec.coerceAtLeast(0) * 1_000L }

    val tracks: StateFlow<List<Track>> = combine(
        _sortChip.flatMapLatest { chip -> libraryRepository.observeTracks(chip.sort, chip.direction) },
        minDurationMsFlow
    ) { list, minMs ->
        if (minMs <= 0L) list else list.filter { it.durationMs >= minMs }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val albums: StateFlow<List<Album>> = combine(
        libraryRepository.observeAlbums(),
        minDurationMsFlow
    ) { list, minMs ->
        if (minMs <= 0L) list else list.mapNotNull { album ->
            val filtered = album.tracks.filter { it.durationMs >= minMs }
            if (filtered.isEmpty()) null else album.copy(tracks = filtered)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val artists: StateFlow<List<Artist>> = combine(
        libraryRepository.observeArtists(),
        minDurationMsFlow
    ) { list, minMs ->
        if (minMs <= 0L) list else list.mapNotNull { artist ->
            val filtered = artist.tracks.filter { it.durationMs >= minMs }
            if (filtered.isEmpty()) null else artist.copy(tracks = filtered)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val playlists: StateFlow<List<Playlist>> = libraryRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val scanState: StateFlow<com.sniperoftdm.arbitalstar.library.LibraryScanState> = libraryRepository.scanState

    val folders: StateFlow<List<MusicFolder>> = tracks.map { list ->
        list.groupBy { track ->
            if (track.filePath.isBlank()) {
                "Device Storage"
            } else {
                File(track.filePath).parent ?: "Device Storage"
            }
        }.map { (dirPath, dirTracks) ->
            val dirName = File(dirPath).name.ifBlank { "Device Storage" }
            val prettyPath = dirPath
                .removePrefix("/storage/emulated/0/")
                .removePrefix("/storage/emulated/0")
                .ifBlank { "Internal Storage" }
            MusicFolder(
                path = dirPath,
                name = dirName,
                displayPath = prettyPath,
                tracks = dirTracks.sortedBy { it.title.lowercase() }
            )
        }.sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val searchResult: StateFlow<LibrarySearchResult> = combine(
        _searchQuery
            .debounce(220L)
            .flatMapLatest { query ->
                val trimmed = query.trim()
                if (trimmed.isEmpty()) {
                    flowOf(LibrarySearchResult("", emptyList(), emptyList(), emptyList(), emptyList()))
                } else {
                    libraryRepository.search(trimmed)
                }
            },
        minDurationMsFlow
    ) { res, minMs ->
        if (minMs <= 0L) {
            res
        } else {
            res.copy(
                tracks = res.tracks.filter { it.durationMs >= minMs },
                albums = res.albums.mapNotNull { a ->
                    val f = a.tracks.filter { it.durationMs >= minMs }
                    if (f.isEmpty()) null else a.copy(tracks = f)
                },
                artists = res.artists.mapNotNull { a ->
                    val f = a.tracks.filter { it.durationMs >= minMs }
                    if (f.isEmpty()) null else a.copy(tracks = f)
                }
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        LibrarySearchResult("", emptyList(), emptyList(), emptyList(), emptyList())
    )

    val resolvedDetail: StateFlow<ResolvedLibraryDetail?> = combine(
        _detailTarget,
        albums,
        artists,
        playlists,
        folders
    ) { target, albumList, artistList, playlistList, folderList ->
        when (target) {
            null -> null
            is LibraryDetailTarget.AlbumDetail ->
                albumList.firstOrNull { it.id == target.albumId }?.let { ResolvedLibraryDetail.AlbumView(it) }
            is LibraryDetailTarget.ArtistDetail ->
                artistList.firstOrNull { artist ->
                    artist.id == target.artistId || artist.tracks.any { it.artistId == target.artistId }
                }?.let { ResolvedLibraryDetail.ArtistView(it) }
            is LibraryDetailTarget.PlaylistDetail ->
                playlistList.firstOrNull { it.id == target.playlistId }?.let { ResolvedLibraryDetail.PlaylistView(it) }
            is LibraryDetailTarget.FolderDetail ->
                folderList.firstOrNull { it.path == target.folderPath }?.let { ResolvedLibraryDetail.FolderView(it) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    fun setSortChip(chip: LibrarySortChip) {
        _sortChip.value = chip
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearch() {
        _searchQuery.value = ""
    }

    fun openAlbum(albumId: Long) {
        _detailTarget.value = LibraryDetailTarget.AlbumDetail(albumId)
    }

    fun openArtist(artistId: Long) {
        _detailTarget.value = LibraryDetailTarget.ArtistDetail(artistId)
    }

    fun openPlaylist(playlistId: Long) {
        _detailTarget.value = LibraryDetailTarget.PlaylistDetail(playlistId)
    }

    fun openFolder(folderPath: String) {
        _detailTarget.value = LibraryDetailTarget.FolderDetail(folderPath)
    }

    fun closeDetail() {
        _detailTarget.value = null
    }

    fun createPlaylist(name: String, initialTrackIds: List<Long> = emptyList()) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            libraryRepository.createPlaylist(trimmed, initialTrackIds)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            libraryRepository.addTracksToPlaylist(playlistId, listOf(trackId))
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            libraryRepository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            libraryRepository.deletePlaylist(playlistId)
            if ((_detailTarget.value as? LibraryDetailTarget.PlaylistDetail)?.playlistId == playlistId) {
                _detailTarget.value = null
            }
        }
    }

    fun rescan() {
        viewModelScope.launch {
            libraryRepository.rescan()
        }
    }
}
