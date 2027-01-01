// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar

import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.export.ExportOutputFormat
import com.sniperoftdm.arbitalstar.export.ExportRenderConfig
import com.sniperoftdm.arbitalstar.export.ManualPathMath
import com.sniperoftdm.arbitalstar.export.PathPoint
import com.sniperoftdm.arbitalstar.spatial.presets.HybridSelectionSource
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import com.sniperoftdm.arbitalstar.ui.export.ExportSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 2 UI/State tests covering all 5 required specifications:
 * - ExportRenderScreenTest (all 7 sections in order, all format/bitrate/size controls)
 * - QuickExportTest (one-tap live state snapshot)
 * - HybridPresetTest (A/B select + blend slider + save as custom preset)
 * - ManualPathTest (draw -> resample -> loop/one-shot -> preview evaluation)
 * - SwitchOverrideTest (export-local switch changes do not mutate live AppSettings)
 */
class Stage2ExportUiStateTest {

    @Test
    fun exportRenderScreenHasAll7SectionsInExactOrderAndSizeEstimates() {
        val sections = ExportSection.entries
        assertEquals(7, sections.size)
        assertEquals("Preset & Hybrid", sections[0].title)
        assertEquals("Movement", sections[1].title)
        assertEquals("Speed & Pitch", sections[2].title)
        assertEquals("Switches", sections[3].title)
        assertEquals("Head model", sections[4].title)
        assertEquals("Output", sections[5].title)
        assertEquals("Render", sections[6].title)

        // Verify MB output size & render time estimates scale properly with format & bitrate
        val base = ExportRenderConfig(outputSampleRate = 48000, roomEnabled = false)
        val wav16Mb = base.copy(outputFormat = ExportOutputFormat.WAV_16).estimateOutputSizeMb(180_000L)
        val wav24Mb = base.copy(outputFormat = ExportOutputFormat.WAV_24).estimateOutputSizeMb(180_000L)
        val m4a128Mb = base.copy(outputFormat = ExportOutputFormat.M4A, bitrateKbps = 128).estimateOutputSizeMb(180_000L)
        val m4a320Mb = base.copy(outputFormat = ExportOutputFormat.M4A, bitrateKbps = 320).estimateOutputSizeMb(180_000L)
        assertTrue("WAV 24 should be larger than WAV 16", wav24Mb > wav16Mb * 1.4)
        assertTrue("M4A 320k should be larger than M4A 128k", m4a320Mb > m4a128Mb * 2.3)
        assertTrue("M4A 320k should be much smaller than WAV 16", m4a320Mb < wav16Mb * 0.3)
        assertTrue("Render time estimate should be positive", base.estimateRenderSeconds(180_000L) > 0.5)
    }

    @Test
    fun quickExportCapturesExactLiveStateSnapshot() {
        val live = AppSettings(
            activeSpatialPresetId = SpatialPreset.HALL.id,
            roomRt60Sec = 2.4f,
            roomSizeMeters = 22f,
            roomDryWetRatio = 0.55f,
            bassAnchorEnabled = true,
            dynamicLoudnessEnabled = true,
            wsolaVarispeedEnabled = true,
            playbackSpeed = 1.25f,
            targetLufs = -18f,
            normalizationEnabled = true
        )
        val snap = ExportRenderConfig.fromLiveSnapshot(
            settings = live,
            trackTitle = "Starlight",
            isHrtfEnabled = true
        )
        assertEquals(SpatialPreset.HALL.id, snap.preset.id)
        assertEquals(2.4f, snap.rt60Seconds, 1e-4f)
        assertEquals(22f, snap.roomSizeMeters, 1e-4f)
        assertEquals(0.55f, snap.dryWetRatio, 1e-4f)
        assertTrue(snap.bassAnchorEnabled)
        assertTrue(snap.dynamicLoudnessEnabled)
        assertTrue(snap.pitchLockedWsola)
        assertEquals(1.25f, snap.playbackSpeed, 1e-4f)
        assertEquals(-18f, snap.effectiveTargetLufs, 1e-4f)
        assertEquals("Starlight — 8D — Hall.wav", snap.fileName)
    }

    @Test
    fun hybridPresetSelectBlendAndSaveCustomMix() {
        val mix = SpatialPreset.blend(
            presetA = SpatialPreset.CLUB,
            presetB = SpatialPreset.HALL,
            blendPercent = 50f,
            motionSource = HybridSelectionSource.OFF,
            headModelSource = HybridSelectionSource.FROM_A,
            wallMaterialSource = HybridSelectionSource.FROM_B
        )
        assertEquals("My Club-Hall Mix", mix.name)
        assertFalse(mix.isBuiltIn)
        assertEquals((0.9f + 2.4f) * 0.5f, mix.rt60Seconds, 1e-4f)
        assertEquals((8.0f + 22.0f) * 0.5f, mix.roomSizeMeters, 1e-4f)
        assertEquals(PresetMotionMode.OFF, mix.motionMode)

        val cfg = ExportRenderConfig().applyPreset(mix, trackTitle = "Echo", hybrid = false)
        assertEquals("My Club-Hall Mix", cfg.preset.name)
        assertEquals("Echo — 8D — My Club-Hall Mix.wav", cfg.fileName)
    }

