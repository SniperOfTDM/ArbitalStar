// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.equalizer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalLiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.theme.LocalUiThemeStyle
import com.sniperoftdm.arbitalstar.ui.viewmodel.EqViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

private const val SPECTRUM_BARS = 32
private const val ZERO_SNAP_THRESHOLD_DB = 0.28f
private const val ENGINE_WRITE_INTERVAL_NS = 16_000_000L

@Composable
fun EqualizerScreen(
    eqViewModel: EqViewModel,
    playbackViewModel: PlaybackViewModel,
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val eqEnabled by eqViewModel.eqEnabled.collectAsStateWithLifecycle()
    val engineGains by eqViewModel.bandGainsDb.collectAsStateWithLifecycle()
    val activePresetName by eqViewModel.activePresetName.collectAsStateWithLifecycle()
    val frequenciesHz = eqViewModel.bandFrequenciesHz

    val accent = LocalArtworkPalette.current.accent

    // Log-frequency normalized X positions [0..1] for the 5 bands
    val bandNormX = remember(frequenciesHz) {
        if (frequenciesHz.isEmpty()) return@remember emptyList()
        val minLog = ln(frequenciesHz.first().coerceAtLeast(20f).toDouble())
        val maxLog = ln(frequenciesHz.last().coerceAtLeast(1000f).toDouble())
        val span = (maxLog - minLog).coerceAtLeast(1e-5)
        frequenciesHz.map { f ->
            ((ln(f.coerceAtLeast(20f).toDouble()) - minLog) / span).toFloat().coerceIn(0f, 1f)
        }
    }

    val bandLabels = remember(frequenciesHz) {
        frequenciesHz.map { hz ->
            when {
                hz >= 1000f -> {
                    val k = hz / 1000f
                    if (abs(k - k.toInt()) < 0.05f) "${k.toInt()}k" else "%.1fk".format(k)
                }
                else -> "${hz.toInt()}Hz"
            }
        }
    }

    // Smooth animated display gains so preset switches glide silkily at 60fps
    val displayGains = remember {
        mutableStateListOf<Float>().apply {
            addAll(engineGains.ifEmpty { List(frequenciesHz.size) { 0f } })
        }
    }
    var draggingBandIndex by remember { mutableIntStateOf(-1) }

    val powerMix by animateFloatAsState(
        targetValue = if (eqEnabled) 1f else 0f,
        animationSpec = tween(280),
        label = "eqPowerMix"
    )
    val controlsAlpha by animateFloatAsState(
        targetValue = if (eqEnabled) 1f else 0.42f,
        animationSpec = tween(280),
        label = "eqControlsAlpha"
    )

    // Spectrum bar levels driven by live L/R RMS from SpatialEngine.getVisualizationState()
    val spectrumLevels = remember { FloatArray(SPECTRUM_BARS) }
    var animFrameTick by remember { mutableIntStateOf(0) }
    val latestEngineGains by rememberUpdatedState(engineGains)

    LaunchedEffect(Unit) {
        var startNs = 0L
        while (isActive) {
            withFrameNanos { nowNs ->
                if (startNs == 0L) startNs = nowNs
                val tSec = (nowNs - startNs) / 1_000_000_000f

                // Smoothly ease non-dragged bands toward engine values (for preset / reset glides)
                val targets = latestEngineGains
                for (i in displayGains.indices) {
                    if (i != draggingBandIndex && i < targets.size) {
                        val diff = targets[i] - displayGains[i]
                        displayGains[i] = if (abs(diff) > 0.02f) {
                            displayGains[i] + diff * 0.20f
                        } else {
                            targets[i]
                        }
                    }
                }

                // Poll live L/R RMS (no FFT) and shape spectrum bars beneath the response curve
                val viz = eqViewModel.pollVisualizationState()
                val rmsL = sqrt(viz.rmsLeft.coerceIn(0f, 1f))
                val rmsR = sqrt(viz.rmsRight.coerceIn(0f, 1f))
                val baseEnergy = ((rmsL + rmsR) * 0.5f).coerceIn(0f, 1f)

                for (b in 0 until SPECTRUM_BARS) {
                    val nx = b.toFloat() / (SPECTRUM_BARS - 1)
                    // Blend L and R RMS across the spectrum with subtle organic phase shaping
                    val stereoRms = rmsL * (1f - nx) + rmsR * nx
                    val energy = (stereoRms * 0.65f + baseEnergy * 0.35f).coerceIn(0f, 1f)
                    val envelope = 0.55f + 0.45f * sin(tSec * 4.2f + b * 0.45f) * sin(tSec * 2.7f - b * 0.28f)
                    val target = if (energy > 0.005f) {
                        (energy * 1.35f * envelope).coerceIn(0.04f, 0.96f)
                    } else {
                        0.03f
                    }
                    spectrumLevels[b] += (target - spectrumLevels[b]) * 0.22f
                }

                animFrameTick++
            }
        }
    }

    val isLiquidGlass = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && LocalLiquidGlassNavStyle.current == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !com.sniperoftdm.arbitalstar.ui.theme.LocalReducedGlassEffects.current
    val eqBackdrop = rememberLayerBackdrop()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLocalBackdrop) Modifier.layerBackdrop(eqBackdrop) else Modifier)
        ) {
        AmbientGradientBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = if (hasBottomPillBar) 196.dp else 116.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // TOP BAR: Title + Power Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Equalizer",
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (eqEnabled) accent else GlassClayTokens.TextMuted)
                        )
                        Text(
                            text = if (eqEnabled) "ACTIVE · 5-BAND DSP" else "BYPASSED",
                            color = if (eqEnabled) accent.copy(alpha = 0.9f) else GlassClayTokens.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp
                        )
                    }
                }

                ClayToggleSwitch(
                    checked = eqEnabled,
                    onCheckedChange = { eqViewModel.setEnabled(it) },
                    contentDescription = "Toggle Equalizer"
                )
            }

            // UPPER AREA: Log-Frequency Spline Response Curve + RMS Spectrum Backdrop
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(194.dp),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "RESPONSE CURVE",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = "5-Band RBJ · ±12 dB",
                                color = GlassClayTokens.TextMuted,
                                fontSize = 10.5.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val badgeShape = RoundedCornerShape(999.dp)
                            Text(
                                text = activePresetName,
                                color = accent.copy(alpha = if (eqEnabled) 0.95f else 0.4f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(badgeShape)
                                    .background(accent.copy(alpha = 0.12f))
                                    .border(1.dp, accent.copy(alpha = 0.28f), badgeShape)
                                    .padding(horizontal = 9.dp, vertical = 2.dp)
                            )
                            ClayButton(
                                onClick = { eqViewModel.resetEq() },
                                enabled = eqEnabled,
                                isGhost = true,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                AppIcons.ResetArrow(color = Color(0xFFF2CFA7), size = 12.dp)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Reset",
                                    color = Color(0xFFF2CFA7),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    ResponseCurveCanvas(
                        gainsDb = displayGains,
                        bandNormX = bandNormX,
                        powerMix = powerMix,
                        draggingBandIndex = draggingBandIndex,
                        spectrumLevels = spectrumLevels,
                        frameTick = animFrameTick,
                        accent = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }

            // MIDDLE AREA: 5 Vertical Clay Band Sliders
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer { alpha = controlsAlpha },
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    frequenciesHz.indices.forEach { index ->
                        VerticalEqBandSlider(
                            label = bandLabels[index],
                            gainDb = displayGains.getOrElse(index) { 0f },
                            enabled = eqEnabled,
                            isDragging = draggingBandIndex == index,
                            accent = accent,
                            onDragStart = { draggingBandIndex = index },
                            onGainChange = { nextDb, commit ->
                                displayGains[index] = nextDb
                                if (commit) {
                                    eqViewModel.setBandGain(index, nextDb)
                                }
                            },
                            onDragEnd = { finalDb ->
                                displayGains[index] = finalDb
                                eqViewModel.setBandGain(index, finalDb)
                                if (draggingBandIndex == index) {
                                    draggingBandIndex = -1
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            // PRESETS ROW (Flat, Bass Boost, Vocal, Treble, Spatial, Custom)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha }
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                eqViewModel.presets.forEach { preset ->
                    val isSelected = activePresetName == preset.name
                    val onAccentInk = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)
                    ClayButton(
                        onClick = { eqViewModel.applyPreset(preset) },
                        enabled = true,
                        isAccent = isSelected && eqEnabled,
                        cornerRadius = if (isSelected && eqEnabled) 13.dp else 999.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = preset.name,
                            color = if (isSelected && eqEnabled) onAccentInk else GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Custom badge chip (reflects manual edits)
                val isCustom = activePresetName == EqViewModel.CUSTOM_PRESET_NAME
                val customOnAccentInk = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)
                ClayButton(
                    onClick = {},
                    enabled = eqEnabled && isCustom,
                    isAccent = isCustom && eqEnabled,
                    cornerRadius = if (isCustom && eqEnabled) 13.dp else 999.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = EqViewModel.CUSTOM_PRESET_NAME,
                        color = if (isCustom && eqEnabled) customOnAccentInk else GlassClayTokens.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // AUTOEQ HEADPHONE PROFILES ROW
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = controlsAlpha }
                    .edgeFadedHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(end = 2.dp)
                ) {
                    AppIcons.Headphones(color = accent, size = 14.dp)
                    Text(
                        text = "AUTOEQ",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                }

                eqViewModel.autoEqProfiles.forEach { profile ->
                    val isSelected = activePresetName == profile.name && eqEnabled
                    ClayButton(
                        onClick = { eqViewModel.applyPreset(profile) },
                        isHighlighted = isSelected,
                        cornerRadius = if (isSelected) 13.dp else 999.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = profile.name,
                            color = if (isSelected) accent else GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

        }
        }

        CompositionLocalProvider(
            LocalScreenBackdrop provides if (useLocalBackdrop) eqBackdrop else null
        ) {
            MiniPlayerBar(
                track = currentItem?.track,
                isPlaying = isPlaying,
                artworkLoader = playbackViewModel.artworkLoader,
                onBack = onNavigateBack,
                onOpenPlayer = onOpenPlayer,
                onTogglePlay = { playbackViewModel.togglePlay() },
                onNext = { playbackViewModel.next() },
                onPlayDemo = { playbackViewModel.playDemoShowcase() },
                showDemoPrompt = playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle().value,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ResponseCurveCanvas(
    gainsDb: List<Float>,
    bandNormX: List<Float>,
    powerMix: Float,
    draggingBandIndex: Int,
    spectrumLevels: FloatArray,
    frameTick: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textPaint = remember(density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.RIGHT
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
            )
        }
    }

    Canvas(modifier = modifier) {
        // Read frameTick so Canvas redraws at 60fps without recomposing parent layout
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val padL = 28.dp.toPx()
        val padR = 8.dp.toPx()
        val padT = 10.dp.toPx()
        val padB = 10.dp.toPx()
        val plotW = (size.width - padL - padR).coerceAtLeast(1f)
        val plotH = (size.height - padT - padB).coerceAtLeast(1f)
        val midY = padT + plotH * 0.5f

        fun dbToY(db: Float): Float {
            val norm = (db - EqViewModel.MIN_DB) / (EqViewModel.MAX_DB - EqViewModel.MIN_DB)
            return padT + (1f - norm.coerceIn(0f, 1f)) * plotH
        }

        fun sampleCurveDb(normX: Float): Float {
            if (gainsDb.size < 2 || bandNormX.size != gainsDb.size) return 0f
            // Locate segment on the log-frequency axis
            var seg = 0
            while (seg < bandNormX.lastIndex - 1 && normX > bandNormX[seg + 1]) {
                seg++
            }
            val x0 = bandNormX[seg]
            val x1 = bandNormX[seg + 1]
            val localT = ((normX - x0) / (x1 - x0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
            val p0 = gainsDb[(seg - 1).coerceAtLeast(0)]
            val p1 = gainsDb[seg]
            val p2 = gainsDb[seg + 1]
            val p3 = gainsDb[(seg + 2).coerceAtMost(gainsDb.lastIndex)]
            val v = catmullRom(p0, p1, p2, p3, localT) * powerMix
            return v.coerceIn(EqViewModel.MIN_DB, EqViewModel.MAX_DB)
        }

        // 1. Horizontal grid & dB labels
        val dbTicks = listOf(12, 6, 0, -6, -12)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        dbTicks.forEach { db ->
            val y = dbToY(db.toFloat())
            drawLine(
                color = if (db == 0) Color(0x2EFFFFFF) else Color(0x11FFFFFF),
                start = Offset(padL, y),
                end = Offset(padL + plotW, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (db == 0) dashEffect else null
            )
            textPaint.color = if (db == 0) 0xA6E2EEFF.toInt() else 0x5CC8DAF5.toInt()
            val label = if (db > 0) "+$db" else "$db"
            drawContext.canvas.nativeCanvas.drawText(
                label,
                padL - 5.dp.toPx(),
                y + textPaint.textSize * 0.35f,
                textPaint
            )
        }

        // Vertical log-frequency band guide lines
        bandNormX.forEach { nx ->
            val x = padL + nx * plotW
            drawLine(
                color = Color(0x0DFFFFFF),
                start = Offset(x, padT),
                end = Offset(x, padT + plotH),
                strokeWidth = 1.dp.toPx()
            )
        }

        // 2. RMS-driven spectrum backdrop bounded under the live EQ curve
        val barStep = plotW / SPECTRUM_BARS
        val barW = (barStep * 0.56f).coerceAtLeast(2.dp.toPx())
        val spectrumBrush = Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.24f * powerMix + 0.05f),
                accent.copy(alpha = 0.03f * powerMix + 0.01f)
            ),
            startY = padT,
            endY = padT + plotH
        )

        for (b in 0 until SPECTRUM_BARS) {
            val nx = b.toFloat() / (SPECTRUM_BARS - 1)
            val curveY = dbToY(sampleCurveDb(nx))
            val maxBarH = ((padT + plotH) - curveY - 2.dp.toPx()).coerceAtLeast(0f)
            val h = (maxBarH * spectrumLevels[b]).coerceAtMost(maxBarH)
            if (h > 1f) {
                val x = padL + b * barStep + (barStep - barW) * 0.5f
                val y = padT + plotH - h
                drawRoundRect(
                    brush = spectrumBrush,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }

        // 3. Smooth spline curve + translucent fill to 0 dB
        val samples = 72
        val linePath = Path()
        val fillPath = Path()
        for (s in 0..samples) {
            val nx = s.toFloat() / samples
            val x = padL + nx * plotW
            val y = dbToY(sampleCurveDb(nx))
            if (s == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(padL + plotW, midY)
        fillPath.close()

        val areaAlpha = 0.24f * powerMix
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to accent.copy(alpha = areaAlpha),
                    0.5f to accent.copy(alpha = 0.02f),
                    1.0f to accent.copy(alpha = areaAlpha)
                ),
                startY = padT,
                endY = padT + plotH
            )
        )

        // Outer neon bloom stroke
        if (powerMix > 0.05f) {
            drawPath(
                path = linePath,
                color = accent.copy(alpha = 0.26f * powerMix),
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        drawPath(
            path = linePath,
            color = if (powerMix > 0.05f) {
                accent.copy(alpha = 0.3f + 0.7f * powerMix)
            } else {
                Color(0x52B4C8E1)
            },
            style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Bright inner core
        drawPath(
            path = linePath,
            color = if (powerMix > 0.05f) {
                Color(0xFFC3FCFF).copy(alpha = 0.25f + 0.75f * powerMix)
            } else {
                Color(0x66C8DAF0)
            },
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 4. Highlighted node on curve while dragging a band
        if (draggingBandIndex in bandNormX.indices && powerMix > 0.1f) {
            val nx = bandNormX[draggingBandIndex]
            val nodeX = padL + nx * plotW
            val nodeY = dbToY(sampleCurveDb(nx))
            drawCircle(accent.copy(alpha = 0.28f), 9.dp.toPx(), Offset(nodeX, nodeY))
            drawCircle(Color.White, 4.dp.toPx(), Offset(nodeX, nodeY))
        }
    }
}

@Composable
private fun VerticalEqBandSlider(
    label: String,
    gainDb: Float,
    enabled: Boolean,
    isDragging: Boolean,
    accent: Color,
    onDragStart: () -> Unit,
    onGainChange: (gainDb: Float, commitToEngine: Boolean) -> Unit,
    onDragEnd: (finalDb: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var zeroPulse by remember { mutableStateOf(false) }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestGain by rememberUpdatedState(gainDb)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnGainChange by rememberUpdatedState(onGainChange)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    LaunchedEffect(zeroPulse) {
        if (zeroPulse) {
            kotlinx.coroutines.delay(240L)
            zeroPulse = false
        }
    }

    val badgeAlpha by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(150),
        label = "bandBadgeAlpha"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Floating dB pill shown while dragging
        val rounded = if (abs(gainDb) < 0.05f) 0f else gainDb
        val formattedDb = (if (rounded > 0f) "+" else "") + "%.1f".format(rounded)
        val pillShape = RoundedCornerShape(7.dp)

        Box(
            modifier = Modifier
                .height(22.dp)
                .graphicsLayer {
                    alpha = badgeAlpha
                    translationY = (1f - badgeAlpha) * 8f
                }
                .clip(pillShape)
                .background(Color(0xB805101C))
                .border(1.dp, accent.copy(alpha = 0.42f), pillShape)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = formattedDb,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            )
        }

        Spacer(Modifier.height(6.dp))

        // Vertical slider hit area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture
                        down.consume()
                        latestOnDragStart()

                        var lastDb = latestGain
                        var lastWriteNs = 0L

                        fun computeDb(yPx: Float): Float {
                            val pad = 14.dp.toPx()
                            val usable = (trackHeightPx - pad * 2f).coerceAtLeast(1f)
                            val rel = ((yPx - pad) / usable).coerceIn(0f, 1f)
                            val norm = 1f - rel
                            var db = EqViewModel.MIN_DB + norm * (EqViewModel.MAX_DB - EqViewModel.MIN_DB)
                            if (abs(db) < ZERO_SNAP_THRESHOLD_DB) db = 0f
                            return db
                        }

                        fun handleY(yPx: Float) {
                            val nextDb = computeDb(yPx)
                            if ((lastDb < 0f && nextDb >= 0f) || (lastDb > 0f && nextDb <= 0f)) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                zeroPulse = true
                            }
                            lastDb = nextDb
                            val nowNs = System.nanoTime()
                            val shouldWrite = (nowNs - lastWriteNs) >= ENGINE_WRITE_INTERVAL_NS
                            if (shouldWrite) lastWriteNs = nowNs
                            latestOnGainChange(nextDb, shouldWrite)
                        }

                        handleY(down.position.y)
                        drag(down.id) { change ->
                            change.consume()
                            handleY(change.position.y)
                        }
                        latestOnDragEnd(lastDb)
                    }
                }
        ) {
            val isLiquid = LocalUiThemeStyle.current == UiThemeStyle.LIQUID_GLASS
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 14.dp.toPx()
                val usableH = (size.height - pad * 2f).coerceAtLeast(1f)
                val grooveW = 8.dp.toPx()
                val cx = size.width / 2f
                val midY = pad + usableH * 0.5f

                // Dark 8dp rail
                val railLeft = cx - grooveW / 2f
                val railR = CornerRadius(grooveW / 2f, grooveW / 2f)
                drawRoundRect(
                    color = if (isLiquid) Color(0xFF282930) else Color(0xFF252634),
                    topLeft = Offset(railLeft, pad),
                    size = Size(grooveW, usableH),
                    cornerRadius = railR
                )

                // Center 0 dB tick
                val tickW = 20.dp.toPx()
                val tickActiveColor = if (isLiquid) accent else Color(0xFFF3D5B3)
                drawRoundRect(
                    color = if (zeroPulse) tickActiveColor else Color(0x38FFFFFF),
                    topLeft = Offset(cx - tickW / 2f, midY - 1.dp.toPx()),
                    size = Size(tickW, 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )

                // Active fill strictly clipped inside the 8dp rail width so no nub ever pokes past the cap
                val norm = ((gainDb - EqViewModel.MIN_DB) / (EqViewModel.MAX_DB - EqViewModel.MIN_DB))
                    .coerceIn(0f, 1f)
                val thumbCy = pad + (1f - norm) * usableH
                val capW = 34.dp.toPx() * (if (isDragging) 1.06f else 1f)
                val capH = 18.dp.toPx() * (if (isDragging) 1.06f else 1f)
                val fillTop = minOf(midY, thumbCy).coerceIn(pad, pad + usableH)
                val fillBottom = maxOf(midY, thumbCy).coerceIn(pad, pad + usableH)
                val fillH = fillBottom - fillTop
                if (abs(gainDb) >= 0.08f && fillH > capH * 0.42f) {
                    val fillColors = if (isLiquid) {
                        if (gainDb >= 0f) listOf(accent, accent.copy(alpha = 0.58f))
                        else listOf(accent.copy(alpha = 0.58f), accent)
                    } else {
                        if (gainDb >= 0f) listOf(Color(0xFFF3D5B3), Color(0xFFC78C59))
                        else listOf(Color(0xFFC78C59), Color(0xFFF3D5B3))
                    }
                    clipRect(
                        left = railLeft,
                        top = pad,
                        right = railLeft + grooveW,
                        bottom = pad + usableH
                    ) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = fillColors,
                                startY = fillTop,
                                endY = fillBottom
                            ),
                            topLeft = Offset(railLeft, fillTop),
                            size = Size(grooveW, fillH),
                            cornerRadius = railR
                        )
                    }
                }

                // Studio fader cap: silver-glass in Liquid Glass, brushed warm ivory in Glass-Clay
                val capTopLeft = Offset(cx - capW / 2f, thumbCy - capH / 2f)
                val capR = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                drawRoundRect(
                    color = if (isLiquid) Color(0xFF0A0B0F) else Color(0xFF14151D),
                    topLeft = Offset(capTopLeft.x - 2.dp.toPx(), capTopLeft.y - 2.dp.toPx()),
                    size = Size(capW + 4.dp.toPx(), capH + 4.dp.toPx()),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = if (isLiquid) {
                            listOf(Color(0xFFF6F8FC), Color(0xFFDCE1EC), Color(0xFFBFC6D4))
                        } else {
                            listOf(Color(0xFFFAEBD6), Color(0xFFF6E2C8), Color(0xFFE9CFAE))
                        },
                        startY = capTopLeft.y,
                        endY = capTopLeft.y + capH
                    ),
                    topLeft = capTopLeft,
                    size = Size(capW, capH),
                    cornerRadius = capR
                )
                drawRoundRect(
                    color = if (isLiquid) {
                        if (isDragging) accent else Color(0xFF1B1E28)
                    } else {
                        Color(0xFF3A2A1C)
                    },
                    topLeft = Offset(cx - capW * 0.32f, thumbCy - 1.dp.toPx()),
                    size = Size(capW * 0.64f, 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = label,
            color = if (isDragging) accent else GlassClayTokens.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val t2 = t * t
    val t3 = t2 * t
    return 0.5f * (
        (2f * p1) +
            (-p0 + p2) * t +
            (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
            (-p0 + 3f * p1 - 3f * p2 + p3) * t3
        )
}
