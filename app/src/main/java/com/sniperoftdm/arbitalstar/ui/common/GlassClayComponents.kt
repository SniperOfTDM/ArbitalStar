package com.sniperoftdm.arbitalstar.ui.common

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.sniperoftdm.arbitalstar.app.ArtworkLoader
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Full-bleed blurred gradient background layer with drifting ambient orbs.
 * Applies Modifier.blur only on API 31+ (RenderEffect); uses darker translucent fallback below.
 */
@Composable
fun AmbientGradientBackground(
    modifier: Modifier = Modifier,
    palette: TrackArtworkPalette = LocalArtworkPalette.current,
    accentGlow: Boolean = true
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(IosGlassTokens.Bg)
        )
        return
    }
    val infinite = rememberInfiniteTransition(label = "ambientOrbs")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 20_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbPhase"
    )

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(54.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GlassClayTokens.BgDeep)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier)
        ) {
            val w = size.width
            val h = size.height
            val dx1 = sin(phase) * w * 0.08f
            val dy1 = sin(phase * 0.8f + 1f) * h * 0.06f
            val dx2 = sin(phase * 0.9f + 2.4f) * w * 0.09f
            val dy2 = sin(phase * 0.7f + 0.5f) * h * 0.05f
            val dx3 = sin(phase * 0.6f + 4.1f) * w * 0.07f
            val dy3 = sin(phase * 1.1f + 3.2f) * h * 0.07f

            val orbAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.72f else 0.42f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb1.copy(alpha = orbAlpha), Color.Transparent),
                    center = Offset(w * 0.12f + dx1, h * 0.14f + dy1),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.12f + dx1, h * 0.14f + dy1)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb2.copy(alpha = orbAlpha * 0.9f), Color.Transparent),
                    center = Offset(w * 0.88f + dx2, h * 0.78f + dy2),
                    radius = w * 0.64f
                ),
                radius = w * 0.64f,
                center = Offset(w * 0.88f + dx2, h * 0.78f + dy2)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.orb3.copy(alpha = orbAlpha * 0.85f), Color.Transparent),
                    center = Offset(w * 0.48f + dx3, h * 0.46f + dy3),
                    radius = w * 0.56f
                ),
                radius = w * 0.56f,
                center = Offset(w * 0.48f + dx3, h * 0.46f + dy3)
            )

            if (accentGlow) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accent.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.42f),
                        radius = w * 0.50f
                    ),
                    radius = w * 0.50f,
                    center = Offset(w * 0.78f, h * 0.42f)
                )
            }
        }

        // Dark frosted glass legibility vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x66060910),
                            0.38f to Color(0x38060910),
                            0.76f to Color(0x9E060910),
                            1.0f to Color(0xDB05080E)
                        )
                    )
                )
        )
    }
}

/**
 * Reusable frosted glass container with 1dp light border and top specular sheen.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlassClayTokens.RadiusLg,
    backgroundColor: Color = GlassClayTokens.GlassBg,
    borderColor: Color = GlassClayTokens.GlassBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        val iosRadius = if (cornerRadius >= 20.dp) IosGlassTokens.CardRadius else cornerRadius
        val iosShape = RoundedCornerShape(iosRadius)
        val iosBg = if (backgroundColor == GlassClayTokens.GlassBg || backgroundColor == GlassClayTokens.GlassBgSubtle) {
            IosGlassTokens.Card
        } else {
            IosGlassTokens.Card
        }
        val iosBorder = if (borderColor == GlassClayTokens.GlassBorder) {
            IosGlassTokens.Separator.copy(alpha = 0.55f)
        } else {
            borderColor.copy(alpha = 0.72f)
        }
        Box(
            modifier = modifier
                .clip(iosShape)
                .background(iosBg)
                .border(width = 0.75.dp, color = iosBorder, shape = iosShape)
                .padding(contentPadding),
            content = content
        )
        return
    }
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .drawBehind {
                val r = cornerRadius.toPx()
                // Soft ambient drop shadow
                drawRoundRect(
                    color = Color(0x47000000),
                    topLeft = Offset(0f, 6.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(r, r)
                )
            }
            .clip(shape)
            .background(backgroundColor)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0x18FFFFFF),
                        Color.Transparent,
                        Color(0x14000000)
                    )
                )
            )
            .border(width = 1.dp, color = borderColor, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Reusable inflated claymorphic button with layered drop shadow, inner specular highlight,
 * and spring press feedback.
 */
