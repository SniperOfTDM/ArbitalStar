// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.sniperoftdm.arbitalstar.spatial.presets.HeightSwayLevel
import com.sniperoftdm.arbitalstar.spatial.presets.PresetMotionMode
import com.sniperoftdm.arbitalstar.spatial.presets.SpatialPreset
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

@Immutable
data class WheelColorSwatch(
    val name: String,
    val argb: Long
) {
    val color: Color get() = Color(argb)
}

@Immutable
enum class ProgressBarStyle(val label: String, val subtitle: String) {
    CLASSIC("Classic", "Sleek glass pill slider"),
    LIQUID_WAVE("Liquid Wave", "Animated glowing sine ribbon"),
    STUDIO_METER("Studio Meter", "Segmented LED hardware blocks"),
    ADAPTIVE_WAVEFORM("Adaptive", "Persistent track waveform & bass bloom")
}

@Immutable
enum class HrtfEarProfile(
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val pinnaScale: Float
) {
    EXTRA_COMPACT("X-Compact", "XS", "Smallest pinna · sharpest overhead notch (+20%)", 1.20f),
    COMPACT("Compact", "S", "Compact pinna · brighter height cues (+12%)", 1.12f),
    BALANCED("Balanced", "M", "Nominal MIT KEMAR dummy head (1.00x)", 1.00f),
    WIDE("Wide", "L", "Wider pinna · broader horizontal stage (-9%)", 0.91f),
    EXTRA_WIDE("X-Wide", "XL", "Widest head & pinna · deepest ITD (-16%)", 0.84f)
}

@Immutable
enum class HrtfDataset(
    val nativeIndex: Int,
    val label: String,
    val stageTitle: String,
    val subtitle: String
) {
    NEUMANN_KU100(
        nativeIndex = 1,
        label = "Neumann KU100",
        stageTitle = "NEUMANN KU100 STUDIO",
        subtitle = "Full-sphere studio dummy head · flat bass, zero treble glare"
    ),
    MIT_KEMAR_DF(
        nativeIndex = 0,
        label = "MIT KEMAR (DF-EQ)",
        stageTitle = "KEMAR DF-EQ STAGE",
        subtitle = "710-dir MIT Media Lab · crisp pinna articulation & close focus"
    )
}

@Immutable
enum class UiThemeStyle(val label: String, val subtitle: String) {
    GLASS_CLAY("Glass-Clay", "Ambient neon orbs & inflated clay controls"),
    LIQUID_GLASS("Liquid Glass", "iOS 26 dark OLED & refractive glass lenses")
}

@Immutable
enum class LiquidGlassAccentMode(val label: String) {
    IOS_SEMANTIC("iOS Blue & Green"),
    ALBUM_TINTED("Album Art Tint")
}

@Immutable
enum class LiquidGlassNavStyle(val label: String, val subtitle: String) {
    ROTARY_WHEEL("Rotary Wheel", "OLED Liquid Glass dial with refractive center"),
    GLASS_PILL_BAR("Glass Pill Bar", "Floating iOS 26 bottom tab bar (hides wheel)")
}

@Immutable
enum class UpdateCheckInterval(val label: String, val intervalMs: Long) {
    HOURLY("1h", 1L * 60L * 60L * 1000L),
    SIX_HOURS("6h", 6L * 60L * 60L * 1000L),
    TWELVE_HOURS("12h", 12L * 60L * 60L * 1000L),
    DAILY("24h", 24L * 60L * 60L * 1000L),
    WEEKLY("7d", 7L * 24L * 60L * 60L * 1000L)
}

@Immutable
enum class SpatialRoomMode(
    val nativeIndex: Int,
    val label: String,
    val subtitle: String
) {
    DRY(0, "Dry", "Anechoic near-head reference"),
    STUDIO(1, "Studio", "6-wall IS + 16-line FDN damped room"),
    HALL(2, "Hall", "Spacious diffused concert-hall acoustics");

    fun next(): SpatialRoomMode = entries[(ordinal + 1) % entries.size]
}

@Immutable
enum class RoomEnginePreset(
    val nativeIndex: Int,
    val label: String,
    val rt60Sec: Float,
    val sizeMeters: Float,
    val mixTimeMs: Float,
    val dampLow: Float,
    val dampMid: Float,
    val dampHigh: Float,
    val dryWet: Float,
    val airAbs: Float
) {
    DRY_STUDIO(0, "Dry Studio", 0.4f, 3.0f, 18f, 0.15f, 0.25f, 0.35f, 0.15f, 0.15f),
    SMALL_ROOM(1, "Small Room", 0.8f, 5.0f, 28f, 0.10f, 0.15f, 0.20f, 0.24f, 0.25f),
    STUDIO(2, "Studio", 1.0f, 6.0f, 35f, 0.05f, 0.10f, 0.15f, 0.28f, 0.30f),
    CONCERT_HALL(3, "Concert Hall", 2.2f, 20.0f, 65f, 0.10f, 0.15f, 0.20f, 0.45f, 0.50f),
    CATHEDRAL(4, "Cathedral", 4.5f, 35.0f, 100f, 0.03f, 0.05f, 0.08f, 0.62f, 0.70f),
    CUSTOM(5, "Custom", 0.8f, 5.5f, 30f, 0.10f, 0.15f, 0.20f, 0.24f, 0.0f)
}

@Immutable
enum class WallMaterialPreset(
    val nativeIndex: Int,
    val label: String,
    val dampLow: Float,
    val dampMid: Float,
    val dampHigh: Float
) {
    PLASTER(0, "Plaster", 0.05f, 0.10f, 0.15f),
    WOOD(1, "Wood", 0.10f, 0.15f, 0.20f),
    GLASS(2, "Glass", 0.02f, 0.05f, 0.10f),
    CONCRETE(3, "Concrete", 0.03f, 0.05f, 0.08f),
    CARPET(4, "Carpet", 0.40f, 0.60f, 0.75f),
    CUSTOM(5, "Custom", 0.10f, 0.15f, 0.20f)
}

