// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.AppUpdateInfo
import com.sniperoftdm.arbitalstar.app.AppUpdateState
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import java.util.Locale

/**
 * Compact clickable floating top pill (Dynamic Island style in Liquid Glass, frosted neon pill in Glass-Clay)
 * shown whenever a new app update is available, downloading, or verified & ready to install.
 */
@Composable
fun UpdateStatusBanner(
    state: AppUpdateState,
    dismissed: Boolean,
    onOpenSheet: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val accent = LocalArtworkPalette.current.accent

    val bannerData: Triple<String, Color, Boolean>? = when (state) {
        is AppUpdateState.ReadyToInstall -> Triple(
            "Update v${state.info.versionName} ready · Tap to install",
            IosGlassTokens.Green,
            true
        )
        is AppUpdateState.NeedsInstallPermission -> Triple(
            "Allow install permission for v${state.info.versionName}",
            Color(0xFFFFB020),
            true
        )
        is AppUpdateState.Available -> Triple(
            if (state.waitingForWifi) "Update v${state.info.versionName} · Waiting for Wi-Fi"
            else "Update v${state.info.versionName} available · Tap",
            accent,
            true
        )
        is AppUpdateState.Downloading -> {
            val pct = (state.progress * 100f).toInt()
            Triple("Downloading v${state.info.versionName} · $pct%", accent, false)
        }
        else -> null
    }

    val visible = bannerData != null && !dismissed

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { -it },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it },
        modifier = modifier
    ) {
        val (label, dotColor, canDismiss) = bannerData ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isLiquid) Color(0xF50A0A0D) else Color(0xEA0C1222))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isLiquid) 0.24f else 0.18f),
                            dotColor.copy(alpha = 0.34f)
                        )
                    ),
                    shape = CircleShape
                )
                .clickable(onClick = onOpenSheet)
                .padding(start = 14.dp, end = if (canDismiss) 8.dp else 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (canDismiss) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Full dual-themed modal sheet displaying GitHub Release notes, download progress,
 * signature verification status, permission guidance, and install actions.
 */
@Composable
fun AppUpdateSheet(
    state: AppUpdateState,
    currentVersionName: String,
    onDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val accent = LocalArtworkPalette.current.accent

    val info: AppUpdateInfo? = when (state) {
        is AppUpdateState.Available -> state.info
        is AppUpdateState.Downloading -> state.info
        is AppUpdateState.ReadyToInstall -> state.info
        is AppUpdateState.NeedsInstallPermission -> state.info
        is AppUpdateState.Installing -> state.info
        is AppUpdateState.Error -> state.info
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.66f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        val sheetShape = RoundedCornerShape(
            topStart = if (isLiquid) IosGlassTokens.SheetRadius else 28.dp,
            topEnd = if (isLiquid) IosGlassTokens.SheetRadius else 28.dp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
                .background(if (isLiquid) IosGlassTokens.Card else GlassClayTokens.GlassBgSheet)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isLiquid) 0.22f else 0.16f),
                            Color.Transparent
                        )
                    ),
                    shape = sheetShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Handle pill
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            )

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = info?.title?.ifBlank { "ArbitalStar v${info.versionName}" } ?: "App Update",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (info != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "v$currentVersionName → v${info.versionName}",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            if (info.apkSizeBytes > 0L) {
                                Text(
                                    text = "· ${formatUpdateBytes(info.apkSizeBytes)}",
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            // Release notes card
            if (info != null && info.releaseNotes.isNotBlank()) {
                val cleanedNotes = remember(info.releaseNotes) { formatReleaseNotes(info.releaseNotes) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isLiquid) IosGlassTokens.Raised.copy(alpha = 0.65f) else Color(0x66060B18))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "WHAT'S NEW",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = cleanedNotes,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            // State-specific progress / notice
            when (state) {
                is AppUpdateState.Downloading -> {
                    val pct = (state.progress * 100f).toInt()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Downloading APK…",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${formatUpdateBytes(state.bytesDownloaded)} / ${formatUpdateBytes(state.totalBytes)} ($pct%)",
                                color = accent,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(state.progress.coerceAtLeast(0.02f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                        }
                    }
                }

                is AppUpdateState.ReadyToInstall -> {
                    Text(
                        text = "APK verified against ArbitalStar's signing certificate and ready to install.",
                        color = IosGlassTokens.Green,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                is AppUpdateState.NeedsInstallPermission -> {
                    Text(
                        text = "Grant \"Install unknown apps\" for ArbitalStar once in Android settings. Installation will resume automatically when you return.",
                        color = Color(0xFFFFB020),
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }

                is AppUpdateState.Installing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = accent,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Preparing Android installer…",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                is AppUpdateState.Available -> {
                    if (state.waitingForWifi) {
                        Text(
                            text = "Auto-download is set to Wi-Fi Only. Connect to Wi-Fi or tap Download below.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                is AppUpdateState.Error -> {
                    Text(
                        text = state.message,
                        color = IosGlassTokens.Red,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }

                else -> Unit
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (state) {
                    is AppUpdateState.Available -> {
                        ClayButton(
                            onClick = { onSkipVersion(state.info.versionName) },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Text("Skip", color = GlassClayTokens.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Text("Later", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = { onDownload(state.info) },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = "Download",
                                color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    is AppUpdateState.Downloading -> {
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text("Background", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = onCancelDownload,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text("Cancel", color = IosGlassTokens.Red, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text("Later", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = onInstallNow,
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = "Install Now",
                                color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    is AppUpdateState.NeedsInstallPermission -> {
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text("Later", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = onRequestInstallPermission,
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = "Allow & Install",
                                color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    is AppUpdateState.Error -> {
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Text("Close", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = {
                                if (state.info != null) onDownload(state.info) else onRetryCheck()
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = "Retry",
                                color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    else -> {
                        Spacer(modifier = Modifier.weight(1f))
                        ClayButton(
                            onClick = onDismiss,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text("Close", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

fun formatUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
    else String.format(Locale.US, "%.0f KB", bytes.toDouble() / 1024.0)
}

private fun formatReleaseNotes(raw: String): String = raw
    .lines()
    .map { line ->
        line.trimEnd()
            .replace(Regex("^#{1,6}\\s+"), "")
            .replace("**", "")
            .replace("`", "")
            .replace(Regex("^[-*]\\s+"), "• ")
    }
    .filterNot { it == "---" }
    .joinToString("\n")
    .trim()
