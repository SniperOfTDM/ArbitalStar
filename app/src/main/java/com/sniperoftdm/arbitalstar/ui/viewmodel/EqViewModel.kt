// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.sniperoftdm.arbitalstar.app.AppSettingsStore
import com.sniperoftdm.arbitalstar.engine.SpatialEngine
import com.sniperoftdm.arbitalstar.engine.SpatialVisualizationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

@Immutable
data class EqPreset(
    val name: String,
    val gainsDb: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EqPreset) return false
        return name == other.name && gainsDb.contentEquals(other.gainsDb)
    }

    override fun hashCode(): Int = 31 * name.hashCode() + gainsDb.contentHashCode()
}

class EqViewModel(
    private val spatialEngine: SpatialEngine,
    private val settingsStore: AppSettingsStore? = null
) : ViewModel() {

    val eqEnabled: StateFlow<Boolean> = spatialEngine.eqEnabled
    val bandGainsDb: StateFlow<List<Float>> = spatialEngine.eqBandGainsDb
    val bandFrequenciesHz: List<Float> = spatialEngine.eqBandFrequenciesHz

    val presets: List<EqPreset> = listOf(
        EqPreset("Flat", floatArrayOf(0f, 0f, 0f, 0f, 0f)),
        EqPreset("Bass Boost", floatArrayOf(7.0f, 4.2f, 0.4f, 0.8f, 1.4f)),
        EqPreset("Vocal", floatArrayOf(-2.2f, 1.4f, 5.2f, 3.0f, -0.8f)),
        EqPreset("Treble", floatArrayOf(-0.8f, 0.4f, 2.2f, 6.2f, 7.0f)),
        EqPreset("Spatial", floatArrayOf(3.2f, -2.0f, 1.4f, 5.2f, 6.0f))
    )

    val autoEqProfiles: List<EqPreset> = listOf(
        EqPreset("Harman", floatArrayOf(2.4f, -0.6f, 0.2f, 2.2f, 1.0f)),
        EqPreset("AirPods Pro", floatArrayOf(-1.2f, 0.8f, 1.4f, 2.6f, 1.8f)),
        EqPreset("Sony XM5", floatArrayOf(-4.5f, -2.6f, 1.5f, 2.8f, 1.2f)),
        EqPreset("HD 600", floatArrayOf(4.2f, 0.6f, -0.8f, -1.2f, 1.6f)),
        EqPreset("Galaxy Buds", floatArrayOf(-0.8f, 1.2f, 0.4f, -1.5f, 2.4f)),
        EqPreset("IEM Studio", floatArrayOf(1.6f, -1.4f, 0.8f, 1.8f, 0.6f))
    )

    private val _activePresetName = MutableStateFlow(
        settingsStore?.settings?.value?.eqPresetName?.takeIf { it.isNotBlank() }
            ?: inferPresetName(spatialEngine.eqBandGainsDb.value)
    )
    val activePresetName: StateFlow<String> = _activePresetName.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        spatialEngine.setEqEnabled(enabled)
        settingsStore?.setEqEnabled(enabled)
    }

    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in bandFrequenciesHz.indices) return
        val clamped = gainDb.coerceIn(MIN_DB, MAX_DB)
        spatialEngine.setEqBandGain(bandIndex, clamped)
        settingsStore?.setEqBandGain(bandIndex, clamped)
        _activePresetName.value = CUSTOM_PRESET_NAME
    }

    fun applyPreset(preset: EqPreset) {
        if (!eqEnabled.value) {
            spatialEngine.setEqEnabled(true)
        }
        _activePresetName.value = preset.name
        val clamped = List(bandFrequenciesHz.size) { idx ->
            preset.gainsDb.getOrElse(idx) { 0f }.coerceIn(MIN_DB, MAX_DB)
        }
        clamped.forEachIndexed { idx, gain ->
            spatialEngine.setEqBandGain(idx, gain)
        }
        settingsStore?.setEqProfile(enabled = true, gainsDb = clamped, presetName = preset.name)
    }

    fun resetEq() {
        spatialEngine.resetEq()
        _activePresetName.value = "Flat"
        settingsStore?.setEqProfile(
            enabled = eqEnabled.value,
            gainsDb = List(bandFrequenciesHz.size) { 0f },
            presetName = "Flat"
        )
    }

    fun pollVisualizationState(): SpatialVisualizationState =
        spatialEngine.getVisualizationState()

    private fun inferPresetName(gains: List<Float>): String {
        for (preset in presets + autoEqProfiles) {
            if (preset.gainsDb.size == gains.size &&
                preset.gainsDb.indices.all { i -> abs(preset.gainsDb[i] - gains[i]) < 0.08f }
            ) {
                return preset.name
            }
        }
        return CUSTOM_PRESET_NAME
    }

    companion object {
        const val MIN_DB = -12f
        const val MAX_DB = 12f
        const val CUSTOM_PRESET_NAME = "Custom"
    }
}
