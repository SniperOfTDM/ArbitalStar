// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects
import kotlin.math.abs

/**
 * iOS 26 Liquid Glass Switch:
 * White capsule pill at rest on #65C466 green / #59595E grey track; stretches 1.4x into a clear
 * refracting lens with chromatic aberration while pressed (samples only its sibling track backdrop).
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val accent = LocalArtworkPalette.current.accent
    val haptic = LocalHapticFeedback.current
    val trackBackdrop = rememberLayerBackdrop()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    val offset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 400f),
        label = "liquidSwitchX"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) accent else IosGlassTokens.TrackOff,
        label = "liquidSwitchTrack"
    )
    val glass by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "liquidSwitchGlass"
    )

    Box(
        modifier = modifier
            .size(64.dp, 30.dp)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = source,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        val reducedEffects = LocalReducedGlassEffects.current
        val useLens = !reducedEffects && glass > 0.01f
        // Only record track into offscreen backdrop layer while the thumb lens is actively morphing.
        Box(
            Modifier
                .matchParentSize()
                .then(if (useLens) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .clip(CircleShape)
                .background(trackColor)
        )
        Box(
            Modifier
                .offset(x = offset)
                .then(
                    if (useLens) {
                        Modifier.drawBackdrop(
                            backdrop = trackBackdrop,
                            shape = { CircleShape },
                            effects = {
                                lens(6.dp.toPx() * glass, 12.dp.toPx() * glass, chromaticAberration = true)
                            },
                            highlight = { Highlight.Ambient.copy(alpha = glass) },
                            layerBlock = {
                                scaleX = 1f + 0.36f * glass
                                scaleY = 1f + 0.36f * glass
                            },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = 1f - glass * 0.88f)) }
                        )
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(1.dp, Color(0x52000000), CircleShape)
                    }
                )
                .size(40.dp, 26.dp)
        )
    }
}

/**
 * iOS 26 Capsule Slider:
 * 6dp track (#3D3C41) with iOS Blue / album fill and a 44x26dp white capsule thumb that
 * morphs into a refracting liquid glass lens while dragging.
 */
@Composable
fun LiquidCapsuleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    accentColor: Color = LocalArtworkPalette.current.accent,
    snapZeroThreshold: Float = 0f
) {
    val haptic = LocalHapticFeedback.current
    val trackBackdrop = rememberLayerBackdrop()
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestRange by rememberUpdatedState(valueRange)
    val latestValue by rememberUpdatedState(value)

    val glass by animateFloatAsState(
        targetValue = if (isDragging && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "liquidSliderGlass"
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    down.consume()
                    isDragging = true
                    var lastVal = latestValue

                    fun emitForX(xPx: Float) {
                        val thumbHalf = 22.dp.toPx()
                        val usable = (trackWidthPx - thumbHalf * 2f).coerceAtLeast(1f)
                        val pct = ((xPx - thumbHalf) / usable).coerceIn(0f, 1f)
                        val r = latestRange
                        var nextVal = r.start + pct * (r.endInclusive - r.start)
                        if (snapZeroThreshold > 0f && abs(nextVal) < snapZeroThreshold) {
                            nextVal = 0f
                        }
                        if (snapZeroThreshold > 0f && ((lastVal < 0f && nextVal >= 0f) || (lastVal > 0f && nextVal <= 0f))) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastVal = nextVal
                        latestOnChange(nextVal)
                    }

                    emitForX(down.position.x)
                    drag(down.id) { change ->
                        change.consume()
                        emitForX(change.position.x)
                    }
                    isDragging = false
                    latestOnFinished?.invoke()
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val thumbW = 44.dp
        val travelW = (maxWidth - thumbW).coerceAtLeast(0.dp)

        val reducedEffects = LocalReducedGlassEffects.current
        val useLens = !reducedEffects && glass > 0.01f
        // Only record slider track into an offscreen backdrop layer while the user is dragging.
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .then(if (useLens) Modifier.layerBackdrop(trackBackdrop) else Modifier),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(IosGlassTokens.SliderTrack)
            )
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.001f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }

        Box(
            Modifier
                .offset(x = travelW * fraction)
                .then(
                    if (useLens) {
                        Modifier.drawBackdrop(
                            backdrop = trackBackdrop,
                            shape = { CircleShape },
                            effects = {
                                lens(6.dp.toPx() * glass, 14.dp.toPx() * glass, chromaticAberration = true)
                            },
                            highlight = { Highlight.Ambient.copy(alpha = glass) },
                            layerBlock = {
                                scaleX = 1f + 0.16f * glass
                                scaleY = 1f + 0.18f * glass
                            },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = 1f - glass * 0.86f)) }
                        )
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(1.dp, Color(0x52000000), CircleShape)
                    }
                )
                .size(thumbW, 26.dp)
        )
    }
}

