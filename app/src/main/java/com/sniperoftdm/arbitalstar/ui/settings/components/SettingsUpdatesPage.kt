// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.AppUpdateState
import com.sniperoftdm.arbitalstar.app.UpdateCheckInterval
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.IosSegmentedPill
import com.sniperoftdm.arbitalstar.ui.common.formatUpdateBytes
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor

@Immutable
internal data class AppUpdatesCallbacks(
    val onOpenUpdateSheet: () -> Unit,
    val onCheckNow: () -> Unit,
    val onSetAutoCheck: (Boolean) -> Unit,
    val onSetCheckInterval: (UpdateCheckInterval) -> Unit,
    val onSetAutoDownload: (Boolean) -> Unit,
    val onSetAutoDownloadWifiOnly: (Boolean) -> Unit,
    val onSetAutoInstall: (Boolean) -> Unit
)

@Composable
internal fun AppUpdatesCard(
    currentVersionName: String,
    updateState: AppUpdateState,
    settings: AppSettings,
    isLiquidGlass: Boolean,
    accent: Color,
    callbacks: AppUpdatesCallbacks
) {
    val haptic = LocalHapticFeedback.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "APP UPDATES",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "ArbitalStar v$currentVersionName",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val statusLine = when (val st = updateState) {
                        is AppUpdateState.Checking -> "Checking GitHub Releases…"
                        is AppUpdateState.UpToDate -> "Up to date · Checked just now"
                        is AppUpdateState.Available ->
                            if (st.waitingForWifi) "v${st.info.versionName} available · Waiting for Wi-Fi"
                            else "v${st.info.versionName} available (${formatUpdateBytes(st.info.apkSizeBytes)})"
                        is AppUpdateState.Downloading ->
                            "Downloading v${st.info.versionName} · ${(st.progress * 100f).toInt()}%"
                        is AppUpdateState.ReadyToInstall ->
                            "v${st.info.versionName} verified & ready to install"
                        is AppUpdateState.NeedsInstallPermission ->
                            "Allow install permission to finish v${st.info.versionName}"
                        is AppUpdateState.Installing ->
                            "Launching Android installer for v${st.info.versionName}…"
                        is AppUpdateState.Error -> st.message
                        is AppUpdateState.Idle ->
                            if (settings.lastUpdateCheckMs > 0L) "GitHub Releases · Auto-check ${settings.updateCheckInterval.label}"
                            else "Check GitHub Releases for new versions"
                    }
                    val statusColor = when (updateState) {
                        is AppUpdateState.ReadyToInstall, is AppUpdateState.UpToDate -> IosGlassTokens.Green
                        is AppUpdateState.Error -> IosGlassTokens.Red
                        is AppUpdateState.Available, is AppUpdateState.Downloading -> accent
                        else -> GlassClayTokens.TextSecondary
                    }
                    Text(
                        text = statusLine,
                        color = statusColor,
                        fontSize = 11.5.sp
                    )
                }

                when (val st = updateState) {
                    is AppUpdateState.Checking, is AppUpdateState.Installing -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = accent,
                            strokeWidth = 2.dp
                        )
                    }
                    is AppUpdateState.ReadyToInstall, is AppUpdateState.NeedsInstallPermission -> {
                        ClayButton(
                            onClick = callbacks.onOpenUpdateSheet,
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Install",
                                color = adaptiveOnAccentColor(accent),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    is AppUpdateState.Available, is AppUpdateState.Downloading -> {
                        ClayButton(
                            onClick = callbacks.onOpenUpdateSheet,
                            isAccent = st is AppUpdateState.Available,
                            isHighlighted = st is AppUpdateState.Downloading,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (st is AppUpdateState.Available) "View" else "Progress",
                                color = if (st is AppUpdateState.Available) {
                                    adaptiveOnAccentColor(accent)
                                } else accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    else -> {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                callbacks.onCheckNow()
                            },
                            isHighlighted = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Check Now",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Inline progress bar while downloading
            val dl = updateState as? AppUpdateState.Downloading
            if (dl != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(dl.progress.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }

            // Auto-Check toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Auto-Check Updates",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Check GitHub Releases in the background when online",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                ClayToggleSwitch(
                    checked = settings.autoCheckUpdates,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        callbacks.onSetAutoCheck(enabled)
                    }
                )
            }

            // Customizable check interval (1h / 6h / 12h / 24h / 7d)
            AnimatedVisibility(
                visible = settings.autoCheckUpdates,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "CHECK INTERVAL",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    val intervals = UpdateCheckInterval.entries
                    if (isLiquidGlass) {
                        IosSegmentedPill(
                            labels = intervals.map { it.label },
                            selectedIndex = intervals.indexOf(settings.updateCheckInterval).coerceAtLeast(0),
                            onSelect = { idx ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                callbacks.onSetCheckInterval(intervals[idx])
                            },
                            height = 38.dp
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            intervals.forEach { interval ->
                                val selected = settings.updateCheckInterval == interval
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) accent.copy(alpha = 0.20f)
                                            else Color.White.copy(alpha = 0.06f)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) accent.copy(alpha = 0.65f)
                                            else Color.White.copy(alpha = 0.10f),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            callbacks.onSetCheckInterval(interval)
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = interval.label,
                                        color = if (selected) accent else GlassClayTokens.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Auto-Download toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Auto-Download APK",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Fetch & verify new releases automatically when found",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                ClayToggleSwitch(
                    checked = settings.autoDownloadUpdates,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        callbacks.onSetAutoDownload(enabled)
                    }
                )
            }

            // Wi-Fi Only sub-toggle
            AnimatedVisibility(
                visible = settings.autoDownloadUpdates,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Auto-Download on Wi-Fi Only",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Skip mobile data and wait for an unmetered network",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    ClayToggleSwitch(
                        checked = settings.autoDownloadWifiOnly,
                        onCheckedChange = { wifiOnly ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onSetAutoDownloadWifiOnly(wifiOnly)
                        }
                    )
                }
            }

            // Auto-Install Prompt toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Auto-Prompt Install",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Open Android installer right after download finishes (off = top pill alert)",
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                ClayToggleSwitch(
                    checked = settings.autoInstallUpdates,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        callbacks.onSetAutoInstall(enabled)
                    }
                )
            }
        }
    }
}

@Composable
internal fun SpatialQuickGuideReplayCard(
    accent: Color,
    onReplayGuide: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "3-Step Spatial Quick Guide",
                    color = GlassClayTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Replay the headphones, 3D orb & Stereo A/B intro anytime.",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            ClayButton(
                onClick = onReplayGuide,
                isHighlighted = true,
                cornerRadius = 999.dp,
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "Replay",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0F)
@Composable
private fun SpatialQuickGuideReplayCardPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        SpatialQuickGuideReplayCard(accent = Color(0xFFEAB884), onReplayGuide = {})
    }
}
