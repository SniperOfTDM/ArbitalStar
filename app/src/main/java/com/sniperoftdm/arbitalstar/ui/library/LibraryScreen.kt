// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.GlassToastPill
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.library.components.AlbumsTabPane
import com.sniperoftdm.arbitalstar.ui.library.components.ArtistsTabPane
import com.sniperoftdm.arbitalstar.ui.library.components.FoldersTabPane
import com.sniperoftdm.arbitalstar.ui.library.components.LibraryScanBanner
import com.sniperoftdm.arbitalstar.ui.library.components.LibrarySegmentedTabs
import com.sniperoftdm.arbitalstar.ui.library.components.LibraryTopHeader
import com.sniperoftdm.arbitalstar.ui.library.components.PlaylistsTabPane
import com.sniperoftdm.arbitalstar.ui.library.components.SongsTabPane
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibraryViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LIBRARY_TABS = listOf("Songs", "Albums", "Artists", "Playlists", "Folders")

/**
 * Browse-only Library screen ported from library.html (no mini-player, queue sheet, or fake data).
 * Supports Songs/Albums/Artists/Playlists with sliding clay tab indicator, expanding glass search
 * pill, 3 real TrackSort chips, Album/Artist/Playlist detail overlay, song context menu, and
 * New Playlist creation.
 */
