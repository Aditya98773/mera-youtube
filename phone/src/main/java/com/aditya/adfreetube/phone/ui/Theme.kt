package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.aditya.adfreetube.phone.PhoneSettings

val BrandRed = Color(0xFFFF3030)
val BrandDark = Color(0xFF101010)

private val Dark = darkColorScheme(
    primary = BrandRed,
    onPrimary = Color.White,
    secondary = Color(0xFFDDDDDD),
    background = BrandDark,
    onBackground = Color.White,
    surface = BrandDark,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF272727),
    onSurfaceVariant = Color(0xFFAAAAAA),
    surfaceContainer = Color(0xFF1A1A1A),
    surfaceContainerHigh = Color(0xFF212121),
    outline = Color(0xFF3A3A3A),
)

private val Light = lightColorScheme(
    primary = BrandRed,
    onPrimary = Color.White,
    secondary = Color(0xFF333333),
    background = Color.White,
    onBackground = Color(0xFF0F0F0F),
    surface = Color.White,
    onSurface = Color(0xFF0F0F0F),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF606060),
    surfaceContainer = Color(0xFFF7F7F7),
    surfaceContainerHigh = Color(0xFFF0F0F0),
    outline = Color(0xFFDDDDDD),
)

@Composable
fun isDarkTheme(): Boolean = when (PhoneSettings.theme) {
    "light" -> false
    "system" -> isSystemInDarkTheme()
    else -> true
}

@Composable
fun MeraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDarkTheme()) Dark else Light, content = content)
}
