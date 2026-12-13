package com.example

import com.example.irc.ChannelLoggingOverride
import com.example.irc.LoggingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggingPolicyTest {

  @Test
  fun defaultOffWhenServerOffAndChannelInherits() {
    assertFalse(
      LoggingPolicy.resolve(
        serverLoggingEnabled = false,
        channelOverride = ChannelLoggingOverride.INHERIT
      )
    )
    assertFalse(
      LoggingPolicy.resolve(
        serverLoggingEnabled = false,
        channelOverrideDbValue = 0
      )
    )
  }

  @Test
  fun serverOnInheritedByChannel() {
    assertTrue(
      LoggingPolicy.resolve(
        serverLoggingEnabled = true,
        channelOverride = ChannelLoggingOverride.INHERIT
      )
    )
    assertTrue(
      LoggingPolicy.resolve(
        serverLoggingEnabled = true,
        channelOverrideDbValue = 0
      )
    )
  }

  @Test
  fun channelForceOnOverridesServerOff() {
    assertTrue(
      LoggingPolicy.resolve(
        serverLoggingEnabled = false,
        channelOverride = ChannelLoggingOverride.FORCE_ON
      )
    )
    assertTrue(
      LoggingPolicy.resolve(
        serverLoggingEnabled = false,
        channelOverrideDbValue = 1
      )
    )
  }

  @Test
  fun channelForceOffOverridesServerOn() {
    assertFalse(
      LoggingPolicy.resolve(
        serverLoggingEnabled = true,
        channelOverride = ChannelLoggingOverride.FORCE_OFF
      )
    )
    assertFalse(
      LoggingPolicy.resolve(
        serverLoggingEnabled = true,
        channelOverrideDbValue = -1
      )
    )
  }

  @Test
  fun fromDbValueMapsKnownValuesAndFallsBackToInherit() {
    assertEquals(ChannelLoggingOverride.FORCE_ON, ChannelLoggingOverride.fromDbValue(1))
    assertEquals(ChannelLoggingOverride.FORCE_OFF, ChannelLoggingOverride.fromDbValue(-1))
    assertEquals(ChannelLoggingOverride.INHERIT, ChannelLoggingOverride.fromDbValue(0))
    assertEquals(ChannelLoggingOverride.INHERIT, ChannelLoggingOverride.fromDbValue(99))
    assertEquals(ChannelLoggingOverride.INHERIT, ChannelLoggingOverride.fromDbValue(-42))
  }

  @Test
  fun parseSlashLogArgSupportsExpectedAliases() {
    assertEquals(ChannelLoggingOverride.FORCE_ON, LoggingPolicy.parseSlashLogArg("on"))
    assertEquals(ChannelLoggingOverride.FORCE_ON, LoggingPolicy.parseSlashLogArg("ON"))
    assertEquals(ChannelLoggingOverride.FORCE_ON, LoggingPolicy.parseSlashLogArg(" enable "))
    assertEquals(ChannelLoggingOverride.FORCE_OFF, LoggingPolicy.parseSlashLogArg("off"))
    assertEquals(ChannelLoggingOverride.FORCE_OFF, LoggingPolicy.parseSlashLogArg("DISABLE"))
    assertEquals(ChannelLoggingOverride.INHERIT, LoggingPolicy.parseSlashLogArg("default"))
    assertEquals(ChannelLoggingOverride.INHERIT, LoggingPolicy.parseSlashLogArg("inherit"))
    assertEquals(ChannelLoggingOverride.INHERIT, LoggingPolicy.parseSlashLogArg("reset"))
    assertNull(LoggingPolicy.parseSlashLogArg("maybe"))
    assertNull(LoggingPolicy.parseSlashLogArg(""))
  }
}
