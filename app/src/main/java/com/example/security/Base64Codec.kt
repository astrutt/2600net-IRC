package com.example.security

/**
 * Pure-Kotlin RFC 4648 Base64 / Base64Url codec that works identically across
 * Android API 24+ and standard JVM unit tests without framework stubs.
 */
object Base64Codec {

  private const val STD_ALPHABET =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
  private const val URL_ALPHABET =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

  private val DECODE_TABLE = IntArray(128) { -1 }.apply {
    for (i in STD_ALPHABET.indices) {
      this[STD_ALPHABET[i].code] = i
    }
    this['-'.code] = 62
    this['_'.code] = 63
  }

  fun encode(bytes: ByteArray, urlSafe: Boolean = false, pad: Boolean = !urlSafe): String {
    if (bytes.isEmpty()) return ""
    val alphabet = if (urlSafe) URL_ALPHABET else STD_ALPHABET
    val out = StringBuilder(((bytes.size + 2) / 3) * 4)
    var i = 0
    while (i < bytes.size) {
      val b0 = bytes[i].toInt() and 0xFF
      val hasB1 = i + 1 < bytes.size
      val hasB2 = i + 2 < bytes.size
      val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
      val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

      out.append(alphabet[b0 ushr 2])
      out.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
      if (hasB1) {
        out.append(alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
      } else if (pad) {
        out.append('=')
      }
      if (hasB2) {
        out.append(alphabet[b2 and 0x3F])
      } else if (pad) {
        out.append('=')
      }
      i += 3
    }
    return out.toString()
  }

  fun decode(input: String): ByteArray? {
    val clean = buildString(input.length) {
      for (ch in input) {
        if (!ch.isWhitespace()) append(ch)
      }
    }
    if (clean.isEmpty()) return ByteArray(0)
    val stripped = clean.trimEnd('=')
    if (stripped.length % 4 == 1) return null

    val out = ByteArray((stripped.length * 3) / 4)
    var outIdx = 0
    var i = 0
    while (i < stripped.length) {
      val c0 = decodeChar(stripped[i])
      val c1 = if (i + 1 < stripped.length) decodeChar(stripped[i + 1]) else -1
      val c2 = if (i + 2 < stripped.length) decodeChar(stripped[i + 2]) else -2
      val c3 = if (i + 3 < stripped.length) decodeChar(stripped[i + 3]) else -2
      if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null

      out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
      if (c2 >= 0) {
        out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
        if (c3 >= 0) {
          out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
        }
      }
      i += 4
    }
    return if (outIdx == out.size) out else out.copyOf(outIdx)
  }

  private fun decodeChar(ch: Char): Int {
    val code = ch.code
    return if (code in 0..127) DECODE_TABLE[code] else -1
  }
}
