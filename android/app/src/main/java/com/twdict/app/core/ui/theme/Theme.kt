package com.twdict.app.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Pleco-inspired high-contrast tone colors (accessible in light & dark themes)
object ToneColors {
    val Tone1Light = Color(0xFFD32F2F) // Red
    val Tone2Light = Color(0xFF2E7D32) // Green
    val Tone3Light = Color(0xFF1565C0) // Blue
    val Tone4Light = Color(0xFF6A1B9A) // Purple
    val Tone5Light = Color(0xFF616161) // Neutral gray

    val Tone1Dark = Color(0xFFEF5350)
    val Tone2Dark = Color(0xFF66BB6A)
    val Tone3Dark = Color(0xFF42A5F5)
    val Tone4Dark = Color(0xFFAB47BC)
    val Tone5Dark = Color(0xFFBDBDBD)

    fun colorForTone(tone: Int, isDark: Boolean): Color = when (tone) {
        1 -> if (isDark) Tone1Dark else Tone1Light
        2 -> if (isDark) Tone2Dark else Tone2Light
        3 -> if (isDark) Tone3Dark else Tone3Light
        4 -> if (isDark) Tone4Dark else Tone4Light
        else -> if (isDark) Tone5Dark else Tone5Light
    }
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = Color(0xFF002204),
    secondary = Color(0xFF4E6353),
    surface = Color(0xFFFAFDF9),
    background = Color(0xFFFAFDF9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF00390B),
    primaryContainer = Color(0xFF005313),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFB5CCB9),
    surface = Color(0xFF121412),
    background = Color(0xFF121412),
)

@Composable
fun TwDictTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content,
    )
}
