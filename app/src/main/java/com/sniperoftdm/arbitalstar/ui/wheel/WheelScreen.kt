// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.wheel

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.LiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.wheel.components.FocusParkingSlot
import com.sniperoftdm.arbitalstar.ui.wheel.components.WheelArcRailCanvas
import com.sniperoftdm.arbitalstar.ui.wheel.components.WheelClayItem
import com.sniperoftdm.arbitalstar.ui.wheel.components.WheelInfoPanel
import com.sniperoftdm.arbitalstar.ui.wheel.components.WheelNowPlayingBar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun WheelScreen(
    playbackViewModel: PlaybackViewModel,
    onSelectRoute: (String) -> Unit,
    onReturnToPlayer: () -> Unit
) {
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val itemSpacingPx = with(density) { WheelPhysics.ITEM_SPACING_DP.toPx().coerceAtLeast(1f) }
    val velocityThresholdPx = with(density) { WheelPhysics.VELOCITY_THRESHOLD_DP_PER_SEC.dp.toPx() }
    val snapEngagePx = with(density) { WheelPhysics.SNAP_ENGAGE_SPEED_DP_PER_SEC.dp.toPx() }
    val tapMaxMovePx = with(density) { WheelPhysics.TAP_MAX_MOVE_DP.dp.toPx() }

    // Continuous physics state (read in graphicsLayer for 60fps zero-recomposition transforms)
    var savedSlotIndex by rememberSaveable { mutableIntStateOf(0) }
    var scrollPos by remember { mutableFloatStateOf(savedSlotIndex.toFloat()) }
    var focusGain by remember { mutableFloatStateOf(1f) }
    var isFastScrolling by remember { mutableStateOf(false) }
    var nearestVirtual by remember { mutableIntStateOf(savedSlotIndex) }
    var slideDirection by remember { mutableIntStateOf(1) }
    var hasInteracted by rememberSaveable { mutableStateOf(false) }

    val physics = remember { WheelPhysicsController(savedSlotIndex) }
    val dockPulse = remember { Animatable(0f) }

    fun triggerDockPulse() {
        scope.launch {
            dockPulse.snapTo(1f)
            dockPulse.animateTo(0f, tween(440))
        }
    }

    val latestOnSelectRoute by rememberUpdatedState(onSelectRoute)

    // Main 60fps physics frame loop
    LaunchedEffect(itemSpacingPx) {
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { nowNs ->
                if (lastFrameNs == 0L) {
                    lastFrameNs = nowNs
                    return@withFrameNanos
                }
                val dt = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastFrameNs = nowNs

                val docked = physics.stepMotion(
                    dt = dt,
                    nowNs = nowNs,
                    itemSpacingPx = itemSpacingPx,
                    snapEngagePx = snapEngagePx,
                    currentScrollPos = scrollPos,
                    onUpdateScrollPos = { scrollPos = it }
                )
                if (docked) triggerDockPulse()

                // Velocity rule: zoom ONLY when slow
                val currentSpeedPx = abs(physics.velocityItemsPerSec) * itemSpacingPx
                val fastNow = currentSpeedPx > velocityThresholdPx
                if (fastNow != isFastScrolling) {
                    isFastScrolling = fastNow
                }

                // Spring-eased focusGain (0 when fast, 1 when slow/settled)
                focusGain = physics.stepFocusGain(dt, focusGain, fastNow)

                // Slot entry detection -> haptic tick + left panel crossfade
                val newNearest = if (scrollPos.isFinite()) scrollPos.roundToInt() else nearestVirtual
                if (newNearest != nearestVirtual) {
                    slideDirection = if (newNearest > nearestVirtual) 1 else -1
                    nearestVirtual = newNearest
                    savedSlotIndex = positiveMod(newNearest, WHEEL_ITEMS.size)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    val focusedItemIndex = positiveMod(nearestVirtual, WHEEL_ITEMS.size)
    val focusedItem = WHEEL_ITEMS[focusedItemIndex]

    // Per-screen dynamic color: user-selected swatch from Settings OR fresh random color on each focus change
    var randomAccentColor by remember { mutableStateOf(appSettings.colorForRoute(focusedItem.route)) }
    LaunchedEffect(focusedItemIndex, appSettings.randomizeWheelColors) {
        if (appSettings.randomizeWheelColors) {
            val candidates = AppSettings.AVAILABLE_SWATCHES
                .map { it.color }
                .filter { it != randomAccentColor }
            randomAccentColor = candidates.randomOrNull(Random.Default) ?: randomAccentColor
        }
    }
    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val lgAccentMode = LocalLiquidGlassAccentMode.current
    val wheelBackdrop = rememberLayerBackdrop()

    val targetWheelAccent = when {
        isLiquidGlass && lgAccentMode == LiquidGlassAccentMode.IOS_SEMANTIC && !appSettings.randomizeWheelColors ->
            IosGlassTokens.Blue
        appSettings.randomizeWheelColors -> randomAccentColor
        else -> appSettings.colorForRoute(focusedItem.route)
    }
    val accent by animateColorAsState(
        targetValue = targetWheelAccent,
        animationSpec = tween(360),
        label = "wheelScreenAccent"
    )
    val wheelPalette = remember(accent) {
        TrackArtworkPalette(
            accent = accent,
            orb1 = lerp(Color(0xFF0A1226), accent, 0.34f),
            orb2 = lerp(Color(0xFF070C1B), accent, 0.22f),
            orb3 = lerp(Color(0xFF050914), accent, 0.16f)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sharedArcRadiusPx = with(density) { (maxHeight * 0.52f).toPx().coerceAtLeast(320f) }

        val useWheelBackdrop = isLiquidGlass && !LocalReducedGlassEffects.current
        // Background + arc rail recorded into wheelBackdrop so sibling Liquid Glass controls refract it safely
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useWheelBackdrop) Modifier.layerBackdrop(wheelBackdrop) else Modifier)
        ) {
            AmbientGradientBackground(palette = wheelPalette)

            // Curved half-circle frosted arc track behind the right-side wheel
            val insetTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val insetBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            WheelArcRailCanvas(
                accent = accent,
                arcRadiusPx = sharedArcRadiusPx,
                isLiquidGlass = isLiquidGlass,
                glowStrength = when {
                    dockPulse.value > 0.01f -> (0.9f + dockPulse.value * 0.5f)
                    isFastScrolling -> 0.35f
                    else -> 0.9f
                },
                centerYOffsetPx = (insetTopPx - insetBottomPx) / 2f,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top "Now Playing" glass mini-bar (tapping returns to Player)
        WheelNowPlayingBar(
            trackTitle = currentItem?.track?.title ?: "Nothing Playing",
            artistName = currentItem?.track?.artistName,
            track = currentItem?.track,
            isPlaying = isPlaying,
            artworkLoader = playbackViewModel.artworkLoader,
            accent = accent,
            isLiquidGlass = isLiquidGlass,
            backdrop = if (useWheelBackdrop) wheelBackdrop else null,
            onClick = onReturnToPlayer,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .zIndex(20f)
        )

        // Main Split Stage: Left Info Panel + Right Vertical Looping Wheel
        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WheelInfoPanel(
                item = focusedItem,
                isFastScrolling = isFastScrolling,
                slideDirection = slideDirection,
                accent = accent,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 24.dp, end = 8.dp)
            )

            // Right Side: Vertical Infinite Looping Wheel Zone
            Box(
                modifier = Modifier
                    .width(196.dp)
                    .fillMaxHeight()
                    .pointerInput(itemSpacingPx) {
                        val samples = ArrayDeque<Pair<Float, Long>>()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            hasInteracted = true
                            val startX = down.position.x
                            val startY = down.position.y
                            val startTimeMs = down.uptimeMillis
                            var lastY = startY
                            var maxMove = 0f

                            samples.clear()
                            samples.addLast(startY to down.uptimeMillis)
                            physics.mode = WheelMotionMode.DRAGGING
                            physics.velocityItemsPerSec = 0f
                            physics.lastSampleTimeNs = System.nanoTime()

                            val centerY = size.height / 2f

                            drag(down.id) { change ->
                                change.consume()
                                val dy = change.position.y - lastY
                                lastY = change.position.y
                                maxMove = maxOf(
                                    maxMove,
                                    hypot(change.position.x - startX, change.position.y - startY)
                                )

                                // Dragging up advances forward through items (+scrollPos)
                                scrollPos += (-dy / itemSpacingPx)

                                val nowMs = change.uptimeMillis
                                physics.lastSampleTimeNs = System.nanoTime()
                                samples.addLast(change.position.y to nowMs)
                                while (samples.size > 2 && nowMs - samples.first().second > 90L) {
                                    samples.removeFirst()
                                }
                                if (samples.size >= 2) {
                                    val oldest = samples.first()
                                    val dtSec = ((nowMs - oldest.second) / 1000f).coerceAtLeast(0.008f)
                                    val dyTotal = change.position.y - oldest.first
                                    val rawVel = (-dyTotal / itemSpacingPx) / dtSec
                                    physics.velocityItemsPerSec = if (rawVel.isFinite()) rawVel.coerceIn(-28f, 28f) else 0f
                                }
                            }

                            val elapsedMs = android.os.SystemClock.uptimeMillis() - startTimeMs
                            val isTap = maxMove < tapMaxMovePx && elapsedMs < WheelPhysics.TAP_MAX_DURATION_MS

                            if (isTap) {
                                val relItems = (startY - centerY) / itemSpacingPx
                                val tappedVirtual = (scrollPos + relItems).roundToInt()
                                val distFromCenter = abs(tappedVirtual - scrollPos)

                                if (distFromCenter < 0.42f && !isFastScrolling) {
                                    scrollPos = scrollPos.roundToInt().toFloat()
                                    physics.velocityItemsPerSec = 0f
                                    physics.mode = WheelMotionMode.IDLE
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val chosen = WHEEL_ITEMS[positiveMod(tappedVirtual, WHEEL_ITEMS.size)]
                                    latestOnSelectRoute(chosen.route)
                                } else {
                                    physics.targetIndex = tappedVirtual
                                    physics.velocityItemsPerSec = 0f
                                    physics.mode = WheelMotionMode.SNAPPING
                                }
                            } else {
                                val speedPx = abs(physics.velocityItemsPerSec) * itemSpacingPx
                                if (speedPx > snapEngagePx) {
                                    physics.mode = WheelMotionMode.COASTING
                                } else {
                                    physics.targetIndex = scrollPos.roundToInt()
                                    physics.mode = WheelMotionMode.SNAPPING
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                FocusParkingSlot(
                    isFastScrolling = isFastScrolling,
                    dockPulse = dockPulse.value,
                    accent = accent,
                    isLiquidGlass = isLiquidGlass,
                    backdrop = if (useWheelBackdrop) wheelBackdrop else null
                )

                // Pooled virtual wheel items (-3..+3 around nearestVirtual)
                for (offset in -WheelPhysics.POOL_RADIUS..WheelPhysics.POOL_RADIUS) {
                    val virtualIndex = nearestVirtual + offset
                    val itemIdx = positiveMod(virtualIndex, WHEEL_ITEMS.size)
                    val item = WHEEL_ITEMS[itemIdx]
                    val dist = virtualIndex - scrollPos
                    val absDist = abs(dist)
                    val isFocused = absDist < 0.42f && focusGain > 0.35f

                    WheelClayItem(
                        item = item,
                        isFocused = isFocused,
                        accent = accent,
                        isLiquidGlass = isLiquidGlass,
                        backdrop = if (useWheelBackdrop) wheelBackdrop else null,
                        modifier = Modifier
                            .zIndex(100f - absDist * 10f)
                            .graphicsLayer {
                                val d = virtualIndex - scrollPos
                                val ad = abs(d)
                                // Place every card strictly on the centerline of the frosted half-circle rail
                                val angleStepRad = (itemSpacingPx / sharedArcRadiusPx).coerceIn(0.18f, 0.42f)
                                val theta = (d * angleStepRad).coerceIn(-1.46f, 1.46f)
                                val y = sharedArcRadiusPx * sin(theta)
                                val x = sharedArcRadiusPx * (1f - cos(theta))

                                val baseScale = (1f - ad * 0.095f).coerceAtLeast(0.72f)
                                val centerBell = exp(-ad * ad * 5.2f)
                                val zoomBoost =
                                    focusGain.coerceAtLeast(0f) * (WheelPhysics.FOCUS_SCALE - 1f) * centerBell
                                val scale = baseScale + zoomBoost

                                val edgeFade = (1f - ((ad - 2.1f) / 0.85f).coerceIn(0f, 1f))
                                val baseAlpha = (1f - ad * 0.24f).coerceAtLeast(0.14f) * edgeFade
                                val finalAlpha =
                                    (baseAlpha + centerBell * focusGain.coerceAtLeast(0f) * 0.12f)
                                        .coerceIn(0f, 1f)

                                translationX = x
                                translationY = y
                                scaleX = scale
                                scaleY = scale
                                alpha = finalAlpha
                            }
                    )
                }
            }
        }

        // Bottom subtle gesture hint
        val hintAlpha by animateFloatAsState(
            targetValue = if (hasInteracted) 0.35f else 0.72f,
            animationSpec = tween(400),
            label = "wheelHintAlpha"
        )
        Text(
            text = "Drag wheel · Tap active slot to open",
            color = Color(0xFF7E7B8E).copy(alpha = (hintAlpha + 0.25f).coerceAtMost(1f)),
            fontSize = 11.5.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 24.dp, bottom = 22.dp)
        )
    }
}
