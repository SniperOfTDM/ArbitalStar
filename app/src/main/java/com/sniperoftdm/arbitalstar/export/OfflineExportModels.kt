// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.export

import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.HrtfEarProfile
import com.sniperoftdm.arbitalstar.app.WallMaterialPreset
import com.sniperoftdm.arbitalstar.spatial.presets.HeightSwayLevel
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
enum class ExportOutputFormat(
    val nativeCode: Int,
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsBitrate: Boolean,
    val bytesPerFrameStereo: Double
) {
    WAV_16(0, "WAV 16-bit", "wav", "audio/wav", false, 4.0),
    WAV_24(1, "WAV 24-bit", "wav", "audio/wav", false, 6.0),
    WAV_32F(2, "WAV 32-bit float", "wav", "audio/wav", false, 8.0),
    FLAC_16(3, "FLAC 16-bit", "flac", "audio/flac", false, 2.45),
    FLAC_24(4, "FLAC 24-bit", "flac", "audio/flac", false, 3.85),
    M4A(6, "M4A (AAC)", "m4a", "audio/mp4", true, 0.0),
    MP3(5, "MP3", "mp3", "audio/mpeg", true, 0.0);

    companion object {
        val BITRATE_OPTIONS_KBPS: List<Int> = listOf(128, 192, 256, 320)
        val SAMPLE_RATE_OPTIONS: List<Int> = listOf(44100, 48000, 96000)
    }
}

@Immutable
enum class ExportLoudnessMode(val plainLabel: String) {
    MATCH_PRESET("Match preset"),
    CUSTOM("Custom"),
    OFF("Off")
}

@Immutable
enum class ExportRoomTailMode(val plainLabel: String) {
    AUTO_3X_RT60("Auto (3× echo)"),
    FIXED_SECONDS("Fixed s"),
    NONE("None")
}

/**
 * Keyframe on the 2D azimuth/elevation manual path canvas (Stage 2.2 / Stage 3.2).
 */
@Immutable
data class PathPoint(
    val tNorm: Float, // 0.0 .. 1.0
    val azDeg: Float, // 0.0 .. 360.0
    val elDeg: Float  // -90.0 .. +90.0
)

/**
 * Manual path editor math (Stage 3.2):
 * - Resamples finger-drawn strokes into evenly spaced keyframes (default 100 ms interval).
 * - Evaluates (az, el) using spherical linear interpolation (SLERP) on the unit sphere so
 *   both live 5 s preview and C++ offline export follow the exact same smooth trajectory.
 */
object ManualPathMath {
    private data class Vec3(val x: Float, val y: Float, val z: Float)

    private fun wrap360(deg: Float): Float {
        val r = deg % 360f
        return if (r < 0f) r + 360f else r
    }

    private fun toUnitVec(azDeg: Float, elDeg: Float): Vec3 {
        val az = wrap360(azDeg) * (PI / 180.0)
        val el = elDeg.coerceIn(-90f, 90f) * (PI / 180.0)
        val cosEl = cos(el)
        return Vec3(
            x = (cosEl * sin(az)).toFloat(),
            y = sin(el).toFloat(),
            z = (-cosEl * cos(az)).toFloat()
        )
    }

    private fun toSpherical(v: Vec3): Pair<Float, Float> {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        if (len < 1e-6f) return 0f to 0f
        val nx = v.x / len
        val ny = (v.y / len).coerceIn(-1f, 1f)
        val nz = v.z / len
        val horiz = sqrt(nx * nx + nz * nz)
        val az = wrap360((atan2(nx.toDouble(), (-nz).toDouble()) * (180.0 / PI)).toFloat())
        val el = (atan2(ny.toDouble(), horiz.toDouble()) * (180.0 / PI)).toFloat()
        return az to el
    }

