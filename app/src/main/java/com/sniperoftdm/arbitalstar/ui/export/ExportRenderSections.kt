// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.export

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.export.ExportLoudnessMode
import com.sniperoftdm.arbitalstar.export.ExportOutputFormat
import com.sniperoftdm.arbitalstar.export.ExportRenderConfig
import com.sniperoftdm.arbitalstar.export.ExportRoomTailMode
import com.sniperoftdm.arbitalstar.export.ExportUiState
import com.sniperoftdm.arbitalstar.spatial.presets.HeightSwayLevel
import com.sniperoftdm.arbitalstar.spatial.presets.HybridSelectionSource
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClaySlider
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.labels.PlainSwitchTitleWithInfo
import com.sniperoftdm.arbitalstar.ui.labels.PlainSwitchToggleRow
import com.sniperoftdm.arbitalstar.ui.labels.SwitchId
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor
import kotlin.math.roundToInt

/**
 * Exact 7 collapsible sections of the Custom Render screen (Stage 2.2), in order.
 */
enum class ExportSection(val number: Int, val title: String) {
    PRESET_AND_HYBRID(1, "Preset & Hybrid"),
    MOVEMENT(2, "Movement"),
    SPEED_AND_PITCH(3, "Speed & Pitch"),
    SWITCHES(4, "Switches"),
    HEAD_MODEL(5, "Head model"),
    OUTPUT(6, "Output"),
    RENDER(7, "Render")
}

