package dev.jodie.frogcasino.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF1B5E20),
    primaryContainer = Color(0xFF2E7D32),
    onPrimaryContainer = Color(0xFFA5D6A7),
    secondary = Color(0xFFFFB74D),
    onSecondary = Color(0xFFE65100),
    background = Color(0xFF121411),
    surface = Color(0xFF1C1F1B),
    surfaceVariant = Color(0xFF272C25),
    onBackground = Color(0xFFE2E3DE),
    onSurface = Color(0xFFE2E3DE),
    onSurfaceVariant = Color(0xFFC2C8BC)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF2E7D32),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA5D6A7),
    onPrimaryContainer = Color(0xFF1B5E20),
    secondary = Color(0xFFE65100),
    onSecondary = Color.White,
    background = Color(0xFFF9FAF5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0F2EB),
    onBackground = Color(0xFF191C19),
    onSurface = Color(0xFF191C19),
    onSurfaceVariant = Color(0xFF424940)
)

@Composable
fun FrogCasinoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