    private fun slerp(a: Vec3, b: Vec3, t: Float): Vec3 {
        val tc = t.coerceIn(0f, 1f)
        val dot = (a.x * b.x + a.y * b.y + a.z * b.z).coerceIn(-1f, 1f)
        if (dot > 0.9995f) {
            val rx = a.x + (b.x - a.x) * tc
            val ry = a.y + (b.y - a.y) * tc
            val rz = a.z + (b.z - a.z) * tc
            val l = sqrt(rx * rx + ry * ry + rz * rz)
            return if (l > 1e-6f) Vec3(rx / l, ry / l, rz / l) else a
        }
        if (dot < -0.9995f) {
            var ox = if (kotlin.math.abs(a.y) < 0.9f) 0f else 1f
            var oy = if (kotlin.math.abs(a.y) < 0.9f) 1f else 0f
            var oz = 0f
            val od = ox * a.x + oy * a.y + oz * a.z
            ox -= od * a.x; oy -= od * a.y; oz -= od * a.z
            val ol = sqrt(ox * ox + oy * oy + oz * oz)
            if (ol > 1e-6f) { ox /= ol; oy /= ol; oz /= ol }
            val theta = (PI * tc).toFloat()
            val c = cos(theta); val s = sin(theta)
            return Vec3(a.x * c + ox * s, a.y * c + oy * s, a.z * c + oz * s)
        }
        val theta = acos(dot)
        val sinT = sin(theta)
        val wA = sin((1f - tc) * theta) / sinT
        val wB = sin(tc * theta) / sinT
        return Vec3(a.x * wA + b.x * wB, a.y * wA + b.y * wB, a.z * wA + b.z * wB)
    }

    /**
     * Resamples raw drawn points into evenly spaced keyframes at [intervalMs] across [durationSec].
     */
    fun resample(
        rawPoints: List<PathPoint>,
        durationSec: Float = 10f,
        intervalMs: Int = 100
    ): List<PathPoint> {
        if (rawPoints.size <= 1) return rawPoints
        val sorted = rawPoints.sortedBy { it.tNorm }
        val safeDurMs = (durationSec.coerceIn(0.5f, 120f) * 1000f)
        val safeStepMs = intervalMs.coerceIn(25, 2000)
        val count = max(2, (safeDurMs / safeStepMs).roundToInt() + 1)
        return List(count) { idx ->
            val tNorm = idx.toFloat() / (count - 1).toFloat()
            val (az, el) = evaluate(sorted, elapsedSec = tNorm * durationSec, durationSec = durationSec, loop = false)
            PathPoint(tNorm = tNorm, azDeg = az, elDeg = el)
        }
    }

    /**
     * Generates a smooth Figure-8 starter trajectory (0° -> 90°/+25° -> 180°/0° -> 270°/-25° -> 360°/0°)
     * resampled at [intervalMs] so users can test & preview Manual Path in one tap.
     */
    fun buildFigure8Starter(durationSec: Float = 10f, intervalMs: Int = 100): List<PathPoint> {
        val raw = listOf(
            PathPoint(0.00f, 0f, 0f),
            PathPoint(0.125f, 45f, 22f),
            PathPoint(0.25f, 90f, 30f),
            PathPoint(0.375f, 135f, 15f),
            PathPoint(0.50f, 180f, 0f),
            PathPoint(0.625f, 225f, -22f),
            PathPoint(0.75f, 270f, -30f),
            PathPoint(0.875f, 315f, -15f),
            PathPoint(1.00f, 360f, 0f)
        )
        return resample(raw, durationSec = durationSec, intervalMs = intervalMs)
    }

    /**
     * Evaluates (azimuthDeg, elevationDeg) at [elapsedSec] using spherical SLERP.
     * Matches C++ [arbiter::OfflineExportEngine::evaluateManualPathSlerp].
     */
    fun evaluate(
        points: List<PathPoint>,
        elapsedSec: Float,
        durationSec: Float,
        loop: Boolean
    ): Pair<Float, Float> {
        if (points.isEmpty()) return 0f to 0f
        if (points.size == 1) return wrap360(points[0].azDeg) to points[0].elDeg.coerceIn(-90f, 90f)

        val dur = max(0.1f, durationSec)
        val rawNorm = elapsedSec / dur
        val tNorm = if (loop) {
            val f = rawNorm - floor(rawNorm)
            if (f < 0f) f + 1f else f
        } else {
            rawNorm.coerceIn(0f, 1f)
        }

        if (tNorm <= points.first().tNorm) {
            return wrap360(points.first().azDeg) to points.first().elDeg.coerceIn(-90f, 90f)
        }
        if (tNorm >= points.last().tNorm) {
            if (loop && points.last().tNorm < 1f) {
                val span = max(1e-5f, (1f - points.last().tNorm) + points.first().tNorm)
                val localT = (tNorm - points.last().tNorm) / span
                val v = slerp(
                    toUnitVec(points.last().azDeg, points.last().elDeg),
                    toUnitVec(points.first().azDeg, points.first().elDeg),
                    localT
                )
                return toSpherical(v)
            }
            return wrap360(points.last().azDeg) to points.last().elDeg.coerceIn(-90f, 90f)
        }

        var idx = 0
        while (idx + 1 < points.size && points[idx + 1].tNorm < tNorm) {
            idx++
        }
        val p0 = points[idx]
        val p1 = points[idx + 1]
        val span = max(1e-5f, p1.tNorm - p0.tNorm)
        val localT = ((tNorm - p0.tNorm) / span).coerceIn(0f, 1f)
        val v = slerp(toUnitVec(p0.azDeg, p0.elDeg), toUnitVec(p1.azDeg, p1.elDeg), localT)
        return toSpherical(v)
    }
}