@Composable
fun ClayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isAccent: Boolean = false,
    isHighlighted: Boolean = false,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        val iosScale by animateFloatAsState(
            targetValue = if (pressed && enabled) 1.04f else 1f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
            label = "iosBtnScale"
        )
        val iosShape = RoundedCornerShape(cornerRadius)
        val iosBg = when {
            isAccent -> accent
            isHighlighted -> IosGlassTokens.Selected
            pressed -> IosGlassTokens.Selected
            else -> IosGlassTokens.Raised
        }
        Row(
            modifier = modifier
                .graphicsLayer {
                    scaleX = iosScale
                    scaleY = iosScale
                    alpha = if (enabled) 1f else 0.45f
                }
                .clip(iosShape)
                .background(iosBg)
                .border(
                    width = 0.75.dp,
                    color = if (isAccent) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                    shape = iosShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
        return
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.65f),
        label = "clayBtnScale"
    )
    val shape = RoundedCornerShape(cornerRadius)

    val fillBrush = when {
        isAccent -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFB8FCFF),
                accent,
                accent.copy(alpha = 0.78f)
            )
        )
        pressed -> Brush.linearGradient(
            colors = listOf(GlassClayTokens.ClayPressedTop, GlassClayTokens.ClayPressedBottom)
        )
        isHighlighted -> Brush.linearGradient(
            colors = listOf(GlassClayTokens.ClayFocusedTop, GlassClayTokens.ClayFocusedBottom)
        )
        else -> Brush.linearGradient(
            colors = listOf(GlassClayTokens.ClayTop, GlassClayTokens.ClayBottom)
        )
    }

    val borderColor = when {
        isAccent -> Color(0x99FFFFFF)
        isHighlighted -> accent.copy(alpha = 0.48f)
        else -> GlassClayTokens.GlassBorder
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .drawBehind {
                val r = cornerRadius.toPx()
                val shadowOffsetY = if (pressed) 2.dp.toPx() else 7.dp.toPx()
                drawRoundRect(
                    color = Color(0x75000000),
                    topLeft = Offset(0f, shadowOffsetY),
                    size = size,
                    cornerRadius = CornerRadius(r, r)
                )
                if (isAccent || isHighlighted) {
                    drawRoundRect(
                        color = accent.copy(alpha = if (isAccent) 0.28f else 0.16f),
                        topLeft = Offset(-2.dp.toPx(), 2.dp.toPx()),
                        size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()),
                        cornerRadius = CornerRadius(r + 2.dp.toPx(), r + 2.dp.toPx())
                    )
                }
            }
            .clip(shape)
            .background(fillBrush)
            .drawBehind {
                // Inner clay top specular highlight & bottom shade
                val r = cornerRadius.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(if (isAccent) 0x80FFFFFF else 0x33FFFFFF),
                            0.28f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to Color(0x66000000)
                        )
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
            }
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Circular claymorphic icon button (used for transport controls, back button, etc.).
 */
