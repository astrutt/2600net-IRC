package com.example.irc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object MircFormatting {
  const val BOLD = '\u0002'
  const val COLOR = '\u0003'
  const val HEX_COLOR = '\u0004'
  const val RESET = '\u000F'
  const val MONOSPACE = '\u0011'
  const val REVERSE = '\u0016'
  const val ITALIC = '\u001D'
  const val STRIKETHROUGH = '\u001E'
  const val UNDERLINE = '\u001F'

  data class Swatch(val code: Int, val name: String, val color: Color)

  // Standard 16 mIRC colors tuned for crisp legibility on dark terminal backgrounds
  val standardSwatches: List<Swatch> = listOf(
    Swatch(0, "White", Color(0xFFF8FAFC)),
    Swatch(1, "Black", Color(0xFF1E293B)),
    Swatch(2, "Navy", Color(0xFF3B82F6)),
    Swatch(3, "Green", Color(0xFF22C55E)),
    Swatch(4, "Red", Color(0xFFEF4444)),
    Swatch(5, "Maroon", Color(0xFFB91C1C)),
    Swatch(6, "Purple", Color(0xFFA855F7)),
    Swatch(7, "Orange", Color(0xFFF97316)),
    Swatch(8, "Yellow", Color(0xFFFACC15)),
    Swatch(9, "Lime", Color(0xFF4ADE80)),
    Swatch(10, "Teal", Color(0xFF14B8A6)),
    Swatch(11, "Cyan", Color(0xFF22D3EE)),
    Swatch(12, "Royal", Color(0xFF60A5FA)),
    Swatch(13, "Pink", Color(0xFFF472B6)),
    Swatch(14, "Gray", Color(0xFF94A3B8)),
    Swatch(15, "Silver", Color(0xFFCBD5E1))
  )

  // Standard 16 mIRC colors tuned for crisp legibility on light terminal backgrounds
  val standardSwatchesLight: List<Swatch> = listOf(
    Swatch(0, "White", Color(0xFF475569)),
    Swatch(1, "Black", Color(0xFF0F172A)),
    Swatch(2, "Navy", Color(0xFF1D4ED8)),
    Swatch(3, "Green", Color(0xFF15803D)),
    Swatch(4, "Red", Color(0xFFDC2626)),
    Swatch(5, "Maroon", Color(0xFF991B1B)),
    Swatch(6, "Purple", Color(0xFF7E22CE)),
    Swatch(7, "Orange", Color(0xFFC2410C)),
    Swatch(8, "Yellow", Color(0xFFA16207)),
    Swatch(9, "Lime", Color(0xFF15803D)),
    Swatch(10, "Teal", Color(0xFF0F766E)),
    Swatch(11, "Cyan", Color(0xFF0E7490)),
    Swatch(12, "Royal", Color(0xFF2563EB)),
    Swatch(13, "Pink", Color(0xFFBE185D)),
    Swatch(14, "Gray", Color(0xFF475569)),
    Swatch(15, "Silver", Color(0xFF334155))
  )

  private val extendedPaletteHex: IntArray = intArrayOf(
    // 16..27
    0x470000, 0x472100, 0x474700, 0x324700, 0x004700, 0x00472C,
    0x004747, 0x002747, 0x000047, 0x2E0047, 0x470047, 0x47002A,
    // 28..39
    0x740000, 0x743A00, 0x747400, 0x517400, 0x007400, 0x007449,
    0x007474, 0x004074, 0x000074, 0x4B0074, 0x740074, 0x740045,
    // 40..51
    0xB50000, 0xB56300, 0xB5B500, 0x7DB500, 0x00B500, 0x00B571,
    0x00B5B5, 0x0063B5, 0x0000B5, 0x7500B5, 0xB500B5, 0xB5006B,
    // 52..63
    0xFF0000, 0xFF8C00, 0xFFFF00, 0xB2FF00, 0x00FF00, 0x00FFA0,
    0x00FFFF, 0x008CFF, 0x0000FF, 0xA500FF, 0xFF00FF, 0xFF0098,
    // 64..75
    0xFF5959, 0xFFB459, 0xFFFF71, 0xCFFF60, 0x6FFF6F, 0x65FFC9,
    0x6DFFFF, 0x59B4FF, 0x5959FF, 0xC459FF, 0xFF66FF, 0xFF59BC,
    // 76..87
    0xFF9C9C, 0xFFD39C, 0xFFFF9C, 0xE2FF9C, 0x9CFF9C, 0x9CFFDB,
    0x9CFFFF, 0x9CD3FF, 0x9C9CFF, 0xDC9CFF, 0xFF9CFF, 0xFF94D3,
    // 88..98
    0x000000, 0x131313, 0x282828, 0x363636, 0x4D4D4D, 0x656565,
    0x818181, 0x9F9F9F, 0xBCBCBC, 0xE2E2E2, 0xFFFFFF
  )

  private val darkNickPalette: List<Color> = listOf(
    Color(0xFF38BDF8), // Cyan
    Color(0xFF34D399), // Emerald
    Color(0xFFF472B6), // Pink
    Color(0xFFFBBF24), // Amber
    Color(0xFFA78BFA), // Violet
    Color(0xFFFB923C), // Orange
    Color(0xFF2DD4BF), // Teal
    Color(0xFF818CF8), // Indigo
    Color(0xFFA3E635), // Lime
    Color(0xFFE879F9), // Fuchsia
    Color(0xFF60A5FA), // Sky
    Color(0xFFF87171)  // Coral
  )

  // Deep saturated tones verified for >= 4.5:1 WCAG contrast on Paper Light and Solarized Light
  private val lightNickPalette: List<Color> = listOf(
    Color(0xFF0369A1), // Ocean Blue
    Color(0xFF047857), // Deep Emerald
    Color(0xFFBE185D), // Deep Rose
    Color(0xFFB45309), // Deep Amber
    Color(0xFF6D28D9), // Deep Violet
    Color(0xFFC2410C), // Burnt Orange
    Color(0xFF0F766E), // Deep Teal
    Color(0xFF4338CA), // Deep Indigo
    Color(0xFF3F6212), // Deep Olive
    Color(0xFFA21CAF), // Deep Fuchsia
    Color(0xFF1D4ED8), // Royal Blue
    Color(0xFFB91C1C)  // Deep Crimson
  )

  private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

  fun standardSwatches(isDarkTheme: Boolean): List<Swatch> =
    if (isDarkTheme) standardSwatches else standardSwatchesLight

  fun colorForCode(code: Int, isDarkTheme: Boolean = true): Color? {
    if (code in 0..15) return standardSwatches(isDarkTheme)[code].color
    if (code in 16..98) return Color(0xFF000000 or extendedPaletteHex[code - 16].toLong())
    return null // 99 means reset to default color
  }

  private fun rawColorForCode(code: Int): Color? {
    if (code in 0..15) return standardSwatches[code].color
    if (code in 16..98) return Color(0xFF000000 or extendedPaletteHex[code - 16].toLong())
    return null
  }

  fun nickColor(nick: String, isDarkTheme: Boolean = true): Color {
    val palette = if (isDarkTheme) darkNickPalette else lightNickPalette
    if (nick.isBlank()) return palette.first()
    var hash = 0
    for (ch in nick.lowercase()) {
      hash = 31 * hash + ch.code
    }
    return palette[abs(hash) % palette.size]
  }

  /**
   * Computes the WCAG 2.1 contrast ratio between two opaque colors (range 1.0..21.0).
   */
  fun contrastRatio(foreground: Color, background: Color): Double {
    val l1 = foreground.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
  }

  /**
   * Preserves hue while shifting lightness toward white or deep slate if contrast
   * against [background] falls below [minContrast].
   */
  fun ensureReadableColor(
    foreground: Color,
    background: Color,
    minContrast: Double = 4.5
  ): Color {
    if (contrastRatio(foreground, background) >= minContrast) return foreground
    val target = if (background.luminance() < 0.5f) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    var low = 0f
    var high = 1f
    var best = target
    repeat(10) {
      val mid = (low + high) * 0.5f
      val candidate = lerp(foreground, target, mid)
      if (contrastRatio(candidate, background) >= minContrast) {
        best = candidate
        high = mid
      } else {
        low = mid
      }
    }
    return best
  }

  fun stripFormatting(input: String): String {
    if (input.isEmpty()) return input
    val sb = StringBuilder(input.length)
    var i = 0
    val len = input.length
    while (i < len) {
      when (val ch = input[i]) {
        BOLD, ITALIC, UNDERLINE, STRIKETHROUGH, REVERSE, MONOSPACE, RESET -> {
          i++
        }
        COLOR -> {
          i++
          var digits = 0
          while (i < len && digits < 2 && input[i].isDigit()) {
            i++
            digits++
          }
          if (digits > 0 && i < len && input[i] == ',') {
            val commaIndex = i
            i++
            var bgDigits = 0
            while (i < len && bgDigits < 2 && input[i].isDigit()) {
              i++
              bgDigits++
            }
            if (bgDigits == 0) {
              i = commaIndex
            }
          }
        }
        HEX_COLOR -> {
          i++
          if (i + 6 <= len && isHexSlice(input, i)) {
            i += 6
            if (i + 7 <= len && input[i] == ',' && isHexSlice(input, i + 1)) {
              i += 7
            }
          }
        }
        else -> {
          sb.append(ch)
          i++
        }
      }
    }
    return sb.toString()
  }

  fun parseToAnnotatedString(
    input: String,
    defaultForeground: Color,
    defaultBackground: Color,
    renderColors: Boolean = true,
    linkColor: Color = Color(0xFF38BDF8),
    isDarkTheme: Boolean = defaultBackground.luminance() < 0.5f
  ): AnnotatedString {
    if (!renderColors) {
      val plain = stripFormatting(input)
      return attachLinks(buildAnnotatedString { append(plain) }, linkColor)
    }

    val styled = buildAnnotatedString {
      var bold = false
      var italic = false
      var underline = false
      var strikethrough = false
      var reverse = false
      var monospace = false
      var fgCode: Int? = null
      var fgHex: Color? = null
      var bgColor: Color? = null

      val segment = StringBuilder()

      fun flushSegment() {
        if (segment.isEmpty()) return
        val resolvedFg: Color? = when {
          fgHex != null -> fgHex
          fgCode != null -> {
            if (bgColor != null) rawColorForCode(fgCode!!)
            else colorForCode(fgCode!!, isDarkTheme)
          }
          else -> null
        }

        val rawEffectiveFg = if (reverse) (bgColor ?: defaultBackground) else resolvedFg
        val rawEffectiveBg = if (reverse) (resolvedFg ?: defaultForeground) else bgColor

        val adjustedFg: Color? = when {
          rawEffectiveFg != null && rawEffectiveBg == null ->
            ensureReadableColor(rawEffectiveFg, defaultBackground, minContrast = 4.5)
          rawEffectiveFg != null && rawEffectiveBg != null ->
            ensureReadableColor(rawEffectiveFg, rawEffectiveBg, minContrast = 3.0)
          rawEffectiveFg == null && rawEffectiveBg != null ->
            ensureReadableColor(defaultForeground, rawEffectiveBg, minContrast = 4.5)
          else -> null
        }

        val decoration = when {
          underline && strikethrough -> TextDecoration.combine(
            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
          )
          underline -> TextDecoration.Underline
          strikethrough -> TextDecoration.LineThrough
          else -> null
        }
        val hasStyle = bold || italic || decoration != null || monospace ||
          adjustedFg != null || rawEffectiveBg != null
        val start = length
        append(segment.toString())
        if (hasStyle) {
          addStyle(
            style = SpanStyle(
              color = adjustedFg ?: Color.Unspecified,
              background = rawEffectiveBg ?: Color.Unspecified,
              fontWeight = if (bold) FontWeight.Bold else null,
              fontStyle = if (italic) FontStyle.Italic else null,
              textDecoration = decoration,
              fontFamily = if (monospace) FontFamily.Monospace else null
            ),
            start = start,
            end = length
          )
        }
        segment.clear()
      }

      var i = 0
      val len = input.length
      while (i < len) {
        when (val ch = input[i]) {
          BOLD -> {
            flushSegment()
            bold = !bold
            i++
          }
          ITALIC -> {
            flushSegment()
            italic = !italic
            i++
          }
          UNDERLINE -> {
            flushSegment()
            underline = !underline
            i++
          }
          STRIKETHROUGH -> {
            flushSegment()
            strikethrough = !strikethrough
            i++
          }
          REVERSE -> {
            flushSegment()
            reverse = !reverse
            i++
          }
          MONOSPACE -> {
            flushSegment()
            monospace = !monospace
            i++
          }
          RESET -> {
            flushSegment()
            bold = false
            italic = false
            underline = false
            strikethrough = false
            reverse = false
            monospace = false
            fgCode = null
            fgHex = null
            bgColor = null
            i++
          }
          COLOR -> {
            flushSegment()
            i++
            val fgStart = i
            var fgDigits = 0
            while (i < len && fgDigits < 2 && input[i].isDigit()) {
              i++
              fgDigits++
            }
            if (fgDigits == 0) {
              fgCode = null
              fgHex = null
              bgColor = null
            } else {
              val parsedFg = input.substring(fgStart, i).toIntOrNull()
              fgCode = if (parsedFg == null || parsedFg == 99) null else parsedFg
              fgHex = null
              if (i < len && input[i] == ',') {
                val commaPos = i
                i++
                val bgStart = i
                var bgDigits = 0
                while (i < len && bgDigits < 2 && input[i].isDigit()) {
                  i++
                  bgDigits++
                }
                if (bgDigits == 0) {
                  i = commaPos
                } else {
                  val parsedBg = input.substring(bgStart, i).toIntOrNull()
                  bgColor = if (parsedBg == null || parsedBg == 99) null else rawColorForCode(parsedBg)
                }
              }
            }
          }
          HEX_COLOR -> {
            flushSegment()
            i++
            if (i + 6 <= len && isHexSlice(input, i)) {
              fgHex = parseHexColor(input.substring(i, i + 6))
              fgCode = null
              i += 6
              if (i + 7 <= len && input[i] == ',' && isHexSlice(input, i + 1)) {
                bgColor = parseHexColor(input.substring(i + 1, i + 7))
                i += 7
              }
            } else {
              fgCode = null
              fgHex = null
              bgColor = null
            }
          }
          else -> {
            segment.append(ch)
            i++
          }
        }
      }
      flushSegment()
    }

    return attachLinks(styled, linkColor)
  }

  private fun attachLinks(source: AnnotatedString, linkColor: Color): AnnotatedString {
    val matches = urlRegex.findAll(source.text).toList()
    if (matches.isEmpty()) return source
    return buildAnnotatedString {
      append(source)
      for (match in matches) {
        val url = match.value.trimEnd('.', ',', ')', ']', ';', '!', '?')
        val end = match.range.first + url.length
        if (end > match.range.first) {
          addLink(
            url = LinkAnnotation.Url(
              url = url,
              styles = TextLinkStyles(
                style = SpanStyle(
                  color = linkColor,
                  textDecoration = TextDecoration.Underline
                )
              )
            ),
            start = match.range.first,
            end = end
          )
        }
      }
    }
  }

  private fun isHexSlice(s: String, start: Int): Boolean {
    for (idx in start until start + 6) {
      val c = s[idx]
      val valid = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
      if (!valid) return false
    }
    return true
  }

  private fun parseHexColor(hex: String): Color? {
    val rgb = hex.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or rgb)
  }
}
