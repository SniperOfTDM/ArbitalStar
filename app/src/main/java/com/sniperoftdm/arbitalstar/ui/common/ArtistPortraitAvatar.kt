// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtistArtLoader
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette

/**
 * Circular artist portrait that smoothly crossfades from styled artist initials into an
 * automatically fetched and locally cached artist photo.
 */
@Composable
fun ArtistPortraitAvatar(
    artistName: String,
    initials: String,
    artistArtLoader: ArtistArtLoader,
    modifier: Modifier = Modifier,
    borderWidth: Dp = 1.dp,
    initialsFontSize: TextUnit = 30.sp
) {
    val palette = remember(artistName) { TrackArtworkPalette.fromTitleHash(artistName) }
    var portrait by remember(artistName) { mutableStateOf(artistArtLoader.getCached(artistName)) }

    LaunchedEffect(artistName) {
        if (portrait == null) {
            portrait = artistArtLoader.loadPortrait(artistName)
        }
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(palette.accent.copy(alpha = 0.85f), palette.orb1, palette.orb2)
                )
            )
            .border(borderWidth, Color(0x45FFFFFF), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = portrait,
            animationSpec = tween(260),
            label = "artistPortraitCrossfade"
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = artistName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        color = Color.White,
                        fontSize = initialsFontSize,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp
                    )
                }
            }
        }
    }
}
