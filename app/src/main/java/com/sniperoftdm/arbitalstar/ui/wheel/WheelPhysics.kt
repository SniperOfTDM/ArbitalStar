// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.wheel

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Single source of truth for wheel geometry, velocity thresholds, and spring physics
 * ported directly from wheel.html :root tokens.
 */
object WheelPhysics {
    val ITEM_SIZE_DP = 92.dp
    val ITEM_SPACING_DP = 122.dp
    val SLOT_SIZE_DP = 136.dp
    val ARC_DEPTH_DP = 14.dp
    val MAX_ARC_OFFSET_DP = 64.dp

    const val FOCUS_SCALE = 1.30f
    const val VELOCITY_THRESHOLD_DP_PER_SEC = 620f  // Above this: fast scroll (scale 1, dim title only)
    const val SNAP_ENGAGE_SPEED_DP_PER_SEC = 140f   // Below this after release: spring snap
    const val COAST_FRICTION = 0.935f               // Per-frame 60fps momentum decay
    const val SPRING_STIFFNESS = 170f
    const val SPRING_DAMPING = 18f
    const val FOCUS_GAIN_STIFFNESS = 190f
    const val FOCUS_GAIN_DAMPING = 17f
    const val TEXT_TRANSITION_MS = 150
    const val POOL_RADIUS = 3                       // Renders offsets -3..+3 around nearestVirtual
    const val TAP_MAX_MOVE_DP = 10f
    const val TAP_MAX_DURATION_MS = 320L
}

@Immutable
internal data class WheelMenuItem(
    val route: String,
    val name: String,
    val description: String
)

internal val WHEEL_ITEMS = listOf(
    WheelMenuItem(
        route = ArbitalRoutes.PLAYER,
        name = "Player",
        description = "Your music, front and center."
    ),
    WheelMenuItem(
        route = ArbitalRoutes.LIBRARY,
        name = "Library",
        description = "Songs, albums, artists, playlists."
    ),
    WheelMenuItem(
        route = ArbitalRoutes.EQUALIZER,
        name = "Equalizer",
        description = "Shape your sound."
    ),
    WheelMenuItem(
        route = ArbitalRoutes.SPATIAL,
        name = "8D Audio",
        description = "Drag the sound around your head."
    ),
    WheelMenuItem(
        route = ArbitalRoutes.SETTINGS,
        name = "Settings",
        description = "Red Audio badge & wheel colors."
    )
)

internal enum class WheelMotionMode { IDLE, DRAGGING, COASTING, SNAPPING }

internal fun positiveMod(n: Int, m: Int): Int = if (m <= 0) 0 else Math.floorMod(n, m)

/**
 * Mutable physics controller kept off composition state so 60fps frame updates avoid allocations.
 */
internal class WheelPhysicsController(initialSlotIndex: Int) {
    var mode: WheelMotionMode = WheelMotionMode.IDLE
    var velocityItemsPerSec: Float = 0f
    var targetIndex: Int = initialSlotIndex
    var focusGainVel: Float = 0f
    var lastSampleTimeNs: Long = 0L

    /**
     * Advances wheel motion by [dt] seconds and returns true when a snap just settled into IDLE.
     */
    inline fun stepMotion(
        dt: Float,
        nowNs: Long,
        itemSpacingPx: Float,
        snapEngagePx: Float,
        currentScrollPos: Float,
        onUpdateScrollPos: (Float) -> Unit
    ): Boolean {
        var scrollPos = if (currentScrollPos.isFinite()) currentScrollPos else targetIndex.toFloat()
        if (!velocityItemsPerSec.isFinite()) {
            velocityItemsPerSec = 0f
        } else {
            velocityItemsPerSec = velocityItemsPerSec.coerceIn(-28f, 28f)
        }
        val safeSpacingPx = itemSpacingPx.coerceAtLeast(1f)
        var justDocked = false
        when (mode) {
            WheelMotionMode.COASTING -> {
                scrollPos += velocityItemsPerSec * dt
                velocityItemsPerSec *= WheelPhysics.COAST_FRICTION.pow(dt * 60f)
                val speedPx = abs(velocityItemsPerSec) * safeSpacingPx
                if (speedPx < snapEngagePx) {
                    val projected = scrollPos + velocityItemsPerSec * 0.11f
                    targetIndex = if (projected.isFinite()) projected.roundToInt() else 0
                    mode = WheelMotionMode.SNAPPING
                }
            }

            WheelMotionMode.SNAPPING -> {
                val disp = targetIndex - scrollPos
                val accel = disp * WheelPhysics.SPRING_STIFFNESS
                velocityItemsPerSec =
                    ((velocityItemsPerSec + accel * dt) * exp(-WheelPhysics.SPRING_DAMPING * dt))
                        .coerceIn(-28f, 28f)
                scrollPos += velocityItemsPerSec * dt
                if (abs(disp) < 0.0025f && abs(velocityItemsPerSec) < 0.015f) {
                    scrollPos = targetIndex.toFloat()
                    velocityItemsPerSec = 0f
                    mode = WheelMotionMode.IDLE
                    justDocked = true
                }
            }

            WheelMotionMode.DRAGGING -> {
                if (nowNs - lastSampleTimeNs > 45_000_000L) {
                    velocityItemsPerSec *= 0.7f.pow(dt * 60f)
                }
            }

            WheelMotionMode.IDLE -> Unit
        }
        if (!scrollPos.isFinite()) {
            scrollPos = targetIndex.toFloat()
            velocityItemsPerSec = 0f
            mode = WheelMotionMode.IDLE
        }
        onUpdateScrollPos(scrollPos)
        return justDocked
    }

    fun stepFocusGain(dt: Float, currentFocusGain: Float, fastNow: Boolean): Float {
        val safeGain = if (currentFocusGain.isFinite()) currentFocusGain else 1f
        if (!focusGainVel.isFinite()) focusGainVel = 0f
        val targetGain = if (fastNow) 0f else 1f
        val gainAccel = (targetGain - safeGain) * WheelPhysics.FOCUS_GAIN_STIFFNESS
        focusGainVel = (focusGainVel + gainAccel * dt) * exp(-WheelPhysics.FOCUS_GAIN_DAMPING * dt)
        return (safeGain + focusGainVel * dt).coerceIn(0f, 1.12f)
    }
}
