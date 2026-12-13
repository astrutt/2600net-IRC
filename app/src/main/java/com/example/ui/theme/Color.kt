package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import java.util.Locale

enum class AppThemeId(
  val label: String,
  val subtitle: String
) {
  SYSTEM("Follow System", "Obsidian in dark mode, Paper in light mode"),
  OBSIDIAN("Obsidian", "Signature slate-dark terminal"),
  AMOLED("AMOLED", "True black OLED canvas"),
  RETRO_CRT("Retro CRT", "Classic green phosphor terminal"),
  AMBER_CRT("Amber CRT", "Warm vintage amber display"),
  PAPER_LIGHT("Paper Light", "Crisp daylight terminal"),
  SOLARIZED_LIGHT("Solarized Light", "Warm parchment low-glare light");

  companion object {
    val presetThemes: List<AppThemeId> = listOf(
      OBSIDIAN,
      AMOLED,
      RETRO_CRT,
      AMBER_CRT,
      PAPER_LIGHT,
      SOLARIZED_LIGHT
    )

    fun fromStorageKey(raw: String?): AppThemeId {
      if (raw.isNullOrBlank()) return OBSIDIAN
      val normalized = raw.trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.name == normalized } ?: OBSIDIAN
    }
  }
}

@Immutable
data class ScuttleColorPalette(
  val isDark: Boolean,
  val canvas: Color,
  val surface: Color,
  val surfaceElevated: Color,
  val surfaceHigh: Color,
  val border: Color,
  val accent: Color,
  val accentContainer: Color,
  val onAccent: Color,
  val live: Color,
  val liveContainer: Color,
  val mention: Color,
  val mentionContainer: Color,
  val alert: Color,
  val alertContainer: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val highlightRowTint: Color,
  val noticeRowTint: Color
)

val ObsidianPalette = ScuttleColorPalette(
  isDark = true,
  canvas = Color(0xFF0B0E11),
  surface = Color(0xFF12171D),
  surfaceElevated = Color(0xFF1A222B),
  surfaceHigh = Color(0xFF222C38),
  border = Color(0xFF273240),
  accent = Color(0xFF38BDF8),
  accentContainer = Color(0xFF0C4A6E),
  onAccent = Color(0xFF0B0E11),
  live = Color(0xFF34D399),
  liveContainer = Color(0xFF064E3B),
  mention = Color(0xFFFBBF24),
  mentionContainer = Color(0xFF451A03),
  alert = Color(0xFFF87171),
  alertContainer = Color(0xFF450A0A),
  textPrimary = Color(0xFFE2E8F0),
  textSecondary = Color(0xFF94A3B8),
  textMuted = Color(0xFF64748B),
  highlightRowTint = Color(0x1FFBBF24),
  noticeRowTint = Color(0x1838BDF8)
)

val AmoledPalette = ScuttleColorPalette(
  isDark = true,
  canvas = Color(0xFF000000),
  surface = Color(0xFF090B0E),
  surfaceElevated = Color(0xFF12161C),
  surfaceHigh = Color(0xFF1A2029),
  border = Color(0xFF222A35),
  accent = Color(0xFF38BDF8),
  accentContainer = Color(0xFF0A3A57),
  onAccent = Color(0xFF000000),
  live = Color(0xFF34D399),
  liveContainer = Color(0xFF053B2D),
  mention = Color(0xFFFBBF24),
  mentionContainer = Color(0xFF3B1702),
  alert = Color(0xFFF87171),
  alertContainer = Color(0xFF3D0909),
  textPrimary = Color(0xFFF1F5F9),
  textSecondary = Color(0xFF94A3B8),
  textMuted = Color(0xFF64748B),
  highlightRowTint = Color(0x22FBBF24),
  noticeRowTint = Color(0x1C38BDF8)
)

