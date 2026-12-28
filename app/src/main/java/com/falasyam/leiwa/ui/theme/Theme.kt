package com.falasyam.leiwa.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LeicaDarkColorScheme = darkColorScheme(
    primary = LeicaRed,
    onPrimary = LeicaWhite,
    secondary = LeicaAmber,
    background = LeicaBlack,
    onBackground = LeicaWhite,
    surface = LeicaSurface,
    onSurface = LeicaWhite,
    surfaceVariant = LeicaSurfaceVariant,
    onSurfaceVariant = LeicaGray,
    outline = LeicaBorder
)

@Composable
fun LeicaCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LeicaDarkColorScheme,
        content = content
    )
}
