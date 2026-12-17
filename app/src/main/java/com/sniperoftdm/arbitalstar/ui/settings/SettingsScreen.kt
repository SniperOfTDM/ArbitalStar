package com.sniperoftdm.arbitalstar.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.AppSettings
import com.sniperoftdm.arbitalstar.app.AppUpdateState
import com.sniperoftdm.arbitalstar.app.LiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.ProgressBarStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.app.UpdateCheckInterval
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.edgeFadedHorizontalScroll
import com.sniperoftdm.arbitalstar.ui.common.AppUpdateSheet
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.ClayToggleSwitch
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.common.IosSegmentedPill
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.common.formatUpdateBytes
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import com.sniperoftdm.arbitalstar.ui.spatial.ExtensionHubTab
import com.sniperoftdm.arbitalstar.ui.spatial.HrtfExtensionsOverlay
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalFullScreenOverlayCallback
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel

private data class WheelRouteColorOption(
    val route: String,
    val label: String
)

private val WHEEL_COLOR_TARGETS = listOf(
    WheelRouteColorOption(ArbitalRoutes.PLAYER, "Player"),
    WheelRouteColorOption(ArbitalRoutes.LIBRARY, "Library"),
    WheelRouteColorOption(ArbitalRoutes.EQUALIZER, "Equalizer"),
    WheelRouteColorOption(ArbitalRoutes.SPATIAL, "8D Audio"),
    WheelRouteColorOption(ArbitalRoutes.SETTINGS, "Settings")
)

/**
 * Glass-Clay Settings screen accessible from both Player (•••) and the Navigation Wheel.
 * Controls the optional Red/Hi-Res Audio quality badge and per-screen Wheel accent colors
 * (manual color picker or live randomization).
 */