val RetroCrtPalette = ScuttleColorPalette(
  isDark = true,
  canvas = Color(0xFF050D08),
  surface = Color(0xFF0A170F),
  surfaceElevated = Color(0xFF102418),
  surfaceHigh = Color(0xFF173222),
  border = Color(0xFF1E422C),
  accent = Color(0xFF4ADE80),
  accentContainer = Color(0xFF0F3D22),
  onAccent = Color(0xFF050D08),
  live = Color(0xFF22C55E),
  liveContainer = Color(0xFF0B331B),
  mention = Color(0xFFFACC15),
  mentionContainer = Color(0xFF3D2E05),
  alert = Color(0xFFFB7185),
  alertContainer = Color(0xFF450A18),
  textPrimary = Color(0xFFD1FAE5),
  textSecondary = Color(0xFF86EFAC),
  textMuted = Color(0xFF4B8A63),
  highlightRowTint = Color(0x20FACC15),
  noticeRowTint = Color(0x1A4ADE80)
)

val AmberCrtPalette = ScuttleColorPalette(
  isDark = true,
  canvas = Color(0xFF110D07),
  surface = Color(0xFF1A140B),
  surfaceElevated = Color(0xFF261D10),
  surfaceHigh = Color(0xFF332716),
  border = Color(0xFF47361E),
  accent = Color(0xFFF59E0B),
  accentContainer = Color(0xFF4A2B04),
  onAccent = Color(0xFF110D07),
  live = Color(0xFFA3E635),
  liveContainer = Color(0xFF253B08),
  mention = Color(0xFFFDE047),
  mentionContainer = Color(0xFF423404),
  alert = Color(0xFFF87171),
  alertContainer = Color(0xFF450E0A),
  textPrimary = Color(0xFFFEF3C7),
  textSecondary = Color(0xFFD6B982),
  textMuted = Color(0xFF8F764A),
  highlightRowTint = Color(0x22FDE047),
  noticeRowTint = Color(0x1CF59E0B)
)

val PaperLightPalette = ScuttleColorPalette(
  isDark = false,
  canvas = Color(0xFFF8FAFC),
  surface = Color(0xFFFFFFFF),
  surfaceElevated = Color(0xFFF1F5F9),
  surfaceHigh = Color(0xFFE2E8F0),
  border = Color(0xFFCBD5E1),
  accent = Color(0xFF0369A1),
  accentContainer = Color(0xFFE0F2FE),
  onAccent = Color(0xFFFFFFFF),
  live = Color(0xFF047857),
  liveContainer = Color(0xFFD1FAE5),
  mention = Color(0xFFB45309),
  mentionContainer = Color(0xFFFEF3C7),
  alert = Color(0xFFDC2626),
  alertContainer = Color(0xFFFEE2E2),
  textPrimary = Color(0xFF0F172A),
  textSecondary = Color(0xFF475569),
  textMuted = Color(0xFF64748B),
  highlightRowTint = Color(0x28F59E0B),
  noticeRowTint = Color(0x180284C7)
)

val SolarizedLightPalette = ScuttleColorPalette(
  isDark = false,
  canvas = Color(0xFFFDF6E3),
  surface = Color(0xFFF5EEDB),
  surfaceElevated = Color(0xFFEEE8D5),
  surfaceHigh = Color(0xFFE3DCC6),
  border = Color(0xFFD3CBB5),
  accent = Color(0xFF1D6FA5),
  accentContainer = Color(0xFFD9EAF5),
  onAccent = Color(0xFFFDF6E3),
  live = Color(0xFF1F7A70),
  liveContainer = Color(0xFFD6EDE9),
  mention = Color(0xFF9A5200),
  mentionContainer = Color(0xFFF7E5C0),
  alert = Color(0xFFCB2B26),
  alertContainer = Color(0xFFF8D8D6),
  textPrimary = Color(0xFF073642),
  textSecondary = Color(0xFF586E75),
  textMuted = Color(0xFF6E8085),
  highlightRowTint = Color(0x28B58900),
  noticeRowTint = Color(0x1A268BD2)
)

fun resolveScuttlePalette(
  themeId: AppThemeId,
  systemInDarkTheme: Boolean
): ScuttleColorPalette = when (themeId) {
  AppThemeId.SYSTEM -> if (systemInDarkTheme) ObsidianPalette else PaperLightPalette
  AppThemeId.OBSIDIAN -> ObsidianPalette
  AppThemeId.AMOLED -> AmoledPalette
  AppThemeId.RETRO_CRT -> RetroCrtPalette
  AppThemeId.AMBER_CRT -> AmberCrtPalette
  AppThemeId.PAPER_LIGHT -> PaperLightPalette
  AppThemeId.SOLARIZED_LIGHT -> SolarizedLightPalette
}
