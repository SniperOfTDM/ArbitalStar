// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtistArtLoader
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Album
import com.sniperoftdm.arbitalstar.library.model.Artist
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ArtistPortraitAvatar
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.library.artistInitials
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens

@Composable
internal fun AlbumsTabPane(
    albums: List<Album>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    bottomPadding: Dp,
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(albums, key = { it.id }) { album ->
            val cardShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Color(0xE8161720))
                    .border(1.dp, Color(0x12FFFFFF), cardShape)
                    .clickable { onOpenAlbum(album) }
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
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
                            .background(Color(0xC0090A0F))
                            .border(1.dp, Color(0x2EFFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.PlaySolid(color = Color(0xFFF4D8B8), size = 14.dp)
                    }
                }

                Text(
                    text = album.name,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Text(
                    text = album.artistName,
                    color = Color(0xFFA6A3B4),
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 3.dp)
                )
            }
        }
    }
}

@Composable
internal fun ArtistsTabPane(
    artists: List<Artist>,
    isSearching: Boolean,
    artistArtLoader: ArtistArtLoader,
    bottomPadding: Dp,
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(artists, key = { it.id }) { artist ->
            val cardShape = RoundedCornerShape(24.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Color(0xE8161720))
                    .border(1.dp, Color(0x12FFFFFF), cardShape)
                    .clickable { onOpenArtist(artist) }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ArtistPortraitAvatar(
                    artistName = artist.name,
                    initials = artistInitials(artist.name),
                    artistArtLoader = artistArtLoader,
                    borderWidth = 1.dp,
                    initialsFontSize = 30.sp,
                    modifier = Modifier.size(108.dp)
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
                    color = Color(0xFFA6A3B4),
                    fontSize = 12.sp
                )
            }
        }
    }
}
