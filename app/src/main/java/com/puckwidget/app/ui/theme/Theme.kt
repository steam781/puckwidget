package com.puckwidget.app.ui.theme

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

val NordicLightColorScheme = lightColorScheme(
    primary = Color(0xFF005A8D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCEE5FF),
    onPrimaryContainer = Color(0xFF001D33),
    secondary = Color(0xFF4F6174),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2E5FB),
    onSecondaryContainer = Color(0xFF0B1D2E),
    tertiary = Color(0xFF8C5A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA8),
    onTertiaryContainer = Color(0xFF2D1A00),
    background = Color(0xFFF7FAFF),
    onBackground = Color(0xFF171C22),
    surface = Color(0xFFF7FAFF),
    onSurface = Color(0xFF171C22),
    surfaceVariant = Color(0xFFDFE7F0),
    onSurfaceVariant = Color(0xFF424B54),
    outline = Color(0xFF727C87),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val NordicDarkColorScheme = darkColorScheme(
    primary = Color(0xFF94CCFF),
    onPrimary = Color(0xFF003352),
    primaryContainer = Color(0xFF004A75),
    onPrimaryContainer = Color(0xFFCEE5FF),
    secondary = Color(0xFFB6C9DE),
    onSecondary = Color(0xFF213243),
    secondaryContainer = Color(0xFF38495B),
    onSecondaryContainer = Color(0xFFD2E5FB),
    tertiary = Color(0xFFFFB94D),
    onTertiary = Color(0xFF4A2E00),
    tertiaryContainer = Color(0xFF694300),
    onTertiaryContainer = Color(0xFFFFDEA8),
    background = Color(0xFF0E141B),
    onBackground = Color(0xFFE1E8F0),
    surface = Color(0xFF111821),
    onSurface = Color(0xFFE1E8F0),
    surfaceVariant = Color(0xFF232E3B),
    onSurfaceVariant = Color(0xFFB7C4D3),
    outline = Color(0xFF6E7C8B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

// Semantic sports colors for playoff/relegation zones and live badges
val ZonePlayoffColor = Color(0xFF16A34A)
val ZonePlayInColor = Color(0xFFD97706)
val ZoneRelegationColor = Color(0xFFDC2626)
val LivePulseColor = Color(0xFFEF4444)

@Composable
fun PuckWidgetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NordicDarkColorScheme
        else -> NordicLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
