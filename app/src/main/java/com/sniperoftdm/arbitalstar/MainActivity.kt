// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.sniperoftdm.arbitalstar.app.AppUpdateState
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.AppUpdateSheet
import com.sniperoftdm.arbitalstar.ui.common.DynamicIslandPill
import com.sniperoftdm.arbitalstar.ui.common.FirstRunGuideOverlay
import com.sniperoftdm.arbitalstar.ui.common.UpdateStatusBanner
import com.sniperoftdm.arbitalstar.ui.details.TrackDetailsScreen
import com.sniperoftdm.arbitalstar.ui.equalizer.EqualizerScreen
import com.sniperoftdm.arbitalstar.ui.export.ExportRenderScreen
import com.sniperoftdm.arbitalstar.ui.library.LibraryScreen
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalNavGraph
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalRoutes
import com.sniperoftdm.arbitalstar.ui.navigation.FloatingGlassNavPill
import com.sniperoftdm.arbitalstar.ui.permission.AudioPermissionGate
import com.sniperoftdm.arbitalstar.ui.player.PlayerScreen
import com.sniperoftdm.arbitalstar.ui.settings.SettingsScreen
import com.sniperoftdm.arbitalstar.ui.spatial.ExtensionHubTab
import com.sniperoftdm.arbitalstar.ui.spatial.HrtfExtensionsOverlay
import com.sniperoftdm.arbitalstar.ui.spatial.SpatialScreen
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTheme
import com.sniperoftdm.arbitalstar.ui.theme.IosGlassTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalFullScreenOverlayCallback
import com.sniperoftdm.arbitalstar.ui.viewmodel.EqViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibraryViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import com.sniperoftdm.arbitalstar.ui.wheel.WheelScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val appContainer
        get() = (application as ArbitalStarApp).container

    private val playbackViewModel: PlaybackViewModel by viewModels {
        appContainer.viewModelFactory
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional notification permission for lockscreen media controls */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            val activityPrefs = getPreferences(MODE_PRIVATE)
            val alreadyAskedNotif = activityPrefs.getBoolean("asked_post_notifications", false)
            if (!granted && !alreadyAskedNotif) {
                activityPrefs.edit().putBoolean("asked_post_notifications", true).apply()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val currentArtwork by playbackViewModel.currentArtwork.collectAsStateWithLifecycle()
            val appSettings by playbackViewModel.appSettings.collectAsStateWithLifecycle()
            val outputDeviceType by appContainer.spatialEngine.outputDeviceType.collectAsStateWithLifecycle()
            val isHrtfEnabled by playbackViewModel.isHrtfEnabled.collectAsStateWithLifecycle()
            val updateState by appContainer.updateManager.state.collectAsStateWithLifecycle()
            val updateBannerDismissed by appContainer.updateManager.bannerDismissed.collectAsStateWithLifecycle()
            var onboardingExtensionTab by remember { mutableStateOf<ExtensionHubTab?>(null) }
            var childOverlayOpen by remember { mutableStateOf(false) }
            var showUpdateSheet by remember { mutableStateOf(false) }

            val isLiquidGlass = appSettings.uiThemeStyle == UiThemeStyle.LIQUID_GLASS
            val showFloatingPillBar = isLiquidGlass && appSettings.liquidGlassNavStyle == LiquidGlassNavStyle.GLASS_PILL_BAR
            val rootBackdrop = rememberLayerBackdrop()
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            val pillVisibleOnRoute = showFloatingPillBar &&
                onboardingExtensionTab == null &&
                !childOverlayOpen &&
                !showUpdateSheet &&
                appSettings.hasSeenOnboarding &&
                currentRoute in setOf(
                    ArbitalRoutes.PLAYER,
                    ArbitalRoutes.LIBRARY,
                    ArbitalRoutes.SPATIAL,
                    ArbitalRoutes.EQUALIZER,
                    ArbitalRoutes.SETTINGS
                )

            // Periodic in-app GitHub Releases auto-check (github flavor only; no-op on fdroid)
            LaunchedEffect(appSettings.autoCheckUpdates, appSettings.updateCheckInterval) {
                if (appContainer.updateManager.isEnabled && appSettings.autoCheckUpdates) {
                    delay(1800L)
                    while (true) {
                        appContainer.updateManager.checkForUpdates(manual = false)
                        delay(appSettings.updateCheckInterval.intervalMs)
                    }
                }
            }

            var promptedInstallPermVersion by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(updateState) {
                val s = updateState
                if (s is AppUpdateState.NeedsInstallPermission && promptedInstallPermVersion != s.info.versionName) {
                    promptedInstallPermVersion = s.info.versionName
                    showUpdateSheet = true
                }
            }

            // Optional in-app Dynamic Island Pill feedback for Liquid Glass mode
            var islandText by remember { mutableStateOf("") }
            var islandColor by remember { mutableStateOf(IosGlassTokens.Green) }
            var islandVisible by remember { mutableStateOf(false) }
            var islandBootstrapped by remember { mutableStateOf(false) }
            var islandTriggerNonce by remember { mutableStateOf(0) }

            LaunchedEffect(
                isHrtfEnabled,
                appSettings.activeExternalHrtfName,
                outputDeviceType,
                appSettings.uiThemeStyle
            ) {
                if (!islandBootstrapped) {
                    islandBootstrapped = true
                    return@LaunchedEffect
                }
                if (appSettings.uiThemeStyle == UiThemeStyle.LIQUID_GLASS && appSettings.liquidGlassIslandPill) {
                    val hrtfLabel = appSettings.activeExternalHrtfName ?: "MIT KEMAR"
                    islandText = when {
                        isHrtfEnabled -> "8D Live · $hrtfLabel"
                        outputDeviceType.isHeadphones -> "Headphones · Stereo"
                        else -> "Stereo Output"
                    }
                    islandColor = if (isHrtfEnabled) IosGlassTokens.Green else IosGlassTokens.Blue
                    islandTriggerNonce++
                }
            }
            LaunchedEffect(islandTriggerNonce) {
                if (islandTriggerNonce > 0) {
                    islandVisible = true
                    delay(2600L)
                    islandVisible = false
                }
            }

            GlassClayTheme(
                artworkPalette = currentArtwork.palette,
                uiThemeStyle = appSettings.uiThemeStyle,
                liquidGlassAccentMode = appSettings.liquidGlassAccentMode,
                liquidGlassNavStyle = appSettings.liquidGlassNavStyle,
                liquidGlassIslandPill = appSettings.liquidGlassIslandPill,
                reducedGlassEffects = appSettings.reducedGlassEffects
            ) {
                AudioPermissionGate(
                    onPermissionGranted = { playbackViewModel.onPermissionGranted() },
                    onContinueLimited = { playbackViewModel.onPermissionGranted() },
                    onPickSelectedAudioUris = { uris -> playbackViewModel.playPickedAudioUris(this@MainActivity, uris) }
                ) {
                    CompositionLocalProvider(
                        LocalFullScreenOverlayCallback provides { open -> childOverlayOpen = open }
                    ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    val useRootBackdrop = pillVisibleOnRoute && !appSettings.reducedGlassEffects
                    // Screen content recorded into rootBackdrop ONLY when sibling FloatingGlassNavPill is visible and full glass effects are enabled
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (useRootBackdrop) Modifier.layerBackdrop(rootBackdrop) else Modifier)
                    ) {
                    ArbitalNavGraph(
                        navController = navController,
                        playerContent = { onOpenWheel, onOpenLibrary, onOpenSettings, onOpenTrackDetails, onOpenArtist, onOpenAlbum ->
                            PlayerScreen(
                                playbackViewModel = playbackViewModel,
                                onOpenWheel = onOpenWheel,
                                onOpenLibrary = onOpenLibrary,
                                onOpenSettings = onOpenSettings,
                                onOpenTrackDetails = onOpenTrackDetails,
                                onOpenArtist = onOpenArtist,
                                onOpenAlbum = onOpenAlbum
                            )
                        },
                        wheelContent = { onSelectRoute, onReturnToPlayer ->
                            WheelScreen(
                                playbackViewModel = playbackViewModel,
                                onSelectRoute = onSelectRoute,
                                onReturnToPlayer = onReturnToPlayer
                            )
                        },
                        libraryContent = { initialArtistId, initialAlbumId, onConsumeDeepLink, onBack, onOpenPlayer ->
                            val libraryViewModel: LibraryViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            LibraryScreen(
                                libraryViewModel = libraryViewModel,
                                playbackViewModel = playbackViewModel,
                                initialArtistId = initialArtistId,
                                initialAlbumId = initialAlbumId,
                                onConsumeDeepLink = onConsumeDeepLink,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer
                            )
                        },
                        equalizerContent = { onBack, onOpenPlayer ->
                            val eqViewModel: EqViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            EqualizerScreen(
                                eqViewModel = eqViewModel,
                                playbackViewModel = playbackViewModel,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer
                            )
                        },
                        spatialContent = { onBack, onOpenPlayer ->
                            val spatialViewModel: SpatialViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            SpatialScreen(
                                spatialViewModel = spatialViewModel,
                                playbackViewModel = playbackViewModel,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer
                            )
                        },
                        settingsContent = { onBack, onOpenPlayer ->
                            SettingsScreen(
                                playbackViewModel = playbackViewModel,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer
                            )
                        },
                        trackDetailsContent = { onBack, onOpenPlayer, onOpenExportRender ->
                            TrackDetailsScreen(
                                playbackViewModel = playbackViewModel,
                                exportService = appContainer.offlineExportService,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer,
                                onOpenCustomExport = onOpenExportRender
                            )
                        },
                        exportRenderContent = { onBack ->
                            ExportRenderScreen(
                                playbackViewModel = playbackViewModel,
                                exportService = appContainer.offlineExportService,
                                onNavigateBack = onBack
                            )
                        }
                    )
                    }

                    if (pillVisibleOnRoute) {
                        val lastPillNavMs = remember { longArrayOf(0L) }
                        FloatingGlassNavPill(
                            currentRoute = currentRoute,
                            backdrop = if (useRootBackdrop) rootBackdrop else null,
                            onSelectRoute = { target ->
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastPillNavMs[0] < 320L) return@FloatingGlassNavPill
                                lastPillNavMs[0] = now
                                if (target == ArbitalRoutes.PLAYER) {
                                    navController.popBackStack(ArbitalRoutes.PLAYER, inclusive = false)
                                } else {
                                    navController.navigate(target) {
                                        popUpTo(ArbitalRoutes.PLAYER) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    if (appContainer.updateManager.isEnabled && !islandVisible && !showUpdateSheet) {
                        UpdateStatusBanner(
                            state = updateState,
                            dismissed = updateBannerDismissed,
                            onOpenSheet = { showUpdateSheet = true },
                            onDismiss = { appContainer.updateManager.dismissBanner() },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 6.dp, start = 16.dp, end = 16.dp)
                        )
                    }

                    if (isLiquidGlass && appSettings.liquidGlassIslandPill) {
                        DynamicIslandPill(
                            visible = islandVisible,
                            text = islandText,
                            accentColor = islandColor,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 6.dp)
                        )
                    }

                    if (showUpdateSheet && appContainer.updateManager.isEnabled) {
                        BackHandler(onBack = { showUpdateSheet = false })
                        AppUpdateSheet(
                            state = updateState,
                            currentVersionName = appContainer.updateManager.currentVersionName,
                            onDownload = { appContainer.updateManager.startDownload(it) },
                            onCancelDownload = { appContainer.updateManager.cancelDownload() },
                            onInstallNow = { appContainer.updateManager.installReadyUpdate() },
                            onRequestInstallPermission = {
                                runCatching {
                                    startActivity(appContainer.updateManager.createUnknownSourcesPermissionIntent())
                                }
                            },
                            onSkipVersion = {
                                appContainer.updateManager.skipVersion(it)
                                showUpdateSheet = false
                            },
                            onRetryCheck = { appContainer.updateManager.checkForUpdates(manual = true) },
                            onDismiss = { showUpdateSheet = false }
                        )
                    }

                    if (!appSettings.hasSeenOnboarding) {
                        FirstRunGuideOverlay(
                            outputDeviceType = outputDeviceType,
                            onFinish = { appContainer.settingsStore.setHasSeenOnboarding(true) },
                            onLaunchBlindWizard = {
                                appContainer.settingsStore.setHasSeenOnboarding(true)
                                onboardingExtensionTab = ExtensionHubTab.BLIND_WIZARD
                            }
                        )
                    }

                    onboardingExtensionTab?.let { tab ->
                        HrtfExtensionsOverlay(
                            initialTab = tab,
                            playbackViewModel = playbackViewModel,
                            spatialViewModel = null,
                            onDismiss = { onboardingExtensionTab = null }
                        )
                    }
                    }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.updateManager.resumePendingInstallIfPermitted()
    }

    override fun onPause() {
        super.onPause()
        appContainer.settingsStore.flushSync()
    }

    override fun onStop() {
        super.onStop()
        appContainer.settingsStore.flushSync()
        playbackViewModel.savePositionNow()
    }
}
