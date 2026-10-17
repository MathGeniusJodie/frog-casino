package dev.jodie.frogcasino

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import dev.jodie.frogcasino.ui.screens.MainScreen
import dev.jodie.frogcasino.ui.theme.FrogCasinoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Without this the system bar icons follow the XML theme, which is always dark, so they
        // vanish against the light colour scheme.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FrogCasinoTheme {
                MainScreen()
            }
        }
    }
}
