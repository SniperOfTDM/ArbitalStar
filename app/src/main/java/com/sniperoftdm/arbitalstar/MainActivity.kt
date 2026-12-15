package com.sniperoftdm.arbitalstar

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import com.sniperoftdm.arbitalstar.ui.common.DynamicIslandPill
import com.sniperoftdm.arbitalstar.ui.common.FirstRunGuideOverlay
import com.sniperoftdm.arbitalstar.ui.details.TrackDetailsScreen
import com.sniperoftdm.arbitalstar.ui.equalizer.EqualizerScreen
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
            if (!granted) {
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
            var onboardingExtensionTab by remember { mutableStateOf<ExtensionHubTab?>(null) }
            var childOverlayOpen by remember { mutableStateOf(false) }

            val isLiquidGlass = appSettings.uiThemeStyle == UiThemeStyle.LIQUID_GLASS
            val showFloatingPillBar = isLiquidGlass && appSettings.liquidGlassNavStyle == LiquidGlassNavStyle.GLASS_PILL_BAR
            val rootBackdrop = rememberLayerBackdrop()
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            val pillVisibleOnRoute = showFloatingPillBar &&
                onboardingExtensionTab == null &&
                !childOverlayOpen &&
                appSettings.hasSeenOnboarding &&
                currentRoute in setOf(
                    ArbitalRoutes.PLAYER,
                    ArbitalRoutes.LIBRARY,
                    ArbitalRoutes.SPATIAL,
                    ArbitalRoutes.EQUALIZER,
                    ArbitalRoutes.SETTINGS
                )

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
                liquidGlassIslandPill = appSettings.liquidGlassIslandPill
            ) {
                AudioPermissionGate(
                    onPermissionGranted = { playbackViewModel.onPermissionGranted() }
                ) {
                    CompositionLocalProvider(
                        LocalFullScreenOverlayCallback provides { open -> childOverlayOpen = open }
                    ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    // Screen content recorded into rootBackdrop ONLY when sibling FloatingGlassNavPill is visible
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (pillVisibleOnRoute) Modifier.layerBackdrop(rootBackdrop) else Modifier)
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
                        trackDetailsContent = { onBack, onOpenPlayer ->
                            TrackDetailsScreen(
                                playbackViewModel = playbackViewModel,
                                onNavigateBack = onBack,
                                onOpenPlayer = onOpenPlayer
                            )
                        }
                    )
                    }

                    if (pillVisibleOnRoute) {
                        FloatingGlassNavPill(
                            currentRoute = currentRoute,
                            backdrop = rootBackdrop,
                            onSelectRoute = { target ->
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

    override fun onStop() {
        super.onStop()
        playbackViewModel.savePositionNow()
    }
}
