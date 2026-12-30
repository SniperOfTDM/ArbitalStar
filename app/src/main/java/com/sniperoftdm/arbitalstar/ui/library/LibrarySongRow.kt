// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.PlayingBarsIndicator
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibrarySongRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    shape: Shape = RoundedCornerShape(18.dp)
) {
    val accent = LocalArtworkPalette.current.accent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xEB181922))
            .background(if (isCurrent) Color(0x1FEAB884) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (isCurrent) Color(0x66EAB884) else Color(0x10FFFFFF),
                shape = shape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onMoreClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TrackArtworkBox(
            track = track,
            artworkLoader = artworkLoader,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(46.dp)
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
                color = if (isCurrent) Color(0xFFF4D8B8) else GlassClayTokens.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artistName,
                color = Color(0xFFA6A3B4),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = formatDurationMs(track.durationMs),
            color = Color(0xFF7C798C),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            style = TextStyle(fontFeatureSettings = "tnum")
        )

        val btnShape = RoundedCornerShape(11.dp)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(btnShape)
                .background(Color(0x12FFFFFF))
                .border(1.dp, Color(0x14FFFFFF), btnShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center
        ) {
            AppIcons.MoreDots(color = Color(0xFFA6A3B4), size = 16.dp)
        }
    }
}
