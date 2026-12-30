// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar

import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.export.ExportMetadata
import com.sniperoftdm.arbitalstar.spatial.presets.HeightSwayLevel
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import com.sniperoftdm.arbitalstar.ui.labels.SwitchId
import com.sniperoftdm.arbitalstar.ui.labels.SwitchLabelRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage0RegistryAndPresetsTest {

    @Test
    fun everySwitchIdHasNonEmptyThreeTierPlainLabel() {
        val all = SwitchLabelRegistry.all()
        assertEquals(SwitchId.entries.size, all.size)
        SwitchId.entries.forEach { id ->
            val label = SwitchLabelRegistry.get(id)
            assertTrue("plainName blank for $id", label.plainName.isNotBlank())
            assertTrue("whatItDoes blank for $id", label.whatItDoes.isNotBlank())
            assertTrue("ifCurious blank for $id", label.ifCurious.isNotBlank())
            assertTrue("technicalName blank for $id", label.technicalName.isNotBlank())
        }
    }

    @Test
    fun requiredPlainLanguageRewritesMatchSpec() {
        assertEquals("Peak guard", SwitchLabelRegistry.get(SwitchId.LIMITER_TRUE_PEAK).plainName)
        assertEquals("Even volume", SwitchLabelRegistry.get(SwitchId.LUFS_NORMALIZER).plainName)
        assertEquals("Auto-adjust bass", SwitchLabelRegistry.get(SwitchId.DYNAMIC_LOUDNESS).plainName)
        assertEquals("Echo length", SwitchLabelRegistry.get(SwitchId.RT60).plainName)
        assertEquals("Room amount", SwitchLabelRegistry.get(SwitchId.DRY_WET).plainName)
        assertEquals("Distance fade", SwitchLabelRegistry.get(SwitchId.AIR_ABSORPTION).plainName)
        assertEquals("Keep bass centered", SwitchLabelRegistry.get(SwitchId.BASS_ANCHOR).plainName)
        assertEquals("Speed (pitch changes)", SwitchLabelRegistry.get(SwitchId.VARISPEED).plainName)
        assertEquals("Speed (pitch stays the same)", SwitchLabelRegistry.get(SwitchId.WSOLA).plainName)
        assertEquals("Head model", SwitchLabelRegistry.get(SwitchId.HRTF_DATASET).plainName)
        assertEquals("Ear size", SwitchLabelRegistry.get(SwitchId.PINNA_SIZE).plainName)
        assertEquals("Close-up detail", SwitchLabelRegistry.get(SwitchId.NEAR_FIELD_HRTF).plainName)
        assertEquals("Height cue", SwitchLabelRegistry.get(SwitchId.ELEVATION_NOTCH).plainName)
        assertEquals("Front-back cue", SwitchLabelRegistry.get(SwitchId.FRONT_BACK_EQ).plainName)
        assertEquals("No gaps", SwitchLabelRegistry.get(SwitchId.GAPLESS).plainName)
        assertEquals("Smooth model switch", SwitchLabelRegistry.get(SwitchId.PACK_CROSSFADE).plainName)
        assertEquals("Adaptive tone", SwitchLabelRegistry.get(SwitchId.DYNAMIC_EQ).plainName)
        assertEquals("Movement", SwitchLabelRegistry.get(SwitchId.AZIMUTH_ORBIT).plainName)
        assertEquals("Speed", SwitchLabelRegistry.get(SwitchId.MOTION_RATE).plainName)
        assertEquals("Height sway", SwitchLabelRegistry.get(SwitchId.ELEVATION_BOB).plainName)
        assertEquals("Follow your head", SwitchLabelRegistry.get(SwitchId.GYRO_LOCK).plainName)
        assertEquals("Room size", SwitchLabelRegistry.get(SwitchId.ROOM_SIZE).plainName)
        assertEquals("Wall type", SwitchLabelRegistry.get(SwitchId.WALL_MATERIAL).plainName)
        assertEquals("Echo start", SwitchLabelRegistry.get(SwitchId.MIX_TIME).plainName)
        assertEquals("Clean mode", SwitchLabelRegistry.get(SwitchId.MIN_PHASE_HRIR).plainName)
        assertEquals("Smooth direction", SwitchLabelRegistry.get(SwitchId.INTERP_MODE).plainName)
        assertEquals("Mono to 3D", SwitchLabelRegistry.get(SwitchId.MONO_TO_3D).plainName)
    }

    @Test
    fun fivePresetsHaveExactParametersAndTooltips() {
        assertEquals(5, SpatialPreset.BUILT_IN.size)

        // Reference
        assertEquals(0.0f, SpatialPreset.REFERENCE.rt60Seconds, 1e-4f)
        assertEquals(100, SpatialPreset.REFERENCE.dryPercent)
        assertFalse(SpatialPreset.REFERENCE.roomEnabled)
        assertEquals(PresetMotionMode.OFF, SpatialPreset.REFERENCE.motionMode)
        assertEquals("Flat calibration. No room, no motion.", SpatialPreset.REFERENCE.tooltip)

        // Studio
        assertEquals(0.4f, SpatialPreset.STUDIO.rt60Seconds, 1e-4f)
        assertEquals(4.0f, SpatialPreset.STUDIO.roomSizeMeters, 1e-4f)
        assertEquals(20.0f, SpatialPreset.STUDIO.mixTimeMs, 1e-4f)
        assertEquals(85, SpatialPreset.STUDIO.dryPercent)
        assertTrue(SpatialPreset.STUDIO.nearFieldEnabled)
        assertTrue(SpatialPreset.STUDIO.elevationNotchEnabled)
        assertEquals(PresetMotionMode.OFF, SpatialPreset.STUDIO.motionMode)
        assertEquals("Small treated room. Focused listening.", SpatialPreset.STUDIO.tooltip)

        // Club
        assertEquals(0.9f, SpatialPreset.CLUB.rt60Seconds, 1e-4f)
        assertEquals(8.0f, SpatialPreset.CLUB.roomSizeMeters, 1e-4f)
        assertEquals(35.0f, SpatialPreset.CLUB.mixTimeMs, 1e-4f)
        assertEquals(65, SpatialPreset.CLUB.dryPercent)
        assertTrue(SpatialPreset.CLUB.dynamicLoudnessEnabled)
        assertEquals("Live band in a small room.", SpatialPreset.CLUB.tooltip)

        // Hall
        assertEquals(2.4f, SpatialPreset.HALL.rt60Seconds, 1e-4f)
        assertEquals(22.0f, SpatialPreset.HALL.roomSizeMeters, 1e-4f)
        assertEquals(60.0f, SpatialPreset.HALL.mixTimeMs, 1e-4f)
        assertEquals(45, SpatialPreset.HALL.dryPercent)
        assertEquals(-18.0f, SpatialPreset.HALL.lufsTarget, 1e-4f)
        assertEquals("Concert hall. Orchestral and ambient.", SpatialPreset.HALL.tooltip)

        // 8D Orbit
        assertEquals(1.2f, SpatialPreset.ORBIT_8D.rt60Seconds, 1e-4f)
        assertEquals(10.0f, SpatialPreset.ORBIT_8D.roomSizeMeters, 1e-4f)
        assertEquals(40.0f, SpatialPreset.ORBIT_8D.mixTimeMs, 1e-4f)
        assertEquals(60, SpatialPreset.ORBIT_8D.dryPercent)
        assertEquals(PresetMotionMode.ORBIT, SpatialPreset.ORBIT_8D.motionMode)
        assertEquals(30.0f, SpatialPreset.ORBIT_8D.motionSpeedDegPerSec, 1e-4f)
        assertEquals(HeightSwayLevel.SUBTLE, SpatialPreset.ORBIT_8D.heightSway)
        assertTrue(SpatialPreset.ORBIT_8D.bassAnchorEnabled)
        assertTrue(SpatialPreset.ORBIT_8D.dynamicLoudnessEnabled)
        assertEquals("Sound circles your head in a real room.", SpatialPreset.ORBIT_8D.tooltip)
        assertEquals("Two rooms, one slider.", SpatialPreset.BLEND_TOOLTIP)
    }

    @Test
    fun firstLaunchDefaultPresetIsStudioNever8dOrbit() {
        assertEquals(SpatialPreset.STUDIO.id, SpatialPreset.FIRST_LAUNCH_DEFAULT.id)
        assertEquals(SpatialPreset.STUDIO.id, AppSettings().activeSpatialPresetId)
        assertNotEquals(SpatialPreset.ORBIT_8D.id, AppSettings().activeSpatialPresetId)
    }

    @Test
    fun exportMetadataStampsCanonicalAttributionFields() {
        val meta = ExportMetadata.create(version = "1.7.0-export", author = "SniperOfTDM")
        val tags = meta.toTagMap()
        assertEquals("ArbitalStar 1.7.0-export", tags["SOFTWARE"])
        assertEquals("Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM", tags["COMMENT"])
        assertEquals("Rendered with ArbitalStar — 1.7.0-export — SniperOfTDM", tags["DESCRIPTION"])
        assertEquals("ArbitalStar spatial engine", tags["ENCODER"])
    }
}
