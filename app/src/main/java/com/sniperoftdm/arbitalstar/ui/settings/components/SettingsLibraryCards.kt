// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.extractors.BackgroundWaveformParseState
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.viewmodel.BatchLyricsState

private val SHORT_CLIP_FILTER_OPTIONS = listOf(0 to "Off", 15 to "15s", 30 to "30s", 60 to "60s", 90 to "90s")

@Composable
internal fun BatchAutoLyricsCard(
    batchLyrics: BatchLyricsState,
    accent: Color,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Auto-Fetch All Lyrics",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            batchLyrics.isRunning ->
                                "Checking ${batchLyrics.processed}/${batchLyrics.total} · ${batchLyrics.found} fetched"
                            batchLyrics.finishedSummary != null ->
                                batchLyrics.finishedSummary
                            else ->
                                "Download synced [mm:ss.xx] lyrics from LRCLib for every song missing them."
                        },
                        color = if (batchLyrics.isRunning || batchLyrics.finishedSummary != null) accent else GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (batchLyrics.isRunning) onCancel() else onStart()
                    },
                    isAccent = !batchLyrics.isRunning,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (batchLyrics.isRunning) "Stop" else "Auto Lyrics",
                        color = if (batchLyrics.isRunning) GlassClayTokens.Danger else GlassClayTokens.TextOnAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (batchLyrics.isRunning && batchLyrics.total > 0) {
                val frac = (batchLyrics.processed.toFloat() / batchLyrics.total.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x22FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                        )
                    }
                    if (batchLyrics.currentTitle.isNotBlank()) {
                        Text(
                            text = "Scanning: ${batchLyrics.currentTitle}",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BatchAutoWaveformsCard(
    batchWaveforms: BackgroundWaveformParseState,
    accent: Color,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onClearSaved: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Auto-Parse Track Bars",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            batchWaveforms.isRunning ->
                                "Parsing ${batchWaveforms.processed}/${batchWaveforms.total} · ${batchWaveforms.parsed} saved"
                            batchWaveforms.finishedSummary != null ->
                                batchWaveforms.finishedSummary
                            else ->
                                "Pre-analyze & permanently store adaptive acoustic bars (~156 B/song) for instant loading."
                        },
                        color = if (batchWaveforms.isRunning || batchWaveforms.finishedSummary != null) accent else GlassClayTokens.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                ClayButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (batchWaveforms.isRunning) onCancel() else onStart()
                    },
                    isAccent = !batchWaveforms.isRunning,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (batchWaveforms.isRunning) "Stop" else "Auto Parse",
                        color = if (batchWaveforms.isRunning) GlassClayTokens.Danger else GlassClayTokens.TextOnAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (batchWaveforms.isRunning && batchWaveforms.total > 0) {
                val frac = (batchWaveforms.processed.toFloat() / batchWaveforms.total.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x22FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                        )
                    }
                    if (batchWaveforms.currentTitle.isNotBlank()) {
                        Text(
                            text = "Parsing in background: ${batchWaveforms.currentTitle}",
                            color = GlassClayTokens.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            val wfStats = batchWaveforms.persistedStats
            if (!batchWaveforms.isRunning && wfStats.count > 0) {
                val kb = (wfStats.totalBytes / 1024f)
                val sizeText = if (kb >= 1024f) {
                    String.format("%.1f MB", kb / 1024f)
                } else {
                    String.format("%.1f KB", kb.coerceAtLeast(0.1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${wfStats.count} bars saved · $sizeText on disk",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    )
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClearSaved()
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Clear",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HideShortClipsCard(
    minTrackDurationSec: Int,
    accent: Color,
    onSelectMinDurationSec: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Hide Short Audio Clips",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (minTrackDurationSec <= 0) {
                        "Showing all tracks in Library"
                    } else {
                        "Hiding voice notes & clips shorter than ${minTrackDurationSec}s"
                    },
                    color = if (minTrackDurationSec > 0) accent else GlassClayTokens.TextSecondary,
                    fontSize = 12.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SHORT_CLIP_FILTER_OPTIONS.forEach { (sec, label) ->
                    val selected = minTrackDurationSec == sec
                    ClayButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMinDurationSec(sec)
                        },
                        isAccent = selected,
                        cornerRadius = if (selected) 13.dp else 999.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun HideShortClipsCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        HideShortClipsCard(
            minTrackDurationSec = 30,
            accent = Color(0xFFEAB884),
            onSelectMinDurationSec = {}
        )
    }
}
