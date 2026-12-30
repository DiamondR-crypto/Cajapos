package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

private val DarkGlassColorScheme = darkColorScheme(
    primary = WinPrimary,
    onPrimary = Color.White,
    primaryContainer = WinPrimaryContainer,
    onPrimaryContainer = Color.White,
    secondary = WinSecondary,
    onSecondary = Color.Black,
    background = WinBackground,
    onBackground = WinOnBackground,
    surface = WinSurface,
    onSurface = WinOnSurface,
    surfaceVariant = WinSurfaceVariant,
    onSurfaceVariant = WinOnSurface,
    error = WinError,
    onError = Color.White
)

private val LightGlassColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7), // Sky Blue 600
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBAE6FD), // Sky 200
    onPrimaryContainer = Color(0xFF0369A1), // Sky 700
    secondary = Color(0xFF4F46E5), // Indigo 600
    onSecondary = Color.White,
    background = WinSkyBackground,
    onBackground = Color(0xFF0F172A), // Slate 900
    surface = Color(0xFFFFFFFF), // Limpio blanco plano
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFBAE6FD), // Sky 200
    onSurfaceVariant = Color(0xFF1E293B), // Slate 800
    outline = Color(0xFF7DD3FC), // Sky 300
    error = WinError,
    onError = Color.White
)

/**
 * Fondo de los campos de texto y de las barras de busqueda.
 *
 * Es opaco y no depende del fondo de la pantalla: asi el campo se ve igual de claro en los dos
 * temas y no se pierde cuando la pantalla tiene un degradado o un color parecido.
 */
val MaterialTheme.campoFondo: Color
    @Composable
    get() = if (colorScheme.surface.luminance() > 0.5f) Color(0xFFF1F5F9) else Color(0xFF2A3B58)

/** Borde de los campos: siempre visible sobre [campoFondo]. */
val MaterialTheme.campoBorde: Color
    @Composable
    get() = if (colorScheme.surface.luminance() > 0.5f) Color(0xFF94A3B8) else Color(0xFF5B6B87)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkGlassColorScheme else LightGlassColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
