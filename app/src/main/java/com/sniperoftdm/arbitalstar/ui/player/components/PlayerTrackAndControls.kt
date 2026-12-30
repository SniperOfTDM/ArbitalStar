// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.queue.QueueItem
import com.sniperoftdm.arbitalstar.queue.RepeatMode as QueueRepeatMode
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor
import com.sniperoftdm.arbitalstar.ui.viewmodel.SleepTimerState

@Composable
internal fun TrackMetadataHeader(
    item: QueueItem,
    isFavorite: Boolean,
    sleepTimer: SleepTimerState,
    artworkLoader: ArtworkLoader,
    onOpenWheel: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.15f else 1f,
        animationSpec = spring(stiffness = 420f, dampingRatio = 0.52f),
        label = "favHeartScale"
    )

    AnimatedContent(
        targetState = item,
        transitionSpec = {
            (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 6 }) togetherWith
                (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 8 })
        },
        label = "trackMetadata"
    ) { active ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Row 1: Left-aligned bold Track Title (tappable -> Wheel) + Heart Favorite icon on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val wheelHidden = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS &&
                    LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
                Text(
                    text = active.track.title,
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    lineHeight = 27.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !wheelHidden,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenWheel
                        )
                )

                // Heart Favorite Button (adds/removes from dedicated "Favorites" playlist)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = heartScale
                            scaleY = heartScale
                        }
                        .clip(CircleShape)
                        .background(if (isFavorite) Color(0x26FF3B6B) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AppIcons.Heart(
                        filled = isFavorite,
                        color = if (isFavorite) Color(0xFFFF3B6B) else GlassClayTokens.TextSecondary,
                        size = 22.dp
                    )
                }
            }

            // Row 2: Tappable Artist Name -> navigates directly to Artist's own page in Library
            Text(
                text = active.track.artistName,
                color = GlassClayTokens.TextSecondary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenArtist)
                    .padding(vertical = 1.dp)
            )

            // Row 3: Low-profile smoked-glass album pill aligned cleanly below artist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (active.track.albumName.isNotBlank()) {
                    val albumShape = RoundedCornerShape(999.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 28.dp)
                            .clip(albumShape)
                            .background(Color(0xD8161720))
                            .border(
                                1.dp,
                                Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x12FFFFFF))),
                                albumShape
                            )
                            .clickable(onClick = onOpenAlbum)
                            .padding(start = 10.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = active.track.albumName,
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TrackArtworkBox(
                            track = active.track,
                            artworkLoader = artworkLoader,
                            shape = RoundedCornerShape(999.dp),
                            borderWidth = 0.7.dp,
                            borderColor = Color(0x36FFFFFF),
                            modifier = Modifier.size(width = 22.dp, height = 16.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                if (sleepTimer.isActive) {
                    MicroDspChip(
                        label = if (sleepTimer.stopAfterCurrentTrack) "END" else formatDurationMs(sleepTimer.remainingMs),
                        active = true,
                        accent = Color(0xFFFFB020),
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }
}

@Composable
internal fun MicroDspChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) accent.copy(alpha = 0.18f) else Color(0x10FFFFFF))
            .border(0.9.dp, if (active) accent.copy(alpha = 0.55f) else Color(0x1EFFFFFF), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (active) accent else GlassClayTokens.TextMuted)
        )
        Text(
            text = label,
            color = if (active) accent else GlassClayTokens.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun PlaybackControlsRow(
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: QueueRepeatMode,
    accent: Color,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val morphProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 190),
        label = "playPauseMorph"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClayCircleButton(
            onClick = onToggleShuffle,
            size = 48.dp,
            isActive = shuffleEnabled,
            contentDescription = "Shuffle"
        ) {
            AppIcons.Shuffle(
                color = if (shuffleEnabled) accent else GlassClayTokens.TextSecondary,
                size = 20.dp
            )
        }

        ClayCircleButton(
            onClick = onPrevious,
            size = 56.dp,
            contentDescription = "Previous track"
        ) {
            AppIcons.Previous(color = GlassClayTokens.TextPrimary, size = 23.dp)
        }

        // Warm-glow center Play / Pause button with auto-contrast on dynamic accents
        val playIconColor = adaptiveOnAccentColor(accent)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.drawBehind {
                val glowR = size.maxDimension * 0.85f
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = if (isPlaying) 0.36f else 0.18f),
                            0.55f to accent.copy(alpha = if (isPlaying) 0.12f else 0.05f),
                            1.0f to Color.Transparent
                        ),
                        center = center,
                        radius = glowR
                    ),
                    radius = glowR,
                    center = center
                )
            }
        ) {
            ClayCircleButton(
                onClick = onTogglePlay,
                size = 78.dp,
                isAccent = true,
                isActive = isPlaying,
                contentDescription = if (isPlaying) "Pause" else "Play"
            ) {
                AppIcons.PlayPauseMorph(
                    progress = morphProgress,
                    color = playIconColor,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        ClayCircleButton(
            onClick = onNext,
            size = 56.dp,
            contentDescription = "Next track"
        ) {
            AppIcons.Next(color = GlassClayTokens.TextPrimary, size = 23.dp)
        }

        val repeatActive = repeatMode != QueueRepeatMode.OFF
        ClayCircleButton(
            onClick = onCycleRepeat,
            size = 48.dp,
            isActive = repeatActive,
            contentDescription = "Repeat mode"
        ) {
            AppIcons.Repeat(
                color = if (repeatActive) accent else GlassClayTokens.TextSecondary,
                mode = repeatMode,
                size = 20.dp
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun PlaybackControlsRowPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        PlaybackControlsRow(
            isPlaying = true,
            shuffleEnabled = true,
            repeatMode = QueueRepeatMode.ALL,
            accent = Color(0xFFEAB884),
            onToggleShuffle = {},
            onPrevious = {},
            onTogglePlay = {},
            onNext = {},
            onCycleRepeat = {}
        )
    }
}
