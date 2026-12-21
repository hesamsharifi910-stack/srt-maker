package com.hesamiq.srtmaker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

val LocalSrtPalette = staticCompositionLocalOf { DarkBlueBluePalette }

object SrtTheme {
  val palette: SrtColorPalette
    @Composable @ReadOnlyComposable get() = LocalSrtPalette.current
}

private val SrtMakerShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun SrtMakerTheme(
  paletteId: AppPaletteId = AppPaletteId.DARK_BLUE_BLUE,
  isPersian: Boolean = false,
  content: @Composable () -> Unit,
) {
  val palette = paletteFor(paletteId)
  val colorScheme =
    if (palette.isLight) {
      lightColorScheme(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.surfaceInner,
        onPrimaryContainer = palette.accentSoft,
        secondary = palette.accentSoft,
        onSecondary = palette.onAccent,
        secondaryContainer = palette.surfaceInner,
        onSecondaryContainer = palette.textMain,
        tertiary = palette.success,
        onTertiary = palette.cardPrimary,
        background = palette.bgDeep,
        onBackground = palette.textMain,
        surface = palette.cardPrimary,
        onSurface = palette.textMain,
        surfaceVariant = palette.surfaceInner,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        outlineVariant = palette.border.copy(alpha = 0.55f),
        error = palette.error,
        onError = palette.cardPrimary,
        errorContainer = palette.error.copy(alpha = 0.14f),
        onErrorContainer = palette.error,
        scrim = palette.scrim,
      )
    } else {
      darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.surfaceInner,
        onPrimaryContainer = palette.accentSoft,
        secondary = palette.accentSoft,
        onSecondary = palette.onAccent,
        secondaryContainer = palette.surfaceInner,
        onSecondaryContainer = palette.textMain,
        tertiary = palette.success,
        onTertiary = palette.bgDeep,
        background = palette.bgDeep,
        onBackground = palette.textMain,
        surface = palette.cardPrimary,
        onSurface = palette.textMain,
        surfaceVariant = palette.surfaceInner,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        outlineVariant = palette.border.copy(alpha = 0.55f),
        error = palette.error,
        onError = palette.bgDeep,
        errorContainer = palette.error.copy(alpha = 0.16f),
        onErrorContainer = palette.error,
        scrim = palette.scrim,
      )
    }

  val layoutDirection = if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
  CompositionLocalProvider(
    LocalSrtPalette provides palette,
    LocalLayoutDirection provides layoutDirection,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = buildAppTypography(isPersian),
      shapes = SrtMakerShapes,
      content = content,
    )
  }
}
