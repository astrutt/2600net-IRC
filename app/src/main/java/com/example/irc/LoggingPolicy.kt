package com.example.irc

import java.util.Locale

enum class ChannelLoggingOverride(
  val dbValue: Int,
  val displayLabel: String
) {
  INHERIT(0, "Follow Server Default"),
  FORCE_ON(1, "Always Log"),
  FORCE_OFF(-1, "Never Log");

  companion object {
    fun fromDbValue(value: Int): ChannelLoggingOverride = when (value) {
      1 -> FORCE_ON
      -1 -> FORCE_OFF
      else -> INHERIT
    }
  }
}

/**
 * Resolves effective local database logging for a (server, buffer) pair.
 * Logging is OFF by default unless opted in at the server level or overridden ON per buffer.
 */
object LoggingPolicy {
  fun resolve(
    serverLoggingEnabled: Boolean,
    channelOverride: ChannelLoggingOverride
  ): Boolean = when (channelOverride) {
    ChannelLoggingOverride.FORCE_ON -> true
    ChannelLoggingOverride.FORCE_OFF -> false
    ChannelLoggingOverride.INHERIT -> serverLoggingEnabled
  }

  fun resolve(
    serverLoggingEnabled: Boolean,
    channelOverrideDbValue: Int
  ): Boolean = resolve(
    serverLoggingEnabled = serverLoggingEnabled,
    channelOverride = ChannelLoggingOverride.fromDbValue(channelOverrideDbValue)
  )

  fun parseSlashLogArg(rawArg: String): ChannelLoggingOverride? {
    return when (rawArg.trim().lowercase(Locale.ROOT)) {
      "on", "enable", "enabled", "true", "1", "yes" -> ChannelLoggingOverride.FORCE_ON
      "off", "disable", "disabled", "false", "0", "no" -> ChannelLoggingOverride.FORCE_OFF
      "default", "inherit", "server", "reset" -> ChannelLoggingOverride.INHERIT
      else -> null
    }
  }
}
