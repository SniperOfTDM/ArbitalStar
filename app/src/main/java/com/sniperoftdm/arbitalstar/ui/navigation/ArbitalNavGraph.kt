package com.sniperoftdm.arbitalstar.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

object ArbitalRoutes {
    const val PLAYER = "player"
    const val WHEEL = "wheel"
    const val LIBRARY = "library"
    const val EQUALIZER = "equalizer"
    const val SPATIAL = "spatial"
    const val SETTINGS = "settings"
    const val TRACK_DETAILS = "track_details"
}

/**
 * Navigation Compose shell implementing the back-stack contract:
 * - Start destination: `player`
 * - Player -> Wheel
 * - Wheel -> selecting Player pops back to `player`; selecting Library/Equalizer/Spatial keeps
 *   `wheel` on the back stack underneath.
 * - Library / Equalizer / Spatial -> Back pops to `wheel`.
 * - Wheel -> Back pops to `player`.
 * - Player -> Back exits app.
 */
@Composable
fun ArbitalNavGraph(
    playerContent: @Composable (
        onOpenWheel: () -> Unit,
        onOpenLibrary: () -> Unit,
        onOpenSettings: () -> Unit,
        onOpenTrackDetails: () -> Unit,
        onOpenArtist: (Long) -> Unit,
        onOpenAlbum: (Long) -> Unit
    ) -> Unit,
    wheelContent: @Composable (onSelectRoute: (String) -> Unit, onReturnToPlayer: () -> Unit) -> Unit,
    libraryContent: @Composable (
        initialArtistId: Long?,
        initialAlbumId: Long?,
        onConsumeDeepLink: () -> Unit,
        onNavigateBack: () -> Unit,
        onOpenPlayer: () -> Unit
    ) -> Unit,
    equalizerContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    spatialContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    settingsContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    trackDetailsContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    navController: NavHostController = rememberNavController()
) {
    var pendingArtistId by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
    var pendingAlbumId by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }

    val returnToPlayer: () -> Unit = {
        navController.popBackStack(ArbitalRoutes.PLAYER, inclusive = false)
    }

    val navigateFromWheel: (String) -> Unit = { route ->
        if (route == ArbitalRoutes.PLAYER) {
            returnToPlayer()
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = ArbitalRoutes.PLAYER,
        modifier = Modifier.fillMaxSize(),
        enterTransition = {
            fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260))
        },
        exitTransition = {
            fadeOut(tween(180))
        },
        popEnterTransition = {
            fadeIn(tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(240))
        },
        popExitTransition = {
            fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(200))
        }
    ) {
        composable(ArbitalRoutes.PLAYER) {
            playerContent(
                {
                    navController.navigate(ArbitalRoutes.WHEEL) {
                        launchSingleTop = true
                    }
                },
                {
                    // Always open Library directly regardless of prior navigation state
                    pendingArtistId = null
                    pendingAlbumId = null
                    navController.navigate(ArbitalRoutes.LIBRARY) {
                        launchSingleTop = true
                    }
                },
                {
                    navController.navigate(ArbitalRoutes.SETTINGS) {
                        launchSingleTop = true
                    }
                },
                {
                    navController.navigate(ArbitalRoutes.TRACK_DETAILS) {
                        launchSingleTop = true
                    }
                },
                { artistId ->
                    pendingAlbumId = null
                    pendingArtistId = artistId
                    navController.navigate(ArbitalRoutes.LIBRARY) {
                        launchSingleTop = true
                    }
                },
                { albumId ->
                    pendingArtistId = null
                    pendingAlbumId = albumId
                    navController.navigate(ArbitalRoutes.LIBRARY) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(ArbitalRoutes.WHEEL) {
            wheelContent(
                navigateFromWheel,
                returnToPlayer
            )
        }

        composable(ArbitalRoutes.LIBRARY) {
            libraryContent(
                pendingArtistId,
                pendingAlbumId,
                {
                    pendingArtistId = null
                    pendingAlbumId = null
                },
                { navController.popBackStack() },
                returnToPlayer
            )
        }

        composable(ArbitalRoutes.EQUALIZER) {
            equalizerContent({ navController.popBackStack() }, returnToPlayer)
        }

        composable(ArbitalRoutes.SPATIAL) {
            spatialContent({ navController.popBackStack() }, returnToPlayer)
        }

        composable(ArbitalRoutes.SETTINGS) {
            settingsContent({ navController.popBackStack() }, returnToPlayer)
        }

        composable(ArbitalRoutes.TRACK_DETAILS) {
            trackDetailsContent({ navController.popBackStack() }, returnToPlayer)
        }
    }
}
