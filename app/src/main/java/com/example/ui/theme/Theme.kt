package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalScuttleColors = staticCompositionLocalOf { ObsidianPalette }

object ScuttleTheme {
  val colors: ScuttleColorPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalScuttleColors.current
}

fun ScuttleColorPalette.toMaterialColorScheme(): ColorScheme = if (isDark) {
  darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    primaryContainer = accentContainer,
    onPrimaryContainer = textPrimary,
    secondary = live,
    onSecondary = onAccent,
    secondaryContainer = liveContainer,
    onSecondaryContainer = live,
    tertiary = mention,
    onTertiary = onAccent,
    tertiaryContainer = mentionContainer,
    onTertiaryContainer = mention,
    error = alert,
    onError = onAccent,
    errorContainer = alertContainer,
    onErrorContainer = alert,
    background = canvas,
    onBackground = textPrimary,
    surface = surface,
    onSurface = textPrimary,
    surfaceVariant = surfaceElevated,
    onSurfaceVariant = textSecondary,
    surfaceContainerLowest = canvas,
    surfaceContainerLow = surface,
    surfaceContainer = surfaceElevated,
    surfaceContainerHigh = surfaceHigh,
    surfaceContainerHighest = surfaceHigh,
    outline = border,
    outlineVariant = border
  )
} else {
  lightColorScheme(
    primary = accent,
    onPrimary = onAccent,
    primaryContainer = accentContainer,
    onPrimaryContainer = accent,
    secondary = live,
    onSecondary = onAccent,
    secondaryContainer = liveContainer,
    onSecondaryContainer = live,
    tertiary = mention,
    onTertiary = onAccent,
    tertiaryContainer = mentionContainer,
    onTertiaryContainer = mention,
    error = alert,
    onError = onAccent,
    errorContainer = alertContainer,
    onErrorContainer = alert,
    background = canvas,
    onBackground = textPrimary,
    surface = surface,
    onSurface = textPrimary,
    surfaceVariant = surfaceElevated,
    onSurfaceVariant = textSecondary,
    surfaceContainerLowest = surface,
    surfaceContainerLow = canvas,
    surfaceContainer = surfaceElevated,
    surfaceContainerHigh = surfaceHigh,
    surfaceContainerHighest = surfaceHigh,
    outline = border,
    outlineVariant = border
  )
}

private val ScuttleShapes = Shapes(
  extraSmall = RoundedCornerShape(4.dp),
  small = RoundedCornerShape(6.dp),
  medium = RoundedCornerShape(10.dp),
  large = RoundedCornerShape(14.dp),
  extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun ScuttleIrcTheme(
  themeId: AppThemeId = AppThemeId.OBSIDIAN,
  content: @Composable () -> Unit
) {
  val palette = resolveScuttlePalette(
    themeId = themeId,
    systemInDarkTheme = isSystemInDarkTheme()
  )
  CompositionLocalProvider(LocalScuttleColors provides palette) {
    MaterialTheme(
      colorScheme = palette.toMaterialColorScheme(),
      typography = ScuttleTypography,
      shapes = ScuttleShapes,
      content = content
    )
  }
}
