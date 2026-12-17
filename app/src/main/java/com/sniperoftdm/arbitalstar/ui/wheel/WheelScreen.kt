package com.sniperoftdm.arbitalstar.ui.wheel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.LiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.PlayingBarsIndicator
import com.sniperoftdm.arbitalstar.ui.common.TrackArtworkBox
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlin.random.Random
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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
private data class WheelMenuItem(
    val route: String,
    val name: String,
    val description: String
)

private val WHEEL_ITEMS = listOf(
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

private enum class WheelMotionMode { IDLE, DRAGGING, COASTING, SNAPPING }

private fun positiveMod(n: Int, m: Int): Int = ((n % m) + m) % m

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

    val itemSpacingPx = with(density) { WheelPhysics.ITEM_SPACING_DP.toPx() }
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

    // Mutable physics controller kept off composition state
    val physics = remember {
        object {
            var mode = WheelMotionMode.IDLE
            var velocityItemsPerSec = 0f
            var targetIndex = savedSlotIndex
            var focusGainVel = 0f
            var lastSampleTimeNs = 0L
        }
    }

    // Slot docking pulse Animatable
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

                when (physics.mode) {
                    WheelMotionMode.COASTING -> {
                        scrollPos += physics.velocityItemsPerSec * dt
                        physics.velocityItemsPerSec *= WheelPhysics.COAST_FRICTION.pow(dt * 60f)
                        val speedPx = abs(physics.velocityItemsPerSec) * itemSpacingPx
                        if (speedPx < snapEngagePx) {
                            physics.targetIndex = (scrollPos + physics.velocityItemsPerSec * 0.11f).roundToInt()
                            physics.mode = WheelMotionMode.SNAPPING
                        }
                    }

                    WheelMotionMode.SNAPPING -> {
                        val disp = physics.targetIndex - scrollPos
                        val accel = disp * WheelPhysics.SPRING_STIFFNESS
                        physics.velocityItemsPerSec =
                            (physics.velocityItemsPerSec + accel * dt) * exp(-WheelPhysics.SPRING_DAMPING * dt)
                        scrollPos += physics.velocityItemsPerSec * dt
                        if (abs(disp) < 0.0025f && abs(physics.velocityItemsPerSec) < 0.015f) {
                            scrollPos = physics.targetIndex.toFloat()
                            physics.velocityItemsPerSec = 0f
                            physics.mode = WheelMotionMode.IDLE
                            triggerDockPulse()
                        }
                    }

                    WheelMotionMode.DRAGGING -> {
                        if (nowNs - physics.lastSampleTimeNs > 45_000_000L) {
                            physics.velocityItemsPerSec *= 0.7f.pow(dt * 60f)
                        }
                    }

                    WheelMotionMode.IDLE -> Unit
                }

                // Velocity rule: zoom ONLY when slow
                val currentSpeedPx = abs(physics.velocityItemsPerSec) * itemSpacingPx
                val fastNow = currentSpeedPx > velocityThresholdPx
                if (fastNow != isFastScrolling) {
                    isFastScrolling = fastNow
                }

                // Spring-eased focusGain (0 when fast, 1 when slow/settled)
                val targetGain = if (fastNow) 0f else 1f
                val gainAccel = (targetGain - focusGain) * WheelPhysics.FOCUS_GAIN_STIFFNESS
                physics.focusGainVel =
                    (physics.focusGainVel + gainAccel * dt) * exp(-WheelPhysics.FOCUS_GAIN_DAMPING * dt)
                focusGain = (focusGain + physics.focusGainVel * dt).coerceIn(0f, 1.12f)

                // Slot entry detection -> haptic tick + left panel crossfade
                val newNearest = scrollPos.roundToInt()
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
            randomAccentColor = candidates.random(Random.Default)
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

        val useWheelBackdrop = isLiquidGlass && !com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects.current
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
            // Left Info Panel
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
                                    physics.velocityItemsPerSec = (-dyTotal / itemSpacingPx) / dtSec
                                }
                            }

                            val elapsedMs = android.os.SystemClock.uptimeMillis() - startTimeMs
                            val isTap = maxMove < tapMaxMovePx && elapsedMs < WheelPhysics.TAP_MAX_DURATION_MS

                            if (isTap) {
                                // Determine which virtual slot was tapped relative to center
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
                // Fixed center Focus Slot ("parking space")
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

@Composable
private fun WheelNowPlayingBar(
    trackTitle: String,
    artistName: String?,
    track: com.sniperoftdm.arbitalstar.library.model.Track?,
    isPlaying: Boolean,
    artworkLoader: com.sniperoftdm.arbitalstar.app.ArtworkLoader,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barContent: @Composable BoxScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrackArtworkBox(
                track = track,
                artworkLoader = artworkLoader,
                modifier = Modifier.size(36.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (track != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x66050A16)),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayingBarsIndicator(
                            isPlaying = isPlaying,
                            color = Color.White,
                            modifier = Modifier.size(width = 14.dp, height = 12.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NOW PLAYING",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = GlassClayTokens.TextPrimary)) {
                            append(trackTitle)
                        }
                        if (!artistName.isNullOrBlank()) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = GlassClayTokens.TextSecondary)) {
                                append(" · $artistName")
                            }
                        }
                    },
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // "Menu" pill
            val pillShape = RoundedCornerShape(999.dp)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x1FFFFFFF), pillShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = "Menu",
                    color = GlassClayTokens.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (isLiquidGlass && backdrop != null) {
        val barShape = RoundedCornerShape(999.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { barShape },
                    effects = {
                        vibrancy()
                        blur(12.dp.toPx())
                        lens(12.dp.toPx(), 24.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = { drawRect(Color(0xB814161F)) }
                )
                .border(
                    width = 1.dp,
                    brush = com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim(
                        topLeft = Color(0x42FFFFFF),
                        mid = Color(0x10FFFFFF),
                        bottomRight = Color(0x24FFFFFF)
                    ),
                    shape = barShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            content = barContent
        )
    } else {
        GlassCard(
            modifier = modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            cornerRadius = if (isLiquidGlass) 999.dp else 22.dp,
            backgroundColor = if (isLiquidGlass) Color(0xD814161F) else Color(0xE01A1C28),
            borderColor = GlassClayTokens.GlassBorder,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
            content = barContent
        )
    }
}

@Composable
private fun WheelInfoPanel(
    item: WheelMenuItem,
    isFastScrolling: Boolean,
    slideDirection: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val fastAlpha by animateFloatAsState(
        targetValue = if (isFastScrolling) 0f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "infoFastAlpha"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (isFastScrolling) 0.34f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "infoTitleAlpha"
    )
    val accentLineScale by animateFloatAsState(
        targetValue = if (isFastScrolling) 0.55f else 1f,
        animationSpec = tween(WheelPhysics.TEXT_TRANSITION_MS),
        label = "accentLineScale"
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center
    ) {
        // Accent pill bar
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(3.dp)
                .graphicsLayer {
                    scaleX = accentLineScale
                    alpha = 0.2f + 0.8f * fastAlpha
                }
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
        )

        Spacer(Modifier.height(14.dp))

        // Fixed-height stack for smooth ~150ms crossfade + slide
        Box(modifier = Modifier.height(124.dp)) {
            AnimatedContent(
                targetState = item,
                transitionSpec = {
                    val enterY = if (slideDirection >= 0) 24 else -24
                    (fadeIn(tween(WheelPhysics.TEXT_TRANSITION_MS)) +
                        slideInVertically(tween(WheelPhysics.TEXT_TRANSITION_MS)) { enterY }) togetherWith
                        (fadeOut(tween(WheelPhysics.TEXT_TRANSITION_MS)) +
                            slideOutVertically(tween(WheelPhysics.TEXT_TRANSITION_MS)) { -enterY })
                },
                label = "wheelLeftInfo"
            ) { current ->
                Column {
                    Text(
                        text = current.name,
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        lineHeight = 35.sp,
                        modifier = Modifier.graphicsLayer { alpha = titleAlpha }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = current.description,
                        color = Color(0xFFA6A3B4),
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.graphicsLayer {
                            alpha = fastAlpha
                            translationY = (1f - fastAlpha) * 14f
                        }
                    )
                }
            }
        }

    }
}