@Composable
fun SettingsScreen(
    playbackViewModel: PlaybackViewModel,
    onNavigateBack: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val settings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
    val sleepTimer by playbackViewModel.sleepTimer.collectAsStateWithLifecycle()
    val currentItem by playbackViewModel.currentItem.collectAsStateWithLifecycle()
    val isPlaying by playbackViewModel.isPlaying.collectAsStateWithLifecycle()
    val audioBalance by playbackViewModel.audioBalance.collectAsStateWithLifecycle()
    val playbackSpeed by playbackViewModel.playbackSpeed.collectAsStateWithLifecycle()
    val normalizationEnabled by playbackViewModel.normalizationEnabled.collectAsStateWithLifecycle()
    val audioGlazeEnabled by playbackViewModel.audioGlazeEnabled.collectAsStateWithLifecycle()
    val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
    val batchLyrics by playbackViewModel.batchLyrics.collectAsStateWithLifecycle()
    val batchWaveforms by playbackViewModel.batchWaveforms.collectAsStateWithLifecycle()
    val accent = LocalArtworkPalette.current.accent
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val settingsStore = playbackViewModel.settingsStore
    val updateManager = playbackViewModel.updateManager
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    var extensionsTab by remember { mutableStateOf<ExtensionHubTab?>(null) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SettingsPage.HUB) }
    val pageScroll = rememberScrollState()
    androidx.activity.compose.BackHandler(enabled = page != SettingsPage.HUB) { page = SettingsPage.HUB }
    LaunchedEffect(page) {
        pageScroll.scrollTo(0)
        if (page == SettingsPage.HUB || page == SettingsPage.LIBRARY) {
            playbackViewModel.refreshWaveformStats()
        }
    }
    val isLiquidGlass = settings.uiThemeStyle == UiThemeStyle.LIQUID_GLASS
    val hasBottomPillBar = isLiquidGlass && settings.liquidGlassNavStyle == LiquidGlassNavStyle.GLASS_PILL_BAR
    val useLocalBackdrop = isLiquidGlass && !hasBottomPillBar && !settings.reducedGlassEffects
    val settingsBackdrop = rememberLayerBackdrop()
    val onOverlayVisibilityChanged = LocalFullScreenOverlayCallback.current

    androidx.compose.runtime.DisposableEffect(extensionsTab != null || showUpdateSheet) {
        onOverlayVisibilityChanged(extensionsTab != null || showUpdateSheet)
        onDispose { onOverlayVisibilityChanged(false) }
    }

    LaunchedEffect(Unit) {
        playbackViewModel.refreshWaveformStats()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLocalBackdrop) Modifier.layerBackdrop(settingsBackdrop) else Modifier)
        ) {
        AmbientGradientBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Fixed Top Header (stays crisp above scroll content)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (page != SettingsPage.HUB) {
                        ClayButton(
                            onClick = { page = SettingsPage.HUB },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(start = 10.dp, end = 16.dp, top = 7.dp, bottom = 7.dp)
                        ) {
                            AppIcons.ChevronLeft(color = GlassClayTokens.TextPrimary, size = 18.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Settings",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(
                        text = page.title,
                        color = GlassClayTokens.TextPrimary,
                        fontFamily = com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp
                    )
                    Text(
                        text = page.subtitle,
                        color = Color(0xFFA6A3B4),
                        fontSize = 12.5.sp
                    )
                }

                if (page == SettingsPage.HUB) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xF01E202C))
                            .border(1.dp, Color(0x57EAB884), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcons.SettingsGear(color = Color(0xFFF2CFA7), size = 20.dp)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(pageScroll)
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (hasBottomPillBar) 196.dp else 116.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

            if (page == SettingsPage.HUB) {
                val balanceText = when {
                    kotlin.math.abs(audioBalance) < 0.02f -> "Center"
                    audioBalance < 0f -> "L ${(kotlin.math.abs(audioBalance) * 100).toInt()}%"
                    else -> "R ${(audioBalance * 100).toInt()}%"
                }
                val sleepStatus = when {
                    sleepTimer.stopAfterCurrentTrack -> "End of track"
                    sleepTimer.remainingMs > 0L -> formatDurationMs(sleepTimer.remainingMs)
                    else -> "Off"
                }
                SettingsHubContent(
                    quickToggles = listOf(
                        QuickToggleModel(
                            label = "UI Style",
                            status = settings.uiThemeStyle.label,
                            active = isLiquidGlass,
                            glyph = QuickToggleGlyph.THEME_STYLE,
                            isModeSwitch = true
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            settingsStore.setUiThemeStyle(
                                if (isLiquidGlass) UiThemeStyle.GLASS_CLAY else UiThemeStyle.LIQUID_GLASS
                            )
                        },
                        QuickToggleModel(
                            label = "Gapless",
                            status = if (settings.gaplessPlaybackEnabled) "Active" else "Off",
                            active = settings.gaplessPlaybackEnabled,
                            glyph = QuickToggleGlyph.GAPLESS
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            playbackViewModel.setGaplessPlaybackEnabled(!settings.gaplessPlaybackEnabled)
                        },
                        QuickToggleModel(
                            label = "Normalize",
                            status = if (normalizationEnabled) "On" else "Off",
                            active = normalizationEnabled,
                            glyph = QuickToggleGlyph.NORMALIZE
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            playbackViewModel.setNormalizationEnabled(!normalizationEnabled)
                        },
                        QuickToggleModel(
                            label = "Glaze Smooth",
                            status = if (audioGlazeEnabled) "On" else "Off",
                            active = audioGlazeEnabled,
                            glyph = QuickToggleGlyph.GLAZE
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            playbackViewModel.setAudioGlazeEnabled(!audioGlazeEnabled)
                        },
                        QuickToggleModel(
                            label = "Quality Badge",
                            status = if (settings.showAudioQualityBadge) "AAC / FLAC" else "Off",
                            active = settings.showAudioQualityBadge,
                            glyph = QuickToggleGlyph.QUALITY_BADGE
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            settingsStore.setShowAudioQualityBadge(!settings.showAudioQualityBadge)
                        },
                        QuickToggleModel(
                            label = "Sleep Timer",
                            status = sleepStatus,
                            active = sleepTimer.isActive,
                            glyph = QuickToggleGlyph.SLEEP_TIMER
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            page = SettingsPage.SLEEP
                        }
                    ),
                    sound = BentoModel(
                        title = "Sound & C++20 DSP",
                        summary = "${"%.2f".format(playbackSpeed)}x · $balanceText · " +
                            if (normalizationEnabled) "Soft-knee limiter" else "Raw level",
                        tone = BentoTone.COBALT,
                        watermark = { c -> AppIcons.EqualizerSliders(color = c, size = 92.dp) },
                        onClick = { page = SettingsPage.SOUND }
                    ),
                    hrtf = BentoModel(
                        title = "3D HRTF & Ears",
                        summary = "${settings.activeExternalHrtfName ?: "MIT KEMAR"}\n${settings.hrtfEarProfile.label} · 5-Head Test",
                        tone = BentoTone.VIOLET,
                        watermark = { c -> AppIcons.SpatialOrbits(color = c, size = 92.dp) },
                        onClick = { page = SettingsPage.HRTF }
                    ),
                    look = BentoModel(
                        title = "Look & Wheel",
                        summary = "${settings.progressBarStyle.label} bar · " +
                            if (settings.randomizeWheelColors) "Random wheel tints" else "Wheel tints",
                        tone = BentoTone.TEAL,
                        watermark = { c -> AppIcons.SettingsGear(color = c, size = 92.dp) },
                        onClick = { page = SettingsPage.LOOK }
                    ),
                    library = BentoModel(
                        title = "Library & Cache",
                        summary = buildString {
                            val bars = batchWaveforms.persistedStats.count
                            if (bars > 0) append("$bars bars · ") else append("LRCLib · ")
                            append(if (settings.minTrackDurationSec > 0) "${settings.minTrackDurationSec}s filter" else "all clips")
                        },
                        tone = BentoTone.UMBER,
                        watermark = { c -> AppIcons.LibraryStacks(color = c, size = 92.dp) },
                        onClick = { page = SettingsPage.LIBRARY }
                    ),
                    footerTitle = if (updateManager.isEnabled) "ArbitalStar v${updateManager.currentVersionName}" else "ArbitalStar",
                    footerStatus = if (updateManager.isEnabled) {
                        if (settings.autoCheckUpdates) "Auto-check every ${settings.updateCheckInterval.label} · updates & quick guide" else "Auto-check off · updates & quick guide"
                    } else "Quick guide & replay",
                    footerAction = if (updateManager.isEnabled) "Check" else null,
                    onFooterAction = { updateManager.checkForUpdates(manual = true) },
                    onFooterClick = { page = SettingsPage.UPDATES }
                )
            }

            // CARD -1: Appearance & Visual Style (Glass-Clay vs iOS 26 Dark Liquid Glass)
            if (page == SettingsPage.LOOK) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "UI Style & Appearance",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = settings.uiThemeStyle.subtitle,
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    IosSegmentedPill(
                        labels = UiThemeStyle.entries.map { it.label },
                        selectedIndex = settings.uiThemeStyle.ordinal,
                        onSelect = { idx ->
                            settingsStore.setUiThemeStyle(UiThemeStyle.entries[idx])
                        }
                    )

                    AnimatedVisibility(
                        visible = isLiquidGlass,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(IosGlassTokens.Separator.copy(alpha = 0.65f))
                            )

                            // Accent Style (iOS Semantic vs Album-Art Tinted)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "ACCENT PALETTE",
                                    color = IosGlassTokens.TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp
                                )
                                IosSegmentedPill(
                                    labels = LiquidGlassAccentMode.entries.map { it.label },
                                    selectedIndex = settings.liquidGlassAccentMode.ordinal,
                                    onSelect = { idx ->
                                        settingsStore.setLiquidGlassAccentMode(LiquidGlassAccentMode.entries[idx])
                                    },
                                    height = 38.dp
                                )
                            }

                            // Navigation Mode (Liquid Glass Rotary Wheel vs Floating iOS 26 Bottom Pill Bar)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "NAVIGATION STYLE",
                                    color = IosGlassTokens.TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp
                                )
                                IosSegmentedPill(
                                    labels = LiquidGlassNavStyle.entries.map { it.label },
                                    selectedIndex = settings.liquidGlassNavStyle.ordinal,
                                    onSelect = { idx ->
                                        settingsStore.setLiquidGlassNavStyle(LiquidGlassNavStyle.entries[idx])
                                    },
                                    height = 38.dp
                                )
                                Text(
                                    text = settings.liquidGlassNavStyle.subtitle,
                                    color = IosGlassTokens.TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(IosGlassTokens.Separator.copy(alpha = 0.65f))
                            )

                            // Optional In-App Dynamic Island Pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Dynamic Island Pill",
                                        color = GlassClayTokens.TextPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Top status pill when toggling 8D, HRTF heads, or headphones.",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                                ClayToggleSwitch(
                                    checked = settings.liquidGlassIslandPill,
                                    onCheckedChange = { settingsStore.setLiquidGlassIslandPill(it) },
                                    contentDescription = "Toggle Dynamic Island status pill"
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(IosGlassTokens.Separator.copy(alpha = 0.55f))
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Reduced Glass Effects",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Disables live blur & refraction shaders for smooth 60fps scrolling on low-RAM or older GPUs.",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                        ClayToggleSwitch(
                            checked = settings.reducedGlassEffects,
                            onCheckedChange = { settingsStore.setReducedGlassEffects(it) },
                            contentDescription = "Toggle Reduced Glass Effects performance fallback"
                        )
                    }
                }
            }
            }

            // CARD 0: Native Sound Tuning (Speed, Slowed+8D, L/R Balance, Normalization)
            if (page == SettingsPage.SOUND) {
            SoundTuningCard(
                playbackSpeed = playbackSpeed,
                audioBalance = audioBalance,
                normalizationEnabled = normalizationEnabled,
                audioGlazeEnabled = audioGlazeEnabled,
                gaplessPlaybackEnabled = settings.gaplessPlaybackEnabled,
                isHrtfEnabled = isHrtfEnabled,
                accent = accent,
                onSpeedChange = { playbackViewModel.setPlaybackSpeed(it) },
                onBalanceChange = { playbackViewModel.setAudioBalance(it) },
                onNormalizationChange = { playbackViewModel.setNormalizationEnabled(it) },
                onAudioGlazeChange = { playbackViewModel.setAudioGlazeEnabled(it) },
                onGaplessPlaybackChange = { playbackViewModel.setGaplessPlaybackEnabled(it) },
                onApplySlowedAnd8D = { playbackViewModel.applySlowedAnd8D() },
                onReset = { playbackViewModel.resetSoundTuning() }
            )
            }

            // CARD 0A: Active Binaural HRTF Engine Status (MIT KEMAR built-in + external 256-tap packs)
            if (page == SettingsPage.HRTF) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "3D Binaural HRTF Model",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = settings.activeExternalHrtfName?.let {
                                    "Active extension: $it (external 48 kHz DF-EQ pack)"
                                } ?: "Built-in MIT KEMAR (DF-EQ · 710 dirs). Download KU100, FABIAN, B&K HATS, HUTUBS & SONICOM extensions or run the blind ear test.",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                        if (settings.activeExternalHrtfName != null) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.useBuiltInKemarHrtf()
                                },
                                isGhost = true,
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Reset",
                                    color = Color(0xFFF2CFA7),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                extensionsTab = ExtensionHubTab.HEADS
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Extensions Store",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                extensionsTab = ExtensionHubTab.BLIND_WIZARD
                            },
                            isHighlighted = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Blind 5-Head Test",
                                color = accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                extensionsTab = ExtensionHubTab.CALIBRATE
                            },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Ear Calibrate",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                extensionsTab = ExtensionHubTab.PRESETS
                            },
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "EQ & Stages",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            }

            // CARD 0B: Batch Auto-Fetch Synced Lyrics for All Songs
            if (page == SettingsPage.LIBRARY) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Auto-Fetch All Lyrics",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    batchLyrics.isRunning ->
                                        "Checking ${batchLyrics.processed}/${batchLyrics.total} · ${batchLyrics.found} fetched"
                                    batchLyrics.finishedSummary != null ->
                                        batchLyrics.finishedSummary!!
                                    else ->
                                        "Download synced [mm:ss.xx] lyrics from LRCLib for every song missing them."
                                },
                                color = if (batchLyrics.isRunning || batchLyrics.finishedSummary != null) accent else GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }

                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (batchLyrics.isRunning) {
                                    playbackViewModel.cancelBatchAutoFetchLyrics()
                                } else {
                                    playbackViewModel.startBatchAutoFetchLyrics()
                                }
                            },
                            isAccent = !batchLyrics.isRunning,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (batchLyrics.isRunning) "Stop" else "Auto Lyrics",
                                color = if (batchLyrics.isRunning) GlassClayTokens.Danger else GlassClayTokens.TextOnAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (batchLyrics.isRunning && batchLyrics.total > 0) {
                        val frac = (batchLyrics.processed.toFloat() / batchLyrics.total.toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x22FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent)
                                )
                            }
                            if (batchLyrics.currentTitle.isNotBlank()) {
                                Text(
                                    text = "Scanning: ${batchLyrics.currentTitle}",
                                    color = GlassClayTokens.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            }

            // CARD 0C: Batch Auto-Parse Persistent Adaptive Track Bars
            if (page == SettingsPage.LIBRARY) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Auto-Parse Track Bars",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    batchWaveforms.isRunning ->
                                        "Parsing ${batchWaveforms.processed}/${batchWaveforms.total} · ${batchWaveforms.parsed} saved"
                                    batchWaveforms.finishedSummary != null ->
                                        batchWaveforms.finishedSummary!!
                                    else ->
                                        "Pre-analyze & permanently store adaptive acoustic bars (~156 B/song) for instant loading."
                                },
                                color = if (batchWaveforms.isRunning || batchWaveforms.finishedSummary != null) accent else GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }

                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (batchWaveforms.isRunning) {
                                    playbackViewModel.cancelBatchParseWaveforms()
                                } else {
                                    playbackViewModel.startBatchParseWaveforms()
                                }
                            },
                            isAccent = !batchWaveforms.isRunning,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (batchWaveforms.isRunning) "Stop" else "Auto Parse",
                                color = if (batchWaveforms.isRunning) GlassClayTokens.Danger else GlassClayTokens.TextOnAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (batchWaveforms.isRunning && batchWaveforms.total > 0) {
                        val frac = (batchWaveforms.processed.toFloat() / batchWaveforms.total.toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x22FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent)
                                )
                            }
                            if (batchWaveforms.currentTitle.isNotBlank()) {
                                Text(
                                    text = "Parsing in background: ${batchWaveforms.currentTitle}",
                                    color = GlassClayTokens.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    val wfStats = batchWaveforms.persistedStats
                    if (!batchWaveforms.isRunning && wfStats.count > 0) {
                        val kb = (wfStats.totalBytes / 1024f)
                        val sizeText = if (kb >= 1024f) {
                            String.format("%.1f MB", kb / 1024f)
                        } else {
                            String.format("%.1f KB", kb.coerceAtLeast(0.1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${wfStats.count} bars saved · $sizeText on disk",
                                color = GlassClayTokens.TextMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
                            )
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.clearSavedWaveforms()
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Clear",
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            }

            // CARD 0D: Playing Progress Bar Style (4 Selectable Variants)
            if (page == SettingsPage.LOOK) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Playing Bar Style",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick your Now Playing scrubber — Adaptive uses persistent per-track acoustic bars.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    val styleRows = ProgressBarStyle.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        styleRows.forEach { rowStyles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowStyles.forEach { styleOption ->
                                    val selected = settings.progressBarStyle == styleOption
                                    val tileShape = RoundedCornerShape(16.dp)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(tileShape)
                                            .background(
                                                if (selected) accent.copy(alpha = 0.16f) else Color(0x18FFFFFF)
                                            )
                                            .border(
                                                width = if (selected) 1.3.dp else 1.dp,
                                                color = if (selected) accent.copy(alpha = 0.72f) else Color(0x22FFFFFF),
                                                shape = tileShape
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                playbackViewModel.setProgressBarStyle(styleOption)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        ProgressBarStylePreview(
                                            style = styleOption,
                                            accent = if (selected) accent else Color(0xFFB4C5DC),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(18.dp)
                                        )
                                        Text(
                                            text = styleOption.label,
                                            color = if (selected) accent else GlassClayTokens.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = styleOption.subtitle,
                                            color = GlassClayTokens.TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            // CARD 1: Audio Quality Badge (Red Audio / Hi-Res indicator on PlayerScreen)
            if (page == SettingsPage.LOOK) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF3B5C))
                            )
                            Text(
                                text = "Red Audio Quality Badge",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Show live format, bit depth & sample rate (e.g. FLAC · 24-bit/48kHz) on the Player top bar.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }

                    ClayToggleSwitch(
                        checked = settings.showAudioQualityBadge,
                        onCheckedChange = { settingsStore.setShowAudioQualityBadge(it) },
                        contentDescription = "Toggle Red Audio quality badge"
                    )
                }
            }
            }

            // CARD 1B: Library Short-Clip Duration Filter
            if (page == SettingsPage.LIBRARY) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Hide Short Audio Clips",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (settings.minTrackDurationSec <= 0) {
                                "Showing all tracks in Library"
                            } else {
                                "Hiding voice notes & clips shorter than ${settings.minTrackDurationSec}s"
                            },
                            color = if (settings.minTrackDurationSec > 0) accent else GlassClayTokens.TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0 to "Off", 15 to "15s", 30 to "30s", 60 to "60s", 90 to "90s").forEach { (sec, label) ->
                            val selected = settings.minTrackDurationSec == sec
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    settingsStore.setMinTrackDurationSec(sec)
                                },
                                isAccent = selected,
                                cornerRadius = if (selected) 13.dp else 999.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            }

            // CARD 2: Sleep Timer with Smooth 10s Audio Fade-Out
            if (page == SettingsPage.SLEEP) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Sleep Timer",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    sleepTimer.stopAfterCurrentTrack -> "Pausing after current track finishes"
                                    sleepTimer.remainingMs > 0L -> "Pausing in ${formatDurationMs(sleepTimer.remainingMs)}"
                                    else -> "Auto-pause with gentle volume fade-out"
                                },
                                color = if (sleepTimer.isActive) accent else GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (sleepTimer.isActive) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }

                        if (sleepTimer.isActive) {
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.cancelSleepTimer()
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Cancel",
                                    color = GlassClayTokens.Danger,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .edgeFadedHorizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15, 30, 45, 60).forEach { mins ->
                            ClayButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    playbackViewModel.startSleepTimer(mins)
                                },
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "${mins}m",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackViewModel.setSleepTimerEndOfTrack()
                            },
                            isAccent = sleepTimer.stopAfterCurrentTrack,
                            cornerRadius = if (sleepTimer.stopAfterCurrentTrack) 13.dp else 999.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "End of Track",
                                color = if (sleepTimer.stopAfterCurrentTrack) GlassClayTokens.TextOnAccent else GlassClayTokens.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Smooth 10s volume fade-out",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        ClayToggleSwitch(
                            checked = sleepTimer.fadeOutEnabled,
                            onCheckedChange = { playbackViewModel.setSleepTimerFadeOut(it) },
                            contentDescription = "Toggle sleep timer fade out"
                        )
                    }
                }
            }
            }

            // CARD 2: Navigation Wheel Per-Screen Colors & Randomizer (hidden when Glass Pill Bar removes wheel)
            if (page == SettingsPage.LOOK) {
            if (!hasBottomPillBar) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Randomize Wheel Colors",
                                color = GlassClayTokens.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pick a fresh accent tint automatically each time a screen docks on the Wheel.",
                                color = GlassClayTokens.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }

                        ClayToggleSwitch(
                            checked = settings.randomizeWheelColors,
                            onCheckedChange = { settingsStore.setRandomizeWheelColors(it) },
                            contentDescription = "Randomize wheel screen colors"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                settingsStore.shuffleWheelPalette()
                            },
                            isAccent = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Shuffle Colors",
                                color = GlassClayTokens.TextOnAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        ClayButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                settingsStore.resetWheelColors()
                            },
                            isGhost = true,
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            AppIcons.ResetArrow(color = Color(0xFFF2CFA7), size = 13.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Reset Defaults",
                                color = Color(0xFFF2CFA7),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color(0x18FFFFFF))
                    )

                    Text(
                        text = "PER-SCREEN WHEEL ACCENTS",
                        color = GlassClayTokens.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )

                    WHEEL_COLOR_TARGETS.forEach { target ->
                        val selectedColor = settings.colorForRoute(target.route)
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(selectedColor)
                                )
                                Text(
                                    text = target.label,
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppSettings.AVAILABLE_SWATCHES.forEach { swatch ->
                                    val isChosen = settings.wheelColorsByRoute[target.route] == swatch.argb
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(swatch.color.copy(alpha = if (isChosen) 1f else 0.65f))
                                            .border(
                                                width = if (isChosen) 2.5.dp else 1.dp,
                                                color = if (isChosen) Color.White else Color(0x38FFFFFF),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                settingsStore.setRandomizeWheelColors(false)
                                                settingsStore.setWheelColorForRoute(target.route, swatch.argb)
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            }

            // In-App GitHub Releases Updater Card (only shown in github flavor; compiled out of fdroid)
            if (page == SettingsPage.UPDATES) {
            if (updateManager.isEnabled) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "APP UPDATES",
                                    color = GlassClayTokens.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = "ArbitalStar v${updateManager.currentVersionName}",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                val statusLine = when (val st = updateState) {
                                    is AppUpdateState.Checking -> "Checking GitHub Releases…"
                                    is AppUpdateState.UpToDate -> "Up to date · Checked just now"
                                    is AppUpdateState.Available ->
                                        if (st.waitingForWifi) "v${st.info.versionName} available · Waiting for Wi-Fi"
                                        else "v${st.info.versionName} available (${formatUpdateBytes(st.info.apkSizeBytes)})"
                                    is AppUpdateState.Downloading ->
                                        "Downloading v${st.info.versionName} · ${(st.progress * 100f).toInt()}%"
                                    is AppUpdateState.ReadyToInstall ->
                                        "v${st.info.versionName} verified & ready to install"
                                    is AppUpdateState.NeedsInstallPermission ->
                                        "Allow install permission to finish v${st.info.versionName}"
                                    is AppUpdateState.Installing ->
                                        "Launching Android installer for v${st.info.versionName}…"
                                    is AppUpdateState.Error -> st.message
                                    is AppUpdateState.Idle ->
                                        if (settings.lastUpdateCheckMs > 0L) "GitHub Releases · Auto-check ${settings.updateCheckInterval.label}"
                                        else "Check GitHub Releases for new versions"
                                }
                                val statusColor = when (updateState) {
                                    is AppUpdateState.ReadyToInstall, is AppUpdateState.UpToDate -> IosGlassTokens.Green
                                    is AppUpdateState.Error -> IosGlassTokens.Red
                                    is AppUpdateState.Available, is AppUpdateState.Downloading -> accent
                                    else -> GlassClayTokens.TextSecondary
                                }
                                Text(
                                    text = statusLine,
                                    color = statusColor,
                                    fontSize = 11.5.sp
                                )
                            }

                            when (val st = updateState) {
                                is AppUpdateState.Checking, is AppUpdateState.Installing -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = accent,
                                        strokeWidth = 2.dp
                                    )
                                }
                                is AppUpdateState.ReadyToInstall, is AppUpdateState.NeedsInstallPermission -> {
                                    ClayButton(
                                        onClick = { showUpdateSheet = true },
                                        isAccent = true,
                                        cornerRadius = 999.dp,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Install",
                                            color = com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                is AppUpdateState.Available, is AppUpdateState.Downloading -> {
                                    ClayButton(
                                        onClick = { showUpdateSheet = true },
                                        isAccent = st is AppUpdateState.Available,
                                        isHighlighted = st is AppUpdateState.Downloading,
                                        cornerRadius = 999.dp,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = if (st is AppUpdateState.Available) "View" else "Progress",
                                            color = if (st is AppUpdateState.Available) {
                                                com.sniperoftdm.arbitalstar.ui.theme.adaptiveOnAccentColor(accent)
                                            } else accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                else -> {
                                    ClayButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            updateManager.checkForUpdates(manual = true)
                                        },
                                        isHighlighted = true,
                                        cornerRadius = 999.dp,
                                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Check Now",
                                            color = accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        // Inline progress bar while downloading
                        val dl = updateState as? AppUpdateState.Downloading
                        if (dl != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(dl.progress.coerceAtLeast(0.02f))
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                        }

                        // Auto-Check toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Auto-Check Updates",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Check GitHub Releases in the background when online",
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            ClayToggleSwitch(
                                checked = settings.autoCheckUpdates,
                                onCheckedChange = { enabled ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    settingsStore.setAutoCheckUpdates(enabled)
                                }
                            )
                        }

                        // Customizable check interval (1h / 6h / 12h / 24h / 7d)
                        AnimatedVisibility(
                            visible = settings.autoCheckUpdates,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "CHECK INTERVAL",
                                    color = GlassClayTokens.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.9.sp
                                )
                                val intervals = UpdateCheckInterval.entries
                                if (isLiquidGlass) {
                                    IosSegmentedPill(
                                        labels = intervals.map { it.label },
                                        selectedIndex = intervals.indexOf(settings.updateCheckInterval).coerceAtLeast(0),
                                        onSelect = { idx ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            settingsStore.setUpdateCheckInterval(intervals[idx])
                                        },
                                        height = 38.dp
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        intervals.forEach { interval ->
                                            val selected = settings.updateCheckInterval == interval
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (selected) accent.copy(alpha = 0.20f)
                                                        else Color.White.copy(alpha = 0.06f)
                                                    )
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (selected) accent.copy(alpha = 0.65f)
                                                        else Color.White.copy(alpha = 0.10f),
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        settingsStore.setUpdateCheckInterval(interval)
                                                    }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = interval.label,
                                                    color = if (selected) accent else GlassClayTokens.TextSecondary,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Auto-Download toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Auto-Download APK",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Fetch & verify new releases automatically when found",
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            ClayToggleSwitch(
                                checked = settings.autoDownloadUpdates,
                                onCheckedChange = { enabled ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    settingsStore.setAutoDownloadUpdates(enabled)
                                }
                            )
                        }

                        // Wi-Fi Only sub-toggle
                        AnimatedVisibility(
                            visible = settings.autoDownloadUpdates,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = "Auto-Download on Wi-Fi Only",
                                        color = GlassClayTokens.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Skip mobile data and wait for an unmetered network",
                                        color = GlassClayTokens.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                ClayToggleSwitch(
                                    checked = settings.autoDownloadWifiOnly,
                                    onCheckedChange = { wifiOnly ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        settingsStore.setAutoDownloadWifiOnly(wifiOnly)
                                    }
                                )
                            }
                        }

                        // Auto-Install Prompt toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Auto-Prompt Install",
                                    color = GlassClayTokens.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Open Android installer right after download finishes (off = top pill alert)",
                                    color = GlassClayTokens.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            ClayToggleSwitch(
                                checked = settings.autoInstallUpdates,
                                onCheckedChange = { enabled ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    settingsStore.setAutoInstallUpdates(enabled)
                                }
                            )
                        }
                    }
                }
            }
            }

            // Quick Guide replay card (handy for first-time listeners & demos)
            if (page == SettingsPage.UPDATES) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "3-Step Spatial Quick Guide",
                            color = GlassClayTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Replay the headphones, 3D orb & Stereo A/B intro anytime.",
                            color = GlassClayTokens.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    ClayButton(
                        onClick = { settingsStore.setHasSeenOnboarding(false) },
                        isHighlighted = true,
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Replay",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            }
            }
        }
        }

        CompositionLocalProvider(
            LocalScreenBackdrop provides if (useLocalBackdrop) settingsBackdrop else null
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

        extensionsTab?.let { tab ->
            HrtfExtensionsOverlay(
                initialTab = tab,
                playbackViewModel = playbackViewModel,
                spatialViewModel = null,
                onDismiss = { extensionsTab = null }
            )
        }

        if (showUpdateSheet && updateManager.isEnabled) {
            AppUpdateSheet(
                state = updateState,
                currentVersionName = updateManager.currentVersionName,
                onDownload = { updateManager.startDownload(it) },
                onCancelDownload = { updateManager.cancelDownload() },
                onInstallNow = { updateManager.installReadyUpdate() },
                onRequestInstallPermission = {
                    runCatching {
                        context.startActivity(updateManager.createUnknownSourcesPermissionIntent())
                    }
                },
                onSkipVersion = {
                    updateManager.skipVersion(it)
                    showUpdateSheet = false
                },
                onRetryCheck = { updateManager.checkForUpdates(manual = true) },
                onDismiss = { showUpdateSheet = false }
            )
        }
    }
}

