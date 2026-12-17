package com.sniperoftdm.arbitalstar.app

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    STUDIO(1, "Studio", "4-tap damped room · steps outside headphones"),
    HALL(2, "Hall", "Spacious diffused concert-hall externalizer");

    fun next(): SpatialRoomMode = entries[(ordinal + 1) % entries.size]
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
    val autoCheckUpdates: Boolean = true,
    val updateCheckInterval: UpdateCheckInterval = UpdateCheckInterval.HOURLY,
    val autoDownloadUpdates: Boolean = true,
    val autoDownloadWifiOnly: Boolean = true,
    val autoInstallUpdates: Boolean = false,
    val skippedUpdateVersion: String? = null,
    val lastUpdateCheckMs: Long = 0L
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

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setShowAudioQualityBadge(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_QUALITY_BADGE, show).apply()
        _settings.value = _settings.value.copy(showAudioQualityBadge = show)
    }

    fun setRandomizeWheelColors(randomize: Boolean) {
        prefs.edit().putBoolean(KEY_RANDOMIZE_WHEEL, randomize).apply()
        _settings.value = _settings.value.copy(randomizeWheelColors = randomize)
    }

    fun setAudioBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        prefs.edit().putFloat(KEY_AUDIO_BALANCE, clamped).apply()
        _settings.value = _settings.value.copy(audioBalance = clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_PLAYBACK_SPEED, clamped).apply()
        _settings.value = _settings.value.copy(playbackSpeed = clamped)
    }

    fun setNormalizationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NORMALIZATION, enabled).apply()
        _settings.value = _settings.value.copy(normalizationEnabled = enabled)
    }

    fun setAudioGlazeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUDIO_GLAZE, enabled).apply()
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
        prefs.edit().putString(KEY_PROGRESS_BAR_STYLE, style.name).apply()
        _settings.value = _settings.value.copy(progressBarStyle = style)
    }

    fun setHrtfEarProfile(profile: HrtfEarProfile) {
        prefs.edit().putString(KEY_HRTF_EAR_PROFILE, profile.name).apply()
        _settings.value = _settings.value.copy(hrtfEarProfile = profile)
    }

    fun setHrtfDataset(dataset: HrtfDataset) {
        prefs.edit().putString(KEY_HRTF_DATASET, dataset.name).apply()
        _settings.value = _settings.value.copy(hrtfDataset = dataset)
    }

    fun setWideStereoSpatial(enabled: Boolean) {
        val spread = if (enabled) 30f else 0f
        prefs.edit()
            .putBoolean(KEY_WIDE_STEREO_SPATIAL, enabled)
            .putFloat(KEY_STEREO_SPREAD_DEG, spread)
            .apply()
        _settings.value = _settings.value.copy(wideStereoSpatial = enabled, stereoSpreadDeg = spread)
    }

    fun setStereoSpreadDeg(spreadDeg: Float) {
        val clamped = spreadDeg.coerceIn(0f, 60f)
        val wide = clamped >= 1f
        prefs.edit()
            .putFloat(KEY_STEREO_SPREAD_DEG, clamped)
            .putBoolean(KEY_WIDE_STEREO_SPATIAL, wide)
            .apply()
        _settings.value = _settings.value.copy(stereoSpreadDeg = clamped, wideStereoSpatial = wide)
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
            .apply()
        _settings.value = _settings.value.copy(
            spatialRoomMode = mode,
            roomSize = defSize,
            roomDamping = defDamp
        )
    }

    fun setRoomSize(size: Float) {
        val clamped = size.coerceIn(0.50f, 2.20f)
        prefs.edit().putFloat(KEY_ROOM_SIZE, clamped).apply()
        _settings.value = _settings.value.copy(roomSize = clamped)
    }

    fun setRoomDamping(damping: Float) {
        val clamped = damping.coerceIn(0.15f, 0.60f)
        prefs.edit().putFloat(KEY_ROOM_DAMPING, clamped).apply()
        _settings.value = _settings.value.copy(roomDamping = clamped)
    }

    fun setBassAnchorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BASS_ANCHOR, enabled).apply()
        _settings.value = _settings.value.copy(bassAnchorEnabled = enabled)
    }

    fun setEqEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EQ_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(eqEnabled = enabled)
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Float) {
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
    }

    fun setEqProfile(enabled: Boolean, gainsDb: List<Float>, presetName: String) {
        val normalized = List(5) { idx -> gainsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        prefs.edit()
            .putBoolean(KEY_EQ_ENABLED, enabled)
            .putString(KEY_EQ_BAND_GAINS, normalized.joinToString(","))
            .putString(KEY_EQ_PRESET_NAME, presetName)
            .apply()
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
        prefs.edit().putBoolean(KEY_GAPLESS_PLAYBACK, enabled).apply()
        _settings.value = _settings.value.copy(gaplessPlaybackEnabled = enabled)
    }

    fun setHasSeenOnboarding(seen: Boolean) {
        prefs.edit().putBoolean(KEY_HAS_SEEN_ONBOARDING, seen).apply()
        _settings.value = _settings.value.copy(hasSeenOnboarding = seen)
    }

    fun setUiThemeStyle(style: UiThemeStyle) {
        prefs.edit().putString(KEY_UI_THEME_STYLE, style.name).apply()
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
        prefs.edit().putBoolean(KEY_LG_ISLAND_PILL, enabled).apply()
        _settings.value = _settings.value.copy(liquidGlassIslandPill = enabled)
    }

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

    private fun load(): AppSettings {
        val showQuality = prefs.getBoolean(KEY_SHOW_QUALITY_BADGE, true)
        val randomize = prefs.getBoolean(KEY_RANDOMIZE_WHEEL, false)
        val balance = prefs.getFloat(KEY_AUDIO_BALANCE, 0f).coerceIn(-1f, 1f)
        val speed = prefs.getFloat(KEY_PLAYBACK_SPEED, 1f).coerceIn(0.5f, 2.0f)
        val normalization = prefs.getBoolean(KEY_NORMALIZATION, false)
        val audioGlaze = prefs.getBoolean(KEY_AUDIO_GLAZE, true)
        val minDurationSec = prefs.getInt(KEY_MIN_TRACK_DURATION_SEC, 0).coerceIn(0, 300)
        val hasVerifiedLocalLibrary = prefs.getBoolean(KEY_HAS_VERIFIED_LOCAL_LIBRARY, false)
        val barStyleName = prefs.getString(KEY_PROGRESS_BAR_STYLE, ProgressBarStyle.ADAPTIVE_WAVEFORM.name)
        val barStyle = runCatching { ProgressBarStyle.valueOf(barStyleName ?: "") }
            .getOrDefault(ProgressBarStyle.ADAPTIVE_WAVEFORM)
        val earProfileName = prefs.getString(KEY_HRTF_EAR_PROFILE, HrtfEarProfile.BALANCED.name)
        val earProfile = runCatching { HrtfEarProfile.valueOf(earProfileName ?: "") }
            .getOrDefault(HrtfEarProfile.BALANCED)
        val datasetName = prefs.getString(KEY_HRTF_DATASET, HrtfDataset.MIT_KEMAR_DF.name)
        val hrtfDataset = runCatching { HrtfDataset.valueOf(datasetName ?: "") }
            .getOrDefault(HrtfDataset.MIT_KEMAR_DF)
        val extPath = prefs.getString(KEY_EXT_HRTF_PATH, null)?.takeIf { it.isNotBlank() }
        val extName = prefs.getString(KEY_EXT_HRTF_NAME, null)?.takeIf { it.isNotBlank() }
        val wideStereoSpatial = prefs.getBoolean(KEY_WIDE_STEREO_SPATIAL, true)
        val stereoSpreadDeg = prefs.getFloat(KEY_STEREO_SPREAD_DEG, if (wideStereoSpatial) 30f else 0f).coerceIn(0f, 60f)
        val roomModeName = prefs.getString(KEY_SPATIAL_ROOM_MODE, SpatialRoomMode.STUDIO.name)
        val spatialRoomMode = runCatching { SpatialRoomMode.valueOf(roomModeName ?: "") }
            .getOrDefault(SpatialRoomMode.STUDIO)
        val roomSize = prefs.getFloat(KEY_ROOM_SIZE, 1.0f).coerceIn(0.50f, 2.20f)
        val roomDamping = prefs.getFloat(KEY_ROOM_DAMPING, 0.34f).coerceIn(0.15f, 0.60f)
        val bassAnchorEnabled = prefs.getBoolean(KEY_BASS_ANCHOR, false)
        val eqEnabled = prefs.getBoolean(KEY_EQ_ENABLED, false)
        val eqBandGainsDb = run {
            val raw = prefs.getString(KEY_EQ_BAND_GAINS, null)
            val parsed = raw?.split(',')?.mapNotNull { it.trim().toFloatOrNull()?.coerceIn(-12f, 12f) }
            if (parsed != null && parsed.size == 5) parsed else listOf(0f, 0f, 0f, 0f, 0f)
        }
        val eqPresetName = prefs.getString(KEY_EQ_PRESET_NAME, "Flat")?.ifBlank { "Flat" } ?: "Flat"
        val gaplessEnabled = prefs.getBoolean(KEY_GAPLESS_PLAYBACK, true)
        val hasSeenOnboarding = prefs.getBoolean(KEY_HAS_SEEN_ONBOARDING, false)
        val themeStyle = runCatching {
            UiThemeStyle.valueOf(prefs.getString(KEY_UI_THEME_STYLE, UiThemeStyle.GLASS_CLAY.name) ?: "")
        }.getOrDefault(UiThemeStyle.GLASS_CLAY)
        val lgAccentMode = runCatching {
            LiquidGlassAccentMode.valueOf(prefs.getString(KEY_LG_ACCENT_MODE, LiquidGlassAccentMode.IOS_SEMANTIC.name) ?: "")
        }.getOrDefault(LiquidGlassAccentMode.IOS_SEMANTIC)
        val lgNavStyle = runCatching {
            LiquidGlassNavStyle.valueOf(prefs.getString(KEY_LG_NAV_STYLE, LiquidGlassNavStyle.ROTARY_WHEEL.name) ?: "")
        }.getOrDefault(LiquidGlassNavStyle.ROTARY_WHEEL)
        val lgIslandPill = prefs.getBoolean(KEY_LG_ISLAND_PILL, true)
        val autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true)
        val updateInterval = runCatching {
            UpdateCheckInterval.valueOf(prefs.getString(KEY_UPDATE_CHECK_INTERVAL, UpdateCheckInterval.HOURLY.name) ?: "")
        }.getOrDefault(UpdateCheckInterval.HOURLY)
        val autoDownloadUpdates = prefs.getBoolean(KEY_AUTO_DOWNLOAD_UPDATES, true)
        val autoDownloadWifiOnly = prefs.getBoolean(KEY_AUTO_DOWNLOAD_WIFI_ONLY, true)
        val autoInstallUpdates = prefs.getBoolean(KEY_AUTO_INSTALL_UPDATES, false)
        val skippedUpdateVersion = prefs.getString(KEY_SKIPPED_UPDATE_VERSION, null)?.takeIf { it.isNotBlank() }
        val lastUpdateCheckMs = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
        val colors = AppSettings.DEFAULT_WHEEL_COLORS.mapValues { (route, def) ->
            prefs.getLong(routeColorKey(route), def)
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
            autoCheckUpdates = autoCheckUpdates,
            updateCheckInterval = updateInterval,
            autoDownloadUpdates = autoDownloadUpdates,
            autoDownloadWifiOnly = autoDownloadWifiOnly,
            autoInstallUpdates = autoInstallUpdates,
            skippedUpdateVersion = skippedUpdateVersion,
            lastUpdateCheckMs = lastUpdateCheckMs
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
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        private const val KEY_UPDATE_CHECK_INTERVAL = "update_check_interval"
        private const val KEY_AUTO_DOWNLOAD_UPDATES = "auto_download_updates"
        private const val KEY_AUTO_DOWNLOAD_WIFI_ONLY = "auto_download_wifi_only"
        private const val KEY_AUTO_INSTALL_UPDATES = "auto_install_updates"
        private const val KEY_SKIPPED_UPDATE_VERSION = "skipped_update_version"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
    }
}
