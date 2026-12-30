// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtistArtLoader
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ArtistPortraitAvatar
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.segmentedRowShape
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.ResolvedLibraryDetail

/**
 * Full-screen glass detail overlay for an Album, Artist, or Playlist.
 * Consumes system Back first via BackHandler so Library stays underneath.
 */
@Composable
fun LibraryDetailOverlay(
    detail: ResolvedLibraryDetail,
    currentTrackId: Long?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    artistArtLoader: ArtistArtLoader,
    onClose: () -> Unit,
    onPlayTrack: (tracks: List<Track>, index: Int) -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onShuffleAll: (List<Track>) -> Unit,
    onMoreTrack: (Track) -> Unit,
    onDeletePlaylist: ((Long) -> Unit)? = null
) {
    BackHandler(onBack = onClose)

    val accent = LocalArtworkPalette.current.accent

    val isLiquid = com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle.current == com.sniperoftdm.arbitalstar.app.UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquid && com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle.current == com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle.GLASS_PILL_BAR
    val onAccentInk = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Fully opaque base so the Library underneath can never ghost through
            .background(Color(0xFF090A0F))
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.36f
                    ),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.36f)
                )
            }
            // swallow taps so nothing falls through to the Library route
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top bar with clay Back pill + optional Delete action for Playlists
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClayButton(
                onClick = onClose,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            ) {
                AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 18.dp)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Library",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (detail is ResolvedLibraryDetail.PlaylistView && onDeletePlaylist != null) {
                ClayButton(
                    onClick = { onDeletePlaylist(detail.playlist.id) },
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    AppIcons.Trash(color = GlassClayTokens.Danger, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Delete",
                        color = GlassClayTokens.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = if (hasBottomPillBar) 196.dp else 116.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            item(key = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DetailHeroArt(
                        detail = detail,
                        artworkLoader = artworkLoader,
                        artistArtLoader = artistArtLoader
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = detail.title,
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = detail.subtitle,
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ClayButton(
                            onClick = { onPlayAll(detail.tracks) },
                            enabled = detail.tracks.isNotEmpty(),
                            isAccent = true,
                            modifier = Modifier.weight(1f),
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(vertical = 13.dp)
                        ) {
                            AppIcons.PlaySolid(color = onAccentInk, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Play all",
                                color = onAccentInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        ClayButton(
                            onClick = { onShuffleAll(detail.tracks) },
                            enabled = detail.tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(vertical = 13.dp)
                        ) {
                            AppIcons.Shuffle(color = accent, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Shuffle",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (detail.tracks.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 42.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No tracks yet",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Use the ••• menu on any song to add it here.",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = detail.tracks,
                    key = { index, track -> "${track.id}_$index" }
                ) { index, track ->
                    LibrarySongRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        artworkLoader = artworkLoader,
                        onClick = { onPlayTrack(detail.tracks, index) },
                        onMoreClick = { onMoreTrack(track) },
                        shape = segmentedRowShape(index, detail.tracks.size)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailHeroArt(
    detail: ResolvedLibraryDetail,
    artworkLoader: ArtworkLoader,
    artistArtLoader: ArtistArtLoader
) {
    when (detail) {
        is ResolvedLibraryDetail.AlbumView -> {
            TrackArtworkBox(
                track = detail.tracks.firstOrNull(),
                artworkLoader = artworkLoader,
                shape = RoundedCornerShape(28.dp),
                showMusicFallbackIcon = true,
                modifier = Modifier.size(192.dp)
            )
        }

        is ResolvedLibraryDetail.ArtistView -> {
            ArtistPortraitAvatar(
                artistName = detail.artist.name,
                initials = artistInitials(detail.artist.name),
                artistArtLoader = artistArtLoader,
                borderWidth = 1.5.dp,
                initialsFontSize = 52.sp,
                modifier = Modifier.size(176.dp)
            )
        }

        is ResolvedLibraryDetail.PlaylistView -> {
            PlaylistCollageCover(
                tracks = detail.tracks,
                artworkLoader = artworkLoader,
                modifier = Modifier.size(192.dp),
                cornerRadius = 28.dp
            )
        }

        is ResolvedLibraryDetail.FolderView -> {
            PlaylistCollageCover(
                tracks = detail.tracks,
                artworkLoader = artworkLoader,
                modifier = Modifier.size(192.dp),
                cornerRadius = 28.dp
            )
        }
    }
}

@Composable
fun PlaylistCollageCover(
    tracks: List<Track>,
    artworkLoader: ArtworkLoader,
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 14.dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    val uniqueCovers = remember(tracks) {
        val seen = LinkedHashSet<String>()
        val picked = mutableListOf<Track>()
        for (track in tracks) {
            val key = when {
                track.albumId > 0L -> "album:${track.albumId}"
                !track.artworkUri.isNullOrBlank() -> "uri:${track.artworkUri}"
                track.albumName.isNotBlank() -> "name:${track.albumName.trim().lowercase()}"
                else -> "track:${track.id}"
            }
            if (seen.add(key)) {
                picked.add(track)
                if (picked.size >= 4) break
            }
        }
        picked
    }

    // 1 unique cover -> single full-bleed cover; 2-3 -> clean 2-split; 4+ -> 2x2 mosaic
    when {
        uniqueCovers.size <= 1 -> {
            TrackArtworkBox(
                track = uniqueCovers.firstOrNull(),
                artworkLoader = artworkLoader,
                shape = shape,
                borderWidth = 1.dp,
                borderColor = Color(0x1FFFFFFF),
                showMusicFallbackIcon = true,
                modifier = modifier
            )
        }

        uniqueCovers.size < 4 -> {
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(Color(0xFF090A0F))
                    .border(1.dp, Color(0x1FFFFFFF), shape),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                TrackArtworkBox(
                    track = uniqueCovers[0],
                    artworkLoader = artworkLoader,
                    shape = RoundedCornerShape(0.dp),
                    borderWidth = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                )
                TrackArtworkBox(
                    track = uniqueCovers[1],
                    artworkLoader = artworkLoader,
                    shape = RoundedCornerShape(0.dp),
                    borderWidth = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                )
            }
        }

        else -> {
            Column(
                modifier = modifier
                    .clip(shape)
                    .background(Color(0xFF090A0F))
                    .border(1.dp, Color(0x1FFFFFFF), shape),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    TrackArtworkBox(
                        track = uniqueCovers[0],
                        artworkLoader = artworkLoader,
                        shape = RoundedCornerShape(0.dp),
                        borderWidth = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    TrackArtworkBox(
                        track = uniqueCovers[1],
                        artworkLoader = artworkLoader,
                        shape = RoundedCornerShape(0.dp),
                        borderWidth = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    TrackArtworkBox(
                        track = uniqueCovers[2],
                        artworkLoader = artworkLoader,
                        shape = RoundedCornerShape(0.dp),
                        borderWidth = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                    TrackArtworkBox(
                        track = uniqueCovers[3],
                        artworkLoader = artworkLoader,
                        shape = RoundedCornerShape(0.dp),
                        borderWidth = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    )
                }
            }
        }
    }
}

fun artistInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}
