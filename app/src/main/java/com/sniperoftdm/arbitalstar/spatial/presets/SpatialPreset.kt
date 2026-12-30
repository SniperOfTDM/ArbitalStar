// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.spatial.presets

import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.app.WallMaterialPreset

enum class PresetMotionMode(val plainLabel: String) {
    OFF("Off"),
    ORBIT("Orbit"),
    SWING("Swing"),
    SPIRAL("Spiral"),
    PENDULUM("Pendulum"),
    RANDOM("Random"),
    MANUAL_DRAW("Manual draw")
}

enum class HeightSwayLevel(val plainLabel: String, val amplitudeDeg: Float) {
    OFF("Off", 0f),
    SUBTLE("Subtle", 12f),
    MEDIUM("Medium", 28f),
    STRONG("Strong", 48f)
}

enum class HybridSelectionSource(val plainLabel: String) {
    FROM_A("From A"),
    FROM_B("From B"),
    OFF("Off")
}

/**
 * Complete acoustic & spatial preset definition for ArbitalStar Q8.
 * Supports the 5 built-in presets (Reference, Studio, Club, Hall, 8D Orbit)
 * as well as user-saved Hybrid Blend custom presets.
 */
@Immutable
data class SpatialPreset(
    val id: String,
    val name: String,
    val tooltip: String,
    val isBuiltIn: Boolean = true,
    // Room acoustics (interpolatable in Hybrid Blend)
    val roomEnabled: Boolean,
    val rt60Seconds: Float,
    val roomSizeMeters: Float,
    val mixTimeMs: Float,
    val dryWetRatio: Float, // 0.0 = 100% dry, 1.0 = 100% wet
    val airAbsorption: Float,
    val wallMaterial: WallMaterialPreset,
    val wallDampingLow: Float,
    val wallDampingMid: Float,
    val wallDampingHigh: Float,
    // Dynamics & loudness (interpolatable in Hybrid Blend)
    val lufsNormalizationEnabled: Boolean,
    val lufsTarget: Float,
    val limiterEnabled: Boolean,
    val dynamicLoudnessEnabled: Boolean,
    val dynamicLoudnessThresholdDb: Float = -24f,
    // Spatial width & HRTF cues
    val stereoSpreadDeg: Float,
    val bassAnchorEnabled: Boolean,
    val nearFieldEnabled: Boolean,
    val elevationNotchEnabled: Boolean,
    // Motion (non-interpolatable: picked from A / B / Off in Hybrid Blend)
    val motionMode: PresetMotionMode,
    val motionSpeedDegPerSec: Float, // 30 deg/s = 12 s/circle
    val heightSway: HeightSwayLevel,
    val elevationBobAmplitudeDeg: Float,
    // Head model identifier (null = built-in MIT KEMAR)
    val headModelId: String? = null
) {
    val dryPercent: Int get() = ((1f - dryWetRatio.coerceIn(0f, 1f)) * 100f).toInt()
    val wetPercent: Int get() = (dryWetRatio.coerceIn(0f, 1f) * 100f).toInt()

    companion object {
        const val BLEND_PILL_LABEL = "✦ Blend"
        const val BLEND_TOOLTIP = "Two rooms, one slider."

        val REFERENCE = SpatialPreset(
            id = "reference",
            name = "Reference",
            tooltip = "Flat calibration. No room, no motion.",
            roomEnabled = false,
            rt60Seconds = 0.0f,
            roomSizeMeters = 2.0f,
            mixTimeMs = 10.0f,
            dryWetRatio = 0.0f, // 100% dry
            airAbsorption = 0.0f,
            wallMaterial = WallMaterialPreset.CUSTOM,
            wallDampingLow = 0.15f,
            wallDampingMid = 0.25f,
            wallDampingHigh = 0.35f,
            lufsNormalizationEnabled = false,
            lufsTarget = -16.0f,
            limiterEnabled = false,
            dynamicLoudnessEnabled = false,
            dynamicLoudnessThresholdDb = -24.0f,
            stereoSpreadDeg = 30.0f,
            bassAnchorEnabled = false,
            nearFieldEnabled = false,
            elevationNotchEnabled = false,
            motionMode = PresetMotionMode.OFF,
            motionSpeedDegPerSec = 0.0f,
            heightSway = HeightSwayLevel.OFF,
            elevationBobAmplitudeDeg = 0.0f
        )

        val STUDIO = SpatialPreset(
            id = "studio",
            name = "Studio",
            tooltip = "Small treated room. Focused listening.",
            roomEnabled = true,
            rt60Seconds = 0.4f,
            roomSizeMeters = 4.0f,
            mixTimeMs = 20.0f,
            dryWetRatio = 0.15f, // 85% dry / 15% wet
            airAbsorption = 0.15f,
            wallMaterial = WallMaterialPreset.WOOD,
            wallDampingLow = WallMaterialPreset.WOOD.dampLow,
            wallDampingMid = WallMaterialPreset.WOOD.dampMid,
            wallDampingHigh = WallMaterialPreset.WOOD.dampHigh,
            lufsNormalizationEnabled = false,
            lufsTarget = -16.0f,
            limiterEnabled = true,
            dynamicLoudnessEnabled = false,
            dynamicLoudnessThresholdDb = -24.0f,
            stereoSpreadDeg = 30.0f,
            bassAnchorEnabled = false,
            nearFieldEnabled = true,
            elevationNotchEnabled = true,
            motionMode = PresetMotionMode.OFF,
            motionSpeedDegPerSec = 0.0f,
            heightSway = HeightSwayLevel.OFF,
            elevationBobAmplitudeDeg = 0.0f
        )

        val CLUB = SpatialPreset(
            id = "club",
            name = "Club",
            tooltip = "Live band in a small room.",
            roomEnabled = true,
            rt60Seconds = 0.9f,
            roomSizeMeters = 8.0f,
            mixTimeMs = 35.0f,
            dryWetRatio = 0.35f, // 65% dry / 35% wet
            airAbsorption = 0.35f,
            wallMaterial = WallMaterialPreset.CUSTOM, // plaster + wood blend
            wallDampingLow = (WallMaterialPreset.PLASTER.dampLow + WallMaterialPreset.WOOD.dampLow) * 0.5f,
            wallDampingMid = (WallMaterialPreset.PLASTER.dampMid + WallMaterialPreset.WOOD.dampMid) * 0.5f,
            wallDampingHigh = (WallMaterialPreset.PLASTER.dampHigh + WallMaterialPreset.WOOD.dampHigh) * 0.5f,
            lufsNormalizationEnabled = false,
            lufsTarget = -14.0f,
            limiterEnabled = true,
            dynamicLoudnessEnabled = true,
            dynamicLoudnessThresholdDb = -22.0f,
            stereoSpreadDeg = 36.0f,
            bassAnchorEnabled = false,
            nearFieldEnabled = false,
            elevationNotchEnabled = false,
            motionMode = PresetMotionMode.OFF,
            motionSpeedDegPerSec = 0.0f,
            heightSway = HeightSwayLevel.OFF,
            elevationBobAmplitudeDeg = 0.0f
        )

        val HALL = SpatialPreset(
            id = "hall",
            name = "Hall",
            tooltip = "Concert hall. Orchestral and ambient.",
            roomEnabled = true,
            rt60Seconds = 2.4f,
            roomSizeMeters = 22.0f,
            mixTimeMs = 60.0f,
            dryWetRatio = 0.55f, // 45% dry / 55% wet
            airAbsorption = 0.65f,
            wallMaterial = WallMaterialPreset.CUSTOM, // concrete + plaster blend
            wallDampingLow = (WallMaterialPreset.CONCRETE.dampLow + WallMaterialPreset.PLASTER.dampLow) * 0.5f,
            wallDampingMid = (WallMaterialPreset.CONCRETE.dampMid + WallMaterialPreset.PLASTER.dampMid) * 0.5f,
            wallDampingHigh = (WallMaterialPreset.CONCRETE.dampHigh + WallMaterialPreset.PLASTER.dampHigh) * 0.5f,
            lufsNormalizationEnabled = true,
            lufsTarget = -18.0f,
            limiterEnabled = true,
            dynamicLoudnessEnabled = false,
            dynamicLoudnessThresholdDb = -24.0f,
            stereoSpreadDeg = 42.0f,
            bassAnchorEnabled = false,
            nearFieldEnabled = false,
            elevationNotchEnabled = true,
            motionMode = PresetMotionMode.OFF,
            motionSpeedDegPerSec = 0.0f,
            heightSway = HeightSwayLevel.OFF,
            elevationBobAmplitudeDeg = 0.0f
        )

        val ORBIT_8D = SpatialPreset(
            id = "orbit_8d",
            name = "8D Orbit",
            tooltip = "Sound circles your head in a real room.",
            roomEnabled = true,
            rt60Seconds = 1.2f,
            roomSizeMeters = 10.0f,
            mixTimeMs = 40.0f,
            dryWetRatio = 0.40f, // 60% dry / 40% wet
            airAbsorption = 0.30f,
            wallMaterial = WallMaterialPreset.PLASTER,
            wallDampingLow = WallMaterialPreset.PLASTER.dampLow,
            wallDampingMid = WallMaterialPreset.PLASTER.dampMid,
            wallDampingHigh = WallMaterialPreset.PLASTER.dampHigh,
            lufsNormalizationEnabled = false,
            lufsTarget = -16.0f,
            limiterEnabled = true,
            dynamicLoudnessEnabled = true,
            dynamicLoudnessThresholdDb = -24.0f,
            stereoSpreadDeg = 50.0f, // wide
            bassAnchorEnabled = true,
            nearFieldEnabled = false,
            elevationNotchEnabled = true,
            motionMode = PresetMotionMode.ORBIT,
            motionSpeedDegPerSec = 30.0f, // 12 s/circle
            heightSway = HeightSwayLevel.SUBTLE,
            elevationBobAmplitudeDeg = HeightSwayLevel.SUBTLE.amplitudeDeg
        )

        /** First-launch default preset MUST be Studio (never 8D Orbit). */
        val FIRST_LAUNCH_DEFAULT: SpatialPreset = STUDIO

        val BUILT_IN: List<SpatialPreset> = listOf(
            REFERENCE,
            STUDIO,
            CLUB,
            HALL,
            ORBIT_8D
        )

        fun byId(id: String?, customPresets: List<SpatialPreset> = emptyList()): SpatialPreset {
            if (id.isNullOrBlank()) return FIRST_LAUNCH_DEFAULT
            return BUILT_IN.firstOrNull { it.id == id }
                ?: customPresets.firstOrNull { it.id == id }
                ?: FIRST_LAUNCH_DEFAULT
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        /**
         * Stage 3.1 Hybrid Preset Blend math:
         * Linearly interpolates every numeric parameter in HybridInterpolatable between
         * [presetA] (t=0) and [presetB] (t=1), while selecting non-interpolatable fields
         * (movement, head model, wall material) explicitly via dropdown sources.
         */
        fun blend(
            presetA: SpatialPreset,
            presetB: SpatialPreset,
            blendPercent: Float,
            motionSource: HybridSelectionSource = HybridSelectionSource.FROM_A,
            headModelSource: HybridSelectionSource = HybridSelectionSource.FROM_A,
            wallMaterialSource: HybridSelectionSource = HybridSelectionSource.FROM_A,
            customName: String? = null
        ): SpatialPreset {
            val t = (blendPercent.coerceIn(0f, 100f)) / 100f
            val rt60 = lerp(presetA.rt60Seconds, presetB.rt60Seconds, t)
            val dryWet = lerp(presetA.dryWetRatio, presetB.dryWetRatio, t)
            val wallMaterial = when (wallMaterialSource) {
                HybridSelectionSource.FROM_B -> presetB.wallMaterial
                else -> presetA.wallMaterial
            }
            val (motionMode, motionSpeed, heightSway) = when (motionSource) {
                HybridSelectionSource.FROM_A -> Triple(presetA.motionMode, presetA.motionSpeedDegPerSec, presetA.heightSway)
                HybridSelectionSource.FROM_B -> Triple(presetB.motionMode, presetB.motionSpeedDegPerSec, presetB.heightSway)
                HybridSelectionSource.OFF -> Triple(PresetMotionMode.OFF, 0f, HeightSwayLevel.OFF)
            }
            val headModelId = when (headModelSource) {
                HybridSelectionSource.FROM_B -> presetB.headModelId
                else -> presetA.headModelId
            }
            val resolvedName = customName?.takeIf { it.isNotBlank() }
                ?: "My ${presetA.name}-${presetB.name} Mix"

            return SpatialPreset(
                id = "hybrid_${presetA.id}_${presetB.id}_${blendPercent.toInt()}",
                name = resolvedName,
                tooltip = "Blend of ${presetA.name} & ${presetB.name} (${blendPercent.toInt()}%).",
                isBuiltIn = false,
                roomEnabled = rt60 > 0.01f || dryWet > 0.005f,
                rt60Seconds = rt60,
                roomSizeMeters = lerp(presetA.roomSizeMeters, presetB.roomSizeMeters, t),
                mixTimeMs = lerp(presetA.mixTimeMs, presetB.mixTimeMs, t),
                dryWetRatio = dryWet,
                airAbsorption = lerp(presetA.airAbsorption, presetB.airAbsorption, t),
                wallMaterial = wallMaterial,
                wallDampingLow = lerp(presetA.wallDampingLow, presetB.wallDampingLow, t),
                wallDampingMid = lerp(presetA.wallDampingMid, presetB.wallDampingMid, t),
                wallDampingHigh = lerp(presetA.wallDampingHigh, presetB.wallDampingHigh, t),
                lufsNormalizationEnabled = if (t < 0.5f) presetA.lufsNormalizationEnabled else presetB.lufsNormalizationEnabled,
                lufsTarget = lerp(presetA.lufsTarget, presetB.lufsTarget, t),
                limiterEnabled = presetA.limiterEnabled || presetB.limiterEnabled,
                dynamicLoudnessEnabled = if (t < 0.5f) presetA.dynamicLoudnessEnabled else presetB.dynamicLoudnessEnabled,
                dynamicLoudnessThresholdDb = lerp(presetA.dynamicLoudnessThresholdDb, presetB.dynamicLoudnessThresholdDb, t),
                stereoSpreadDeg = lerp(presetA.stereoSpreadDeg, presetB.stereoSpreadDeg, t),
                bassAnchorEnabled = if (t < 0.5f) presetA.bassAnchorEnabled else presetB.bassAnchorEnabled,
                nearFieldEnabled = if (t < 0.5f) presetA.nearFieldEnabled else presetB.nearFieldEnabled,
                elevationNotchEnabled = if (t < 0.5f) presetA.elevationNotchEnabled else presetB.elevationNotchEnabled,
                motionMode = motionMode,
                motionSpeedDegPerSec = motionSpeed,
                heightSway = heightSway,
                elevationBobAmplitudeDeg = lerp(presetA.elevationBobAmplitudeDeg, presetB.elevationBobAmplitudeDeg, t),
                headModelId = headModelId
            )
        }
    }
}