@Composable
private fun FocusParkingSlot(
    isFastScrolling: Boolean,
    dockPulse: Float,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null
) {
    val slotShape = RoundedCornerShape(if (isLiquidGlass) 36.dp else 34.dp)
    val slotScale = 1f + dockPulse * 0.045f

    if (isLiquidGlass && backdrop != null) {
        Box(
            modifier = Modifier
                .size(WheelPhysics.SLOT_SIZE_DP + 6.dp)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { slotShape },
                    effects = {
                        vibrancy()
                        blur(6.dp.toPx())
                        lens(16.dp.toPx(), 32.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    layerBlock = {
                        scaleX = slotScale
                        scaleY = slotScale
                    },
                    onDrawSurface = {
                        drawRect(
                            if (dockPulse > 0.01f) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f)
                        )
                    }
                )
        )
        return
    }
    val borderAlpha = when {
        dockPulse > 0.01f -> 0.36f + dockPulse * 0.58f
        isFastScrolling -> 0.16f
        else -> 0.38f
    }

    Box(
        modifier = Modifier
            .size(WheelPhysics.SLOT_SIZE_DP + 14.dp)
            .graphicsLayer {
                scaleX = slotScale
                scaleY = slotScale
            }
            .padding(7.dp)
            .clip(slotShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.10f),
                        Color(0xF2262B3E),
                        Color(0xF21E2232)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                color = if (isFastScrolling && dockPulse <= 0.01f) {
                    Color(0x29FFFFFF)
                } else {
                    accent.copy(alpha = borderAlpha)
                },
                shape = slotShape
            )
    )
}