/**
 * iOS 26 Circular Liquid Glass Button (vibrancy -> blur(2dp) -> lens(12, 24dp) + 1.12x spring press).
 * Uses real backdrop refraction when a sibling [backdrop] is provided, with a clean iOS tint fallback.
 */
@Composable
fun LiquidGlassCircleButton(
    onClick: () -> Unit,
    size: Dp = 52.dp,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
    isAccent: Boolean = false,
    isActive: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "lgCircleScale"
    )

    val reducedEffects = LocalReducedGlassEffects.current
    val activeBackdrop = if (!reducedEffects) backdrop else null
    val useLiveRefraction = activeBackdrop != null && !isAccent && (pressed || scale > 1.01f)
    val surfaceModifier = if (useLiveRefraction && activeBackdrop != null) {
        Modifier.drawBackdrop(
            backdrop = activeBackdrop,
            shape = { CircleShape },
            effects = {
                blur(3.dp.toPx())
                lens(10.dp.toPx(), 20.dp.toPx())
            },
            highlight = { Highlight.Default },
            layerBlock = {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            },
            onDrawSurface = {
                drawRect(
                    if (isActive) accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.13f)
                )
            }
        )
    } else {
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(CircleShape)
            .background(
                when {
                    isAccent -> accent
                    isActive -> accent.copy(alpha = 0.24f)
                    else -> Color.White.copy(alpha = 0.13f)
                }
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = if (isAccent) {
                        listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.10f))
                    } else {
                        listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.07f))
                    }
                ),
                shape = CircleShape
            )
    }

    Box(
        modifier = modifier
            .then(surfaceModifier)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .size(size),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * iOS 26 Segmented Control: #1C1C1E capsule track with a spring-sliding #4A474E selected pill.
 */
@Composable
fun IosSegmentedPill(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp
) {
    if (labels.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val safeIdx = selectedIndex.coerceIn(0, labels.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(IosGlassTokens.Raised)
            .padding(3.dp)
    ) {
        val segW = maxWidth / labels.size
        val pillX by animateDpAsState(
            targetValue = segW * safeIdx,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = 350f),
            label = "iosSegPillX"
        )
        Box(
            Modifier
                .offset(x = pillX)
                .width(segW)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(IosGlassTokens.Selected)
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { idx, label ->
                val selected = idx == safeIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) IosGlassTokens.TextPrimary else IosGlassTokens.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * iOS 26 Floating Glass Sheet (36dp radius, vibrancy + blur(16dp) + lens(24, 48dp)).
 */
@Composable
fun LiquidGlassSheet(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val reducedEffects = LocalReducedGlassEffects.current
    val shape = RoundedCornerShape(IosGlassTokens.SheetRadius)
    val glassMod = if (!reducedEffects && backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(16.dp.toPx())
                lens(24.dp.toPx(), 48.dp.toPx())
            },
            highlight = { Highlight.Default },
            onDrawSurface = { drawRect(IosGlassTokens.Card.copy(alpha = 0.72f)) }
        )
    } else {
        Modifier
            .clip(shape)
            .background(IosGlassTokens.Card.copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
    }

    Column(
        modifier = modifier
            .padding(10.dp)
            .fillMaxWidth()
            .then(glassMod)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

/**
 * In-app spring-animated Dynamic Island status pill for Liquid Glass mode.
 */
@Composable
fun DynamicIslandPill(
    visible: Boolean,
    text: String,
    accentColor: Color = IosGlassTokens.Green,
    modifier: Modifier = Modifier
) {
    val width by animateDpAsState(
        targetValue = if (visible) 292.dp else 112.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f),
        label = "islandWidth"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
        label = "islandAlpha"
    )

    if (!visible && contentAlpha < 0.02f) return

    Row(
        modifier = modifier
            .width(width)
            .height(38.dp)
            .clip(CircleShape)
            .background(Color.Black)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))
                ),
                shape = CircleShape
            )
            .padding(horizontal = 14.dp)
            .graphicsLayer { alpha = contentAlpha },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = text,
            color = IosGlassTokens.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
