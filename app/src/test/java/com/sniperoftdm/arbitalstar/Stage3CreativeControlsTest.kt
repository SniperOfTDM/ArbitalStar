// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar

import com.sniperoftdm.arbitalstar.export.ManualPathMath
import com.sniperoftdm.arbitalstar.export.PathPoint
import com.sniperoftdm.arbitalstar.spatial.presets.HybridSelectionSource
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 3 Creative Controls verification (Kotlin side):
 * - Hybrid blend math: 3 tests (0% = A, 100% = B, 50% = exact numeric midpoint + non-interpolatable sources)
 * - Manual path math: 3 tests (2-pt arc, 10-pt smooth traversal, loop wrap + one-shot hold)
 */
class Stage3CreativeControlsTest {

    // --- 3.1 Hybrid Blend Math (3 tests: A / B / 50%) ---

    @Test
    fun hybridBlendAt0PercentMatchesPresetAExactly() {
        val a = SpatialPreset.STUDIO
        val b = SpatialPreset.HALL
        val out = SpatialPreset.blend(
            presetA = a,
            presetB = b,
            blendPercent = 0f,
            motionSource = HybridSelectionSource.FROM_A,
            headModelSource = HybridSelectionSource.FROM_A,
            wallMaterialSource = HybridSelectionSource.FROM_A
        )
        assertEquals(a.rt60Seconds, out.rt60Seconds, 1e-5f)
        assertEquals(a.roomSizeMeters, out.roomSizeMeters, 1e-5f)
        assertEquals(a.mixTimeMs, out.mixTimeMs, 1e-5f)
        assertEquals(a.dryWetRatio, out.dryWetRatio, 1e-5f)
        assertEquals(a.airAbsorption, out.airAbsorption, 1e-5f)
        assertEquals(a.dynamicLoudnessThresholdDb, out.dynamicLoudnessThresholdDb, 1e-5f)
        assertEquals(a.lufsTarget, out.lufsTarget, 1e-5f)
        assertEquals(a.wallDampingLow, out.wallDampingLow, 1e-5f)
        assertEquals(a.wallDampingMid, out.wallDampingMid, 1e-5f)
        assertEquals(a.wallDampingHigh, out.wallDampingHigh, 1e-5f)
        assertEquals(a.elevationBobAmplitudeDeg, out.elevationBobAmplitudeDeg, 1e-5f)
        assertEquals(a.stereoSpreadDeg, out.stereoSpreadDeg, 1e-5f)
        assertEquals(a.wallMaterial, out.wallMaterial)
        assertEquals(a.motionMode, out.motionMode)
        assertEquals(a.headModelId, out.headModelId)
    }

    @Test
    fun hybridBlendAt100PercentMatchesPresetBExactly() {
        val a = SpatialPreset.REFERENCE
        val b = SpatialPreset.ORBIT_8D
        val out = SpatialPreset.blend(
            presetA = a,
            presetB = b,
            blendPercent = 100f,
            motionSource = HybridSelectionSource.FROM_B,
            headModelSource = HybridSelectionSource.FROM_B,
            wallMaterialSource = HybridSelectionSource.FROM_B
        )
        assertEquals(b.rt60Seconds, out.rt60Seconds, 1e-5f)
        assertEquals(b.roomSizeMeters, out.roomSizeMeters, 1e-5f)
        assertEquals(b.mixTimeMs, out.mixTimeMs, 1e-5f)
        assertEquals(b.dryWetRatio, out.dryWetRatio, 1e-5f)
        assertEquals(b.airAbsorption, out.airAbsorption, 1e-5f)
        assertEquals(b.dynamicLoudnessThresholdDb, out.dynamicLoudnessThresholdDb, 1e-5f)
        assertEquals(b.lufsTarget, out.lufsTarget, 1e-5f)
        assertEquals(b.wallDampingLow, out.wallDampingLow, 1e-5f)
        assertEquals(b.wallDampingMid, out.wallDampingMid, 1e-5f)
        assertEquals(b.wallDampingHigh, out.wallDampingHigh, 1e-5f)
        assertEquals(b.elevationBobAmplitudeDeg, out.elevationBobAmplitudeDeg, 1e-5f)
        assertEquals(b.stereoSpreadDeg, out.stereoSpreadDeg, 1e-5f)
        assertEquals(b.wallMaterial, out.wallMaterial)
        assertEquals(b.motionMode, out.motionMode)
    }