/**
 * Export-local configuration snapshot (changes here NEVER mutate live playback state).
 */
@Immutable
data class ExportRenderConfig(
    val preset: SpatialPreset = SpatialPreset.FIRST_LAUNCH_DEFAULT,
    val isHybridBlend: Boolean = false,
    // Movement
    val motionMode: PresetMotionMode = PresetMotionMode.OFF,
    val motionSpeedDegPerSec: Float = 30f,
    val motionCounterClockwise: Boolean = false,
    val heightSway: HeightSwayLevel = HeightSwayLevel.OFF,
    val followHeadGyro: Boolean = false,
    val manualPathPoints: List<PathPoint> = emptyList(),
    val manualPathLoop: Boolean = true,
    val manualPathDurationSec: Float = 10f,
    val manualResampleIntervalMs: Int = 100,
    // Speed & Pitch
    val playbackSpeed: Float = 1.0f,
    val pitchLockedWsola: Boolean = true,
    val pitchSemitones: Float = 0.0f,
    val formantPreserve: Boolean = true,
    // Export-local switches (snapshot of live state, overridable without touching live)
    val spatializerEnabled: Boolean = true,
    val roomEnabled: Boolean = true,
    val rt60Seconds: Float = 0.4f,
    val roomSizeMeters: Float = 4.0f,
    val mixTimeMs: Float = 20.0f,
    val dryWetRatio: Float = 0.15f,
    val airAbsorption: Float = 0.15f,
    val wallMaterial: WallMaterialPreset = WallMaterialPreset.WOOD,
    val wallDampingLow: Float = WallMaterialPreset.WOOD.dampLow,
    val wallDampingMid: Float = WallMaterialPreset.WOOD.dampMid,
    val wallDampingHigh: Float = WallMaterialPreset.WOOD.dampHigh,
    val stereoSpreadDeg: Float = 30.0f,
    val bassAnchorEnabled: Boolean = false,
    val dynamicLoudnessEnabled: Boolean = false,
    val dynamicEqEnabled: Boolean = false,
    val limiterEnabled: Boolean = true,
    val dopplerEnabled: Boolean = false,
    val earlyReflectionHrtf: Boolean = false,
    val nearFieldEnabled: Boolean = true,
    val elevationNotchEnabled: Boolean = true,
    val elevationEqEnabled: Boolean = false,
    val frontBackEqEnabled: Boolean = false,
    val enhancedElevationEnabled: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqBandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val audioBalance: Float = 0f,
    val monoTo3dEnabled: Boolean = true,
    // Head model
    val hrtfPackName: String = "MIT KEMAR (DF-EQ)",
    val hrtfPackPath: String? = null,
    val earProfile: HrtfEarProfile = HrtfEarProfile.BALANCED,
    val flatCalibrationDfEq: Boolean = false,
    val cleanModeMinPhase: Boolean = false,
    val smoothDirectionMagItd: Boolean = false,
    // Output
    val outputSampleRate: Int = 48000,
    val outputFormat: ExportOutputFormat = ExportOutputFormat.WAV_16,
    val bitrateKbps: Int = 256,
    val loudnessMode: ExportLoudnessMode = ExportLoudnessMode.MATCH_PRESET,
    val customTargetLufs: Float = -16f,
    val trimStartMs: Int = 0,
    val trimEndMs: Int = 0,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val roomTailMode: ExportRoomTailMode = ExportRoomTailMode.AUTO_3X_RT60,
    val roomTailFixedSec: Float = 2.0f,
    val fileName: String = "Track — 8D — Studio.wav"
) {
    val effectiveLufsEnabled: Boolean
        get() = when (loudnessMode) {
            ExportLoudnessMode.MATCH_PRESET -> preset.lufsNormalizationEnabled
            ExportLoudnessMode.CUSTOM -> true
            ExportLoudnessMode.OFF -> false
        }

    val effectiveTargetLufs: Float
        get() = when (loudnessMode) {
            ExportLoudnessMode.MATCH_PRESET -> preset.lufsTarget
            ExportLoudnessMode.CUSTOM -> customTargetLufs
            ExportLoudnessMode.OFF -> -16f
        }

    val effectiveRoomTailSec: Float
        get() = when (roomTailMode) {
            ExportRoomTailMode.AUTO_3X_RT60 -> if (roomEnabled && dryWetRatio > 0.005f) 3f * rt60Seconds else 0f
            ExportRoomTailMode.FIXED_SECONDS -> roomTailFixedSec.coerceIn(0f, 24f)
            ExportRoomTailMode.NONE -> 0f
        }

    fun effectiveOutputDurationSec(trackDurationMs: Long): Double {
        val rawStart = trimStartMs.coerceAtLeast(0).toDouble()
        val rawEnd = if (trimEndMs > trimStartMs) min(trimEndMs.toLong(), trackDurationMs).toDouble() else trackDurationMs.toDouble()
        val trimmedSec = max(0.0, (rawEnd - rawStart) / 1000.0)
        val speedAdjusted = trimmedSec / playbackSpeed.coerceIn(0.5f, 2.0f).toDouble()
        return speedAdjusted + effectiveRoomTailSec.toDouble()
    }

    /**
     * Effective output sample rate — Android AAC encoders support up to 48 kHz cleanly.
     */
    val effectiveOutputSampleRate: Int
        get() = if (outputFormat == ExportOutputFormat.M4A) min(outputSampleRate, 48000) else outputSampleRate

    /**
     * Estimates final exported file size in megabytes (MB) based on duration, sample rate,
     * output format, and chosen bitrate (for M4A / MP3).
     */
    fun estimateOutputSizeMb(trackDurationMs: Long): Double {
        val totalSec = effectiveOutputDurationSec(trackDurationMs)
        if (totalSec <= 0.0) return 0.0
        val bytes = if (outputFormat.supportsBitrate) {
            totalSec * (bitrateKbps.coerceIn(64, 512) * 1000.0 / 8.0) + 16_384.0
        } else {
            totalSec * effectiveOutputSampleRate.toDouble() * outputFormat.bytesPerFrameStereo + 4_096.0
        }
        return bytes / (1024.0 * 1024.0)
    }

    /**
     * Estimates offline render wall-clock time in seconds on mobile ARM64 (measured ~45x realtime on POCO X7 Pro).
     */
    fun estimateRenderSeconds(trackDurationMs: Long, realtimeFactor: Double = 45.0): Double {
        val totalSec = effectiveOutputDurationSec(trackDurationMs)
        val base = totalSec / max(1.0, realtimeFactor)
        val twoPassFactor = if (effectiveLufsEnabled) 1.25 else 1.0
        val encodeOverhead = if (outputFormat.supportsBitrate) 0.45 else 0.15
        return max(0.2, base * twoPassFactor + encodeOverhead)
    }

    fun applyPreset(p: SpatialPreset, trackTitle: String? = null, hybrid: Boolean = false): ExportRenderConfig {
        val ext = outputFormat.extension
        val safeName = trackTitle?.takeIf { it.isNotBlank() }?.let { buildDefaultFileName(it, p.name, ext) } ?: fileName
        return copy(
            preset = p,
            isHybridBlend = hybrid,
            motionMode = p.motionMode,
            motionSpeedDegPerSec = if (p.motionSpeedDegPerSec > 0f) p.motionSpeedDegPerSec else motionSpeedDegPerSec,
            heightSway = p.heightSway,
            roomEnabled = p.roomEnabled,
            rt60Seconds = p.rt60Seconds,
            roomSizeMeters = p.roomSizeMeters,
            mixTimeMs = p.mixTimeMs,
            dryWetRatio = p.dryWetRatio,
            airAbsorption = p.airAbsorption,
            wallMaterial = p.wallMaterial,
            wallDampingLow = p.wallDampingLow,
            wallDampingMid = p.wallDampingMid,
            wallDampingHigh = p.wallDampingHigh,
            stereoSpreadDeg = p.stereoSpreadDeg,
            bassAnchorEnabled = p.bassAnchorEnabled,
            dynamicLoudnessEnabled = p.dynamicLoudnessEnabled,
            limiterEnabled = p.limiterEnabled,
            nearFieldEnabled = p.nearFieldEnabled,
            elevationNotchEnabled = p.elevationNotchEnabled,
            customTargetLufs = p.lufsTarget,
            fileName = safeName
        )
    }

    companion object {
        fun buildDefaultFileName(trackTitle: String, presetName: String, extension: String): String {
            val cleanTrack = trackTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "Track" }
            val cleanPreset = presetName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "Studio" }
            return "$cleanTrack — 8D — $cleanPreset.$extension"
        }

        fun fromLiveSnapshot(
            settings: AppSettings,
            trackTitle: String,
            isHrtfEnabled: Boolean,
            activeMotionMode: PresetMotionMode? = null,
            motionSpeedDegPerSec: Float? = null
        ): ExportRenderConfig {
            val activePreset = SpatialPreset.byId(settings.activeSpatialPresetId, settings.customSpatialPresets)
            val resolvedMotion = activeMotionMode ?: activePreset.motionMode
            val resolvedSpeed = motionSpeedDegPerSec ?: if (activePreset.motionSpeedDegPerSec > 0f) {
                activePreset.motionSpeedDegPerSec
            } else {
                30f
            }
            val ext = ExportOutputFormat.WAV_16.extension
            return ExportRenderConfig(
                preset = activePreset,
                motionMode = resolvedMotion,
                motionSpeedDegPerSec = resolvedSpeed,
                heightSway = if (resolvedMotion != PresetMotionMode.OFF) activePreset.heightSway else HeightSwayLevel.OFF,
                playbackSpeed = settings.playbackSpeed,
                pitchLockedWsola = settings.wsolaVarispeedEnabled,
                spatializerEnabled = isHrtfEnabled || true, // 8D export defaults spatial ON
                roomEnabled = settings.spatialRoomMode.nativeIndex > 0 && settings.roomDryWetRatio > 0.005f,
                rt60Seconds = settings.roomRt60Sec,
                roomSizeMeters = settings.roomSizeMeters,
                mixTimeMs = settings.roomMixTimeMs,
                dryWetRatio = settings.roomDryWetRatio,
                airAbsorption = settings.roomAirAbsorption,
                wallMaterial = settings.wallMaterial,
                wallDampingLow = settings.wallDampingLow,
                wallDampingMid = settings.wallDampingMid,
                wallDampingHigh = settings.wallDampingHigh,
                stereoSpreadDeg = settings.stereoSpreadDeg,
                bassAnchorEnabled = settings.bassAnchorEnabled,
                dynamicLoudnessEnabled = settings.dynamicLoudnessEnabled,
                dynamicEqEnabled = settings.dynamicEqEnabled,
                limiterEnabled = settings.audioGlazeEnabled,
                dopplerEnabled = settings.dopplerEnabled,
                earlyReflectionHrtf = settings.earlyReflectionHrtf,
                nearFieldEnabled = settings.nearFieldHrtfEnabled,
                elevationNotchEnabled = settings.pinnaNotchEnabled,
                elevationEqEnabled = settings.elevationEqEnabled,
                frontBackEqEnabled = settings.frontBackEqEnabled,
                eqEnabled = settings.eqEnabled,
                eqBandGainsDb = settings.eqBandGainsDb,
                audioBalance = settings.audioBalance,
                monoTo3dEnabled = settings.monoTo3dEnabled,
                hrtfPackName = settings.activeExternalHrtfName ?: "MIT KEMAR (DF-EQ)",
                hrtfPackPath = settings.activeExternalHrtfPath,
                earProfile = settings.hrtfEarProfile,
                cleanModeMinPhase = settings.minPhaseHrirEnabled,
                smoothDirectionMagItd = settings.magnitudeItdInterpEnabled,
                loudnessMode = if (settings.normalizationEnabled) ExportLoudnessMode.CUSTOM else ExportLoudnessMode.OFF,
                customTargetLufs = settings.targetLufs,
                fileName = buildDefaultFileName(trackTitle, activePreset.name, ext)
            )
        }
    }
}

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Rendering(val progress: Float, val statusText: String) : ExportUiState
    data class Completed(
        val outputFilePath: String,
        val displayLocation: String,
        val fileSizeMb: Double,
        val elapsedSec: Double,
        val measuredLufs: Float,
        val measuredTruePeakDbtp: Float,
        val formatFallbackNotice: String? = null,
        val contentUri: String? = null,
        val mimeType: String = "audio/wav"
    ) : ExportUiState
    data class Failed(val message: String) : ExportUiState
}
