// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.AppIcons
import com.sniperoftdm.arbitalstar.ui.common.AppUpdateSheet
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.MiniPlayerBar
import com.sniperoftdm.arbitalstar.ui.common.formatDurationMs
import com.sniperoftdm.arbitalstar.ui.settings.components.AppUpdatesCallbacks
import com.sniperoftdm.arbitalstar.ui.settings.components.AppUpdatesCard
import com.sniperoftdm.arbitalstar.ui.settings.components.AppearanceSettingsState
import com.sniperoftdm.arbitalstar.ui.settings.components.AudioQualityBadgeCard
import com.sniperoftdm.arbitalstar.ui.settings.components.BatchAutoLyricsCard
import com.sniperoftdm.arbitalstar.ui.settings.components.BatchAutoWaveformsCard
import com.sniperoftdm.arbitalstar.ui.settings.components.HideShortClipsCard
import com.sniperoftdm.arbitalstar.ui.settings.components.HrtfModelStatusCard
import com.sniperoftdm.arbitalstar.ui.settings.components.ProgressBarStyleCard
import com.sniperoftdm.arbitalstar.ui.settings.components.SleepTimerCard
import com.sniperoftdm.arbitalstar.ui.settings.components.SpatialQuickGuideReplayCard
import com.sniperoftdm.arbitalstar.ui.settings.components.UiStyleAppearanceCard
import com.sniperoftdm.arbitalstar.ui.settings.components.WheelColorsCard
import com.sniperoftdm.arbitalstar.ui.spatial.ExtensionHubTab
import com.sniperoftdm.arbitalstar.ui.spatial.HrtfExtensionsOverlay
import com.sniperoftdm.arbitalstar.ui.theme.ArbitalDisplayFont
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette
import com.sniperoftdm.arbitalstar.ui.theme.LocalFullScreenOverlayCallback
import com.sniperoftdm.arbitalstar.ui.theme.LocalScreenBackdrop
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import kotlin.math.abs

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
    val showDemoPrompt by playbackViewModel.showDemoPrompt.collectAsStateWithLifecycle()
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
    var page by rememberSaveable { mutableStateOf(SettingsPage.HUB) }
    val pageScroll = rememberScrollState()
    BackHandler(enabled = page != SettingsPage.HUB) { page = SettingsPage.HUB }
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

    DisposableEffect(extensionsTab != null || showUpdateSheet) {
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
                            fontFamily = ArbitalDisplayFont,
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
                    when (page) {
                        SettingsPage.HUB -> {
                            val balanceText = when {
                                abs(audioBalance) < 0.02f -> "Center"
                                audioBalance < 0f -> "L ${(abs(audioBalance) * 100).toInt()}%"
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

                        SettingsPage.LOOK -> {
                            UiStyleAppearanceCard(
                                state = AppearanceSettingsState(
                                    uiThemeStyle = settings.uiThemeStyle,
                                    liquidGlassAccentMode = settings.liquidGlassAccentMode,
                                    liquidGlassNavStyle = settings.liquidGlassNavStyle,
                                    liquidGlassIslandPill = settings.liquidGlassIslandPill,
                                    reducedGlassEffects = settings.reducedGlassEffects
                                ),
                                onSelectThemeStyle = { settingsStore.setUiThemeStyle(it) },
                                onSelectAccentMode = { settingsStore.setLiquidGlassAccentMode(it) },
                                onSelectNavStyle = { settingsStore.setLiquidGlassNavStyle(it) },
                                onToggleIslandPill = { settingsStore.setLiquidGlassIslandPill(it) },
                                onToggleReducedGlass = { settingsStore.setReducedGlassEffects(it) }
                            )
                            ProgressBarStyleCard(
                                selectedStyle = settings.progressBarStyle,
                                accent = accent,
                                onSelectStyle = { playbackViewModel.setProgressBarStyle(it) }
                            )
                            AudioQualityBadgeCard(
                                showAudioQualityBadge = settings.showAudioQualityBadge,
                                onToggleShowBadge = { settingsStore.setShowAudioQualityBadge(it) }
                            )
                            if (!hasBottomPillBar) {
                                WheelColorsCard(
                                    settings = settings,
                                    onSetRandomizeWheelColors = { settingsStore.setRandomizeWheelColors(it) },
                                    onShuffleWheelPalette = { settingsStore.shuffleWheelPalette() },
                                    onResetWheelColors = { settingsStore.resetWheelColors() },
                                    onSelectRouteColor = { route, argb ->
                                        settingsStore.setRandomizeWheelColors(false)
                                        settingsStore.setWheelColorForRoute(route, argb)
                                    }
                                )
                            }
                        }

                        SettingsPage.SOUND -> {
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
                                onReset = { playbackViewModel.resetSoundTuning() },
                                targetLufs = settings.targetLufs,
                                dynamicLoudnessEnabled = settings.dynamicLoudnessEnabled,
                                dynamicEqEnabled = settings.dynamicEqEnabled,
                                wsolaVarispeedEnabled = settings.wsolaVarispeedEnabled,
                                loudnessTelemetry = playbackViewModel.getDspTelemetry(),
                                onTargetLufsChange = { playbackViewModel.setTargetLufs(it) },
                                onDynamicLoudnessChange = { playbackViewModel.setDynamicLoudnessEnabled(it) },
                                onDynamicEqChange = { playbackViewModel.setDynamicEqEnabled(it) },
                                onWsolaVarispeedChange = { playbackViewModel.setWsolaVarispeedEnabled(it) },
                                gaplessCrossfadeMs = settings.gaplessCrossfadeMs,
                                hrtfLongCrossfadeEnabled = settings.hrtfLongCrossfadeEnabled,
                                onGaplessCrossfadeMsChange = { playbackViewModel.setGaplessCrossfadeMs(it) },
                                onHrtfLongCrossfadeChange = { playbackViewModel.setHrtfLongCrossfadeEnabled(it) }
                            )
                        }

                        SettingsPage.HRTF -> {
                            HrtfModelStatusCard(
                                activeExternalHrtfName = settings.activeExternalHrtfName,
                                accent = accent,
                                onResetToKemar = { playbackViewModel.useBuiltInKemarHrtf() },
                                onOpenExtensionsTab = { extensionsTab = it }
                            )
                        }

                        SettingsPage.LIBRARY -> {
                            BatchAutoLyricsCard(
                                batchLyrics = batchLyrics,
                                accent = accent,
                                onStart = { playbackViewModel.startBatchAutoFetchLyrics() },
                                onCancel = { playbackViewModel.cancelBatchAutoFetchLyrics() }
                            )
                            BatchAutoWaveformsCard(
                                batchWaveforms = batchWaveforms,
                                accent = accent,
                                onStart = { playbackViewModel.startBatchParseWaveforms() },
                                onCancel = { playbackViewModel.cancelBatchParseWaveforms() },
                                onClearSaved = { playbackViewModel.clearSavedWaveforms() }
                            )
                            HideShortClipsCard(
                                minTrackDurationSec = settings.minTrackDurationSec,
                                accent = accent,
                                onSelectMinDurationSec = { settingsStore.setMinTrackDurationSec(it) }
                            )
                        }

                        SettingsPage.SLEEP -> {
                            SleepTimerCard(
                                sleepTimer = sleepTimer,
                                accent = accent,
                                onStartMinutes = { playbackViewModel.startSleepTimer(it) },
                                onSetEndOfTrack = { playbackViewModel.setSleepTimerEndOfTrack() },
                                onSetFadeOut = { playbackViewModel.setSleepTimerFadeOut(it) },
                                onCancel = { playbackViewModel.cancelSleepTimer() }
                            )
                        }

                        SettingsPage.UPDATES -> {
                            if (updateManager.isEnabled) {
                                AppUpdatesCard(
                                    currentVersionName = updateManager.currentVersionName,
                                    updateState = updateState,
                                    settings = settings,
                                    isLiquidGlass = isLiquidGlass,
                                    accent = accent,
                                    callbacks = remember(updateManager, settingsStore) {
                                        AppUpdatesCallbacks(
                                            onOpenUpdateSheet = { showUpdateSheet = true },
                                            onCheckNow = { updateManager.checkForUpdates(manual = true) },
                                            onSetAutoCheck = { settingsStore.setAutoCheckUpdates(it) },
                                            onSetCheckInterval = { settingsStore.setUpdateCheckInterval(it) },
                                            onSetAutoDownload = { settingsStore.setAutoDownloadUpdates(it) },
                                            onSetAutoDownloadWifiOnly = { settingsStore.setAutoDownloadWifiOnly(it) },
                                            onSetAutoInstall = { settingsStore.setAutoInstallUpdates(it) }
                                        )
                                    }
                                )
                            }
                            SpatialQuickGuideReplayCard(
                                accent = accent,
                                onReplayGuide = { settingsStore.setHasSeenOnboarding(false) }
                            )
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
                showDemoPrompt = showDemoPrompt,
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
