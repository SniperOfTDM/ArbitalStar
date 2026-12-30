// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.rememberTrackArtwork
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette

/**
 * Renders a track's resolved cover bitmap or a deterministic gradient fallback
 * with a subtle frosted glass specular sheen matching the prototypes.
 */
@Composable
fun TrackArtworkBox(
    track: Track?,
    artworkLoader: ArtworkLoader,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color(0x38FFFFFF),
    showMusicFallbackIcon: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val artwork = rememberTrackArtwork(track = track, artworkLoader = artworkLoader)
    ArtworkSurface(
        imageBitmap = artwork.imageBitmap,
        palette = artwork.palette,
        modifier = modifier,
        shape = shape,
        borderWidth = borderWidth,
        borderColor = borderColor,
        showMusicFallbackIcon = showMusicFallbackIcon,
        overlay = overlay
    )
}

@Composable
fun ArtworkSurface(
    imageBitmap: ImageBitmap?,
    palette: TrackArtworkPalette,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color(0x38FFFFFF),
    showMusicFallbackIcon: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.coverStart,
                        palette.coverMid,
                        palette.coverEnd
                    )
                )
            )
            .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, shape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Subtle accent highlight blob so gradient covers look rich and dimensional
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                palette.accent.copy(alpha = 0.38f),
                                palette.orb1.copy(alpha = 0.25f),
                                Color.Transparent
                            )
                        )
                    )
            )
            if (showMusicFallbackIcon) {
                AppIcons.MusicNote(color = Color(0xCCFFFFFF), size = 34.dp)
            }
        }

        // Specular diagonal glass sheen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x38FFFFFF),
                            0.42f to Color(0x05FFFFFF),
                            1.0f to Color(0x33000000)
                        )
                    )
                )
        )

        overlay()
    }
}