@Composable
fun ClayCircleButton(
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    isAccent: Boolean = false,
    isActive: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidGlassCircleButton(
            onClick = onClick,
            size = size,
            backdrop = LocalScreenBackdrop.current,
            modifier = modifier,
            isAccent = isAccent,
            isActive = isActive,
            enabled = enabled,
            contentDescription = contentDescription,
            content = content
        )
        return
    }
    val accent = LocalArtworkPalette.current.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.6f),
        label = "clayCircleScale"
    )

    val bgBrush = when {
        isAccent -> Brush.linearGradient(
            colors = listOf(Color(0xF0DCFDFF), accent, accent.copy(alpha = 0.72f))
        )
        pressed -> Brush.linearGradient(
            colors = listOf(Color(0x18FFFFFF), Color(0x0AFFFFFF))
        )
        else -> Brush.linearGradient(
            colors = listOf(GlassClayTokens.ClayLightTop, GlassClayTokens.ClayLightBottom)
        )
    }

    val borderColor = when {
        isAccent -> Color(0x73FFFFFF)
        isActive -> accent.copy(alpha = 0.45f)
        else -> GlassClayTokens.GlassBorder
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .drawBehind {
                val radius = this.size.minDimension / 2f
                val shadowDy = if (pressed) 2.dp.toPx() else 8.dp.toPx()
                drawCircle(
                    color = Color(0x78000000),
                    radius = radius,
                    center = Offset(center.x, center.y + shadowDy)
                )
                if (isAccent || isActive) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (isAccent) 0.48f else 0.24f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius * 1.45f
                        ),
                        radius = radius * 1.45f,
                        center = center
                    )
                }
            }
            .clip(CircleShape)
            .background(Color(0x99161D30))
            .background(bgBrush)
            .drawBehind {
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(if (isAccent) 0x8CFFFFFF else 0x40FFFFFF),
                            0.32f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1.0f to Color(0x66000000)
                        )
                    )
                )
            }
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
        if (isActive && !isAccent) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

/**
 * Glass groove + inflated clay knob toggle switch (matches equalizer.html & spatial.html).
 */
@Composable
fun ClayToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            contentDescription = contentDescription
        )
        return
    }
    val accent = LocalArtworkPalette.current.accent
    val haptic = LocalHapticFeedback.current
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 28.dp else 3.dp,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.65f),
        label = "switchKnobOffset"
    )
    val trackShape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .size(width = 60.dp, height = 34.dp)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .drawBehind {
                if (checked) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.24f),
                        topLeft = Offset(-2.dp.toPx(), -2.dp.toPx()),
                        size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()),
                        cornerRadius = CornerRadius(size.height, size.height)
                    )
                }
            }
            .clip(trackShape)
            .background(
                if (checked) accent.copy(alpha = 0.22f) else Color(0x99080E1C)
            )
            .border(
                1.dp,
                if (checked) accent.copy(alpha = 0.52f) else GlassClayTokens.GlassBorder,
                trackShape
            )
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    translationX = knobOffset.toPx()
                }
                .size(26.dp)
                .drawBehind {
                    if (checked) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = 0.55f), Color.Transparent),
                                radius = size.width * 0.9f
                            ),
                            radius = size.width * 0.9f
                        )
                    }
                    drawCircle(
                        color = Color(0x70000000),
                        radius = size.width / 2f,
                        center = Offset(center.x, center.y + 2.dp.toPx())
                    )
                }
                .clip(CircleShape)
                .background(
                    if (checked) {
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFF2FFFF), Color(0xFF8FF8FF), accent),
                            center = Offset(8f, 8f)
                        )
                    } else {
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFFFFFFF), GlassClayTokens.ClayThumbMid, GlassClayTokens.ClayThumbBottom),
                            center = Offset(8f, 8f)
                        )
                    }
                )
        )
    }
}

/**
 * Horizontal glass-groove slider with glowing neon fill and inflated clay thumb.
 */