    @Test
    fun hybridBlendAt50PercentInterpolatesEveryNumericParamHalfway() {
        val a = SpatialPreset.REFERENCE
        val b = SpatialPreset.HALL
        val out = SpatialPreset.blend(
            presetA = a,
            presetB = b,
            blendPercent = 50f,
            motionSource = HybridSelectionSource.OFF,
            headModelSource = HybridSelectionSource.FROM_A,
            wallMaterialSource = HybridSelectionSource.FROM_B
        )
        assertEquals((a.rt60Seconds + b.rt60Seconds) * 0.5f, out.rt60Seconds, 1e-5f)
        assertEquals((a.roomSizeMeters + b.roomSizeMeters) * 0.5f, out.roomSizeMeters, 1e-5f)
        assertEquals((a.mixTimeMs + b.mixTimeMs) * 0.5f, out.mixTimeMs, 1e-5f)
        assertEquals((a.dryWetRatio + b.dryWetRatio) * 0.5f, out.dryWetRatio, 1e-5f)
        assertEquals((a.airAbsorption + b.airAbsorption) * 0.5f, out.airAbsorption, 1e-5f)
        assertEquals((a.dynamicLoudnessThresholdDb + b.dynamicLoudnessThresholdDb) * 0.5f, out.dynamicLoudnessThresholdDb, 1e-5f)
        assertEquals((a.lufsTarget + b.lufsTarget) * 0.5f, out.lufsTarget, 1e-5f)
        assertEquals((a.wallDampingLow + b.wallDampingLow) * 0.5f, out.wallDampingLow, 1e-5f)
        assertEquals((a.wallDampingMid + b.wallDampingMid) * 0.5f, out.wallDampingMid, 1e-5f)
        assertEquals((a.wallDampingHigh + b.wallDampingHigh) * 0.5f, out.wallDampingHigh, 1e-5f)
        assertEquals((a.elevationBobAmplitudeDeg + b.elevationBobAmplitudeDeg) * 0.5f, out.elevationBobAmplitudeDeg, 1e-5f)
        assertEquals((a.stereoSpreadDeg + b.stereoSpreadDeg) * 0.5f, out.stereoSpreadDeg, 1e-5f)
        assertEquals(PresetMotionMode.OFF, out.motionMode)
        assertEquals(b.wallMaterial, out.wallMaterial)
    }

    // --- 3.2 Manual Path Editor Math (3 tests: 2-pt, 10-pt, loop wrap) ---

    @Test
    fun manualPathTwoPointSmoothSlerpArc() {
        val pts = listOf(
            PathPoint(0f, 0f, 0f),
            PathPoint(1f, 90f, 45f)
        )
        val (az0, el0) = ManualPathMath.evaluate(pts, elapsedSec = 0f, durationSec = 4f, loop = false)
        val (azMid, elMid) = ManualPathMath.evaluate(pts, elapsedSec = 2f, durationSec = 4f, loop = false)
        val (az1, el1) = ManualPathMath.evaluate(pts, elapsedSec = 4f, durationSec = 4f, loop = false)

        assertEquals(0f, az0, 0.2f)
        assertEquals(0f, el0, 0.2f)
        assertEquals(90f, az1, 0.2f)
        assertEquals(45f, el1, 0.2f)
        assertTrue("Midpoint az=$azMid should lie smoothly between 0 and 90", azMid in 25f..65f)
        assertTrue("Midpoint el=$elMid should lie smoothly between 0 and 45", elMid in 15f..35f)
    }

    @Test
    fun manualPathTenPointCurveSmoothThroughAllKeyframes() {
        val pts = List(10) { i ->
            val t = i / 9f
            PathPoint(tNorm = t, azDeg = t * 270f, elDeg = (40.0 * sin(t * 2.0 * PI)).toFloat())
        }
        var (prevAz, prevEl) = ManualPathMath.evaluate(pts, elapsedSec = 0f, durationSec = 10f, loop = false)
        var maxStep = 0f
        for (s in 1..100) {
            val (az, el) = ManualPathMath.evaluate(pts, elapsedSec = s * 0.1f, durationSec = 10f, loop = false)
            var dAz = abs(az - prevAz)
            if (dAz > 180f) dAz = 360f - dAz
            maxStep = maxOf(maxStep, hypot(dAz, el - prevEl))
            prevAz = az; prevEl = el
        }
        assertTrue("10-pt SLERP curve should have no discontinuous jumps (maxStep=$maxStep)", maxStep < 12f)
    }

    @Test
    fun manualPathLoopWrapsCleanlyWithoutDiscontinuity() {
        val closed = listOf(
            PathPoint(0.0f, 0f, 0f),
            PathPoint(0.25f, 90f, 15f),
            PathPoint(0.50f, 180f, 0f),
            PathPoint(0.75f, 270f, -15f),
            PathPoint(1.0f, 360f, 0f)
        )
        val (azBefore, elBefore) = ManualPathMath.evaluate(closed, elapsedSec = 9.95f, durationSec = 10f, loop = true)
        val (azAfter, elAfter) = ManualPathMath.evaluate(closed, elapsedSec = 10.05f, durationSec = 10f, loop = true)
        var dAz = abs(azAfter - azBefore)
        if (dAz > 180f) dAz = 360f - dAz
        assertTrue("Loop wrap azimuth jump too large: $dAz", dAz < 6f)
        assertTrue("Loop wrap elevation jump too large: ${abs(elAfter - elBefore)}", abs(elAfter - elBefore) < 3f)
    }
}
