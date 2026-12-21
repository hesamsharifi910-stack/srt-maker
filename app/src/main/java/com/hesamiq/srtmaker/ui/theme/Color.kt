package com.hesamiq.srtmaker.ui.theme

import androidx.compose.ui.graphics.Color

enum class AppPaletteId(
  val id: String,
  val primarySwatch: Color,
  val secondarySwatch: Color,
  val isLight: Boolean,
) {
  DARK_BLUE_BLUE(
    id = "dark_blue_blue",
    primarySwatch = Color(0xFF1644A4),
    secondarySwatch = Color(0xFF4E93F6),
    isLight = false,
  ),
  PURPLE_ORANGE(
    id = "purple_orange",
    primarySwatch = Color(0xFF5A2AA8),
    secondarySwatch = Color(0xFFFF8A3D),
    isLight = false,
  ),
  RED_BLACK(
    id = "red_black",
    primarySwatch = Color(0xFFD92643),
    secondarySwatch = Color(0xFF121216),
    isLight = false,
  ),
  GREEN_YELLOW(
    id = "green_yellow",
    primarySwatch = Color(0xFF177245),
    secondarySwatch = Color(0xFFFFD43B),
    isLight = false,
  ),
  WHITE_GRAY(
    id = "white_gray",
    primarySwatch = Color(0xFFFFFFFF),
    secondarySwatch = Color(0xFF64748B),
    isLight = true,
  );

  companion object {
    fun fromId(value: String?): AppPaletteId =
      entries.firstOrNull { it.id == value } ?: DARK_BLUE_BLUE
  }
}

data class SrtColorPalette(
  val id: AppPaletteId,
  val isLight: Boolean,
  val bgDeep: Color,
  val bgTopGlow: Color,
  val cardPrimary: Color,
  val surfaceInner: Color,
  val border: Color,
  val accent: Color,
  val accentSoft: Color,
  val onAccent: Color,
  val textMain: Color,
  val textSecondary: Color,
  val success: Color,
  val warning: Color,
  val error: Color,
  val scrim: Color,
)

/**
 * Default palette extracted directly from the attached SRT MAKER app icon:
 * Deep Navy (#12305B), Cobalt Blue (#1644A4), Bright SRT Blue (#1E60E1),
 * Highlight Blue (#4E93F6), Cool Steel (#A7C0DB), Ice White (#ECF1F6).
 */
val DarkBlueBluePalette =
  SrtColorPalette(
    id = AppPaletteId.DARK_BLUE_BLUE,
    isLight = false,
    bgDeep = Color(0xFF091A33),
    bgTopGlow = Color(0xFF12305B),
    cardPrimary = Color(0xFF0E2549),
    surfaceInner = Color(0xFF153668),
    border = Color(0xFF23529A),
    accent = Color(0xFF4E93F6),
    accentSoft = Color(0xFF8CB9FA),
    onAccent = Color(0xFF061327),
    textMain = Color(0xFFECF1F6),
    textSecondary = Color(0xFFA7C0DB),
    success = Color(0xFF3BE3A0),
    warning = Color(0xFFFFD451),
    error = Color(0xFFFF5A76),
    scrim = Color(0xCC051122),
  )

val PurpleOrangePalette =
  SrtColorPalette(
    id = AppPaletteId.PURPLE_ORANGE,
    isLight = false,
    bgDeep = Color(0xFF160A2B),
    bgTopGlow = Color(0xFF2D1557),
    cardPrimary = Color(0xFF21103F),
    surfaceInner = Color(0xFF301A5A),
    border = Color(0xFF5A2AA8),
    accent = Color(0xFFFF8A3D),
    accentSoft = Color(0xFFFFB27D),
    onAccent = Color(0xFF1A0B02),
    textMain = Color(0xFFF7F0FF),
    textSecondary = Color(0xFFC5B1E6),
    success = Color(0xFF45E6A8),
    warning = Color(0xFFFFD451),
    error = Color(0xFFFF5A76),
    scrim = Color(0xCC0D051A),
  )

val RedBlackPalette =
  SrtColorPalette(
    id = AppPaletteId.RED_BLACK,
    isLight = false,
    bgDeep = Color(0xFF0B0B0E),
    bgTopGlow = Color(0xFF240C12),
    cardPrimary = Color(0xFF14141A),
    surfaceInner = Color(0xFF1E1E26),
    border = Color(0xFF4A1B25),
    accent = Color(0xFFE63956),
    accentSoft = Color(0xFFFF7A90),
    onAccent = Color(0xFFFFFFFF),
    textMain = Color(0xFFF6F4F5),
    textSecondary = Color(0xFFB3AEB2),
    success = Color(0xFF45E6A8),
    warning = Color(0xFFFFD451),
    error = Color(0xFFFF4D6D),
    scrim = Color(0xCC050507),
  )

val GreenYellowPalette =
  SrtColorPalette(
    id = AppPaletteId.GREEN_YELLOW,
    isLight = false,
    bgDeep = Color(0xFF071E13),
    bgTopGlow = Color(0xFF113E28),
    cardPrimary = Color(0xFF0C2A1C),
    surfaceInner = Color(0xFF143D29),
    border = Color(0xFF1F6E47),
    accent = Color(0xFFFFD43B),
    accentSoft = Color(0xFFFFE585),
    onAccent = Color(0xFF1A1500),
    textMain = Color(0xFFECF9F2),
    textSecondary = Color(0xFFA0CBB5),
    success = Color(0xFF49E89E),
    warning = Color(0xFFFFD43B),
    error = Color(0xFFFF5D73),
    scrim = Color(0xCC04120B),
  )

val WhiteGrayPalette =
  SrtColorPalette(
    id = AppPaletteId.WHITE_GRAY,
    isLight = true,
    bgDeep = Color(0xFFF3F5F9),
    bgTopGlow = Color(0xFFE5EAF2),
    cardPrimary = Color(0xFFFFFFFF),
    surfaceInner = Color(0xFFEEF2F6),
    border = Color(0xFFCBD5E1),
    accent = Color(0xFF475569),
    accentSoft = Color(0xFF334155),
    onAccent = Color(0xFFFFFFFF),
    textMain = Color(0xFF0F172A),
    textSecondary = Color(0xFF64748B),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    error = Color(0xFFDC2626),
    scrim = Color(0x990F172A),
  )

fun paletteFor(id: AppPaletteId): SrtColorPalette =
  when (id) {
    AppPaletteId.DARK_BLUE_BLUE -> DarkBlueBluePalette
    AppPaletteId.PURPLE_ORANGE -> PurpleOrangePalette
    AppPaletteId.RED_BLACK -> RedBlackPalette
    AppPaletteId.GREEN_YELLOW -> GreenYellowPalette
    AppPaletteId.WHITE_GRAY -> WhiteGrayPalette
  }
