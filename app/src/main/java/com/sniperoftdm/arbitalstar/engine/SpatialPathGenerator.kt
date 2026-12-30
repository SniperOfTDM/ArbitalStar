// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.engine

import kotlin.math.abs
import kotlin.random.Random

class SpatialPathGenerator(private val config: GeneratorConfig) {
    private val random = Random(config.seed)

    fun generateNextStep(
        previous: SpatialKeyframe?,
        beforePrevious: SpatialKeyframe?
    ): SpatialKeyframe {
        val durationMs = (2000f / config.speedMultiplier.coerceAtLeast(0.05f)).toLong()

        var bestCandidate: SpatialPosition? = null
        var bestViolations = Int.MAX_VALUE

        for (attempt in 1..20) {
            val candidatePos = when (config.positionMode) {
                PositionMode.SNAP_TO_EXTREME -> generateSnapToExtreme()
                PositionMode.FREE_RANGE -> generateFreeRange()
            }

            var violations = 0
            if (previous != null) {
                if (getDominantAxis(candidatePos) == getDominantAxis(previous.position)) {
                    violations++
                }
                if (beforePrevious != null) {
                    val v1x = previous.position.x - beforePrevious.position.x
                    val v1y = previous.position.y - beforePrevious.position.y
                    val v1z = previous.position.z - beforePrevious.position.z

                    val v2x = candidatePos.x - previous.position.x
                    val v2y = candidatePos.y - previous.position.y
                    val v2z = candidatePos.z - previous.position.z

                    val dot = v1x * v2x + v1y * v2y + v1z * v2z
                    if (dot < 0f) {
                        violations++
                    }
                }
            }

            if (violations == 0) {
                bestCandidate = candidatePos
                break
            } else if (violations < bestViolations) {
                bestViolations = violations
                bestCandidate = candidatePos
            }
        }

        val finalPos = bestCandidate ?: SpatialPosition.FRONT
        val transition = config.transitionProfile ?: when (random.nextInt(3)) {
            0 -> TransitionProfile.SNAP
            1 -> TransitionProfile.GLIDE
            else -> TransitionProfile.PULL
        }

        return SpatialKeyframe(finalPos, durationMs, transition)
    }

    private fun generateSnapToExtreme(): SpatialPosition {
        val dominantAxis = random.nextInt(3)
        val radius = 2.0f
        val sign = if (random.nextBoolean()) radius else -radius
        val nonDom1 = (random.nextInt(3) - 1) * (radius * 0.55f)
        val nonDom2 = (random.nextInt(3) - 1) * (radius * 0.55f)

        return when (dominantAxis) {
            0 -> SpatialPosition(sign, nonDom1, nonDom2)
            1 -> SpatialPosition(nonDom1, sign, nonDom2)
            else -> SpatialPosition(nonDom1, nonDom2, sign)
        }
    }

    private fun generateFreeRange(): SpatialPosition {
        val azimuthDeg = random.nextFloat() * 360f
        val elevationDeg = -35f + random.nextFloat() * 100f // [-35°, +65°]
        val distanceM = 0.85f + random.nextFloat() * 1.50f  // [0.85 m, 2.35 m] inside 3.0 m radar
        return SphericalPosition(azimuthDeg, elevationDeg, distanceM).toCartesian()
    }

    private fun getDominantAxis(pos: SpatialPosition): Axis {
        val ax = abs(pos.x)
        val ay = abs(pos.y)
        val az = abs(pos.z)
        return when {
            ax >= ay && ax >= az -> Axis.X
            ay >= ax && ay >= az -> Axis.Y
            else -> Axis.Z
        }
    }
}