@Composable
internal fun CollapsibleExportSectionCard(
    section: ExportSection,
    summary: String,
    expanded: Boolean,
    accent: Color,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggle)
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${section.number}. ${section.title}",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = summary,
                        color = GlassClayTokens.TextMuted,
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = if (expanded) "Hide ▲" else "Edit ▼",
                    color = accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun Section1PresetHybridContent(
    config: ExportRenderConfig,
    customPresets: List<SpatialPreset>,
    trackTitle: String,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit,
    onSaveCustomPreset: (SpatialPreset) -> Unit
) {
    var blendMode by remember(config.isHybridBlend) { mutableStateOf(config.isHybridBlend) }
    var presetA by remember { mutableStateOf(SpatialPreset.CLUB) }
    var presetB by remember { mutableStateOf(SpatialPreset.HALL) }
    var blendPct by remember { mutableFloatStateOf(50f) }
    var motionSrc by remember { mutableStateOf(HybridSelectionSource.FROM_A) }
    var headSrc by remember { mutableStateOf(HybridSelectionSource.FROM_A) }
    var wallSrc by remember { mutableStateOf(HybridSelectionSource.FROM_A) }

    val allPresets = remember(customPresets) { SpatialPreset.BUILT_IN + customPresets }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .edgeFadedHorizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        allPresets.forEach { preset ->
            val sel = !blendMode && config.preset.id == preset.id
            ClayButton(
                onClick = {
                    blendMode = false
                    onUpdateConfig(config.applyPreset(preset, trackTitle, hybrid = false))
                },
                isAccent = sel,
                cornerRadius = if (sel) 12.dp else 999.dp,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text(
                    text = preset.name,
                    color = if (sel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        ClayButton(
            onClick = {
                blendMode = !blendMode
                if (blendMode) {
                    val blended = SpatialPreset.blend(presetA, presetB, blendPct, motionSrc, headSrc, wallSrc)
                    onUpdateConfig(config.applyPreset(blended, trackTitle, hybrid = true))
                }
            },
            isAccent = blendMode,
            cornerRadius = if (blendMode) 12.dp else 999.dp,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
        ) {
            Text(
                text = SpatialPreset.BLEND_PILL_LABEL,
                color = if (blendMode) adaptiveOnAccentColor(accent) else accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Text(
        text = if (blendMode) {
            "Two rooms, one slider. Acoustic settings blend smoothly; movement and head model pick from A or B."
        } else {
            config.preset.tooltip
        },
        color = GlassClayTokens.TextSecondary,
        fontSize = 11.5.sp,
        lineHeight = 15.5.sp
    )

    if (blendMode) {
        val applyCurrentBlend = { a: SpatialPreset, b: SpatialPreset, pct: Float, m: HybridSelectionSource, h: HybridSelectionSource, w: HybridSelectionSource ->
            val blended = SpatialPreset.blend(a, b, pct, m, h, w)
            onUpdateConfig(config.applyPreset(blended, trackTitle, hybrid = true))
        }
        PillChoiceRow(
            label = "Preset A",
            options = SpatialPreset.BUILT_IN.map { it.name },
            selectedIndex = SpatialPreset.BUILT_IN.indexOfFirst { it.id == presetA.id }.coerceAtLeast(0),
            accent = accent,
            onSelect = { idx ->
                presetA = SpatialPreset.BUILT_IN[idx]
                applyCurrentBlend(presetA, presetB, blendPct, motionSrc, headSrc, wallSrc)
            }
        )
        PillChoiceRow(
            label = "Preset B",
            options = SpatialPreset.BUILT_IN.map { it.name },
            selectedIndex = SpatialPreset.BUILT_IN.indexOfFirst { it.id == presetB.id }.coerceAtLeast(0),
            accent = accent,
            onSelect = { idx ->
                presetB = SpatialPreset.BUILT_IN[idx]
                applyCurrentBlend(presetA, presetB, blendPct, motionSrc, headSrc, wallSrc)
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Blend (${presetA.name} -> ${presetB.name})", color = GlassClayTokens.TextSecondary, fontSize = 11.5.sp)
            Text("${blendPct.roundToInt()}%", color = accent, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        ClaySlider(
            value = blendPct,
            onValueChange = {
                blendPct = it
                applyCurrentBlend(presetA, presetB, it, motionSrc, headSrc, wallSrc)
            },
            valueRange = 0f..100f,
            accentColor = accent
        )
        PillChoiceRow(
            label = "Movement",
            options = HybridSelectionSource.entries.map { it.plainLabel },
            selectedIndex = motionSrc.ordinal,
            accent = accent,
            onSelect = { idx ->
                motionSrc = HybridSelectionSource.entries[idx]
                applyCurrentBlend(presetA, presetB, blendPct, motionSrc, headSrc, wallSrc)
            }
        )
        PillChoiceRow(
            label = "Head model",
            options = listOf(HybridSelectionSource.FROM_A.plainLabel, HybridSelectionSource.FROM_B.plainLabel),
            selectedIndex = if (headSrc == HybridSelectionSource.FROM_B) 1 else 0,
            accent = accent,
            onSelect = { idx ->
                headSrc = if (idx == 1) HybridSelectionSource.FROM_B else HybridSelectionSource.FROM_A
                applyCurrentBlend(presetA, presetB, blendPct, motionSrc, headSrc, wallSrc)
            }
        )
        ClayButton(
            onClick = {
                val custom = SpatialPreset.blend(
                    presetA, presetB, blendPct, motionSrc, headSrc, wallSrc,
                    customName = "My ${presetA.name}-${presetB.name} Mix"
                ).copy(id = "custom_${System.currentTimeMillis()}")
                onSaveCustomPreset(custom)
                onUpdateConfig(config.applyPreset(custom, trackTitle, hybrid = false))
                blendMode = false
            },
            isHighlighted = true,
            cornerRadius = 12.dp,
            contentPadding = PaddingValues(vertical = 9.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Save as custom preset (My ${presetA.name}-${presetB.name} Mix)",
                color = GlassClayTokens.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun Section2MovementContent(
    config: ExportRenderConfig,
    previewProgress: Float?,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit,
    onPreviewManualPath5s: () -> Unit
) {
    Text(
        text = "Choose how the sound moves around your head during the exported track (or leave Off for a steady room).",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
    PlainSwitchTitleWithInfo(switchId = SwitchId.AZIMUTH_ORBIT, accent = accent)
    PillChoiceRow(
        label = null,
        options = PresetMotionMode.entries.map { it.plainLabel },
        selectedIndex = config.motionMode.ordinal,
        accent = accent,
        onSelect = { idx ->
            onUpdateConfig(config.copy(motionMode = PresetMotionMode.entries[idx]))
        }
    )

    if (config.motionMode != PresetMotionMode.OFF && config.motionMode != PresetMotionMode.MANUAL_DRAW) {
        val secPerCircle = 360f / config.motionSpeedDegPerSec.coerceAtLeast(5f)
        PlainSwitchTitleWithInfo(
            switchId = SwitchId.MOTION_RATE,
            accent = accent,
            trailingValue = "${config.motionSpeedDegPerSec.roundToInt()}°/s (${"%.1f".format(secPerCircle)}s)"
        )
        ClaySlider(
            value = config.motionSpeedDegPerSec,
            onValueChange = { onUpdateConfig(config.copy(motionSpeedDegPerSec = it)) },
            valueRange = 5f..360f,
            accentColor = accent
        )

        PillChoiceRow(
            label = "Direction",
            options = listOf("Clockwise (CW)", "Counter-clockwise (CCW)"),
            selectedIndex = if (config.motionCounterClockwise) 1 else 0,
            accent = accent,
            onSelect = { idx -> onUpdateConfig(config.copy(motionCounterClockwise = idx == 1)) }
        )

        PlainSwitchTitleWithInfo(switchId = SwitchId.ELEVATION_BOB, accent = accent)
        PillChoiceRow(
            label = null,
            options = HeightSwayLevel.entries.map { it.plainLabel },
            selectedIndex = config.heightSway.ordinal,
            accent = accent,
            onSelect = { idx -> onUpdateConfig(config.copy(heightSway = HeightSwayLevel.entries[idx])) }
        )
    }

    if (config.motionMode == PresetMotionMode.MANUAL_DRAW) {
        ManualPathEditorPanel(
            points = config.manualPathPoints,
            loop = config.manualPathLoop,
            durationSec = config.manualPathDurationSec,
            resampleIntervalMs = config.manualResampleIntervalMs,
            previewProgress = previewProgress,
            accent = accent,
            onPointsChanged = { pts -> onUpdateConfig(config.copy(manualPathPoints = pts)) },
            onLoopChanged = { lp -> onUpdateConfig(config.copy(manualPathLoop = lp)) },
            onResampleIntervalChanged = { ms -> onUpdateConfig(config.copy(manualResampleIntervalMs = ms)) },
            onPreview5s = onPreviewManualPath5s,
            onReset = { onUpdateConfig(config.copy(manualPathPoints = emptyList())) }
        )
    }

    PlainSwitchToggleRow(
        switchId = SwitchId.GYRO_LOCK,
        checked = config.followHeadGyro,
        accent = accent,
        onCheckedChange = { onUpdateConfig(config.copy(followHeadGyro = it)) }
    )
}

@Composable
internal fun Section3SpeedPitchContent(
    config: ExportRenderConfig,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit
) {
    Text(
        text = "Change playback speed and musical pitch independently. Turn Formant preserve on to keep voices sounding natural.",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
    val speedSwitchId = if (config.pitchLockedWsola) SwitchId.WSOLA else SwitchId.VARISPEED
    PlainSwitchTitleWithInfo(
        switchId = speedSwitchId,
        accent = accent,
        trailingValue = "%.2f×".format(config.playbackSpeed)
    )
    ClaySlider(
        value = config.playbackSpeed,
        onValueChange = { raw ->
            val snapped = (raw * 20f).roundToInt() / 20f
            onUpdateConfig(config.copy(playbackSpeed = snapped.coerceIn(0.5f, 2.0f)))
        },
        valueRange = 0.5f..2.0f,
        accentColor = accent
    )

    PillChoiceRow(
        label = "Pitch mode",
        options = listOf("Changes with speed", "Stays the same"),
        selectedIndex = if (config.pitchLockedWsola) 1 else 0,
        accent = accent,
        onSelect = { idx -> onUpdateConfig(config.copy(pitchLockedWsola = idx == 1)) }
    )

    val semiInt = config.pitchSemitones.roundToInt()
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.PITCH_SHIFT,
        accent = accent,
        trailingValue = "${if (semiInt > 0) "+" else ""}$semiInt st"
    )
    ClaySlider(
        value = config.pitchSemitones,
        onValueChange = { onUpdateConfig(config.copy(pitchSemitones = it.roundToInt().toFloat())) },
        valueRange = -12f..12f,
        accentColor = accent,
        snapZeroThreshold = 0.5f
    )

    PlainSwitchToggleRow(
        switchId = SwitchId.FORMANT_PRESERVE,
        checked = config.formantPreserve,
        accent = accent,
        onCheckedChange = { onUpdateConfig(config.copy(formantPreserve = it)) }
    )
}

@Composable
internal fun Section4SwitchesContent(
    config: ExportRenderConfig,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit
) {
    Text(
        text = "Changes here apply to this export only — live playback stays untouched.",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp
    )

    GroupCaption("SPACE")
    PlainSwitchToggleRow(SwitchId.BASS_ANCHOR, config.bassAnchorEnabled, accent, { onUpdateConfig(config.copy(bassAnchorEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.EARLY_REFLECTION_HRTF, config.earlyReflectionHrtf, accent, { onUpdateConfig(config.copy(earlyReflectionHrtf = it)) })
    PlainSwitchToggleRow(SwitchId.DOPPLER_SHIFT, config.dopplerEnabled, accent, { onUpdateConfig(config.copy(dopplerEnabled = it)) })
    PlainSwitchTitleWithInfo(SwitchId.RT60, accent, trailingValue = "%.2f s".format(config.rt60Seconds))
    ClaySlider(value = config.rt60Seconds, onValueChange = { onUpdateConfig(config.copy(rt60Seconds = it, roomEnabled = it > 0.05f)) }, valueRange = 0f..4.5f, accentColor = accent)
    PlainSwitchTitleWithInfo(SwitchId.DRY_WET, accent, trailingValue = "${(config.dryWetRatio * 100f).roundToInt()}%")
    ClaySlider(value = config.dryWetRatio, onValueChange = { onUpdateConfig(config.copy(dryWetRatio = it, roomEnabled = it > 0.005f)) }, valueRange = 0f..1f, accentColor = accent)
    PlainSwitchTitleWithInfo(SwitchId.AIR_ABSORPTION, accent, trailingValue = "${(config.airAbsorption * 100f).roundToInt()}%")
    ClaySlider(value = config.airAbsorption, onValueChange = { onUpdateConfig(config.copy(airAbsorption = it)) }, valueRange = 0f..1f, accentColor = accent)
    PlainSwitchTitleWithInfo(SwitchId.STEREO_WIDTH, accent, trailingValue = "${config.stereoSpreadDeg.roundToInt()}°")
    ClaySlider(value = config.stereoSpreadDeg, onValueChange = { onUpdateConfig(config.copy(stereoSpreadDeg = it)) }, valueRange = 0f..60f, accentColor = accent)

    GroupCaption("PLAYBACK & DYNAMICS")
    PlainSwitchToggleRow(SwitchId.LIMITER_TRUE_PEAK, config.limiterEnabled, accent, { onUpdateConfig(config.copy(limiterEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.DYNAMIC_LOUDNESS, config.dynamicLoudnessEnabled, accent, { onUpdateConfig(config.copy(dynamicLoudnessEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.DYNAMIC_EQ, config.dynamicEqEnabled, accent, { onUpdateConfig(config.copy(dynamicEqEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.EQUALIZER, config.eqEnabled, accent, { onUpdateConfig(config.copy(eqEnabled = it)) })

    GroupCaption("HEAD MODEL & MONO UPMIX")
    PlainSwitchToggleRow(SwitchId.MONO_TO_3D, config.monoTo3dEnabled, accent, { onUpdateConfig(config.copy(monoTo3dEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.NEAR_FIELD_HRTF, config.nearFieldEnabled, accent, { onUpdateConfig(config.copy(nearFieldEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.ELEVATION_NOTCH, config.elevationNotchEnabled, accent, { onUpdateConfig(config.copy(elevationNotchEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.ELEVATION_EQ, config.elevationEqEnabled, accent, { onUpdateConfig(config.copy(elevationEqEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.FRONT_BACK_EQ, config.frontBackEqEnabled, accent, { onUpdateConfig(config.copy(frontBackEqEnabled = it)) })
    PlainSwitchToggleRow(SwitchId.ENHANCED_ELEVATION, config.enhancedElevationEnabled, accent, { onUpdateConfig(config.copy(enhancedElevationEnabled = it)) })
}

@Composable
internal fun Section5HeadModelContent(
    config: ExportRenderConfig,
    availablePacks: List<Pair<String, String?>>,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit
) {
    Text(
        text = "Pick which ear/head measurement shapes the 3D sound. Tap any ⓘ icon for a plain-English explanation.",
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
    PlainSwitchTitleWithInfo(switchId = SwitchId.HRTF_DATASET, accent = accent, trailingValue = config.hrtfPackName)
    PillChoiceRow(
        label = null,
        options = availablePacks.map { it.first },
        selectedIndex = availablePacks.indexOfFirst { it.first == config.hrtfPackName }.coerceAtLeast(0),
        accent = accent,
        onSelect = { idx ->
            val chosen = availablePacks[idx]
            onUpdateConfig(config.copy(hrtfPackName = chosen.first, hrtfPackPath = chosen.second))
        }
    )

    PlainSwitchTitleWithInfo(switchId = SwitchId.PINNA_SIZE, accent = accent, trailingValue = config.earProfile.shortLabel)
    PillChoiceRow(
        label = null,
        options = HrtfEarProfile.entries.map { it.shortLabel },
        selectedIndex = config.earProfile.ordinal,
        accent = accent,
        onSelect = { idx -> onUpdateConfig(config.copy(earProfile = HrtfEarProfile.entries[idx])) }
    )

    PlainSwitchToggleRow(SwitchId.DIFFUSE_FIELD_EQ, config.flatCalibrationDfEq, accent, { onUpdateConfig(config.copy(flatCalibrationDfEq = it)) })
    PlainSwitchToggleRow(SwitchId.MIN_PHASE_HRIR, config.cleanModeMinPhase, accent, { onUpdateConfig(config.copy(cleanModeMinPhase = it)) })
    PlainSwitchToggleRow(SwitchId.INTERP_MODE, config.smoothDirectionMagItd, accent, { onUpdateConfig(config.copy(smoothDirectionMagItd = it)) })
}

@Composable
internal fun Section6OutputContent(
    config: ExportRenderConfig,
    trackDurationMs: Long,
    isFormatAvailable: (ExportOutputFormat) -> Boolean,
    accent: Color,
    onUpdateConfig: (ExportRenderConfig) -> Unit
) {
    val estMb = config.estimateOutputSizeMb(trackDurationMs)

    // Sample rate
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.OUTPUT_SAMPLE_RATE,
        accent = accent,
        trailingValue = "${config.outputSampleRate / 1000.0} kHz"
    )
    PillChoiceRow(
        label = null,
        options = listOf("44.1 kHz", "48 kHz", "96 kHz"),
        selectedIndex = ExportOutputFormat.SAMPLE_RATE_OPTIONS.indexOf(config.outputSampleRate).coerceAtLeast(1),
        accent = accent,
        onSelect = { idx ->
            onUpdateConfig(config.copy(outputSampleRate = ExportOutputFormat.SAMPLE_RATE_OPTIONS[idx]))
        }
    )

    // Format picker (greys out unavailable formats on device)
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.OUTPUT_FORMAT,
        accent = accent,
        trailingValue = "Est. %.1f MB".format(estMb)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .edgeFadedHorizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ExportOutputFormat.entries.forEach { fmt ->
            val avail = isFormatAvailable(fmt)
            val sel = config.outputFormat == fmt
            ClayButton(
                onClick = {
                    val base = config.fileName.substringBeforeLast('.')
                    onUpdateConfig(config.copy(outputFormat = fmt, fileName = "$base.${fmt.extension}"))
                },
                enabled = avail,
                isAccent = sel && avail,
                cornerRadius = if (sel) 12.dp else 999.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (avail) fmt.label else "${fmt.label} (N/A)",
                    color = when {
                        !avail -> GlassClayTokens.TextMuted.copy(alpha = 0.45f)
                        sel -> adaptiveOnAccentColor(accent)
                        else -> GlassClayTokens.TextPrimary
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    val formatExplain = when (config.outputFormat) {
        ExportOutputFormat.WAV_16 -> "CD-quality uncompressed lossless audio — plays everywhere, larger file size."
        ExportOutputFormat.WAV_24 -> "Studio-grade 24-bit uncompressed lossless audio — extra headroom for editing."
        ExportOutputFormat.WAV_32F -> "32-bit floating-point master WAV — zero quantization, largest file size."
        ExportOutputFormat.FLAC_16 -> "Bit-perfect 16-bit lossless audio — identical quality to WAV 16-bit, ~40% smaller."
        ExportOutputFormat.FLAC_24 -> "Bit-perfect 24-bit lossless audio — studio dynamic range, ~35% smaller than WAV 24."
        ExportOutputFormat.M4A -> "Compact AAC audio for easy sharing — customize bitrate below (up to 48 kHz on Android)."
        ExportOutputFormat.MP3 -> "MP3 audio (falls back to lossless WAV automatically if your device lacks an MP3 encoder)."
    }
    Text(
        text = formatExplain,
        color = GlassClayTokens.TextMuted,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
    if (config.outputFormat == ExportOutputFormat.M4A && config.outputSampleRate > 48000) {
        Text(
            text = "Note: Android AAC encodes up to 48 kHz — M4A output will automatically render at 48 kHz.",
            color = Color(0xFFF2CFA7),
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }

    // Customizable bitrate for M4A / MP3 + live estimated MB size readout
    if (config.outputFormat.supportsBitrate) {
        PlainSwitchTitleWithInfo(
            switchId = SwitchId.OUTPUT_BITRATE,
            accent = accent,
            trailingValue = "${config.bitrateKbps} kbps · ~%.1f MB".format(estMb)
        )
        PillChoiceRow(
            label = null,
            options = ExportOutputFormat.BITRATE_OPTIONS_KBPS.map { "$it kbps" },
            selectedIndex = ExportOutputFormat.BITRATE_OPTIONS_KBPS.indexOf(config.bitrateKbps).coerceAtLeast(2),
            accent = accent,
            onSelect = { idx ->
                onUpdateConfig(config.copy(bitrateKbps = ExportOutputFormat.BITRATE_OPTIONS_KBPS[idx]))
            }
        )
    }

    // Loudness mode
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.LUFS_NORMALIZER,
        accent = accent,
        trailingValue = if (config.effectiveLufsEnabled) "${config.effectiveTargetLufs.roundToInt()} LUFS" else "Off"
    )
    PillChoiceRow(
        label = null,
        options = ExportLoudnessMode.entries.map { it.plainLabel },
        selectedIndex = config.loudnessMode.ordinal,
        accent = accent,
        onSelect = { idx -> onUpdateConfig(config.copy(loudnessMode = ExportLoudnessMode.entries[idx])) }
    )
    if (config.loudnessMode == ExportLoudnessMode.CUSTOM) {
        ClaySlider(
            value = config.customTargetLufs,
            onValueChange = { onUpdateConfig(config.copy(customTargetLufs = it.roundToInt().toFloat())) },
            valueRange = -30f..0f,
            accentColor = accent
        )
    }

    // Trim start / end (mm:ss)
    val durMs = trackDurationMs.coerceAtLeast(1_000L).toFloat()
    val effectiveEnd = if (config.trimEndMs > config.trimStartMs) config.trimEndMs else trackDurationMs.toInt()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Trim range", color = GlassClayTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "${formatDurationMs(config.trimStartMs.toLong())} – ${formatDurationMs(effectiveEnd.toLong())}",
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp
        )
    }
    Text(
        text = "Optional: export only a clip of this track (also keeps long tracks fast).",
        color = GlassClayTokens.TextMuted,
        fontSize = 10.5.sp
    )
    ClaySlider(
        value = config.trimStartMs.toFloat(),
        onValueChange = { s ->
            val clamped = s.roundToInt().coerceIn(0, (effectiveEnd - 500).coerceAtLeast(0))
            onUpdateConfig(config.copy(trimStartMs = clamped))
        },
        valueRange = 0f..durMs,
        accentColor = accent
    )
    ClaySlider(
        value = effectiveEnd.toFloat(),
        onValueChange = { e ->
            val clamped = e.roundToInt().coerceIn((config.trimStartMs + 500).coerceAtMost(durMs.toInt()), durMs.toInt())
            onUpdateConfig(config.copy(trimEndMs = clamped))
        },
        valueRange = 0f..durMs,
        accentColor = accent
    )

    // Fade in / out (0 - 5000 ms)
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.FADE_IN_OUT,
        accent = accent,
        trailingValue = "${config.fadeInMs} ms / ${config.fadeOutMs} ms"
    )
    ClaySlider(
        value = config.fadeInMs.toFloat(),
        onValueChange = { onUpdateConfig(config.copy(fadeInMs = (it / 100f).roundToInt() * 100)) },
        valueRange = 0f..5000f,
        accentColor = accent
    )
    ClaySlider(
        value = config.fadeOutMs.toFloat(),
        onValueChange = { onUpdateConfig(config.copy(fadeOutMs = (it / 100f).roundToInt() * 100)) },
        valueRange = 0f..5000f,
        accentColor = accent
    )

    // Room tail
    PlainSwitchTitleWithInfo(
        switchId = SwitchId.ROOM_TAIL,
        accent = accent,
        trailingValue = "%.1f s".format(config.effectiveRoomTailSec)
    )
    PillChoiceRow(
        label = null,
        options = ExportRoomTailMode.entries.map { it.plainLabel },
        selectedIndex = config.roomTailMode.ordinal,
        accent = accent,
        onSelect = { idx -> onUpdateConfig(config.copy(roomTailMode = ExportRoomTailMode.entries[idx])) }
    )
    if (config.roomTailMode == ExportRoomTailMode.FIXED_SECONDS) {
        ClaySlider(
            value = config.roomTailFixedSec,
            onValueChange = { onUpdateConfig(config.copy(roomTailFixedSec = it)) },
            valueRange = 0.5f..12f,
            accentColor = accent
        )
    }

    // Editable file name
    Text("File name", color = GlassClayTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x1AFFFFFF))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        BasicTextField(
            value = config.fileName,
            onValueChange = { onUpdateConfig(config.copy(fileName = it)) },
            singleLine = true,
            textStyle = TextStyle(color = GlassClayTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun Section7RenderContent(
    config: ExportRenderConfig,
    trackDurationMs: Long,
    exportState: ExportUiState,
    accent: Color,
    onRender: () -> Unit,
    onCancel: () -> Unit,
    onPlayExported: (ExportUiState.Completed) -> Unit,
    onShareExported: (ExportUiState.Completed) -> Unit,
    onOpenFolder: (ExportUiState.Completed) -> Unit
) {
    val estSec = config.estimateRenderSeconds(trackDurationMs)
    val estMb = config.estimateOutputSizeMb(trackDurationMs)

    // Estimate banner
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x18FFFFFF))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Estimate", color = GlassClayTokens.TextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "~${"%.1f".format(estSec)} s render · ~${"%.1f".format(estMb)} MB",
                color = GlassClayTokens.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Saves to Music/ArbitalStar Exports",
                color = GlassClayTokens.TextMuted,
                fontSize = 10.5.sp
            )
        }
        Text(
            text = if (config.outputFormat.supportsBitrate) "${config.outputFormat.label} ${config.bitrateKbps}k" else config.outputFormat.label,
            color = accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    when (exportState) {
        is ExportUiState.Idle -> {
            ClayButton(
                onClick = onRender,
                isAccent = true,
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Render 8D Audio",
                    color = adaptiveOnAccentColor(accent),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        is ExportUiState.Rendering -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(exportState.statusText, color = GlassClayTokens.TextSecondary, fontSize = 12.sp)
                    Text("${(exportState.progress * 100f).roundToInt()}%", color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                LinearProgressIndicator(
                    progress = { exportState.progress.coerceIn(0f, 1f) },
                    color = accent,
                    trackColor = Color(0x28FFFFFF),
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp))
                )
                ClayButton(
                    onClick = onCancel,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel", color = GlassClayTokens.Danger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        is ExportUiState.Completed -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (exportState.formatFallbackNotice != null) {
                    Text(
                        text = exportState.formatFallbackNotice,
                        color = Color(0xFFF2CFA7),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Saved: ${exportState.displayLocation}",
                    color = Color(0xFF10F5A0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "%.2f MB · rendered in %.1f s · TP %.1f dBTP".format(
                        exportState.fileSizeMb, exportState.elapsedSec, exportState.measuredTruePeakDbtp
                    ),
                    color = GlassClayTokens.TextMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClayButton(
                        onClick = { onPlayExported(exportState) },
                        isAccent = true,
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(vertical = 9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Play", color = adaptiveOnAccentColor(accent), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    ClayButton(
                        onClick = { onShareExported(exportState) },
                        isHighlighted = true,
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(vertical = 9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Share", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    ClayButton(
                        onClick = { onOpenFolder(exportState) },
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(vertical = 9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Folder", color = GlassClayTokens.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                ClayButton(
                    onClick = onRender,
                    cornerRadius = 12.dp,
                    contentPadding = PaddingValues(vertical = 9.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Render Again", color = GlassClayTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        is ExportUiState.Failed -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(exportState.message, color = GlassClayTokens.Danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ClayButton(
                    onClick = onRender,
                    isAccent = true,
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Retry Render", color = adaptiveOnAccentColor(accent), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun GroupCaption(text: String) {
    Text(
        text = text,
        color = GlassClayTokens.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
internal fun PillChoiceRow(
    label: String?,
    options: List<String>,
    selectedIndex: Int,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label != null) {
            Text(
                text = label,
                color = GlassClayTokens.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .edgeFadedHorizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                val sel = idx == selectedIndex
                ClayButton(
                    onClick = { onSelect(idx) },
                    isAccent = sel,
                    cornerRadius = if (sel) 12.dp else 999.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = opt,
                        color = if (sel) adaptiveOnAccentColor(accent) else GlassClayTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
