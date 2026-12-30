// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

enum class Axis { X, Y, Z }

enum class PositionMode { SNAP_TO_EXTREME, FREE_RANGE }

enum class SpatialMode { MANUAL, ALGORITHMIC }

enum class TransitionProfile { SNAP, GLIDE, PULL }

enum class LoopBehavior { LOOP, PING_PONG, HOLD, CONTINUE_GENERATING }

enum class OutputDeviceType {
    SPEAKER,
    WIRED_HEADPHONES,
    BLUETOOTH_A2DP,
    OTHER;

    val isHeadphones: Boolean
        get() = this == WIRED_HEADPHONES || this == BLUETOOTH_A2DP

    fun toNativeInt(): Int = ordinal
}

data class GeneratorConfig(
    val seed: Long,
    val stepCount: Int,
    val positionMode: PositionMode,
    val transitionProfile: TransitionProfile?,
    val speedMultiplier: Float
)

data class SpatialKeyframe(
    val position: SpatialPosition,
    val durationMs: Long,
    val transitionProfile: TransitionProfile
)

data class SpatialPath(
    val keyframes: List<SpatialKeyframe>,
    val loopBehavior: LoopBehavior,
    val name: String? = null,
    val config: GeneratorConfig
)
