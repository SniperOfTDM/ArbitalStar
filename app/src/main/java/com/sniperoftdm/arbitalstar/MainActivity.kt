package com.sniperoftdm.arbitalstar

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sniperoftdm.arbitalstar.ui.equalizer.EqualizerScreen
import com.sniperoftdm.arbitalstar.ui.library.LibraryScreen
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalNavGraph
import com.sniperoftdm.arbitalstar.ui.permission.AudioPermissionGate
import com.sniperoftdm.arbitalstar.ui.player.PlayerScreen
import com.sniperoftdm.arbitalstar.ui.spatial.SpatialScreen
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTheme
import com.sniperoftdm.arbitalstar.ui.viewmodel.EqViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.LibraryViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.PlaybackViewModel
import com.sniperoftdm.arbitalstar.ui.viewmodel.SpatialViewModel
import com.sniperoftdm.arbitalstar.ui.wheel.WheelScreen

class MainActivity : ComponentActivity() {

    private val appContainer
        get() = (application as ArbitalStarApp).container

    private val playbackViewModel: PlaybackViewModel by viewModels {
        appContainer.viewModelFactory
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val currentArtwork by playbackViewModel.currentArtwork.collectAsStateWithLifecycle()

            GlassClayTheme(artworkPalette = currentArtwork.palette) {
                AudioPermissionGate(
                    onPermissionGranted = { playbackViewModel.onPermissionGranted() }
                ) {
                    ArbitalNavGraph(
                        playerContent = { onOpenWheel, onOpenLibrary ->
                            PlayerScreen(
                                playbackViewModel = playbackViewModel,
                                onOpenWheel = onOpenWheel,
                                onOpenLibrary = onOpenLibrary
                            )
                        },
                        wheelContent = { onSelectRoute, onReturnToPlayer ->
                            WheelScreen(
                                playbackViewModel = playbackViewModel,
                                onSelectRoute = onSelectRoute,
                                onReturnToPlayer = onReturnToPlayer
                            )
                        },
                        libraryContent = { _ ->
                            val libraryViewModel: LibraryViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            LibraryScreen(
                                libraryViewModel = libraryViewModel,
                                playbackViewModel = playbackViewModel
                            )
                        },
                        equalizerContent = { _ ->
                            val eqViewModel: EqViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            EqualizerScreen(eqViewModel = eqViewModel)
                        },
                        spatialContent = { _ ->
                            val spatialViewModel: SpatialViewModel = viewModel(
                                factory = appContainer.viewModelFactory
                            )
                            SpatialScreen(spatialViewModel = spatialViewModel)
                        }
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        playbackViewModel.savePositionNow()
    }
}