@Composable
fun LibraryScreen(
    libraryViewModel: LibraryViewModel,
    playbackViewModel: PlaybackViewModel,
    initialArtistId: Long? = null,
    initialAlbumId: Long? = null,
    onConsumeDeepLink: () -> Unit = {},
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    LaunchedEffect(initialArtistId, initialAlbumId) {
        when {
            initialArtistId != null && initialArtistId > 0L -> {
                libraryViewModel.openArtist(initialArtistId)
                onConsumeDeepLink()
            }
            initialAlbumId != null && initialAlbumId > 0L -> {
                libraryViewModel.openAlbum(initialAlbumId)
                onConsumeDeepLink()
            }
        }
    }
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val albums by libraryViewModel.albums.collectAsStateWithLifecycle()
    val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
    val playlists by libraryViewModel.playlists.collectAsStateWithLifecycle()
    val folders by libraryViewModel.folders.collectAsStateWithLifecycle()
    val sortChip by libraryViewModel.sortChip.collectAsStateWithLifecycle()
    val searchQuery by libraryViewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResult by libraryViewModel.searchResult.collectAsStateWithLifecycle()
    val resolvedDetail by libraryViewModel.resolvedDetail.collectAsStateWithLifecycle()
    val scanState by libraryViewModel.scanState.collectAsStateWithLifecycle()

    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { LIBRARY_TABS.size })
    val accent = LocalArtworkPalette.current.accent

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var contextMenuTrack by remember { mutableStateOf<Track?>(null) }
    var showNewPlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var pendingPlaylistTrackId by rememberSaveable { mutableStateOf<Long?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    fun showToast(msg: String) {
        toastMessage = msg
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_000L)
            toastMessage = null
        }
    }

    // Collapse search on Back before navigating back to Wheel
    BackHandler(enabled = searchExpanded && resolvedDetail == null) {
        searchExpanded = false
        libraryViewModel.clearSearch()
    }

    val isSearching = searchQuery.isNotBlank()
    val visibleTracks = if (isSearching) searchResult.tracks else tracks
    val visibleAlbums = if (isSearching) searchResult.albums else albums
    val visibleArtists = if (isSearching) searchResult.artists else artists
    val visiblePlaylists = if (isSearching) searchResult.playlists else playlists
    val visibleFolders = if (isSearching) {
        val q = searchQuery.trim().lowercase()
        folders.filter { it.name.lowercase().contains(q) || it.displayPath.lowercase().contains(q) }
    } else {
        folders
    }

    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !LocalReducedGlassEffects.current
    val libraryBackdrop = rememberLayerBackdrop()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLocalBackdrop) Modifier.layerBackdrop(libraryBackdrop) else Modifier)
        ) {
            AmbientGradientBackground()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Header + Expandable Glass Search Pill
                LibraryTopHeader(
                    searchExpanded = searchExpanded,
                    searchQuery = searchQuery,
                    accent = accent,
                    onExpandSearch = { searchExpanded = true },
                    onQueryChange = { libraryViewModel.setSearchQuery(it) },
                    onClearQuery = { libraryViewModel.clearSearch() },
                    onCloseSearch = {
                        searchExpanded = false
                        libraryViewModel.clearSearch()
                    }
                )

                if (scanState.isScanning) {
                    LibraryScanBanner(
                        scannedCount = scanState.scannedCount,
                        accent = accent
                    )
                }

                // Segmented Tab Switch with Sliding Clay Indicator
                LibrarySegmentedTabs(
                    tabs = LIBRARY_TABS,
                    selectedIndex = pagerState.currentPage,
                    pageOffsetFraction = pagerState.currentPageOffsetFraction,
                    accent = accent,
                    onSelectTab = { index ->
                        scope.launch { pagerState.animateScrollToPage(index) }
                    }
                )

                Spacer(Modifier.height(10.dp))

                // Swipeable Tab Content Pager (scroll lists pad bottom >= 196dp in dual dock, >= 116dp single dock)
                val listBottomPadding = if (hasBottomPillBar) 196.dp else 116.dp
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { page ->
                    when (page) {
                        0 -> SongsTabPane(
                            tracks = visibleTracks,
                            isSearching = isSearching,
                            selectedSort = sortChip,
                            currentTrackId = currentItem?.track?.id,
                            isPlaying = isPlaying,
                            artworkLoader = playbackViewModel.artworkLoader,
                            bottomPadding = listBottomPadding,
                            onSelectSort = { libraryViewModel.setSortChip(it) },
                            onPlaySong = { list, idx ->
                                playbackViewModel.play(list, idx)
                                showToast("Playing ${list[idx].title}")
                            },
                            onMoreTrack = { contextMenuTrack = it },
                            onRescan = { libraryViewModel.rescan() },
                            onPickSelectedFiles = { uris ->
                                playbackViewModel.playPickedAudioUris(context, uris)
                                showToast("Loaded ${uris.size} selected audio file(s)")
                            }
                        )

                        1 -> AlbumsTabPane(
                            albums = visibleAlbums,
                            isSearching = isSearching,
                            artworkLoader = playbackViewModel.artworkLoader,
                            bottomPadding = listBottomPadding,
                            onOpenAlbum = { libraryViewModel.openAlbum(it.id) }
                        )

                        2 -> ArtistsTabPane(
                            artists = visibleArtists,
                            isSearching = isSearching,
                            artistArtLoader = libraryViewModel.artistArtLoader,
                            bottomPadding = listBottomPadding,
                            onOpenArtist = { libraryViewModel.openArtist(it.id) }
                        )

                        3 -> PlaylistsTabPane(
                            playlists = visiblePlaylists,
                            isSearching = isSearching,
                            artworkLoader = playbackViewModel.artworkLoader,
                            bottomPadding = listBottomPadding,
                            onNewPlaylist = {
                                pendingPlaylistTrackId = null
                                showNewPlaylistDialog = true
                            },
                            onOpenPlaylist = { libraryViewModel.openPlaylist(it.id) }
                        )

                        4 -> FoldersTabPane(
                            folders = visibleFolders,
                            isSearching = isSearching,
                            artworkLoader = playbackViewModel.artworkLoader,
                            bottomPadding = listBottomPadding,
                            onOpenFolder = { libraryViewModel.openFolder(it.path) },
                            onPlayFolder = { folder ->
                                if (folder.tracks.isNotEmpty()) {
                                    playbackViewModel.play(folder.tracks, 0)
                                    showToast("Playing ${folder.name}")
                                }
                            }
                        )
                    }
                }
            }

            // Album / Artist / Playlist Detail View Overlay (consumes Back first via BackHandler)
            AnimatedVisibility(
                visible = resolvedDetail != null,
                enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(260)),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180))
            ) {
                resolvedDetail?.let { detail ->
                    LibraryDetailOverlay(
                        detail = detail,
                        currentTrackId = currentItem?.track?.id,
                        isPlaying = isPlaying,
                        artworkLoader = playbackViewModel.artworkLoader,
                        artistArtLoader = libraryViewModel.artistArtLoader,
                        onClose = { libraryViewModel.closeDetail() },
                        onPlayTrack = { list, idx ->
                            playbackViewModel.play(list, idx)
                            showToast("Playing ${list[idx].title}")
                        },
                        onPlayAll = { list ->
                            if (list.isNotEmpty()) {
                                playbackViewModel.play(list, 0)
                                showToast("Playing ${detail.title}")
                            }
                        },
                        onShuffleAll = { list ->
                            if (list.isNotEmpty()) {
                                val shuffled = list.shuffled()
                                playbackViewModel.play(shuffled, 0)
                                showToast("Shuffling ${detail.title}")
                            }
                        },
                        onMoreTrack = { contextMenuTrack = it },
                        onDeletePlaylist = { playlistId ->
                            libraryViewModel.deletePlaylist(playlistId)
                            showToast("Deleted playlist")
                        }
                    )
                }
            }
        }

        // Persistent Now Playing Mini-Bar (hidden while detail overlay covers screen)
        if (resolvedDetail == null) {
            CompositionLocalProvider(
                LocalScreenBackdrop provides if (useLocalBackdrop) libraryBackdrop else null
            ) {
                MiniPlayerBar(
                    track = currentItem?.track,
                    isPlaying = isPlaying,
                    artworkLoader = playbackViewModel.artworkLoader,
                    onBack = onNavigateBack,
                    onOpenPlayer = onOpenPlayer,
                    onTogglePlay = { playbackViewModel.togglePlay() },
                    onNext = { playbackViewModel.next() },
                    onPlayDemo = { playbackViewModel.playDemoShowcase() },
                    showDemoPrompt = playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle().value,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Short feedback toast pill
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp)
        ) {
            toastMessage?.let { GlassToastPill(message = it) }
        }
    }

    // Song Context Menu Dialog
    contextMenuTrack?.let { track ->
        SongContextMenuDialog(
            track = track,
            playlists = playlists,
            onDismiss = { contextMenuTrack = null },
            onPlayNext = {
                playbackViewModel.addNext(track)
                showToast("\"${track.title}\" will play next")
            },
            onAddToQueue = {
                playbackViewModel.enqueue(listOf(track))
                showToast("Added \"${track.title}\" to queue")
            },
            onAddToPlaylist = { pl ->
                libraryViewModel.addTrackToPlaylist(pl.id, track.id)
                showToast("Added to ${pl.name}")
            },
            onCreatePlaylistWithTrack = {
                pendingPlaylistTrackId = track.id
                showNewPlaylistDialog = true
            }
        )
    }

    // New Playlist Dialog
    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = {
                showNewPlaylistDialog = false
                pendingPlaylistTrackId = null
            },
            onCreate = { name ->
                val initialIds = pendingPlaylistTrackId?.let { listOf(it) } ?: emptyList()
                libraryViewModel.createPlaylist(name, initialIds)
                showToast("Created \"$name\"")
            }
        )
    }
}