@Composable
private fun ProgressBarStylePreview(
    style: ProgressBarStyle,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val midY = size.height * 0.5f
        val splitX = size.width * 0.58f
        val muted = Color(0x40AEC0D8)

        when (style) {
            ProgressBarStyle.CLASSIC -> {
                val h = 4.dp.toPx()
                val r = CornerRadius(h * 0.5f, h * 0.5f)
                drawRoundRect(muted, Offset(0f, midY - h * 0.5f), Size(size.width, h), r)
                drawRoundRect(accent, Offset(0f, midY - h * 0.5f), Size(splitX, h), r)
                drawCircle(Color.White, 4.dp.toPx(), Offset(splitX, midY))
            }

            ProgressBarStyle.LIQUID_WAVE -> {
                val strokeW = 2.dp.toPx()
                drawLine(muted, Offset(splitX, midY), Offset(size.width, midY), strokeW, StrokeCap.Round)
                val path = Path()
                val steps = 28
                val amp = 4.2.dp.toPx()
                for (i in 0..steps) {
                    val f = i.toFloat() / steps
                    val x = splitX * f
                    val y = midY + sin(f * 3.5f * 2f * PI.toFloat()) * amp * sin(f * PI.toFloat())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, accent, style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(Color.White, 3.6.dp.toPx(), Offset(splitX, midY))
            }

            ProgressBarStyle.STUDIO_METER -> {
                val count = 14
                val step = size.width / count
                val w = step * 0.56f
                val h = 9.dp.toPx()
                for (i in 0 until count) {
                    val cx = (i + 0.5f) * step
                    drawRoundRect(
                        color = if (cx <= splitX) accent else muted,
                        topLeft = Offset(cx - w * 0.5f, midY - h * 0.5f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w * 0.45f, w * 0.45f)
                    )
                }
            }

            ProgressBarStyle.ADAPTIVE_WAVEFORM -> {
                val pattern = floatArrayOf(
                    0.3f, 0.55f, 0.4f, 0.85f, 0.95f, 0.5f, 0.35f, 0.7f, 1.0f,
                    0.75f, 0.45f, 0.6f, 0.9f, 0.65f, 0.4f, 0.75f, 0.5f, 0.3f
                )
                val step = size.width / pattern.size
                val w = step * 0.55f
                val maxH = size.height * 0.48f
                pattern.forEachIndexed { idx, p ->
                    val cx = (idx + 0.5f) * step
                    val hh = maxH * p
                    drawRoundRect(
                        color = if (cx <= splitX) accent else muted,
                        topLeft = Offset(cx - w * 0.5f, midY - hh),
                        size = Size(w, hh * 2f),
                        cornerRadius = CornerRadius(w * 0.5f, w * 0.5f)
                    )
                }
            }
        }
    }
}