@Composable
private fun WheelClayItem(
    item: WheelMenuItem,
    isFocused: Boolean,
    accent: Color,
    isLiquidGlass: Boolean = false,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (isLiquidGlass) 28.dp else 26.dp)
    val iconColor = if (isFocused) {
        if (isLiquidGlass) Color.White else accent
    } else {
        if (isLiquidGlass) IosGlassTokens.TextSubtitle else Color(0xD6EBF2FF)
    }
    val textColor = if (isFocused) Color.White else if (isLiquidGlass) IosGlassTokens.TextSecondary else Color(0xD9EEF4FF)

    if (isLiquidGlass) {
        val tileRim = if (isFocused) {
            com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim(
                topLeft = accent.copy(alpha = 0.78f),
                mid = Color(0x20FFFFFF),
                bottomRight = accent.copy(alpha = 0.36f)
            )
        } else {
            com.sniperoftdm.arbitalstar.ui.common.directionalGlassRim(
                topLeft = Color(0x38FFFFFF),
                mid = Color(0x0FFFFFFF),
                bottomRight = Color(0x20FFFFFF)
            )
        }
        val boxSurfaceMod = if (backdrop != null) {
            Modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(if (isFocused) 4.dp.toPx() else 8.dp.toPx())
                        lens(
                            if (isFocused) 12.dp.toPx() else 8.dp.toPx(),
                            if (isFocused) 24.dp.toPx() else 16.dp.toPx()
                        )
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = {
                        drawRect(if (isFocused) accent.copy(alpha = 0.24f) else Color(0x9E14161F))
                    }
                )
                .border(width = if (isFocused) 1.25.dp else 1.dp, brush = tileRim, shape = shape)
        } else {
            Modifier
                .clip(shape)
                .background(if (isFocused) IosGlassTokens.Selected else Color(0xCC14161F))
                .border(width = 1.dp, brush = tileRim, shape = shape)
        }
        Box(
            modifier = modifier
                .size(WheelPhysics.ITEM_SIZE_DP)
                .then(boxSurfaceMod),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                when (item.route) {
                    ArbitalRoutes.PLAYER -> AppIcons.PlaySolid(color = iconColor, size = 26.dp)
                    ArbitalRoutes.LIBRARY -> AppIcons.LibraryStacks(color = iconColor, size = 26.dp)
                    ArbitalRoutes.EQUALIZER -> AppIcons.EqualizerSliders(color = iconColor, size = 26.dp)
                    ArbitalRoutes.SPATIAL -> AppIcons.SpatialOrbits(color = iconColor, size = 27.dp)
                    else -> AppIcons.SettingsGear(color = iconColor, size = 25.dp)
                }
                Text(
                    text = item.name,
                    color = textColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        return
    }

    Box(
        modifier = modifier
            .size(WheelPhysics.ITEM_SIZE_DP)
            .clip(shape)
            .background(if (isFocused) Color(0xF2262B3E) else Color(0xE01A1C28))
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                brush = if (isFocused) {
                    Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.7f)))
                } else {
                    // crisp top specular rim fading to a quiet side rim
                    Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
                },
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (item.route) {
                ArbitalRoutes.PLAYER -> AppIcons.PlaySolid(color = iconColor, size = 26.dp)
                ArbitalRoutes.LIBRARY -> AppIcons.LibraryStacks(color = iconColor, size = 26.dp)
                ArbitalRoutes.EQUALIZER -> AppIcons.EqualizerSliders(color = iconColor, size = 26.dp)
                ArbitalRoutes.SPATIAL -> AppIcons.SpatialOrbits(color = iconColor, size = 27.dp)
                else -> AppIcons.SettingsGear(color = iconColor, size = 25.dp)
            }
            Text(
                text = item.name,
                color = textColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Frosted curved half-circle glass rail sweeping along the right side of the Wheel screen
 * (matching Mockup 1's concentric arc track).
 */
@Composable
private fun WheelArcRailCanvas(
    accent: Color,
    arcRadiusPx: Float,
    isLiquidGlass: Boolean = false,
    glowStrength: Float = 0.9f,
    centerYOffsetPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)) {
        val cy = size.height * 0.5f + centerYOffsetPx
        val wheelCenterX = size.width - 98.dp.toPx()
        val arcRadius = arcRadiusPx
        val circleCenterX = wheelCenterX + arcRadius
        val railThickness = 118.dp.toPx()

        if (isLiquidGlass) {
            // Subtle OLED chrome rim + soft glow along the arc for the Liquid Glass lens to refract
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.80f to Color.Transparent,
                        0.90f to accent.copy(alpha = 0.14f),
                        0.95f to Color(0x18FFFFFF),
                        1.0f to Color.Transparent
                    ),
                    center = Offset(circleCenterX, cy),
                    radius = arcRadius + railThickness * 0.52f
                ),
                radius = arcRadius + railThickness * 0.52f,
                center = Offset(circleCenterX, cy)
            )
            drawCircle(
                color = IosGlassTokens.Separator.copy(alpha = 0.72f),
                radius = arcRadius + railThickness * 0.46f,
                center = Offset(circleCenterX, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = IosGlassTokens.Separator.copy(alpha = 0.48f),
                radius = arcRadius - railThickness * 0.46f,
                center = Offset(circleCenterX, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            return@Canvas
        }

        val focalCenter = Offset(wheelCenterX, cy)

        // Soft tinted translucent curved track band framing the half-circle path
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.76f to Color.Transparent,
                    0.86f to accent.copy(alpha = 0.07f),
                    0.93f to Color(0x16FFFFFF),
                    1.0f to Color.Transparent
                ),
                center = Offset(circleCenterX, cy),
                radius = arcRadius + railThickness * 0.52f
            ),
            radius = arcRadius + railThickness * 0.52f,
            center = Offset(circleCenterX, cy)
        )

        // Outer & inner crisp glass track borders keeping every card strictly inside the arc
        drawCircle(
            color = accent.copy(alpha = 0.25f),
            radius = arcRadius + railThickness * 0.46f,
            center = Offset(circleCenterX, cy),
            style = Stroke(width = 1.25.dp.toPx())
        )
        drawCircle(
            color = Color(0x24FFFFFF),
            radius = arcRadius - railThickness * 0.46f,
            center = Offset(circleCenterX, cy),
            style = Stroke(width = 1.15.dp.toPx())
        )

        // Let the orbital guide lines dissolve as they enter the focal slot
        val fadeRadius = 118.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Black,
                    0.55f to Color.Black,
                    1.0f to Color.Transparent
                ),
                center = focalCenter,
                radius = fadeRadius
            ),
            radius = fadeRadius,
            center = focalCenter,
            blendMode = androidx.compose.ui.graphics.BlendMode.DstOut
        )

        // Feathered ambient glow, drawn on the parent layer so nothing can clip it
        val glowRadius = 140.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to accent.copy(alpha = 0.34f * glowStrength),
                    0.45f to accent.copy(alpha = 0.12f * glowStrength),
                    0.72f to Color.Transparent
                ),
                center = focalCenter,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = focalCenter
        )
    }
}
