package com.sniperoftdm.arbitalstar.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.sniperoftdm.arbitalstar.ui.common.AmbientGradientBackground
import com.sniperoftdm.arbitalstar.ui.common.ClayButton
import com.sniperoftdm.arbitalstar.ui.common.GlassCard
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTokens
import com.sniperoftdm.arbitalstar.ui.theme.LocalArtworkPalette

object ArbitalRoutes {
    const val PLAYER = "player"
    const val WHEEL = "wheel"
    const val LIBRARY = "library"
    const val EQUALIZER = "equalizer"
    const val SPATIAL = "spatial"
}

/**
 * Navigation Compose shell implementing the required back-stack contract:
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
    navController: NavHostController = rememberNavController(),
    playerContent: @Composable (onOpenWheel: () -> Unit, onOpenLibrary: () -> Unit) -> Unit = { onOpenWheel, onOpenLibrary ->
        StubScreen(
            title = "Player",
            subtitle = "Navigation shell ready",
            primaryActionLabel = "Open Wheel",
            onPrimaryAction = onOpenWheel,
            secondaryActionLabel = "Browse Library",
            onSecondaryAction = onOpenLibrary
        )
    },
    wheelContent: @Composable (onSelectRoute: (String) -> Unit, onReturnToPlayer: () -> Unit) -> Unit = { onSelectRoute, onReturnToPlayer ->
        StubWheelScreen(onSelectRoute = onSelectRoute, onReturnToPlayer = onReturnToPlayer)
    },
    libraryContent: @Composable (onNavigateBack: () -> Unit) -> Unit = { onBack ->
        StubScreen(title = "Library", subtitle = "Songs, albums, artists, playlists.", primaryActionLabel = "Back to Wheel", onPrimaryAction = onBack)
    },
    equalizerContent: @Composable (onNavigateBack: () -> Unit) -> Unit = { onBack ->
        StubScreen(title = "Equalizer", subtitle = "5-band native DSP equalizer.", primaryActionLabel = "Back to Wheel", onPrimaryAction = onBack)
    },
    spatialContent: @Composable (onNavigateBack: () -> Unit) -> Unit = { onBack ->
        StubScreen(title = "8D Audio", subtitle = "KEMAR HRTF spatial stage.", primaryActionLabel = "Back to Wheel", onPrimaryAction = onBack)
    }
) {
    val navigateFromWheel: (String) -> Unit = { route ->
        if (route == ArbitalRoutes.PLAYER) {
            navController.popBackStack(ArbitalRoutes.PLAYER, inclusive = false)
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
                    // Keep wheel in back stack when jumping from empty-queue CTA to Library
                    navController.navigate(ArbitalRoutes.WHEEL) {
                        launchSingleTop = true
                    }
                    navController.navigate(ArbitalRoutes.LIBRARY) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(ArbitalRoutes.WHEEL) {
            wheelContent(
                navigateFromWheel,
                { navController.popBackStack(ArbitalRoutes.PLAYER, inclusive = false) }
            )
        }

        composable(ArbitalRoutes.LIBRARY) {
            libraryContent { navController.popBackStack() }
        }

        composable(ArbitalRoutes.EQUALIZER) {
            equalizerContent { navController.popBackStack() }
        }

        composable(ArbitalRoutes.SPATIAL) {
            spatialContent { navController.popBackStack() }
        }
    }
}

@Composable
private fun StubScreen(
    title: String,
    subtitle: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGradientBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = title,
                        color = GlassClayTokens.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        color = GlassClayTokens.TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    ClayButton(onClick = onPrimaryAction, isAccent = true) {
                        Text(
                            text = primaryActionLabel,
                            color = GlassClayTokens.TextOnAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        ClayButton(onClick = onSecondaryAction) {
                            Text(
                                text = secondaryActionLabel,
                                color = GlassClayTokens.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StubWheelScreen(
    onSelectRoute: (String) -> Unit,
    onReturnToPlayer: () -> Unit
) {
    val accent = LocalArtworkPalette.current.accent
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGradientBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Navigation Wheel",
                color = accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            listOf(
                ArbitalRoutes.PLAYER to "Player",
                ArbitalRoutes.LIBRARY to "Library",
                ArbitalRoutes.EQUALIZER to "Equalizer",
                ArbitalRoutes.SPATIAL to "8D Audio"
            ).forEach { (route, label) ->
                ClayButton(
                    onClick = { if (route == ArbitalRoutes.PLAYER) onReturnToPlayer() else onSelectRoute(route) }
                ) {
                    Text(label, color = GlassClayTokens.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
