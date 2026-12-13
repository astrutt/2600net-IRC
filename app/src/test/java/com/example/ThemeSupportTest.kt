package com.example

import com.example.irc.MircFormatting
import com.example.ui.theme.AmberCrtPalette
import com.example.ui.theme.AmoledPalette
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.ObsidianPalette
import com.example.ui.theme.PaperLightPalette
import com.example.ui.theme.RetroCrtPalette
import com.example.ui.theme.SolarizedLightPalette
import com.example.ui.theme.resolveScuttlePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSupportTest {

  @Test
  fun storageKeyDeserializationAndFallback() {
    assertEquals(AppThemeId.SYSTEM, AppThemeId.fromStorageKey("SYSTEM"))
    assertEquals(AppThemeId.AMOLED, AppThemeId.fromStorageKey("amoled"))
    assertEquals(AppThemeId.RETRO_CRT, AppThemeId.fromStorageKey(" retro_crt "))
    assertEquals(AppThemeId.PAPER_LIGHT, AppThemeId.fromStorageKey("PAPER_LIGHT"))
    assertEquals(AppThemeId.SOLARIZED_LIGHT, AppThemeId.fromStorageKey("SOLARIZED_LIGHT"))
    assertEquals(AppThemeId.OBSIDIAN, AppThemeId.fromStorageKey(null))
    assertEquals(AppThemeId.OBSIDIAN, AppThemeId.fromStorageKey(""))
    assertEquals(AppThemeId.OBSIDIAN, AppThemeId.fromStorageKey("UNKNOWN_THEME"))
  }

  @Test
  fun followSystemResolvesDarkAndLightPalettes() {
    val darkResolved = resolveScuttlePalette(AppThemeId.SYSTEM, systemInDarkTheme = true)
    val lightResolved = resolveScuttlePalette(AppThemeId.SYSTEM, systemInDarkTheme = false)
    assertEquals(ObsidianPalette, darkResolved)
    assertTrue(darkResolved.isDark)
    assertEquals(PaperLightPalette, lightResolved)
    assertFalse(lightResolved.isDark)
  }

  @Test
  fun allCuratedPalettesMeetWcagContrastForCoreTokens() {
    val palettes = listOf(
      ObsidianPalette,
      AmoledPalette,
      RetroCrtPalette,
      AmberCrtPalette,
      PaperLightPalette,
      SolarizedLightPalette
    )

    for (palette in palettes) {
      assertTrue(
        "textPrimary contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.textPrimary, palette.canvas) >= 7.0
      )
      assertTrue(
        "accent contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.accent, palette.canvas) >= 4.5
      )
      assertTrue(
        "onAccent contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.onAccent, palette.accent) >= 4.5
      )
      assertTrue(
        "live contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.live, palette.canvas) >= 4.5
      )
      assertTrue(
        "mention contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.mention, palette.canvas) >= 4.5
      )
      assertTrue(
        "alert contrast failed for palette $palette",
        MircFormatting.contrastRatio(palette.alert, palette.canvas) >= 4.5
      )
    }
  }

  @Test
  fun mircForegroundColorsAutoAdjustForLightAndDarkCanvases() {
    // White mIRC text (\u000300) on light canvas must become legible
    val lightWhiteParsed = MircFormatting.parseToAnnotatedString(
      input = "${MircFormatting.COLOR}00Hello light world",
      defaultForeground = PaperLightPalette.textPrimary,
      defaultBackground = PaperLightPalette.canvas,
      renderColors = true,
      linkColor = PaperLightPalette.accent,
      isDarkTheme = false
    )
    val lightWhiteColor = lightWhiteParsed.spanStyles.first().item.color
    assertTrue(
      "White mIRC text on Paper Light should have >= 4.5 contrast",
      MircFormatting.contrastRatio(lightWhiteColor, PaperLightPalette.canvas) >= 4.5
    )

    // Black mIRC text (\u000301) on AMOLED black canvas must become legible
    val darkBlackParsed = MircFormatting.parseToAnnotatedString(
      input = "${MircFormatting.COLOR}01Hello dark world",
      defaultForeground = AmoledPalette.textPrimary,
      defaultBackground = AmoledPalette.canvas,
      renderColors = true,
      linkColor = AmoledPalette.accent,
      isDarkTheme = true
    )
    val darkBlackColor = darkBlackParsed.spanStyles.first().item.color
    assertTrue(
      "Black mIRC text on AMOLED should have >= 4.5 contrast",
      MircFormatting.contrastRatio(darkBlackColor, AmoledPalette.canvas) >= 4.5
    )

    // Arbitrary hex white (\u0004FFFFFF) on Solarized Light must become legible
    val hexWhiteParsed = MircFormatting.parseToAnnotatedString(
      input = "${MircFormatting.HEX_COLOR}FFFFFFInvisible?",
      defaultForeground = SolarizedLightPalette.textPrimary,
      defaultBackground = SolarizedLightPalette.canvas,
      renderColors = true,
      linkColor = SolarizedLightPalette.accent,
      isDarkTheme = false
    )
    val hexWhiteColor = hexWhiteParsed.spanStyles.first().item.color
    assertTrue(
      "Hex white on Solarized Light should have >= 4.5 contrast",
      MircFormatting.contrastRatio(hexWhiteColor, SolarizedLightPalette.canvas) >= 4.5
    )

    // Explicit fg + bg pair (\u000300,04) keeps explicit background and readable fg/bg contrast
    val explicitPair = MircFormatting.parseToAnnotatedString(
      input = "${MircFormatting.COLOR}00,04ALERT",
      defaultForeground = PaperLightPalette.textPrimary,
      defaultBackground = PaperLightPalette.canvas,
      renderColors = true,
      linkColor = PaperLightPalette.accent,
      isDarkTheme = false
    )
    val pairStyle = explicitPair.spanStyles.first().item
    assertTrue(
      "Explicit fg/bg pair should stay readable against its own bg",
      MircFormatting.contrastRatio(pairStyle.color, pairStyle.background) >= 3.0
    )
  }

  @Test
  fun nickColorsMaintainContrastInLightAndDarkThemes() {
    val sampleNicks = listOf(
      "phreak", "alice", "bob", "charlie", "delta", "echo",
      "foxtrot", "golf", "hotel", "india", "juliet", "kilo",
      "lima", "mike", "november", "oscar", "papa", "quebec"
    )
    for (nick in sampleNicks) {
      val darkColor = MircFormatting.nickColor(nick, isDarkTheme = true)
      val lightColor = MircFormatting.nickColor(nick, isDarkTheme = false)
      assertTrue(
        "Dark nick color for $nick failed contrast",
        MircFormatting.contrastRatio(darkColor, ObsidianPalette.canvas) >= 4.5
      )
      assertTrue(
        "Light nick color for $nick failed contrast on Paper Light",
        MircFormatting.contrastRatio(lightColor, PaperLightPalette.canvas) >= 4.5
      )
      assertTrue(
        "Light nick color for $nick failed contrast on Solarized Light",
        MircFormatting.contrastRatio(lightColor, SolarizedLightPalette.canvas) >= 4.5
      )
    }
  }
}
