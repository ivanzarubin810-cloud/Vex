package io.vex.recorder.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColors = darkColorScheme(
    primary = VexPrimary,
    onPrimary = VexOnPrimary,
    primaryContainer = VexPrimaryContainer,
    onPrimaryContainer = VexOnPrimaryContainer,
    secondary = VexSecondary,
    onSecondary = VexOnSecondary,
    background = VexBackground,
    surface = VexSurface,
    onSurface = VexOnSurface,
    surfaceVariant = VexSurfaceVariant,
    onSurfaceVariant = VexOnSurfaceVariant,
    error = VexError
)

private val LightColors = lightColorScheme(
    primary = Color_LightPrimary,
    onPrimary = Color_LightOnPrimary,
    background = Color_LightBackground,
    surface = Color_LightSurface,
    onSurface = Color_LightOnSurface
)

@Composable
fun VexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
