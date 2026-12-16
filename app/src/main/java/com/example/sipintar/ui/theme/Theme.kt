package com.example.sipintar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

val SiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun SiPintarTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val si = if (darkTheme) DarkSiColors else LightSiColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = si.primary, onPrimary = si.onPrimary,
            secondary = si.accent, onSecondary = Palette.Ink,
            background = si.background, onBackground = si.text,
            surface = si.surface, onSurface = si.text,
            surfaceVariant = si.surfaceMuted, onSurfaceVariant = si.textMuted,
            surfaceContainer = si.surface, surfaceContainerHigh = si.surfaceMuted,
            outline = si.line, outlineVariant = si.line,
            error = si.danger, onError = Palette.White,
        )
    } else {
        lightColorScheme(
            primary = si.primary, onPrimary = si.onPrimary,
            secondary = si.accent, onSecondary = Palette.Ink,
            background = si.background, onBackground = si.text,
            surface = si.surface, onSurface = si.text,
            surfaceVariant = si.surfaceMuted, onSurfaceVariant = si.textMuted,
            surfaceContainer = si.surface, surfaceContainerHigh = si.surfaceMuted,
            outline = si.line, outlineVariant = si.line,
            error = si.danger, onError = Palette.White,
        )
    }
    CompositionLocalProvider(LocalSiColors provides si) {
        MaterialTheme(colorScheme = scheme, typography = SiTypography, shapes = SiShapes, content = content)
    }
}

object SiTheme {
    val colors: SiColors @Composable get() = LocalSiColors.current
}
