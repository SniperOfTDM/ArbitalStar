// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class SpatialPosition(
    val x: Float,
    val y: Float,
    val z: Float
) {
    fun toSpherical(): SphericalPosition {
        val distance = sqrt(x * x + y * y + z * z)
        var azimuth = atan2(x, -z) * (180f / PI.toFloat())
        if (azimuth < 0f) azimuth += 360f
        val elevation = if (distance > 1e-6f) {
            asin((y / distance).coerceIn(-1f, 1f)) * (180f / PI.toFloat())
        } else {
            0f
        }
        return SphericalPosition(azimuth, elevation, distance)
    }

    companion object {
        val FRONT = SpatialPosition(0f, 0f, -1f)
        val CENTER = SpatialPosition(0f, 0f, 0f)
    }
}

/**
 * Spherical source coordinates relative to the listener:
 * - [azimuthDeg]: 0 = front, 90 = right, 180 = rear, 270 = left
 * - [elevationDeg]: -90..+90 (positive = above)
 * - [distance]: meters / normalized distance (> 0)
 */
data class SphericalPosition(
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val distance: Float
) {
    fun toCartesian(): SpatialPosition {
        val d = distance.coerceAtLeast(0.01f)
        val azRad = azimuthDeg * (PI.toFloat() / 180f)
        val elRad = elevationDeg.coerceIn(-90f, 90f) * (PI.toFloat() / 180f)
        val cosEl = cos(elRad)
        return SpatialPosition(
            x = d * cosEl * sin(azRad),
            y = d * sin(elRad),
            z = -d * cosEl * cos(azRad)
        )
    }
}
