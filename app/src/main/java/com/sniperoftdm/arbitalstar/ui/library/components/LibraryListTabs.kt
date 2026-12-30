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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Playlist
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.segmentedRowShape
import com.sniperoftdm.arbitalstar.ui.library.PlaylistCollageCover
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.MusicFolder

@Composable
internal fun PlaylistsTabPane(
    playlists: List<Playlist>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    bottomPadding: Dp,
    onNewPlaylist: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!isSearching) {
            item(key = "new_playlist_card") {
                val cardShape = RoundedCornerShape(22.dp)
                val iconShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 11.dp)
                        .clip(cardShape)
                        .background(Color(0xE8161720))
                        .border(1.dp, Color(0x28EAB884), cardShape)
                        .clickable(onClick = onNewPlaylist)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(iconShape)
                            .background(Color(0x24EAB884))
                            .border(1.dp, Color(0x50EAB884), iconShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Plus(color = Color(0xFFF4D8B8), size = 22.dp)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "New playlist",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Create a custom mix",
                            color = Color(0xFFA6A3B4),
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
            itemsIndexed(playlists, key = { _, it -> it.id }) { index, playlist ->
                val rowShape = segmentedRowShape(index, playlists.size)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(Color(0xEB181922))
                        .border(1.dp, Color(0x10FFFFFF), rowShape)
                        .clickable { onOpenPlaylist(playlist) }
                        .padding(start = 11.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PlaylistCollageCover(
                        tracks = playlist.tracks,
                        artworkLoader = artworkLoader,
                        modifier = Modifier.size(58.dp),
                        cornerRadius = 14.dp
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}",
                            color = Color(0xFFA6A3B4),
                            fontSize = 12.5.sp
                        )
                    }

                    AppIcons.ChevronRight(color = Color(0xFF7C798C), size = 18.dp)
                }
            }
        }
    }
}

@Composable
internal fun FoldersTabPane(
    folders: List<MusicFolder>,
    isSearching: Boolean,
    artworkLoader: ArtworkLoader,
    bottomPadding: Dp,
    onOpenFolder: (MusicFolder) -> Unit,
    onPlayFolder: (MusicFolder) -> Unit
) {
    if (folders.isEmpty()) {
        LibraryEmptyState(
            title = if (isSearching) "No matching folders" else "No music folders found",
            subtitle = if (isSearching) "Try a different folder name" else "Folders containing your audio files will appear here."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        itemsIndexed(folders, key = { _, it -> it.path }) { index, folder ->
            val rowShape = segmentedRowShape(index, folders.size)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(Color(0xEB181922))
                    .border(1.dp, Color(0x10FFFFFF), rowShape)
                    .clickable { onOpenFolder(folder) }
                    .padding(start = 11.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                PlaylistCollageCover(
                    tracks = folder.tracks,
                    artworkLoader = artworkLoader,
                    modifier = Modifier.size(56.dp),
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
                        color = Color(0xFF7C798C),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${folder.trackCount} ${if (folder.trackCount == 1) "song" else "songs"}",
                        color = Color(0xFFF2CFA7),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x24EAB884))
                        .border(1.dp, Color(0x50EAB884), CircleShape)
                        .clickable { onPlayFolder(folder) },
                    contentAlignment = Alignment.Center
                ) {
                    AppIcons.PlaySolid(color = Color(0xFFF4D8B8), size = 14.dp)
                }
            }
        }
    }
}