    @Test
    fun manualPathDrawResampleLoopOneShotAndPreview() {
        val raw = listOf(
            PathPoint(0.0f, 0f, 0f),
            PathPoint(0.5f, 90f, 45f),
            PathPoint(1.0f, 180f, 0f)
        )
        val resampled = ManualPathMath.resample(raw, durationSec = 5f, intervalMs = 100)
        assertEquals(51, resampled.size)
        assertEquals(0f, resampled.first().tNorm, 1e-4f)
        assertEquals(1f, resampled.last().tNorm, 1e-4f)

        // One-shot holds final keyframe past duration
        val (endAz, endEl) = ManualPathMath.evaluate(resampled, elapsedSec = 7.5f, durationSec = 5f, loop = false)
        assertEquals(180f, endAz, 1.5f)
        assertEquals(0f, endEl, 1.5f)

        // Loop wraps cleanly back near start at exact cycle boundary
        val (wrapAz, wrapEl) = ManualPathMath.evaluate(resampled, elapsedSec = 5.0f, durationSec = 5f, loop = true)
        assertEquals(0f, wrapAz, 1.5f)
        assertEquals(0f, wrapEl, 1.5f)
    }

    @Test
    fun switchOverrideInExportDoesNotAffectLiveSettings() {
        val live = AppSettings(
            bassAnchorEnabled = false,
            dynamicLoudnessEnabled = false,
            dopplerEnabled = false,
            roomDryWetRatio = 0.24f,
            stereoSpreadDeg = 30f
        )
        val exportCfg = ExportRenderConfig.fromLiveSnapshot(live, "Track", isHrtfEnabled = true)
        val overridden = exportCfg.copy(
            bassAnchorEnabled = true,
            dynamicLoudnessEnabled = true,
            dopplerEnabled = true,
            dryWetRatio = 0.75f,
            stereoSpreadDeg = 55f
        )
        // Export config changed
        assertTrue(overridden.bassAnchorEnabled)
        assertEquals(0.75f, overridden.dryWetRatio, 1e-4f)
        // Live AppSettings completely untouched
        assertFalse(live.bassAnchorEnabled)
        assertFalse(live.dynamicLoudnessEnabled)
        assertFalse(live.dopplerEnabled)
        assertEquals(0.24f, live.roomDryWetRatio, 1e-4f)
        assertNotEquals(overridden.stereoSpreadDeg, live.stereoSpreadDeg)
    }

    @Test
    fun quickExportInheritsActive8dOrbitPresetMotion() {
        val live = AppSettings(
            activeSpatialPresetId = SpatialPreset.ORBIT_8D.id,
            roomRt60Sec = SpatialPreset.ORBIT_8D.rt60Seconds,
            roomDryWetRatio = SpatialPreset.ORBIT_8D.dryWetRatio
        )
        val snap = ExportRenderConfig.fromLiveSnapshot(live, "Night Drive", isHrtfEnabled = true)
        assertEquals(PresetMotionMode.ORBIT, snap.motionMode)
        assertEquals(30f, snap.motionSpeedDegPerSec, 1e-4f)
        assertEquals(SpatialPreset.ORBIT_8D.heightSway, snap.heightSway)
    }

    @Test
    fun m4aSampleRateClampedTo48kHzForAndroidAac() {
        val m4a96 = ExportRenderConfig(outputFormat = ExportOutputFormat.M4A, outputSampleRate = 96000)
        val wav96 = ExportRenderConfig(outputFormat = ExportOutputFormat.WAV_24, outputSampleRate = 96000)
        assertEquals(48000, m4a96.effectiveOutputSampleRate)
        assertEquals(96000, wav96.effectiveOutputSampleRate)
    }

    @Test
    fun manualPathFigure8StarterIsSmoothAndClosed() {
        val fig8 = ManualPathMath.buildFigure8Starter(durationSec = 10f, intervalMs = 100)
        assertTrue("Figure-8 should have >= 50 keyframes", fig8.size >= 50)
        assertTrue("Should reach positive elevation lobe", fig8.any { it.elDeg > 18f })
        assertTrue("Should reach negative elevation lobe", fig8.any { it.elDeg < -18f })
        val (azBefore, elBefore) = ManualPathMath.evaluate(fig8, elapsedSec = 9.95f, durationSec = 10f, loop = true)
        val (azAfter, elAfter) = ManualPathMath.evaluate(fig8, elapsedSec = 10.05f, durationSec = 10f, loop = true)
        var dAz = kotlin.math.abs(azAfter - azBefore)
        if (dAz > 180f) dAz = 360f - dAz
        assertTrue("Figure-8 loop wrap should be smooth (dAz=$dAz)", dAz < 8f)
        assertTrue("Figure-8 loop elevation wrap should be smooth", kotlin.math.abs(elAfter - elBefore) < 5f)
    }
}
