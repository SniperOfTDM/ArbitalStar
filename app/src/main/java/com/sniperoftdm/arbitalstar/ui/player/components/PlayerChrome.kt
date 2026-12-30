// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtworkResult
import com.sniperoftdm.arbitalstar.extractors.AudioQualityInfo
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens

@Composable
internal fun PlayerTopBar(
    qualityInfo: AudioQualityInfo?,
    showQualityBadge: Boolean,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrackDetails: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Down Arrow always opens Library
        ClayCircleButton(
            onClick = onOpenLibrary,
            size = 36.dp,
            contentDescription = "Open Library"
        ) {
            AppIcons.ChevronDown(color = GlassClayTokens.TextPrimary, size = 15.dp)
        }

        // Center: NOW PLAYING + optional Red Audio / Format Quality capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NOW PLAYING",
                color = GlassClayTokens.TextPrimary.copy(alpha = 0.88f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                maxLines = 1
            )

            if (showQualityBadge && qualityInfo != null) {
                Spacer(Modifier.width(8.dp))
                val badgeShape = RoundedCornerShape(7.dp)
                val isRed = qualityInfo.isHiRes || qualityInfo.isLossless
                val badgeBorder = if (isRed) Color(0x80FF3B5C) else Color(0x38FFFFFF)
                val badgeBg = if (isRed) Color(0x2EFF2B50) else Color(0x16FFFFFF)

                Row(
                    modifier = Modifier
                        .clip(badgeShape)
                        .background(badgeBg)
                        .border(0.9.dp, badgeBorder, badgeShape)
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isRed) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF3B5C))
                        )
                    }
                    Text(
                        text = qualityInfo.badgeText,
                        color = if (isRed) Color(0xFFFFD8DF) else GlassClayTokens.TextSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Far right: ••• Options button opens Track Details
        ClayCircleButton(
            onClick = onOpenTrackDetails,
            size = 36.dp,
            contentDescription = "Track Details"
        ) {
            AppIcons.MoreDotsHorizontal(color = GlassClayTokens.TextPrimary, size = 16.dp)
        }
    }
}

@Composable
internal fun PlayerBlurredBackdrop(
    artwork: ArtworkResult,
    isLiquidGlass: Boolean = false
) {
    Crossfade(
        targetState = artwork,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "playerBgCrossfade"
    ) { art ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isLiquidGlass) IosGlassTokens.Bg else Color.Transparent)
        ) {
            if (art.imageBitmap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Image(
                    bitmap = art.imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.18f
                            scaleY = 1.18f
                            alpha = if (isLiquidGlass) 0.44f else 0.62f
                        }
                        .blur(if (isLiquidGlass) 28.dp else 32.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = if (isLiquidGlass) {
                                    arrayOf(
                                        0.0f to Color(0x99000000),
                                        0.40f to Color(0x55000000),
                                        0.76f to Color(0xBF000000),
                                        1.0f to Color(0xF0000000)
                                    )
                                } else {
                                    arrayOf(
                                        0.0f to Color(0x73060910),
                                        0.38f to Color(0x3D060910),
                                        0.76f to Color(0xA6060910),
                                        1.0f to Color(0xE005080E)
                                    )
                                }
                            )
                        )
                )
            } else {
                AmbientGradientBackground(palette = art.palette)
            }
        }
    }
}

@Composable
internal fun PlayerLoadingPill(
    visible: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(Color(0xD40A1020))
                .border(1.dp, accent.copy(alpha = 0.45f), pillShape)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = accent,
                strokeWidth = 2.dp
            )
            Text(
                text = "Loading audio...",
                color = GlassClayTokens.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun PlayerErrorBanner(
    errorMessage: String?,
    accent: Color,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = errorMessage != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
        modifier = modifier
    ) {
        errorMessage?.let { errorMsg ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                backgroundColor = Color(0xE0260C18),
                borderColor = GlassClayTokens.Danger.copy(alpha = 0.55f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = errorMsg,
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        onClick = onRetry,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Retry",
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.Close(color = GlassClayTokens.TextSecondary, size = 14.dp)
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun PlayerTopBarPreview() {
    PlayerTopBar(
        qualityInfo = null,
        showQualityBadge = false,
        onOpenLibrary = {},
        onOpenSettings = {},
        onOpenTrackDetails = {}
    )
}
