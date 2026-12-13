package com.example

/**
 * Single source of truth for app-wide version strings, backed by [BuildConfig.VERSION_NAME].
 */
object AppVersionInfo {
  private const val LEGACY_CTCP_VERSION_DEFAULT =
    "2600net IRC 1.0 (Android) — https://scuttled.net"

  val rawVersionName: String
    get() = BuildConfig.VERSION_NAME
      .trim()
      .removePrefix("v")
      .removePrefix("V")
      .ifBlank { "0.08" }

  val displayVersion: String
    get() = "v$rawVersionName"

  val defaultCtcpVersionReply: String
    get() = "2600net IRC $displayVersion (Android) — https://scuttled.net"

  val pasteUserAgent: String
    get() = "2600net-IRC/$rawVersionName (Android; https://scuttled.net)"

  /**
   * Resolves a stored CTCP VERSION string. Blank values or the retired 1.0 default
   * transparently resolve to the live [defaultCtcpVersionReply], while any custom user string
   * is preserved unchanged.
   */
  fun resolveCtcpVersionReply(stored: String?): String {
    val trimmed = stored?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == LEGACY_CTCP_VERSION_DEFAULT) {
      return defaultCtcpVersionReply
    }
    return trimmed
  }

  /**
   * Returns true if [value] represents the automatic default rather than a custom user override.
   */
  fun isDefaultCtcpVersionReply(value: String?): Boolean {
    val trimmed = value?.trim().orEmpty()
    return trimmed.isEmpty() ||
      trimmed == LEGACY_CTCP_VERSION_DEFAULT ||
      trimmed == defaultCtcpVersionReply
  }
}
