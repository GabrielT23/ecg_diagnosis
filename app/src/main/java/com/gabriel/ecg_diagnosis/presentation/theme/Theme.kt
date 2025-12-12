package com.gabriel.ecg_diagnosis.presentation.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Fallback light/dark color schemes
private val LightColors = lightColorScheme(
    primary = Green60,
    onPrimary = OnPrimary,
    surface = Surface,
    onSurface = OnSurface,
    background = White,
    onBackground = OnSurface,
    error = Error,
)

private val DarkColors = darkColorScheme(
    primary = Green90,
    onPrimary = OnPrimary,
    surface = Color(0xFF0B1F17),
    onSurface = White,
    background = Color(0xFF021006),
    onBackground = White,
    error = Error
)

/**
 * Use este tema em todas as telas do app.
 * Example:
 * setContent { EcgDiagnosisTheme { MyAppNavHost() } }
 */
@Composable
fun EcgDiagnosisTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = androidx.compose.material3.Typography(), // pode substituir por sua tipografia
        content = content
    )
}
