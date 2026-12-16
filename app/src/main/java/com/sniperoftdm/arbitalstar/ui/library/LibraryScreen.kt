package com.sniperoftdm.arbitalstar.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.app.ArtistArtLoader
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Album
import com.sniperoftdm.arbitalstar.library.model.Artist
import com.sniperoftdm.arbitalstar.library.model.Playlist
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ArtistPortraitAvatar
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.GlassToastPill
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.common.PlayingBarsIndicator
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibrarySortChip
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibraryViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.MusicFolder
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

    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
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
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar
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

            // Swipeable Tab Content Pager
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 74.dp)
            ) { page ->
                when (page) {
                    0 -> SongsTabPane(
                        tracks = visibleTracks,
                        isSearching = isSearching,
                        selectedSort = sortChip,
                        currentTrackId = currentItem?.track?.id,
                        isPlaying = isPlaying,
                        artworkLoader = playbackViewModel.artworkLoader,
                        onSelectSort = { libraryViewModel.setSortChip(it) },
                        onPlaySong = { list, idx ->
                            playbackViewModel.play(list, idx)
                            showToast("Playing ${list[idx].title}")
                        },
                        onMoreTrack = { contextMenuTrack = it },
                        onRescan = { libraryViewModel.rescan() }
                    )

                    1 -> AlbumsTabPane(
                        albums = visibleAlbums,
                        isSearching = isSearching,
                        artworkLoader = playbackViewModel.artworkLoader,
                        onOpenAlbum = { libraryViewModel.openAlbum(it.id) }
                    )

                    2 -> ArtistsTabPane(
                        artists = visibleArtists,
                        isSearching = isSearching,
                        artistArtLoader = libraryViewModel.artistArtLoader,
                        onOpenArtist = { libraryViewModel.openArtist(it.id) }
                    )

                    3 -> PlaylistsTabPane(
                        playlists = visiblePlaylists,
                        isSearching = isSearching,
                        artworkLoader = playbackViewModel.artworkLoader,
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

@Composable
private fun LibraryTopHeader(
    searchExpanded: Boolean,
    searchQuery: String,
    accent: Color,
    onExpandSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onCloseSearch: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val searchFieldState = rememberTextFieldState(initialText = searchQuery)

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { text ->
            if (text != searchQuery) {
                onQueryChange(text)
            }
        }
    }

    LaunchedEffect(searchQuery) {
        if (searchFieldState.text.toString() != searchQuery) {
            searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
        }
    }

    val titleAlpha by animateFloatAsState(
        targetValue = if (searchExpanded) 0f else 1f,
        animationSpec = tween(200),
        label = "libTitleAlpha"
    )

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            delay(80L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .height(48.dp)
    ) {
        val expandedWidth = maxWidth
        val pillWidth by animateDpAsState(
            targetValue = if (searchExpanded) expandedWidth else 112.dp,
            animationSpec = spring(stiffness = 340f, dampingRatio = 0.78f),
            label = "searchPillWidth"
        )

        // Screen Title
        Text(
            text = "Library",
            color = GlassClayTokens.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    alpha = titleAlpha
                    translationX = (1f - titleAlpha) * -20f
                }
        )

        // Expanding Glass Search Pill
        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(pillWidth)
                .height(44.dp)
                .clip(pillShape)
                .background(if (searchExpanded) Color(0xB812182E) else GlassClayTokens.GlassBg)
                .border(
                    width = 1.dp,
                    color = if (searchExpanded) accent.copy(alpha = 0.50f) else GlassClayTokens.GlassBorder,
                    shape = pillShape
                )
                .clickable(
                    enabled = !searchExpanded,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExpandSearch
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppIcons.Search(
                color = if (searchExpanded) accent else GlassClayTokens.TextSecondary,
                size = 18.dp
            )

            if (!searchExpanded) {
                Text(
                    text = "Search",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Filter library...",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 15.sp,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        state = searchFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }

                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0x1FFFFFFF))
                            .clickable {
                                searchFieldState.clearText()
                                onClearQuery()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Close(color = GlassClayTokens.TextPrimary, size = 12.dp)
                    }
                }

                Text(
                    text = "Done",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            searchFieldState.clearText()
                            onCloseSearch()
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun LibrarySegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    pageOffsetFraction: Float,
    accent: Color,
    onSelectTab: (Int) -> Unit
) {
    val containerShape = RoundedCornerShape(20.dp)
    val indicatorShape = RoundedCornerShape(15.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(46.dp)
            .clip(containerShape)
            .background(Color(0x0EFFFFFF))
            .border(1.dp, GlassClayTokens.GlassBorder, containerShape)
            .padding(5.dp)
    ) {
        val tabWidth = maxWidth / tabs.size
        val continuousIndex = (selectedIndex + pageOffsetFraction).coerceIn(0f, (tabs.size - 1).toFloat())

        // Sliding Clay Indicator
        Box(
            modifier = Modifier
                .width(tabWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = continuousIndex * tabWidth.toPx()
                }
                .clip(indicatorShape)
                .background(
                    Brush.linearGradient(
                        listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom)
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.34f), indicatorShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            tabs.forEachIndexed { index, title ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(indicatorShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) accent else GlassClayTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SongsTabPane(
    tracks: List<Track>,
    isSearching: Boolean,
    selectedSort: LibrarySortChip,
    currentTrackId: Long?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onSelectSort: (LibrarySortChip) -> Unit,
    onPlaySong: (List<Track>, Int) -> Unit,
    onMoreTrack: (Track) -> Unit,
    onRescan: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isSearching) {
            item(key = "sort_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    LibrarySortChip.entries.forEach { chip ->
                        val active = chip == selectedSort
                        ClayButton(
                            onClick = { onSelectSort(chip) },
                            isAccent = active,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = chip.label,
                                color = if (active) GlassClayTokens.TextOnAccent else GlassClayTokens.TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "empty_songs") {
                LibraryEmptyState(
                    title = if (isSearching) "No matching songs" else "No audio files found",
                    subtitle = if (isSearching) {
                        "Try a different search term"
                    } else {
                        "Add music files to your device storage and tap Rescan."
                    },
                    actionLabel = if (isSearching) null else "Rescan Library",
                    onAction = if (isSearching) null else onRescan
                )
            }
        } else {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id }
            ) { index, track ->
                LibrarySongRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    artworkLoader = artworkLoader,
                    onClick = { onPlaySong(tracks, index) },
                    onMoreClick = { onMoreTrack(track) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibrarySongRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val rowShape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(Color(0xEB181922))
            .background(if (isCurrent) accent.copy(alpha = 0.10f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (isCurrent) accent.copy(alpha = 0.36f) else Color(0x14FFFFFF),
                shape = rowShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onMoreClick
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TrackArtworkBox(
            track = track,
            artworkLoader = artworkLoader,
            shape = RoundedCornerShape(13.dp),
            modifier = Modifier.size(48.dp)
        ) {
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x7A050A16)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingBarsIndicator(isPlaying = isPlaying, color = accent)
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) accent else GlassClayTokens.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artistName,
                color = GlassClayTokens.TextSecondary,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = formatDurationMs(track.durationMs),
            color = GlassClayTokens.TextMuted,
            fontSize = 12.sp
        )

        val btnShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(btnShape)
                .background(
                    Brush.linearGradient(listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom))
                )
                .border(1.dp, Color(0x16FFFFFF), btnShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center
        ) {
            AppIcons.MoreDots(color = GlassClayTokens.TextSecondary, size = 16.dp)
        }
    }
}

@Composable
private fun AlbumsTabPane(
    albums: List<Album>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    onOpenAlbum: (Album) -> Unit
) {
    if (albums.isEmpty()) {
        LibraryEmptyState(
            title = if (isSearching) "No matching albums" else "No albums found",
            subtitle = if (isSearching) "Try a different search term" else "Your albums will appear here automatically."
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(albums, key = { it.id }) { album ->
            val cardShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val r = 24.dp.toPx()
                        drawRoundRect(
                            color = Color(0x7803050E),
                            topLeft = Offset(0f, 8.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(r, r)
                        )
                    }
                    .clip(cardShape)
                    .background(
                        Brush.linearGradient(listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom))
                    )
                    .border(1.dp, Color(0x1AFFFFFF), cardShape)
                    .clickable { onOpenAlbum(album) }
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackArtworkBox(
                    track = album.tracks.firstOrNull(),
                    artworkLoader = artworkLoader,
                    shape = RoundedCornerShape(16.dp),
                    showMusicFallbackIcon = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0x90080C18))
                            .border(1.dp, Color(0x40FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.PlaySolid(color = Color.White, size = 14.dp)
                    }
                }

                Text(
                    text = album.name,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 3.dp)
                )
                Text(
                    text = album.artistName,
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 3.dp, end = 3.dp, bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun ArtistsTabPane(
    artists: List<Artist>,
    isSearching: Boolean,
    artistArtLoader: ArtistArtLoader,
    onOpenArtist: (Artist) -> Unit
) {
    if (artists.isEmpty()) {
        LibraryEmptyState(
            title = if (isSearching) "No matching artists" else "No artists found",
            subtitle = if (isSearching) "Try a different search term" else "Your artists will appear here automatically."
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(artists, key = { it.id }) { artist ->
            val cardShape = RoundedCornerShape(26.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val r = 26.dp.toPx()
                        drawRoundRect(
                            color = Color(0x7803050E),
                            topLeft = Offset(0f, 8.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(r, r)
                        )
                    }
                    .clip(cardShape)
                    .background(
                        Brush.linearGradient(listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom))
                    )
                    .border(1.dp, Color(0x18FFFFFF), cardShape)
                    .clickable { onOpenArtist(artist) }
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ArtistPortraitAvatar(
                    artistName = artist.name,
                    initials = artistInitials(artist.name),
                    artistArtLoader = artistArtLoader,
                    borderWidth = 1.dp,
                    initialsFontSize = 30.sp,
                    modifier = Modifier.size(102.dp)
                )

                Text(
                    text = artist.name,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artist.trackCount} ${if (artist.trackCount == 1) "track" else "tracks"}",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun PlaylistsTabPane(
    playlists: List<Playlist>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    onNewPlaylist: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isSearching) {
            item(key = "new_playlist_card") {
                val cardShape = RoundedCornerShape(22.dp)
                val iconShape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(
                            Brush.linearGradient(listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom))
                        )
                        .border(1.dp, accent.copy(alpha = 0.30f), cardShape)
                        .clickable(onClick = onNewPlaylist)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(iconShape)
                            .background(
                                Brush.linearGradient(listOf(Color(0xFF1EF4FF), accent, GlassClayTokens.AccentCyanDeep))
                            )
                            .border(1.dp, Color(0x66FFFFFF), iconShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Plus(color = GlassClayTokens.TextOnAccent, size = 24.dp)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "New playlist",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Create a custom mix",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }

        if (playlists.isEmpty() && isSearching) {
            item(key = "empty_playlists") {
                LibraryEmptyState(
                    title = "No matching playlists",
                    subtitle = "Try a different search term"
                )
            }
        } else {
            items(playlists, key = { it.id }) { playlist ->
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPlaylist(playlist) },
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(start = 11.dp, end = 14.dp, top = 11.dp, bottom = 11.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        PlaylistCollageCover(
                            tracks = playlist.tracks,
                            artworkLoader = artworkLoader,
                            modifier = Modifier.size(62.dp),
                            cornerRadius = 15.dp
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.5.sp
                            )
                        }

                        AppIcons.ChevronRight(color = GlassClayTokens.TextMuted, size = 18.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun FoldersTabPane(
    folders: List<MusicFolder>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    onOpenFolder: (MusicFolder) -> Unit,
    onPlayFolder: (MusicFolder) -> Unit
) {
    val accent = LocalArtworkPalette.current.accent

    if (folders.isEmpty()) {
        LibraryEmptyState(
            title = if (isSearching) "No matching folders" else "No music folders found",
            subtitle = if (isSearching) "Try a different folder name" else "Folders containing your audio files will appear here."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(folders, key = { it.path }) { folder ->
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenFolder(folder) },
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(start = 11.dp, end = 12.dp, top = 11.dp, bottom = 11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    PlaylistCollageCover(
                        tracks = folder.tracks,
                        artworkLoader = artworkLoader,
                        modifier = Modifier.size(58.dp),
                        cornerRadius = 14.dp
                    )

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = folder.name,
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = folder.displayPath,
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${folder.trackCount} ${if (folder.trackCount == 1) "song" else "songs"}",
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.40f), CircleShape)
                            .clickable { onPlayFolder(folder) },
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.PlaySolid(color = accent, size = 15.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val accent = LocalArtworkPalette.current.accent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val iconShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(iconShape)
                .background(GlassClayTokens.GlassBg)
                .border(1.dp, GlassClayTokens.GlassBorder, iconShape),
            contentAlignment = Alignment.Center
        ) {
            AppIcons.Search(color = accent, size = 24.dp)
        }

        Text(
            text = title,
            color = GlassClayTokens.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            color = GlassClayTokens.TextMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(6.dp))
            ClayButton(
                onClick = onAction,
                isAccent = true,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = GlassClayTokens.TextOnAccent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
