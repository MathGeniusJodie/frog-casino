package dev.jodie.frogcasino

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import dev.jodie.frogcasino.ui.screens.AppRoot
import dev.jodie.frogcasino.ui.theme.FrogCasinoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Without this the system bar icons follow the XML theme, which is always dark, so they
        // vanish against the light colour scheme.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The app is meant to sit open like a dashboard while tasks get done, so the screen stays on.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            FrogCasinoTheme {
                AppRoot()
            }
        }
    }
}
