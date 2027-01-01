// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.export

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.export.ExportRenderConfig
import com.sniperoftdm.arbitalstar.export.ExportUiState
import com.sniperoftdm.arbitalstar.export.ManualPathMath
import com.sniperoftdm.arbitalstar.export.OfflineExportService
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayCircleButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full Custom Render Screen (Stage 2.2) hosting all 7 collapsible sections in order.
 * All changes are export-local and never alter live playback settings (except temporary
 * 5-second manual-path preview which restores live position on finish/exit).
 */
@Composable
fun ExportRenderScreen(
    playbackViewModel: PlaybackViewModel,
    exportService: OfflineExportService,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val accent = LocalArtworkPalette.current.accent
    val scope = rememberCoroutineScope()

    val track = currentItem?.track

    // Export-local configuration initialized once from live snapshot
    var config by remember(track?.id) {
        mutableStateOf(
            ExportRenderConfig.fromLiveSnapshot(
                settings = appSettings,
                trackTitle = track?.title ?: "Track",
                isHrtfEnabled = isHrtfEnabled
            )
        )
    }

    // Track which of the 7 collapsible sections are open (Preset, Output, Render open by default)
    val expandedMap = remember {
        mutableStateMapOf(
            ExportSection.PRESET_AND_HYBRID to true,
            ExportSection.MOVEMENT to false,
            ExportSection.SPEED_AND_PITCH to false,
            ExportSection.SWITCHES to false,
            ExportSection.HEAD_MODEL to false,
            ExportSection.OUTPUT to true,
            ExportSection.RENDER to true
        )
    }

    var exportState by remember { mutableStateOf<ExportUiState>(ExportUiState.Idle) }
    var renderJob by remember { mutableStateOf<Job?>(null) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var previewProgress by remember { mutableStateOf<Float?>(null) }
    var showExportGuide by remember { mutableStateOf(false) }

    val availablePacks = remember(playbackViewModel.extensionsManager) {
        buildList<Pair<String, String?>> {
            add("MIT KEMAR (DF-EQ)" to null)
            playbackViewModel.extensionsManager.listInstalledHrtfPacks().forEach { pack ->
                val path = playbackViewModel.extensionsManager.installedPackPath(pack.id)
                if (path != null) add(pack.name to path)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewJob?.cancel()
            playbackViewModel.stopAuditionSweep()
            if (renderJob?.isActive == true) {
                exportService.cancelActiveExport()
                renderJob?.cancel()
            }
        }
    }

    fun startManualPathPreview5s() {
        val pts = config.manualPathPoints
        if (pts.isEmpty()) {
            Toast.makeText(context, "Draw a curve on the grid first", Toast.LENGTH_SHORT).show()
            return
        }
        previewJob?.cancel()
        previewJob = scope.launch {
            playbackViewModel.ensureAudioPlayingForAudition()
            val totalMs = 5_000L
            val stepMs = 40L
            var elapsed = 0L
            while (elapsed <= totalMs) {
                val frac = elapsed.toFloat() / totalMs.toFloat()
                previewProgress = frac
                val (az, el) = ManualPathMath.evaluate(
                    points = pts,
                    elapsedSec = frac * config.manualPathDurationSec,
                    durationSec = config.manualPathDurationSec,
                    loop = config.manualPathLoop
                )
                playbackViewModel.setSpatialSourceSpherical(az, el, 1.5f)
                delay(stepMs)
                elapsed += stepMs
            }
            previewProgress = null
            playbackViewModel.setSpatialSourceSpherical(0f, 0f, 1.5f)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGradientBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClayCircleButton(
                    onClick = {
                        renderJob?.cancel()
                        exportService.cancelActiveExport()
                        onNavigateBack()
                    },
                    size = 38.dp,
                    contentDescription = "Back"
                ) {
                    AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 17.dp)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Export 8D Audio",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = track?.title ?: "No track selected",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (track != null) {
                    ClayButton(
                        onClick = {
                            config = ExportRenderConfig.fromLiveSnapshot(
                                settings = appSettings,
                                trackTitle = track.title,
                                isHrtfEnabled = isHrtfEnabled
                            )
                            Toast.makeText(context, "Reset to live playback settings", Toast.LENGTH_SHORT).show()
                        },
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (track == null) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Select a track first to export 8D audio.", color = GlassClayTokens.TextSecondary)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Collapsible plain-language Export Guide
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showExportGuide = !showExportGuide },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "How 8D Export Works",
                                        color = GlassClayTokens.TextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Creates a stereo file that sounds 8D on any headphones or music app.",
                                        color = GlassClayTokens.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = if (showExportGuide) "Hide ▲" else "Guide ▼",
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            AnimatedVisibility(
                                visible = showExportGuide,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "• Exact same engine as live playback — changes here only apply to this exported file, never your live settings.",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                    Text(
                                        text = "• Presets & Blend: Pick one of 5 rooms or tap ✦ Blend to mix any two rooms with one slider.",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                    Text(
                                        text = "• Formats: WAV is uncompressed lossless (largest). FLAC is lossless and ~40% smaller. M4A (AAC) is compact for sharing with selectable bitrate (up to 48 kHz).",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                    Text(
                                        text = "• Saved to Music/ArbitalStar Exports along with a .json recipe file so any render can be reproduced later.",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    // 1. Preset & Hybrid
                    CollapsibleExportSectionCard(
                        section = ExportSection.PRESET_AND_HYBRID,
                        summary = "${config.preset.name} · ${config.preset.tooltip}",
                        expanded = expandedMap[ExportSection.PRESET_AND_HYBRID] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.PRESET_AND_HYBRID] = !(expandedMap[ExportSection.PRESET_AND_HYBRID] ?: false)
                        }
                    ) {
                        Section1PresetHybridContent(
                            config = config,
                            customPresets = appSettings.customSpatialPresets,
                            trackTitle = track.title,
                            accent = accent,
                            onUpdateConfig = { config = it },
                            onSaveCustomPreset = { playbackViewModel.settingsStore.saveCustomSpatialPreset(it) }
                        )
                    }

                    // 2. Movement
                    CollapsibleExportSectionCard(
                        section = ExportSection.MOVEMENT,
                        summary = "${config.motionMode.plainLabel} · ${config.motionSpeedDegPerSec.toInt()}°/s",
                        expanded = expandedMap[ExportSection.MOVEMENT] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.MOVEMENT] = !(expandedMap[ExportSection.MOVEMENT] ?: false)
                        }
                    ) {
                        Section2MovementContent(
                            config = config,
                            previewProgress = previewProgress,
                            accent = accent,
                            onUpdateConfig = { config = it },
                            onPreviewManualPath5s = { startManualPathPreview5s() }
                        )
                    }

                    // 3. Speed & Pitch
                    CollapsibleExportSectionCard(
                        section = ExportSection.SPEED_AND_PITCH,
                        summary = "%.2f× · %+d st · %s".format(
                            config.playbackSpeed,
                            config.pitchSemitones.toInt(),
                            if (config.pitchLockedWsola) "Pitch locked" else "Vinyl speed"
                        ),
                        expanded = expandedMap[ExportSection.SPEED_AND_PITCH] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.SPEED_AND_PITCH] = !(expandedMap[ExportSection.SPEED_AND_PITCH] ?: false)
                        }
                    ) {
                        Section3SpeedPitchContent(
                            config = config,
                            accent = accent,
                            onUpdateConfig = { config = it }
                        )
                    }

                    // 4. Switches (export-local only!)
                    CollapsibleExportSectionCard(
                        section = ExportSection.SWITCHES,
                        summary = "Override any 8D switch for this export only",
                        expanded = expandedMap[ExportSection.SWITCHES] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.SWITCHES] = !(expandedMap[ExportSection.SWITCHES] ?: false)
                        }
                    ) {
                        Section4SwitchesContent(
                            config = config,
                            accent = accent,
                            onUpdateConfig = { config = it }
                        )
                    }

                    // 5. Head model
                    CollapsibleExportSectionCard(
                        section = ExportSection.HEAD_MODEL,
                        summary = "${config.hrtfPackName} · Ear ${config.earProfile.shortLabel}",
                        expanded = expandedMap[ExportSection.HEAD_MODEL] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.HEAD_MODEL] = !(expandedMap[ExportSection.HEAD_MODEL] ?: false)
                        }
                    ) {
                        Section5HeadModelContent(
                            config = config,
                            availablePacks = availablePacks,
                            accent = accent,
                            onUpdateConfig = { config = it }
                        )
                    }

                    // 6. Output
                    CollapsibleExportSectionCard(
                        section = ExportSection.OUTPUT,
                        summary = "${config.outputFormat.label} · ${config.outputSampleRate / 1000.0} kHz · ~%.1f MB".format(
                            config.estimateOutputSizeMb(track.durationMs)
                        ),
                        expanded = expandedMap[ExportSection.OUTPUT] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.OUTPUT] = !(expandedMap[ExportSection.OUTPUT] ?: false)
                        }
                    ) {
                        Section6OutputContent(
                            config = config,
                            trackDurationMs = track.durationMs,
                            isFormatAvailable = { exportService.isFormatAvailableOnDevice(it) },
                            accent = accent,
                            onUpdateConfig = { config = it }
                        )
                    }

                    // 7. Render
                    CollapsibleExportSectionCard(
                        section = ExportSection.RENDER,
                        summary = "Offline exact-DSP render & share",
                        expanded = expandedMap[ExportSection.RENDER] == true,
                        accent = accent,
                        onToggle = {
                            expandedMap[ExportSection.RENDER] = !(expandedMap[ExportSection.RENDER] ?: false)
                        }
                    ) {
                        Section7RenderContent(
                            config = config,
                            trackDurationMs = track.durationMs,
                            exportState = exportState,
                            accent = accent,
                            onRender = {
                                renderJob?.cancel()
                                exportState = ExportUiState.Rendering(0.02f, "Opening source audio…")
                                renderJob = scope.launch {
                                    exportState = try {
                                        exportService.exportTrack(
                                            sourceUri = track.contentUri,
                                            sourceFilePath = track.filePath,
                                            config = config,
                                            onProgress = { p, msg ->
                                                exportState = ExportUiState.Rendering(p, msg)
                                            }
                                        )
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        ExportUiState.Failed(
                                            t.message?.takeIf { it.isNotBlank() } ?: "Render failed unexpectedly."
                                        )
                                    }
                                }
                            },
                            onCancel = {
                                exportService.cancelActiveExport()
                                renderJob?.cancel()
                                exportState = ExportUiState.Idle
                            },
                            onPlayExported = { completed ->
                                val playUri = completed.contentUri?.let(Uri::parse)
                                    ?: File(completed.outputFilePath).takeIf { it.isFile }?.let(Uri::fromFile)
                                if (playUri != null) {
                                    playbackViewModel.playPickedAudioUris(context, listOf(playUri))
                                    onNavigateBack()
                                } else {
                                    Toast.makeText(context, "Saved in ${completed.displayLocation}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onShareExported = { completed ->
                                val shareUri = completed.contentUri?.let(Uri::parse)
                                if (shareUri != null) {
                                    runCatching {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = completed.mimeType
                                            putExtra(Intent.EXTRA_STREAM, shareUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share 8D Audio"))
                                    }.onFailure {
                                        Toast.makeText(context, "Saved in ${completed.displayLocation}", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Saved in ${completed.displayLocation}", Toast.LENGTH_LONG).show()
                                }
                            },
                            onOpenFolder = { completed ->
                                runCatching {
                                    context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                                }.onFailure {
                                    Toast.makeText(context, "Saved in ${completed.displayLocation}", Toast.LENGTH_LONG).show()
                                }
                                Toast.makeText(context, "Saved in ${completed.displayLocation}", Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                }
            }
        }
    }
}
