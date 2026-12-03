package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = PulsePrimaryDark,
    onPrimary = PulseOnPrimaryDark,
    primaryContainer = PulsePrimaryContainerDark,
    onPrimaryContainer = PulseOnPrimaryContainerDark,
    secondary = PulseSecondaryDark,
    onSecondary = PulseOnSecondaryDark,
    secondaryContainer = PulseSecondaryContainerDark,
    tertiary = PulseTertiaryDark,
    background = PulseBackgroundDark,
    onBackground = Color(0xFFF1F5F9),
    surface = PulseSurfaceDark,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = PulseSurfaceVariantDark,
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLow = Color(0xFF0D141D),
    surfaceContainer = PulseSurfaceContainerDark,
    surfaceContainerHigh = Color(0xFF1B2736),
    outline = PulseOutlineDark,
    outlineVariant = PulseOutlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = PulsePrimaryLight,
    onPrimary = PulseOnPrimaryLight,
    primaryContainer = PulsePrimaryContainerLight,
    onPrimaryContainer = PulseOnPrimaryContainerLight,
    secondary = PulseSecondaryLight,
    onSecondary = PulseOnSecondaryLight,
    secondaryContainer = PulseSecondaryContainerLight,
    tertiary = PulseTertiaryLight,
    background = PulseBackgroundLight,
    onBackground = Color(0xFF0F172A),
    surface = PulseSurfaceLight,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = PulseSurfaceVariantLight,
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = PulseSurfaceContainerLight,
    surfaceContainerHigh = Color(0xFFE9EFF5),
    outline = PulseOutlineLight,
    outlineVariant = PulseOutlineVariantLight
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    circadianEnabled: Boolean = true,
    circadianMode: CircadianMode = CircadianMode.AUTO,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val circadianMood = rememberCircadianMood(
        enabled = circadianEnabled,
        isDarkTheme = darkTheme,
        modeOverride = circadianMode
    )

    CompositionLocalProvider(
        LocalAmbientUiSettings provides AmbientUiSettings(
            circadianEnabled = circadianEnabled,
            circadianMode = circadianMode,
            hapticsEnabled = hapticsEnabled,
            isDarkTheme = darkTheme,
            circadianMood = circadianMood
        )
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