@Composable
fun ClaySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    trackHeight: Dp = 8.dp,
    thumbSize: Dp = 24.dp,
    accentColor: Color = LocalArtworkPalette.current.accent,
    snapZeroThreshold: Float = 0f
) {
    if (LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS) {
        LiquidCapsuleSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            valueRange = valueRange,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            accentColor = accentColor,
            snapZeroThreshold = snapZeroThreshold
        )
        return
    }
    val haptic = LocalHapticFeedback.current
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestRange by rememberUpdatedState(valueRange)
    val latestValue by rememberUpdatedState(value)

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = spring(stiffness = 400f, dampingRatio = 0.7f),
        label = "sliderThumbScale"
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    down.consume()
                    isDragging = true
                    var lastVal = latestValue

                    fun emitForX(xPx: Float) {
                        val thumbRadius = thumbSize.toPx() / 2f
                        val usable = (trackWidthPx - thumbRadius * 2f).coerceAtLeast(1f)
                        val pct = ((xPx - thumbRadius) / usable).coerceIn(0f, 1f)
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
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
        ) {
            val thumbR = (thumbSize.toPx() / 2f)
            val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
            val railH = trackHeight.toPx()
            val railY = (size.height - railH) / 2f
            val corner = CornerRadius(railH / 2f, railH / 2f)

            // Recessed glass groove
            drawRoundRect(
                color = GlassClayTokens.GrooveBg,
                topLeft = Offset(thumbR, railY),
                size = Size(usableW, railH),
                cornerRadius = corner
            )
            drawRoundRect(
                color = GlassClayTokens.GlassBorder,
                topLeft = Offset(thumbR, railY),
                size = Size(usableW, railH),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx())
            )

            // Neon fill
            val fillW = usableW * fraction
            if (fillW > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.55f), accentColor),
                        startX = thumbR,
                        endX = thumbR + fillW
                    ),
                    topLeft = Offset(thumbR, railY),
                    size = Size(fillW, railH),
                    cornerRadius = corner
                )
            }

            // Clay thumb
            val knobCx = thumbR + usableW * fraction
            val knobCy = size.height / 2f
            val scaledR = thumbR * thumbScale

            // Outer glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = if (isDragging) 0.55f else 0.35f), Color.Transparent),
                    center = Offset(knobCx, knobCy),
                    radius = scaledR * 1.9f
                ),
                radius = scaledR * 1.9f,
                center = Offset(knobCx, knobCy)
            )
            // Drop shadow
            drawCircle(
                color = Color(0x7A000000),
                radius = scaledR,
                center = Offset(knobCx, knobCy + 3.dp.toPx())
            )
            // Clay body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFC8FBFF), accentColor),
                    center = Offset(knobCx - scaledR * 0.32f, knobCy - scaledR * 0.32f),
                    radius = scaledR * 1.6f
                ),
                radius = scaledR,
                center = Offset(knobCx, knobCy)
            )
            // Subtle white rim
            drawCircle(
                color = Color(0xB3FFFFFF),
                radius = scaledR - 0.5.dp.toPx(),
                center = Offset(knobCx, knobCy),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

/**
 * Floating glass pill toast banner used for non-intrusive feedback (e.g. Library actions).
 */
@Composable
fun GlassToastPill(
    message: String,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(Color(0xCC0E1420))
            .border(1.dp, accent.copy(alpha = 0.42f), shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = message,
            color = GlassClayTokens.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Animated 3-bar equalizer indicator shown on the currently playing song row and wheel mini-bar.
 */
@Composable
fun PlayingBarsIndicator(
    isPlaying: Boolean,
    color: Color = LocalArtworkPalette.current.accent,
    modifier: Modifier = Modifier.size(width = 16.dp, height = 14.dp)
) {
    val infinite = rememberInfiniteTransition(label = "eqBars")
    val b1 by infinite.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "bar1"
    )
    val b2 by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
        label = "bar2"
    )
    val b3 by infinite.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(470), RepeatMode.Reverse),
        label = "bar3"
    )

    Canvas(modifier = modifier) {
        val barW = size.width / 5f
        val gap = barW
        val levels = if (isPlaying) floatArrayOf(b1, b2, b3) else floatArrayOf(0.35f, 0.45f, 0.30f)
        levels.forEachIndexed { idx, frac ->
            val h = size.height * frac
            val x = idx * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Compact persistent frosted-glass transport strip shown on Spatial, Equalizer, and Library
 * so playback can be controlled continuously while adjusting DSP or browsing.
 */
@Composable
fun MiniPlayerBar(
    track: Track?,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPlayDemo: () -> Unit,
    showDemoPrompt: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accent = LocalArtworkPalette.current.accent
    val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquid && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val screenBackdrop = LocalScreenBackdrop.current
    val morphProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(180),
        label = "miniPlayMorph"
    )

    // Soft fade so scrolled content dissolves before reaching the dock
    val dockScrim = Modifier.drawBehind {
        val scrimHeight = 96.dp.toPx()
        val top = size.height - scrimHeight + 44.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color(0xEB090A0F)),
                startY = top,
                endY = size.height + 44.dp.toPx()
            ),
            topLeft = Offset(-64.dp.toPx(), top),
            size = androidx.compose.ui.geometry.Size(size.width + 128.dp.toPx(), scrimHeight)
        )
    }
    val containerModifier = if (hasBottomPillBar) {
        modifier.padding(bottom = 72.dp).fillMaxWidth().then(dockScrim)
    } else {
        modifier.fillMaxWidth().then(dockScrim)
    }

    val miniContent: @Composable BoxScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (!hasBottomPillBar) {
                ClayCircleButton(
                    onClick = onBack,
                    size = 34.dp,
                    contentDescription = "Back"
                ) {
                    AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 16.dp)
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = if (track != null || !showDemoPrompt) onOpenPlayer else onPlayDemo
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackArtworkBox(
                    track = track,
                    artworkLoader = artworkLoader,
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp)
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
                                color = accent,
                                modifier = Modifier.size(width = 14.dp, height = 12.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: if (showDemoPrompt) "Tap for 8D Demo Track" else "Nothing Playing",
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track?.artistName ?: if (showDemoPrompt) {
                            "No track loaded · 1-tap showcase"
                        } else {
                            "Pick a track from your library"
                        },
                        color = if (track != null || !showDemoPrompt) GlassClayTokens.TextSecondary else accent,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (track != null) {
                ClayCircleButton(
                    onClick = onTogglePlay,
                    size = 38.dp,
                    isAccent = true,
                    contentDescription = if (isPlaying) "Pause" else "Play"
                ) {
                    AppIcons.PlayPauseMorph(
                        progress = morphProgress,
                        color = if (isLiquid) Color.White else GlassClayTokens.TextOnAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                ClayCircleButton(
                    onClick = onNext,
                    size = 34.dp,
                    contentDescription = "Next track"
                ) {
                    AppIcons.Next(color = GlassClayTokens.TextPrimary, size = 16.dp)
                }
            } else if (showDemoPrompt) {
                ClayButton(
                    onClick = onPlayDemo,
                    isAccent = true,
                    cornerRadius = 999.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Demo",
                        color = if (isLiquid) Color.White else GlassClayTokens.TextOnAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (isLiquid && screenBackdrop != null) {
        val pillShape = RoundedCornerShape(999.dp)
        Box(
            modifier = containerModifier
                .drawBackdrop(
                    backdrop = screenBackdrop,
                    shape = { pillShape },
                    effects = {
                        vibrancy()
                        blur(12.dp.toPx())
                        lens(14.dp.toPx(), 28.dp.toPx())
                    },
                    highlight = { Highlight.Default },
                    onDrawSurface = { drawRect(IosGlassTokens.Card.copy(alpha = 0.64f)) }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            content = miniContent
        )
    } else {
        GlassCard(
            modifier = containerModifier,
            cornerRadius = if (isLiquid) 999.dp else 22.dp,
            backgroundColor = if (isLiquid) IosGlassTokens.Card.copy(alpha = 0.95f) else Color(0xF2101118),
            borderColor = if (isLiquid) Color(0x1CFFFFFF) else accent.copy(alpha = if (isPlaying) 0.36f else 0.20f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            content = miniContent
        )
    }
}

/**
 * Formats milliseconds into m:ss or h:mm:ss.
 */
fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}
