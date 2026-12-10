package com.sniperoftdm.arbitalstar.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
        onOpenEqualizer: () -> Unit,
        onOpenSpatial: () -> Unit
    ) -> Unit,
    wheelContent: @Composable (onSelectRoute: (String) -> Unit, onReturnToPlayer: () -> Unit) -> Unit,
    libraryContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    equalizerContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    spatialContent: @Composable (onNavigateBack: () -> Unit, onOpenPlayer: () -> Unit) -> Unit,
    navController: NavHostController = rememberNavController()
) {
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
                    navController.navigate(ArbitalRoutes.WHEEL) {
                        launchSingleTop = true
                    }
                    navController.navigate(ArbitalRoutes.LIBRARY) {
                        launchSingleTop = true
                    }
                },
                {
                    navController.navigate(ArbitalRoutes.EQUALIZER) {
                        launchSingleTop = true
                    }
                },
                {
                    navController.navigate(ArbitalRoutes.SPATIAL) {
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
            libraryContent({ navController.popBackStack() }, returnToPlayer)
        }

        composable(ArbitalRoutes.EQUALIZER) {
            equalizerContent({ navController.popBackStack() }, returnToPlayer)
        }

        composable(ArbitalRoutes.SPATIAL) {
            spatialContent({ navController.popBackStack() }, returnToPlayer)
        }
    }
}
