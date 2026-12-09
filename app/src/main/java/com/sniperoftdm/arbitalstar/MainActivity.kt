package com.sniperoftdm.arbitalstar

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sniperoftdm.arbitalstar.ui.navigation.ArbitalNavGraph
import com.sniperoftdm.arbitalstar.ui.theme.GlassClayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            GlassClayTheme {
                ArbitalNavGraph()
            }
        }
    }
}
