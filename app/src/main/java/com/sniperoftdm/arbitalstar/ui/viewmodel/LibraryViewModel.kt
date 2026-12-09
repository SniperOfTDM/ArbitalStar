package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibrarySortChip(
    val label: String,
    val sort: TrackSort,
    val direction: SortDirection
) {
    AZ("A–Z", TrackSort.TITLE, SortDirection.ASCENDING),
    RECENT("Recent", TrackSort.DATE_ADDED, SortDirection.DESCENDING),
    ARTIST("Artist", TrackSort.ARTIST, SortDirection.ASCENDING)
}

sealed interface LibraryDetailTarget {
    data class AlbumDetail(val albumId: Long) : LibraryDetailTarget
    data class ArtistDetail(val artistId: Long) : LibraryDetailTarget
    data class PlaylistDetail(val playlistId: Long) : LibraryDetailTarget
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
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    private val _sortChip = MutableStateFlow(LibrarySortChip.AZ)
    val sortChip: StateFlow<LibrarySortChip> = _sortChip.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _detailTarget = MutableStateFlow<LibraryDetailTarget?>(null)
    val detailTarget: StateFlow<LibraryDetailTarget?> = _detailTarget.asStateFlow()

    val tracks: StateFlow<List<Track>> = _sortChip
        .flatMapLatest { chip -> libraryRepository.observeTracks(chip.sort, chip.direction) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val albums: StateFlow<List<Album>> = libraryRepository.observeAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val artists: StateFlow<List<Artist>> = libraryRepository.observeArtists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val playlists: StateFlow<List<Playlist>> = libraryRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val searchResult: StateFlow<LibrarySearchResult> = _searchQuery
        .debounce(220L)
        .flatMapLatest { query ->
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                flowOf(LibrarySearchResult("", emptyList(), emptyList(), emptyList(), emptyList()))
            } else {
                libraryRepository.search(trimmed)
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            LibrarySearchResult("", emptyList(), emptyList(), emptyList(), emptyList())
        )

    val resolvedDetail: StateFlow<ResolvedLibraryDetail?> = combine(
        _detailTarget,
        albums,
        artists,
        playlists
    ) { target, albumList, artistList, playlistList ->
        when (target) {
            null -> null
            is LibraryDetailTarget.AlbumDetail ->
                albumList.firstOrNull { it.id == target.albumId }?.let { ResolvedLibraryDetail.AlbumView(it) }
            is LibraryDetailTarget.ArtistDetail ->
                artistList.firstOrNull { it.id == target.artistId }?.let { ResolvedLibraryDetail.ArtistView(it) }
            is LibraryDetailTarget.PlaylistDetail ->
                playlistList.firstOrNull { it.id == target.playlistId }?.let { ResolvedLibraryDetail.PlaylistView(it) }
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