@Immutable
data class AppSettings(
    val showAudioQualityBadge: Boolean = true,
    val randomizeWheelColors: Boolean = false,
    val wheelColorsByRoute: Map<String, Long> = DEFAULT_WHEEL_COLORS,
    val audioBalance: Float = 0f,
    val playbackSpeed: Float = 1f,
    val normalizationEnabled: Boolean = false,
    val audioGlazeEnabled: Boolean = true,
    val minTrackDurationSec: Int = 0,
    val hasVerifiedLocalLibrary: Boolean = false,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.ADAPTIVE_WAVEFORM,
    val hrtfEarProfile: HrtfEarProfile = HrtfEarProfile.BALANCED,
    val hrtfDataset: HrtfDataset = HrtfDataset.MIT_KEMAR_DF,
    val activeExternalHrtfPath: String? = null,
    val activeExternalHrtfName: String? = null,
    val wideStereoSpatial: Boolean = true,
    val stereoSpreadDeg: Float = 30f,
    val spatialRoomMode: SpatialRoomMode = SpatialRoomMode.STUDIO,
    val roomSize: Float = 1.0f,
    val roomDamping: Float = 0.34f,
    val roomPreset: RoomEnginePreset = RoomEnginePreset.SMALL_ROOM,
    val roomRt60Sec: Float = 0.8f,
    val roomSizeMeters: Float = 5.5f,
    val roomMixTimeMs: Float = 30f,
    val wallMaterial: WallMaterialPreset = WallMaterialPreset.WOOD,
    val wallDampingLow: Float = 0.10f,
    val wallDampingMid: Float = 0.15f,
    val wallDampingHigh: Float = 0.20f,
    val roomDryWetRatio: Float = 0.24f,
    val roomAirAbsorption: Float = 0.0f,
    val roomListenerOffsetX: Float = 0.0f,
    val earlyReflectionHrtf: Boolean = false,
    val dopplerEnabled: Boolean = false,
    // Q7 Stage 1 HRTF toggles (all default OFF)
    val minPhaseHrirEnabled: Boolean = false,
    val magnitudeItdInterpEnabled: Boolean = false,
    val nearFieldHrtfEnabled: Boolean = false,
    val pinnaNotchEnabled: Boolean = false,
    val elevationEqEnabled: Boolean = false,
    val frontBackEqEnabled: Boolean = false,
    val targetLufs: Float = -16f,
    val dynamicLoudnessEnabled: Boolean = false,
    val dynamicEqEnabled: Boolean = false,
    val wsolaVarispeedEnabled: Boolean = false,
    val gaplessCrossfadeMs: Float = 5f,
    val hrtfLongCrossfadeEnabled: Boolean = false,
    val bassAnchorEnabled: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqBandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val eqPresetName: String = "Flat",
    val gaplessPlaybackEnabled: Boolean = true,
    val hasSeenOnboarding: Boolean = false,
    val uiThemeStyle: UiThemeStyle = UiThemeStyle.GLASS_CLAY,
    val liquidGlassAccentMode: LiquidGlassAccentMode = LiquidGlassAccentMode.IOS_SEMANTIC,
    val liquidGlassNavStyle: LiquidGlassNavStyle = LiquidGlassNavStyle.ROTARY_WHEEL,
    val liquidGlassIslandPill: Boolean = true,
    val reducedGlassEffects: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val updateCheckInterval: UpdateCheckInterval = UpdateCheckInterval.HOURLY,
    val autoDownloadUpdates: Boolean = true,
    val autoDownloadWifiOnly: Boolean = true,
    val autoInstallUpdates: Boolean = false,
    val skippedUpdateVersion: String? = null,
    val lastUpdateCheckMs: Long = 0L,
    // Q8: First-launch default preset = Studio (never 8D Orbit)
    val activeSpatialPresetId: String = SpatialPreset.FIRST_LAUNCH_DEFAULT.id,
    val customSpatialPresets: List<SpatialPreset> = emptyList(),
    val monoTo3dEnabled: Boolean = true
) {
    fun colorForRoute(route: String): Color {
        val argb = wheelColorsByRoute[route] ?: DEFAULT_WHEEL_COLORS[route] ?: 0xFF00F0FFL
        return Color(argb)
    }

    companion object {
        val AVAILABLE_SWATCHES: List<WheelColorSwatch> = listOf(
            WheelColorSwatch("Electric Cyan", 0xFF00F0FFL),
            WheelColorSwatch("Crimson Pulse", 0xFFFF3B6BL),
            WheelColorSwatch("Neon Violet", 0xFFA855F7L),
            WheelColorSwatch("Emerald Mint", 0xFF10F5A0L),
            WheelColorSwatch("Solar Amber", 0xFFFFB020L),
            WheelColorSwatch("Cobalt Glow", 0xFF3B82F6L),
            WheelColorSwatch("Coral Sunset", 0xFFFF6B4AL),
            WheelColorSwatch("Magenta Spark", 0xFFEC4899L)
        )

        val DEFAULT_WHEEL_COLORS: Map<String, Long> = mapOf(
            ArbitalRoutes.PLAYER to 0xFF00F0FFL,     // Electric Cyan
            ArbitalRoutes.LIBRARY to 0xFF3B82F6L,    // Cobalt Glow
            ArbitalRoutes.EQUALIZER to 0xFFFF3B6BL,  // Crimson Pulse
            ArbitalRoutes.SPATIAL to 0xFFA855F7L,    // Neon Violet
            ArbitalRoutes.SETTINGS to 0xFF10F5A0L    // Emerald Mint
        )
    }
}

/**
 * Persists user UI/audio display preferences (Red/Hi-Res Audio quality badge toggle,
 * per-screen Wheel colors, and random-color mode) in SharedPreferences.
 */
class AppSettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingCommitJob: Job? = null

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    /**
     * Atomically flushes all critical DSP & user preferences to disk via SharedPreferences.commit()
     * (which writes to a backup XML, fsyncs, and atomically replaces the settings file so a process
     * kill mid-write never loses knob values or resets everything).
     */
    fun flushSync() {
        pendingCommitJob?.cancel()
        val s = _settings.value
        runCatching {
            prefs.edit()
                .putFloat(KEY_AUDIO_BALANCE, s.audioBalance)
                .putFloat(KEY_PLAYBACK_SPEED, s.playbackSpeed)
                .putBoolean(KEY_NORMALIZATION, s.normalizationEnabled)
                .putBoolean(KEY_AUDIO_GLAZE, s.audioGlazeEnabled)
                .putString(KEY_HRTF_EAR_PROFILE, s.hrtfEarProfile.name)
                .putString(KEY_HRTF_DATASET, s.hrtfDataset.name)
                .putBoolean(KEY_WIDE_STEREO_SPATIAL, s.wideStereoSpatial)
                .putFloat(KEY_STEREO_SPREAD_DEG, s.stereoSpreadDeg)
                .putString(KEY_SPATIAL_ROOM_MODE, s.spatialRoomMode.name)
                .putFloat(KEY_ROOM_SIZE, s.roomSize)
                .putFloat(KEY_ROOM_DAMPING, s.roomDamping)
                .putBoolean(KEY_BASS_ANCHOR, s.bassAnchorEnabled)
                .putBoolean(KEY_EQ_ENABLED, s.eqEnabled)
                .putString(KEY_EQ_BAND_GAINS, s.eqBandGainsDb.joinToString(","))
                .putString(KEY_EQ_PRESET_NAME, s.eqPresetName)
                .putBoolean(KEY_GAPLESS_PLAYBACK, s.gaplessPlaybackEnabled)
                .putString(KEY_UI_THEME_STYLE, s.uiThemeStyle.name)
                .commit()
        }
    }

    private fun scheduleDebouncedCommit() {
        pendingCommitJob?.cancel()
        pendingCommitJob = persistScope.launch {
            delay(160L)
            flushSync()
        }
    }

    private fun SharedPreferences.Editor.commitAtomic() {
        // commit() guarantees an atomic write-and-fsync so killing the app right after a toggle never loses it
        commit()
    }

    fun setShowAudioQualityBadge(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_QUALITY_BADGE, show).commitAtomic()
        _settings.value = _settings.value.copy(showAudioQualityBadge = show)
    }

    fun setRandomizeWheelColors(randomize: Boolean) {
        prefs.edit().putBoolean(KEY_RANDOMIZE_WHEEL, randomize).apply()
        _settings.value = _settings.value.copy(randomizeWheelColors = randomize)
    }

    fun setAudioBalance(balance: Float) {
        if (!balance.isFinite()) return
        val clamped = balance.coerceIn(-1f, 1f)
        prefs.edit().putFloat(KEY_AUDIO_BALANCE, clamped).apply()
        _settings.value = _settings.value.copy(audioBalance = clamped)
        scheduleDebouncedCommit()
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite()) return
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_PLAYBACK_SPEED, clamped).apply()
        _settings.value = _settings.value.copy(playbackSpeed = clamped)
        scheduleDebouncedCommit()
    }

    fun setNormalizationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NORMALIZATION, enabled).commitAtomic()
        _settings.value = _settings.value.copy(normalizationEnabled = enabled)
    }

    fun setAudioGlazeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUDIO_GLAZE, enabled).commitAtomic()
        _settings.value = _settings.value.copy(audioGlazeEnabled = enabled)
    }

    fun setMinTrackDurationSec(seconds: Int) {
        val clamped = seconds.coerceIn(0, 300)
        prefs.edit().putInt(KEY_MIN_TRACK_DURATION_SEC, clamped).apply()
        _settings.value = _settings.value.copy(minTrackDurationSec = clamped)
    }

    fun markDeviceHasLocalLibrary() {
        if (_settings.value.hasVerifiedLocalLibrary) return
        prefs.edit().putBoolean(KEY_HAS_VERIFIED_LOCAL_LIBRARY, true).apply()
        _settings.value = _settings.value.copy(hasVerifiedLocalLibrary = true)
    }

    fun setProgressBarStyle(style: ProgressBarStyle) {
        prefs.edit().putString(KEY_PROGRESS_BAR_STYLE, style.name).commitAtomic()
        _settings.value = _settings.value.copy(progressBarStyle = style)
    }

    fun setHrtfEarProfile(profile: HrtfEarProfile) {
        prefs.edit().putString(KEY_HRTF_EAR_PROFILE, profile.name).commitAtomic()
        _settings.value = _settings.value.copy(hrtfEarProfile = profile)
    }

    fun setHrtfDataset(dataset: HrtfDataset) {
        prefs.edit().putString(KEY_HRTF_DATASET, dataset.name).commitAtomic()
        _settings.value = _settings.value.copy(hrtfDataset = dataset)
    }

    fun setWideStereoSpatial(enabled: Boolean) {
        val spread = if (enabled) 30f else 0f
        prefs.edit()
            .putBoolean(KEY_WIDE_STEREO_SPATIAL, enabled)
            .putFloat(KEY_STEREO_SPREAD_DEG, spread)
            .commitAtomic()
        _settings.value = _settings.value.copy(wideStereoSpatial = enabled, stereoSpreadDeg = spread)
    }

    fun setStereoSpreadDeg(spreadDeg: Float) {
        if (!spreadDeg.isFinite()) return
        val clamped = spreadDeg.coerceIn(0f, 60f)
        val wide = clamped >= 1f
        prefs.edit()
            .putFloat(KEY_STEREO_SPREAD_DEG, clamped)
            .putBoolean(KEY_WIDE_STEREO_SPATIAL, wide)
            .apply()
        _settings.value = _settings.value.copy(stereoSpreadDeg = clamped, wideStereoSpatial = wide)
        scheduleDebouncedCommit()
    }

    fun setSpatialRoomMode(mode: SpatialRoomMode) {
        val defSize = when (mode) {
            SpatialRoomMode.DRY -> 0.85f
            SpatialRoomMode.STUDIO -> 1.00f
            SpatialRoomMode.HALL -> 1.85f
        }
        val defDamp = when (mode) {
            SpatialRoomMode.DRY -> 0.38f
            SpatialRoomMode.STUDIO -> 0.34f
            SpatialRoomMode.HALL -> 0.26f
        }
        prefs.edit()
            .putString(KEY_SPATIAL_ROOM_MODE, mode.name)
            .putFloat(KEY_ROOM_SIZE, defSize)
            .putFloat(KEY_ROOM_DAMPING, defDamp)
            .commitAtomic()
        _settings.value = _settings.value.copy(
            spatialRoomMode = mode,
            roomSize = defSize,
            roomDamping = defDamp
        )
    }

    fun setRoomSize(size: Float) {
        if (!size.isFinite()) return
        val clamped = size.coerceIn(0.50f, 2.20f)
        prefs.edit().putFloat(KEY_ROOM_SIZE, clamped).apply()
        _settings.value = _settings.value.copy(roomSize = clamped)
        scheduleDebouncedCommit()
    }

    fun setRoomDamping(damping: Float) {
        if (!damping.isFinite()) return
        val clamped = damping.coerceIn(0.15f, 0.60f)
        prefs.edit().putFloat(KEY_ROOM_DAMPING, clamped).apply()
        _settings.value = _settings.value.copy(roomDamping = clamped)
        scheduleDebouncedCommit()
    }

    fun setRoomPreset(preset: RoomEnginePreset) {
        if (preset == RoomEnginePreset.CUSTOM) {
            prefs.edit().putString(KEY_ROOM_PRESET, preset.name).commitAtomic()
            _settings.value = _settings.value.copy(roomPreset = preset)
            return
        }
        prefs.edit()
            .putString(KEY_ROOM_PRESET, preset.name)
            .putFloat(KEY_ROOM_RT60, preset.rt60Sec)
            .putFloat(KEY_ROOM_SIZE_METERS, preset.sizeMeters)
            .putFloat(KEY_ROOM_MIX_TIME_MS, preset.mixTimeMs)
            .putFloat(KEY_WALL_DAMP_LOW, preset.dampLow)
            .putFloat(KEY_WALL_DAMP_MID, preset.dampMid)
            .putFloat(KEY_WALL_DAMP_HIGH, preset.dampHigh)
            .putFloat(KEY_ROOM_DRY_WET, preset.dryWet)
            .putFloat(KEY_ROOM_AIR_ABS, preset.airAbs)
            .commitAtomic()
        _settings.value = _settings.value.copy(
            roomPreset = preset,
            roomRt60Sec = preset.rt60Sec,
            roomSizeMeters = preset.sizeMeters,
            roomMixTimeMs = preset.mixTimeMs,
            wallDampingLow = preset.dampLow,
            wallDampingMid = preset.dampMid,
            wallDampingHigh = preset.dampHigh,
            roomDryWetRatio = preset.dryWet,
            roomAirAbsorption = preset.airAbs
        )
    }

    fun setWallMaterial(material: WallMaterialPreset) {
        if (material == WallMaterialPreset.CUSTOM) {
            prefs.edit().putString(KEY_WALL_MATERIAL, material.name).commitAtomic()
            _settings.value = _settings.value.copy(wallMaterial = material, roomPreset = RoomEnginePreset.CUSTOM)
            return
        }
        prefs.edit()
            .putString(KEY_WALL_MATERIAL, material.name)
            .putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name)
            .putFloat(KEY_WALL_DAMP_LOW, material.dampLow)
            .putFloat(KEY_WALL_DAMP_MID, material.dampMid)
            .putFloat(KEY_WALL_DAMP_HIGH, material.dampHigh)
            .commitAtomic()
        _settings.value = _settings.value.copy(
            wallMaterial = material,
            roomPreset = RoomEnginePreset.CUSTOM,
            wallDampingLow = material.dampLow,
            wallDampingMid = material.dampMid,
            wallDampingHigh = material.dampHigh
        )
    }

    fun setRoomRt60Sec(rt60: Float) {
        if (!rt60.isFinite()) return
        val clamped = rt60.coerceIn(0.2f, 8.0f)
        prefs.edit().putFloat(KEY_ROOM_RT60, clamped).putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name).apply()
        _settings.value = _settings.value.copy(roomRt60Sec = clamped, roomPreset = RoomEnginePreset.CUSTOM)
        scheduleDebouncedCommit()
    }

    fun setRoomSizeMeters(meters: Float) {
        if (!meters.isFinite()) return
        val clamped = meters.coerceIn(2.0f, 40.0f)
        prefs.edit().putFloat(KEY_ROOM_SIZE_METERS, clamped).putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name).apply()
        _settings.value = _settings.value.copy(roomSizeMeters = clamped, roomPreset = RoomEnginePreset.CUSTOM)
        scheduleDebouncedCommit()
    }

    fun setRoomMixTimeMs(mixMs: Float) {
        if (!mixMs.isFinite()) return
        val clamped = mixMs.coerceIn(10f, 120f)
        prefs.edit().putFloat(KEY_ROOM_MIX_TIME_MS, clamped).putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name).apply()
        _settings.value = _settings.value.copy(roomMixTimeMs = clamped, roomPreset = RoomEnginePreset.CUSTOM)
        scheduleDebouncedCommit()
    }

    fun setWallDamping3Band(low: Float, mid: Float, high: Float) {
        if (!low.isFinite() || !mid.isFinite() || !high.isFinite()) return
        val l = low.coerceIn(0f, 1f)
        val m = mid.coerceIn(0f, 1f)
        val h = high.coerceIn(0f, 1f)
        prefs.edit()
            .putFloat(KEY_WALL_DAMP_LOW, l)
            .putFloat(KEY_WALL_DAMP_MID, m)
            .putFloat(KEY_WALL_DAMP_HIGH, h)
            .putString(KEY_WALL_MATERIAL, WallMaterialPreset.CUSTOM.name)
            .putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name)
            .apply()
        _settings.value = _settings.value.copy(
            wallDampingLow = l,
            wallDampingMid = m,
            wallDampingHigh = h,
            wallMaterial = WallMaterialPreset.CUSTOM,
            roomPreset = RoomEnginePreset.CUSTOM
        )
        scheduleDebouncedCommit()
    }

    fun setRoomDryWetRatio(ratio: Float) {
        if (!ratio.isFinite()) return
        val clamped = ratio.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_ROOM_DRY_WET, clamped).putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name).apply()
        _settings.value = _settings.value.copy(roomDryWetRatio = clamped, roomPreset = RoomEnginePreset.CUSTOM)
        scheduleDebouncedCommit()
    }

    fun setRoomAirAbsorption(airAbs: Float) {
        if (!airAbs.isFinite()) return
        val clamped = airAbs.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_ROOM_AIR_ABS, clamped).putString(KEY_ROOM_PRESET, RoomEnginePreset.CUSTOM.name).apply()
        _settings.value = _settings.value.copy(roomAirAbsorption = clamped, roomPreset = RoomEnginePreset.CUSTOM)
        scheduleDebouncedCommit()
    }

    fun setRoomListenerOffsetX(offsetX: Float) {
        if (!offsetX.isFinite()) return
        val clamped = offsetX.coerceIn(-0.4f, 0.4f)
        prefs.edit().putFloat(KEY_ROOM_LISTENER_OFF_X, clamped).apply()
        _settings.value = _settings.value.copy(roomListenerOffsetX = clamped)
        scheduleDebouncedCommit()
    }

    fun setEarlyReflectionHrtf(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EARLY_REFL_HRTF, enabled).commitAtomic()
        _settings.value = _settings.value.copy(earlyReflectionHrtf = enabled)
    }

    fun setDopplerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DOPPLER_ENABLED, enabled).commitAtomic()
        _settings.value = _settings.value.copy(dopplerEnabled = enabled)
    }

    fun setMinPhaseHrirEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MIN_PHASE_HRIR, enabled).commitAtomic()
        _settings.value = _settings.value.copy(minPhaseHrirEnabled = enabled)
    }

    fun setMagnitudeItdInterpEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MAG_ITD_INTERP, enabled).commitAtomic()
        _settings.value = _settings.value.copy(magnitudeItdInterpEnabled = enabled)
    }

    fun setNearFieldHrtfEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NEAR_FIELD_HRTF, enabled).commitAtomic()
        _settings.value = _settings.value.copy(nearFieldHrtfEnabled = enabled)
    }

    fun setPinnaNotchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PINNA_NOTCH, enabled).commitAtomic()
        _settings.value = _settings.value.copy(pinnaNotchEnabled = enabled)
    }

    fun setElevationEqEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ELEVATION_EQ, enabled).commitAtomic()
        _settings.value = _settings.value.copy(elevationEqEnabled = enabled)
    }

    fun setFrontBackEqEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FRONT_BACK_EQ, enabled).commitAtomic()
        _settings.value = _settings.value.copy(frontBackEqEnabled = enabled)
    }

    fun setTargetLufs(targetLufs: Float) {
        val clamped = targetLufs.coerceIn(-30f, 0f)
        prefs.edit().putFloat(KEY_TARGET_LUFS, clamped).commitAtomic()
        _settings.value = _settings.value.copy(targetLufs = clamped)
    }

    fun setDynamicLoudnessEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_LOUDNESS, enabled).commitAtomic()
        _settings.value = _settings.value.copy(dynamicLoudnessEnabled = enabled)
    }

    fun setDynamicEqEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_EQ, enabled).commitAtomic()
        _settings.value = _settings.value.copy(dynamicEqEnabled = enabled)
    }

    fun setWsolaVarispeedEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WSOLA_VARISPEED, enabled).commitAtomic()
        _settings.value = _settings.value.copy(wsolaVarispeedEnabled = enabled)
    }

    fun setGaplessCrossfadeMs(ms: Float) {
        val clamped = ms.coerceIn(0f, 200f)
        prefs.edit().putFloat(KEY_GAPLESS_CROSSFADE_MS, clamped).commitAtomic()
        _settings.value = _settings.value.copy(gaplessCrossfadeMs = clamped)
    }

    fun setHrtfLongCrossfadeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HRTF_LONG_CROSSFADE, enabled).commitAtomic()
        _settings.value = _settings.value.copy(hrtfLongCrossfadeEnabled = enabled)
    }

    fun setBassAnchorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BASS_ANCHOR, enabled).commitAtomic()
        _settings.value = _settings.value.copy(bassAnchorEnabled = enabled)
    }

    fun setEqEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EQ_ENABLED, enabled).commitAtomic()
        _settings.value = _settings.value.copy(eqEnabled = enabled)
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        if (!gainDb.isFinite()) return
        val current = _settings.value.eqBandGainsDb.toMutableList()
        while (current.size < 5) current.add(0f)
        if (bandIndex !in current.indices) return
        val clamped = gainDb.coerceIn(-12f, 12f)
        current[bandIndex] = clamped
        prefs.edit()
            .putString(KEY_EQ_BAND_GAINS, current.joinToString(","))
            .putString(KEY_EQ_PRESET_NAME, "Custom")
            .apply()
        _settings.value = _settings.value.copy(eqBandGainsDb = current, eqPresetName = "Custom")
        scheduleDebouncedCommit()
    }

    fun setEqProfile(enabled: Boolean, gainsDb: List<Float>, presetName: String) {
        val normalized = List(5) { idx ->
            val v = gainsDb.getOrElse(idx) { 0f }
            if (v.isFinite()) v.coerceIn(-12f, 12f) else 0f
        }
        prefs.edit()
            .putBoolean(KEY_EQ_ENABLED, enabled)
            .putString(KEY_EQ_BAND_GAINS, normalized.joinToString(","))
            .putString(KEY_EQ_PRESET_NAME, presetName)
            .commitAtomic()
        _settings.value = _settings.value.copy(
            eqEnabled = enabled,
            eqBandGainsDb = normalized,
            eqPresetName = presetName
        )
    }

    fun setActiveExternalHrtf(path: String?, name: String?) {
        prefs.edit()
            .putString(KEY_EXT_HRTF_PATH, path)
            .putString(KEY_EXT_HRTF_NAME, name)
            .apply()
        _settings.value = _settings.value.copy(
            activeExternalHrtfPath = path,
            activeExternalHrtfName = name
        )
    }

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GAPLESS_PLAYBACK, enabled).commitAtomic()
        _settings.value = _settings.value.copy(gaplessPlaybackEnabled = enabled)
    }

    fun setHasSeenOnboarding(seen: Boolean) {
        prefs.edit().putBoolean(KEY_HAS_SEEN_ONBOARDING, seen).commitAtomic()
        _settings.value = _settings.value.copy(hasSeenOnboarding = seen)
    }

    fun setUiThemeStyle(style: UiThemeStyle) {
        prefs.edit().putString(KEY_UI_THEME_STYLE, style.name).commitAtomic()
        _settings.value = _settings.value.copy(uiThemeStyle = style)
    }

    fun setLiquidGlassAccentMode(mode: LiquidGlassAccentMode) {
        prefs.edit().putString(KEY_LG_ACCENT_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(liquidGlassAccentMode = mode)
    }

    fun setLiquidGlassNavStyle(navStyle: LiquidGlassNavStyle) {
        prefs.edit().putString(KEY_LG_NAV_STYLE, navStyle.name).apply()
        _settings.value = _settings.value.copy(liquidGlassNavStyle = navStyle)
    }

    fun setLiquidGlassIslandPill(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LG_ISLAND_PILL, enabled).commitAtomic()
        _settings.value = _settings.value.copy(liquidGlassIslandPill = enabled)
    }

    fun setReducedGlassEffects(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCED_GLASS_EFFECTS, enabled).commitAtomic()
        _settings.value = _settings.value.copy(reducedGlassEffects = enabled)
    }

    private fun shouldDefaultToReducedGlassEffects(): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return@runCatching true
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return@runCatching false
        if (am.isLowRamDevice) return@runCatching true
        val memInfo = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        memInfo.totalMem in 1L..4_500_000_000L
    }.getOrDefault(false)

    fun setAutoCheckUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_UPDATES, enabled).apply()
        _settings.value = _settings.value.copy(autoCheckUpdates = enabled)
    }

    fun setUpdateCheckInterval(interval: UpdateCheckInterval) {
        prefs.edit().putString(KEY_UPDATE_CHECK_INTERVAL, interval.name).apply()
        _settings.value = _settings.value.copy(updateCheckInterval = interval)
    }

    fun setAutoDownloadUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD_UPDATES, enabled).apply()
        _settings.value = _settings.value.copy(autoDownloadUpdates = enabled)
    }

    fun setAutoDownloadWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD_WIFI_ONLY, wifiOnly).apply()
        _settings.value = _settings.value.copy(autoDownloadWifiOnly = wifiOnly)
    }

    fun setAutoInstallUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_INSTALL_UPDATES, enabled).apply()
        _settings.value = _settings.value.copy(autoInstallUpdates = enabled)
    }

    fun setSkippedUpdateVersion(version: String?) {
        prefs.edit().putString(KEY_SKIPPED_UPDATE_VERSION, version).apply()
        _settings.value = _settings.value.copy(skippedUpdateVersion = version)
    }

    fun setLastUpdateCheckMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, epochMs).apply()
        _settings.value = _settings.value.copy(lastUpdateCheckMs = epochMs)
    }

    fun setActiveSpatialPresetId(presetId: String) {
        prefs.edit().putString(KEY_ACTIVE_SPATIAL_PRESET_ID, presetId).commitAtomic()
        _settings.value = _settings.value.copy(activeSpatialPresetId = presetId)
    }

    fun setMonoTo3dEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MONO_TO_3D, enabled).commitAtomic()
        _settings.value = _settings.value.copy(monoTo3dEnabled = enabled)
    }

    fun saveCustomSpatialPreset(preset: SpatialPreset) {
        val current = _settings.value.customSpatialPresets
            .filterNot { it.id == preset.id || it.name == preset.name } + preset.copy(isBuiltIn = false)
        prefs.edit()
            .putString(KEY_CUSTOM_SPATIAL_PRESETS, serializeCustomPresets(current))
            .putString(KEY_ACTIVE_SPATIAL_PRESET_ID, preset.id)
            .commitAtomic()
        _settings.value = _settings.value.copy(
            customSpatialPresets = current,
            activeSpatialPresetId = preset.id
        )
    }

    private fun serializeCustomPresets(list: List<SpatialPreset>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("tooltip", p.tooltip)
                put("roomEnabled", p.roomEnabled)
                put("rt60", p.rt60Seconds.toDouble())
                put("sizeM", p.roomSizeMeters.toDouble())
                put("mixMs", p.mixTimeMs.toDouble())
                put("dryWet", p.dryWetRatio.toDouble())
                put("airAbs", p.airAbsorption.toDouble())
                put("wallMat", p.wallMaterial.name)
                put("dLow", p.wallDampingLow.toDouble())
                put("dMid", p.wallDampingMid.toDouble())
                put("dHigh", p.wallDampingHigh.toDouble())
                put("lufsEn", p.lufsNormalizationEnabled)
                put("lufsTgt", p.lufsTarget.toDouble())
                put("limEn", p.limiterEnabled)
                put("dynLoud", p.dynamicLoudnessEnabled)
                put("dynThr", p.dynamicLoudnessThresholdDb.toDouble())
                put("spread", p.stereoSpreadDeg.toDouble())
                put("bass", p.bassAnchorEnabled)
                put("nearF", p.nearFieldEnabled)
                put("elNotch", p.elevationNotchEnabled)
                put("motion", p.motionMode.name)
                put("speed", p.motionSpeedDegPerSec.toDouble())
                put("sway", p.heightSway.name)
                put("bob", p.elevationBobAmplitudeDeg.toDouble())
                if (p.headModelId != null) put("headId", p.headModelId)
            })
        }
        return arr.toString()
    }

    private fun parseCustomPresets(raw: String?): List<SpatialPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val wall = runCatching { WallMaterialPreset.valueOf(o.optString("wallMat")) }
                        .getOrDefault(WallMaterialPreset.CUSTOM)
                    val motion = runCatching { PresetMotionMode.valueOf(o.optString("motion")) }
                        .getOrDefault(PresetMotionMode.OFF)
                    val sway = runCatching { HeightSwayLevel.valueOf(o.optString("sway")) }
                        .getOrDefault(HeightSwayLevel.OFF)
                    add(
                        SpatialPreset(
                            id = o.optString("id", "custom_$i"),
                            name = o.optString("name", "Custom Mix"),
                            tooltip = o.optString("tooltip", "Custom blended room."),
                            isBuiltIn = false,
                            roomEnabled = o.optBoolean("roomEnabled", true),
                            rt60Seconds = o.optDouble("rt60", 0.8).toFloat(),
                            roomSizeMeters = o.optDouble("sizeM", 6.0).toFloat(),
                            mixTimeMs = o.optDouble("mixMs", 30.0).toFloat(),
                            dryWetRatio = o.optDouble("dryWet", 0.25).toFloat(),
                            airAbsorption = o.optDouble("airAbs", 0.2).toFloat(),
                            wallMaterial = wall,
                            wallDampingLow = o.optDouble("dLow", 0.1).toFloat(),
                            wallDampingMid = o.optDouble("dMid", 0.15).toFloat(),
                            wallDampingHigh = o.optDouble("dHigh", 0.2).toFloat(),
                            lufsNormalizationEnabled = o.optBoolean("lufsEn", false),
                            lufsTarget = o.optDouble("lufsTgt", -16.0).toFloat(),
                            limiterEnabled = o.optBoolean("limEn", true),
                            dynamicLoudnessEnabled = o.optBoolean("dynLoud", false),
                            dynamicLoudnessThresholdDb = o.optDouble("dynThr", -24.0).toFloat(),
                            stereoSpreadDeg = o.optDouble("spread", 30.0).toFloat(),
                            bassAnchorEnabled = o.optBoolean("bass", false),
                            nearFieldEnabled = o.optBoolean("nearF", false),
                            elevationNotchEnabled = o.optBoolean("elNotch", false),
                            motionMode = motion,
                            motionSpeedDegPerSec = o.optDouble("speed", 0.0).toFloat(),
                            heightSway = sway,
                            elevationBobAmplitudeDeg = o.optDouble("bob", 0.0).toFloat(),
                            headModelId = o.optString("headId", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setWheelColorForRoute(route: String, argb: Long) {
        val updated = _settings.value.wheelColorsByRoute.toMutableMap().apply {
            put(route, argb)
        }
        prefs.edit().putLong(routeColorKey(route), argb).apply()
        _settings.value = _settings.value.copy(wheelColorsByRoute = updated)
    }

    fun shuffleWheelPalette() {
        val pool = AppSettings.AVAILABLE_SWATCHES.shuffled(Random.Default)
        val routes = AppSettings.DEFAULT_WHEEL_COLORS.keys.toList()
        val updated = mutableMapOf<String, Long>()
        val editor = prefs.edit()
        routes.forEachIndexed { idx, route ->
            val argb = pool[idx % pool.size].argb
            updated[route] = argb
            editor.putLong(routeColorKey(route), argb)
        }
        editor.apply()
        _settings.value = _settings.value.copy(wheelColorsByRoute = updated)
    }

    fun resetWheelColors() {
        val editor = prefs.edit()
        AppSettings.DEFAULT_WHEEL_COLORS.forEach { (route, argb) ->
            editor.putLong(routeColorKey(route), argb)
        }
        editor.putBoolean(KEY_RANDOMIZE_WHEEL, false)
        editor.apply()
        _settings.value = _settings.value.copy(
            randomizeWheelColors = false,
            wheelColorsByRoute = AppSettings.DEFAULT_WHEEL_COLORS
        )
    }

    private fun safeBoolean(key: String, def: Boolean): Boolean =
        runCatching { prefs.getBoolean(key, def) }.getOrDefault(def)

    private fun safeFloat(key: String, def: Float): Float =
        runCatching { prefs.getFloat(key, def) }.getOrDefault(def).let { if (it.isFinite()) it else def }

    private fun safeInt(key: String, def: Int): Int =
        runCatching { prefs.getInt(key, def) }.getOrDefault(def)

    private fun safeLong(key: String, def: Long): Long =
        runCatching { prefs.getLong(key, def) }.getOrDefault(def)

    private fun safeString(key: String, def: String?): String? =
        runCatching { prefs.getString(key, def) }.getOrDefault(def)

    private fun load(): AppSettings {
        val showQuality = safeBoolean(KEY_SHOW_QUALITY_BADGE, true)
        val randomize = safeBoolean(KEY_RANDOMIZE_WHEEL, false)
        val balance = safeFloat(KEY_AUDIO_BALANCE, 0f).coerceIn(-1f, 1f)
        val speed = safeFloat(KEY_PLAYBACK_SPEED, 1f).coerceIn(0.5f, 2.0f)
        val normalization = safeBoolean(KEY_NORMALIZATION, false)
        val audioGlaze = safeBoolean(KEY_AUDIO_GLAZE, true)
        val minDurationSec = safeInt(KEY_MIN_TRACK_DURATION_SEC, 0).coerceIn(0, 300)
        val hasVerifiedLocalLibrary = safeBoolean(KEY_HAS_VERIFIED_LOCAL_LIBRARY, false)
        val barStyleName = safeString(KEY_PROGRESS_BAR_STYLE, ProgressBarStyle.ADAPTIVE_WAVEFORM.name)
        val barStyle = runCatching { ProgressBarStyle.valueOf(barStyleName ?: "") }
            .getOrDefault(ProgressBarStyle.ADAPTIVE_WAVEFORM)
        val earProfileName = safeString(KEY_HRTF_EAR_PROFILE, HrtfEarProfile.BALANCED.name)
        val earProfile = runCatching { HrtfEarProfile.valueOf(earProfileName ?: "") }
            .getOrDefault(HrtfEarProfile.BALANCED)
        val datasetName = safeString(KEY_HRTF_DATASET, HrtfDataset.MIT_KEMAR_DF.name)
        val hrtfDataset = runCatching { HrtfDataset.valueOf(datasetName ?: "") }
            .getOrDefault(HrtfDataset.MIT_KEMAR_DF)
        val extPath = safeString(KEY_EXT_HRTF_PATH, null)?.takeIf { it.isNotBlank() }
        val extName = safeString(KEY_EXT_HRTF_NAME, null)?.takeIf { it.isNotBlank() }
        val wideStereoSpatial = safeBoolean(KEY_WIDE_STEREO_SPATIAL, true)
        val stereoSpreadDeg = safeFloat(KEY_STEREO_SPREAD_DEG, if (wideStereoSpatial) 30f else 0f).coerceIn(0f, 60f)
        val roomModeName = safeString(KEY_SPATIAL_ROOM_MODE, SpatialRoomMode.STUDIO.name)
        val spatialRoomMode = runCatching { SpatialRoomMode.valueOf(roomModeName ?: "") }
            .getOrDefault(SpatialRoomMode.STUDIO)
        val roomSize = safeFloat(KEY_ROOM_SIZE, 1.0f).coerceIn(0.50f, 2.20f)
        val roomDamping = safeFloat(KEY_ROOM_DAMPING, 0.34f).coerceIn(0.15f, 0.60f)
        val roomPreset = runCatching {
            RoomEnginePreset.valueOf(safeString(KEY_ROOM_PRESET, RoomEnginePreset.SMALL_ROOM.name) ?: "")
        }.getOrDefault(RoomEnginePreset.SMALL_ROOM)
        val roomRt60Sec = safeFloat(KEY_ROOM_RT60, 0.8f).coerceIn(0.2f, 8.0f)
        val roomSizeMeters = safeFloat(KEY_ROOM_SIZE_METERS, 5.5f).coerceIn(2.0f, 40.0f)
        val roomMixTimeMs = safeFloat(KEY_ROOM_MIX_TIME_MS, 30f).coerceIn(10f, 120f)
        val wallMaterial = runCatching {
            WallMaterialPreset.valueOf(safeString(KEY_WALL_MATERIAL, WallMaterialPreset.WOOD.name) ?: "")
        }.getOrDefault(WallMaterialPreset.WOOD)
        val wallDampLow = safeFloat(KEY_WALL_DAMP_LOW, 0.10f).coerceIn(0f, 1f)
        val wallDampMid = safeFloat(KEY_WALL_DAMP_MID, 0.15f).coerceIn(0f, 1f)
        val wallDampHigh = safeFloat(KEY_WALL_DAMP_HIGH, 0.20f).coerceIn(0f, 1f)
        val roomDryWetRatio = safeFloat(KEY_ROOM_DRY_WET, 0.24f).coerceIn(0f, 1f)
        val roomAirAbsorption = safeFloat(KEY_ROOM_AIR_ABS, 0.0f).coerceIn(0f, 1f)
        val roomListenerOffsetX = safeFloat(KEY_ROOM_LISTENER_OFF_X, 0.0f).coerceIn(-0.4f, 0.4f)
        val earlyReflectionHrtf = safeBoolean(KEY_EARLY_REFL_HRTF, false)
        val dopplerEnabled = safeBoolean(KEY_DOPPLER_ENABLED, false)
        val minPhaseHrirEnabled = safeBoolean(KEY_MIN_PHASE_HRIR, false)
        val magnitudeItdInterpEnabled = safeBoolean(KEY_MAG_ITD_INTERP, false)
        val nearFieldHrtfEnabled = safeBoolean(KEY_NEAR_FIELD_HRTF, false)
        val pinnaNotchEnabled = safeBoolean(KEY_PINNA_NOTCH, false)
        val elevationEqEnabled = safeBoolean(KEY_ELEVATION_EQ, false)
        val frontBackEqEnabled = safeBoolean(KEY_FRONT_BACK_EQ, false)
        val targetLufs = safeFloat(KEY_TARGET_LUFS, -16f).coerceIn(-30f, 0f)
        val dynamicLoudnessEnabled = safeBoolean(KEY_DYNAMIC_LOUDNESS, false)
        val dynamicEqEnabled = safeBoolean(KEY_DYNAMIC_EQ, false)
        val wsolaVarispeedEnabled = safeBoolean(KEY_WSOLA_VARISPEED, false)
        val gaplessCrossfadeMs = safeFloat(KEY_GAPLESS_CROSSFADE_MS, 5f).coerceIn(0f, 200f)
        val hrtfLongCrossfadeEnabled = safeBoolean(KEY_HRTF_LONG_CROSSFADE, false)
        val bassAnchorEnabled = safeBoolean(KEY_BASS_ANCHOR, false)
        val eqEnabled = safeBoolean(KEY_EQ_ENABLED, false)
        val eqBandGainsDb = run {
            val raw = safeString(KEY_EQ_BAND_GAINS, null)
            val parsed = raw?.split(',')?.mapNotNull {
                it.trim().toFloatOrNull()?.takeIf { f -> f.isFinite() }?.coerceIn(-12f, 12f)
            }
            if (parsed != null && parsed.size == 5) parsed else listOf(0f, 0f, 0f, 0f, 0f)
        }
        val eqPresetName = safeString(KEY_EQ_PRESET_NAME, "Flat")?.ifBlank { "Flat" } ?: "Flat"
        val gaplessEnabled = safeBoolean(KEY_GAPLESS_PLAYBACK, true)
        val hasSeenOnboarding = safeBoolean(KEY_HAS_SEEN_ONBOARDING, false)
        val themeStyle = runCatching {
            UiThemeStyle.valueOf(safeString(KEY_UI_THEME_STYLE, UiThemeStyle.GLASS_CLAY.name) ?: "")
        }.getOrDefault(UiThemeStyle.GLASS_CLAY)
        val lgAccentMode = runCatching {
            LiquidGlassAccentMode.valueOf(safeString(KEY_LG_ACCENT_MODE, LiquidGlassAccentMode.IOS_SEMANTIC.name) ?: "")
        }.getOrDefault(LiquidGlassAccentMode.IOS_SEMANTIC)
        val lgNavStyle = runCatching {
            LiquidGlassNavStyle.valueOf(safeString(KEY_LG_NAV_STYLE, LiquidGlassNavStyle.ROTARY_WHEEL.name) ?: "")
        }.getOrDefault(LiquidGlassNavStyle.ROTARY_WHEEL)
        val lgIslandPill = safeBoolean(KEY_LG_ISLAND_PILL, true)
        val reducedGlass = if (prefs.contains(KEY_REDUCED_GLASS_EFFECTS)) {
            safeBoolean(KEY_REDUCED_GLASS_EFFECTS, false)
        } else {
            shouldDefaultToReducedGlassEffects()
        }
        val autoCheckUpdates = safeBoolean(KEY_AUTO_CHECK_UPDATES, true)
        val updateInterval = runCatching {
            UpdateCheckInterval.valueOf(safeString(KEY_UPDATE_CHECK_INTERVAL, UpdateCheckInterval.HOURLY.name) ?: "")
        }.getOrDefault(UpdateCheckInterval.HOURLY)
        val autoDownloadUpdates = safeBoolean(KEY_AUTO_DOWNLOAD_UPDATES, true)
        val autoDownloadWifiOnly = safeBoolean(KEY_AUTO_DOWNLOAD_WIFI_ONLY, true)
        val autoInstallUpdates = safeBoolean(KEY_AUTO_INSTALL_UPDATES, false)
        val skippedUpdateVersion = safeString(KEY_SKIPPED_UPDATE_VERSION, null)?.takeIf { it.isNotBlank() }
        val lastUpdateCheckMs = safeLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
        val activeSpatialPresetId = safeString(
            KEY_ACTIVE_SPATIAL_PRESET_ID,
            SpatialPreset.FIRST_LAUNCH_DEFAULT.id
        )?.takeIf { it.isNotBlank() } ?: SpatialPreset.FIRST_LAUNCH_DEFAULT.id
        val customSpatialPresets = parseCustomPresets(safeString(KEY_CUSTOM_SPATIAL_PRESETS, null))
        val monoTo3dEnabled = safeBoolean(KEY_MONO_TO_3D, true)
        val colors = AppSettings.DEFAULT_WHEEL_COLORS.mapValues { (route, def) ->
            safeLong(routeColorKey(route), def)
        }
        return AppSettings(
            showAudioQualityBadge = showQuality,
            randomizeWheelColors = randomize,
            wheelColorsByRoute = colors,
            audioBalance = balance,
            playbackSpeed = speed,
            normalizationEnabled = normalization,
            audioGlazeEnabled = audioGlaze,
            minTrackDurationSec = minDurationSec,
            hasVerifiedLocalLibrary = hasVerifiedLocalLibrary,
            progressBarStyle = barStyle,
            hrtfEarProfile = earProfile,
            hrtfDataset = hrtfDataset,
            activeExternalHrtfPath = extPath,
            activeExternalHrtfName = extName,
            wideStereoSpatial = wideStereoSpatial,
            stereoSpreadDeg = stereoSpreadDeg,
            spatialRoomMode = spatialRoomMode,
            roomSize = roomSize,
            roomDamping = roomDamping,
            roomPreset = roomPreset,
            roomRt60Sec = roomRt60Sec,
            roomSizeMeters = roomSizeMeters,
            roomMixTimeMs = roomMixTimeMs,
            wallMaterial = wallMaterial,
            wallDampingLow = wallDampLow,
            wallDampingMid = wallDampMid,
            wallDampingHigh = wallDampHigh,
            roomDryWetRatio = roomDryWetRatio,
            roomAirAbsorption = roomAirAbsorption,
            roomListenerOffsetX = roomListenerOffsetX,
            earlyReflectionHrtf = earlyReflectionHrtf,
            dopplerEnabled = dopplerEnabled,
            minPhaseHrirEnabled = minPhaseHrirEnabled,
            magnitudeItdInterpEnabled = magnitudeItdInterpEnabled,
            nearFieldHrtfEnabled = nearFieldHrtfEnabled,
            pinnaNotchEnabled = pinnaNotchEnabled,
            elevationEqEnabled = elevationEqEnabled,
            frontBackEqEnabled = frontBackEqEnabled,
            targetLufs = targetLufs,
            dynamicLoudnessEnabled = dynamicLoudnessEnabled,
            dynamicEqEnabled = dynamicEqEnabled,
            wsolaVarispeedEnabled = wsolaVarispeedEnabled,
            gaplessCrossfadeMs = gaplessCrossfadeMs,
            hrtfLongCrossfadeEnabled = hrtfLongCrossfadeEnabled,
            bassAnchorEnabled = bassAnchorEnabled,
            eqEnabled = eqEnabled,
            eqBandGainsDb = eqBandGainsDb,
            eqPresetName = eqPresetName,
            gaplessPlaybackEnabled = gaplessEnabled,
            hasSeenOnboarding = hasSeenOnboarding,
            uiThemeStyle = themeStyle,
            liquidGlassAccentMode = lgAccentMode,
            liquidGlassNavStyle = lgNavStyle,
            liquidGlassIslandPill = lgIslandPill,
            reducedGlassEffects = reducedGlass,
            autoCheckUpdates = autoCheckUpdates,
            updateCheckInterval = updateInterval,
            autoDownloadUpdates = autoDownloadUpdates,
            autoDownloadWifiOnly = autoDownloadWifiOnly,
            autoInstallUpdates = autoInstallUpdates,
            skippedUpdateVersion = skippedUpdateVersion,
            lastUpdateCheckMs = lastUpdateCheckMs,
            activeSpatialPresetId = activeSpatialPresetId,
            customSpatialPresets = customSpatialPresets,
            monoTo3dEnabled = monoTo3dEnabled
        )
    }

    private fun routeColorKey(route: String) = "wheel_color_$route"

    companion object {
        private const val PREFS_NAME = "arbiter_app_settings"
        private const val KEY_SHOW_QUALITY_BADGE = "show_audio_quality_badge"
        private const val KEY_RANDOMIZE_WHEEL = "randomize_wheel_colors"
        private const val KEY_AUDIO_BALANCE = "audio_balance"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"
        private const val KEY_NORMALIZATION = "audio_normalization"
        private const val KEY_AUDIO_GLAZE = "audio_glaze_smoother"
        private const val KEY_MIN_TRACK_DURATION_SEC = "min_track_duration_sec"
        private const val KEY_HAS_VERIFIED_LOCAL_LIBRARY = "has_verified_local_library"
        private const val KEY_PROGRESS_BAR_STYLE = "progress_bar_style"
        private const val KEY_HRTF_EAR_PROFILE = "hrtf_ear_profile"
        private const val KEY_HRTF_DATASET = "hrtf_dataset"
        private const val KEY_EXT_HRTF_PATH = "active_external_hrtf_path"
        private const val KEY_EXT_HRTF_NAME = "active_external_hrtf_name"
        private const val KEY_WIDE_STEREO_SPATIAL = "wide_stereo_spatial"
        private const val KEY_STEREO_SPREAD_DEG = "stereo_spread_deg"
        private const val KEY_SPATIAL_ROOM_MODE = "spatial_room_mode"
        private const val KEY_ROOM_SIZE = "spatial_room_size"
        private const val KEY_ROOM_DAMPING = "spatial_room_damping"
        private const val KEY_ROOM_PRESET = "spatial_room_preset_q7"
        private const val KEY_ROOM_RT60 = "spatial_room_rt60_q7"
        private const val KEY_ROOM_SIZE_METERS = "spatial_room_size_m_q7"
        private const val KEY_ROOM_MIX_TIME_MS = "spatial_room_mix_ms_q7"
        private const val KEY_WALL_MATERIAL = "spatial_wall_material_q7"
        private const val KEY_WALL_DAMP_LOW = "spatial_wall_damp_low_q7"
        private const val KEY_WALL_DAMP_MID = "spatial_wall_damp_mid_q7"
        private const val KEY_WALL_DAMP_HIGH = "spatial_wall_damp_high_q7"
        private const val KEY_ROOM_DRY_WET = "spatial_room_dry_wet_q7"
        private const val KEY_ROOM_AIR_ABS = "spatial_room_air_abs_q7"
        private const val KEY_ROOM_LISTENER_OFF_X = "spatial_room_listener_off_x_q7"
        private const val KEY_EARLY_REFL_HRTF = "spatial_early_refl_hrtf_q7"
        private const val KEY_DOPPLER_ENABLED = "spatial_doppler_enabled_q7"
        private const val KEY_MIN_PHASE_HRIR = "spatial_min_phase_hrir_q7"
        private const val KEY_MAG_ITD_INTERP = "spatial_mag_itd_interp_q7"
        private const val KEY_NEAR_FIELD_HRTF = "spatial_near_field_hrtf_q7"
        private const val KEY_PINNA_NOTCH = "spatial_pinna_notch_q7"
        private const val KEY_ELEVATION_EQ = "spatial_elevation_eq_q7"
        private const val KEY_FRONT_BACK_EQ = "spatial_front_back_eq_q7"
        private const val KEY_TARGET_LUFS = "audio_target_lufs_q7"
        private const val KEY_DYNAMIC_LOUDNESS = "audio_dynamic_loudness_q7"
        private const val KEY_DYNAMIC_EQ = "audio_dynamic_eq_q7"
        private const val KEY_WSOLA_VARISPEED = "audio_wsola_varispeed_q7"
        private const val KEY_GAPLESS_CROSSFADE_MS = "audio_gapless_crossfade_ms_q7"
        private const val KEY_HRTF_LONG_CROSSFADE = "spatial_hrtf_long_crossfade_q7"
        private const val KEY_BASS_ANCHOR = "spatial_bass_anchor"
        private const val KEY_EQ_ENABLED = "eq_enabled"
        private const val KEY_EQ_BAND_GAINS = "eq_band_gains_db"
        private const val KEY_EQ_PRESET_NAME = "eq_preset_name"
        private const val KEY_GAPLESS_PLAYBACK = "gapless_playback_enabled"
        private const val KEY_HAS_SEEN_ONBOARDING = "has_seen_onboarding"
        private const val KEY_UI_THEME_STYLE = "ui_theme_style"
        private const val KEY_LG_ACCENT_MODE = "liquid_glass_accent_mode"
        private const val KEY_LG_NAV_STYLE = "liquid_glass_nav_style"
        private const val KEY_LG_ISLAND_PILL = "liquid_glass_island_pill"
        private const val KEY_REDUCED_GLASS_EFFECTS = "reduced_glass_effects"
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        private const val KEY_UPDATE_CHECK_INTERVAL = "update_check_interval"
        private const val KEY_AUTO_DOWNLOAD_UPDATES = "auto_download_updates"
        private const val KEY_AUTO_DOWNLOAD_WIFI_ONLY = "auto_download_wifi_only"
        private const val KEY_AUTO_INSTALL_UPDATES = "auto_install_updates"
        private const val KEY_SKIPPED_UPDATE_VERSION = "skipped_update_version"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_ACTIVE_SPATIAL_PRESET_ID = "spatial_active_preset_id_q8"
        private const val KEY_CUSTOM_SPATIAL_PRESETS = "spatial_custom_presets_q8"
        private const val KEY_MONO_TO_3D = "export_mono_to_3d_q8"
    }
}
