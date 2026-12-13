package com.example

import com.example.data.prefs.AppSettings
import com.example.irc.CtcpEngine
import com.example.irc.CtcpPayload
import com.example.irc.IncomingCtcpDecision
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CtcpEngineTest {

  private fun defaultSettings(
    stealth: Boolean = false,
    floodProtection: Boolean = true,
    versionReply: String = AppVersionInfo.defaultCtcpVersionReply,
    userInfoReply: String = "Terminal enthusiast on 2600net"
  ): AppSettings = AppSettings(
    ctcpStealthMode = stealth,
    ctcpFloodProtection = floodProtection,
    ctcpVersionReply = versionReply,
    ctcpUserInfoReply = userInfoReply
  )

  @Test
  fun handlesAllStandardCtcpCommands() {
    var clock = 1_700_000_000_000L
    val engine = CtcpEngine(
      nowMillis = { clock },
      timeZoneProvider = { TimeZone.getTimeZone("UTC") }
    )
    val settings = defaultSettings(
      floodProtection = false,
      versionReply = "ScuttleIRC Custom 2.0",
      userInfoReply = "Radio & IRC hacker"
    )

    val version = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(version is IncomingCtcpDecision.Reply)
    assertEquals("\u0001VERSION ScuttleIRC Custom 2.0\u0001", (version as IncomingCtcpDecision.Reply).noticePayload)

    val ping = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("PING", "1700000000123"),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(ping is IncomingCtcpDecision.Reply)
    assertEquals("\u0001PING 1700000000123\u0001", (ping as IncomingCtcpDecision.Reply).noticePayload)

    val time = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("TIME", ""),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(time is IncomingCtcpDecision.Reply)
    val timePayload = (time as IncomingCtcpDecision.Reply).noticePayload
    assertTrue(timePayload.startsWith("\u0001TIME "))
    assertTrue(timePayload.contains("UTC"))
    assertTrue(timePayload.endsWith("\u0001"))

    val clientInfoAll = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("CLIENTINFO", ""),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(clientInfoAll is IncomingCtcpDecision.Reply)
    val ciPayload = (clientInfoAll as IncomingCtcpDecision.Reply).noticePayload
    for (cmd in listOf("ACTION", "CLIENTINFO", "FINGER", "PING", "SOURCE", "TIME", "USERINFO", "VERSION")) {
      assertTrue("CLIENTINFO should list $cmd", ciPayload.contains(cmd))
    }

    val clientInfoSpecific = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("CLIENTINFO", "ping"),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(clientInfoSpecific is IncomingCtcpDecision.Reply)
    assertTrue((clientInfoSpecific as IncomingCtcpDecision.Reply).noticePayload.contains("PING <timestamp>"))

    val userInfo = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("USERINFO", ""),
      settings = settings,
      realName = "Alice Real",
      nickname = "me"
    )
    assertTrue(userInfo is IncomingCtcpDecision.Reply)
    assertEquals("\u0001USERINFO Radio & IRC hacker\u0001", (userInfo as IncomingCtcpDecision.Reply).noticePayload)

    clock += 125_000L // 2m 5s idle
    val finger = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("FINGER", ""),
      settings = settings,
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertTrue(finger is IncomingCtcpDecision.Reply)
    assertEquals(
      "\u0001FINGER Scuttle Operator (Idle 2m 5s)\u0001",
      (finger as IncomingCtcpDecision.Reply).noticePayload
    )

    engine.recordUserActivity()
    clock += 4_000L
    val fingerReset = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("FINGER", ""),
      settings = settings,
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertEquals(
      "\u0001FINGER Scuttle Operator (Idle 4s)\u0001",
      (fingerReset as IncomingCtcpDecision.Reply).noticePayload
    )

    val source = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("SOURCE", ""),
      settings = settings,
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertTrue(source is IncomingCtcpDecision.Reply)
    val sourcePayload = (source as IncomingCtcpDecision.Reply).noticePayload
    assertTrue(sourcePayload.contains("2600net IRC"))
    assertTrue(sourcePayload.contains("https://scuttled.net"))

    // Verify blank or legacy 1.0 VERSION falls back to synced AppVersionInfo default pointing to scuttled.net
    assertTrue(AppVersionInfo.displayVersion.startsWith("v"))
    assertEquals("v${BuildConfig.VERSION_NAME.removePrefix("v")}", AppVersionInfo.displayVersion)
    val expectedDefaultReply = "\u0001VERSION ${AppVersionInfo.defaultCtcpVersionReply}\u0001"
    assertTrue(expectedDefaultReply.contains(AppVersionInfo.displayVersion))
    assertTrue(expectedDefaultReply.contains("https://scuttled.net"))

    val defaultVersion = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings.copy(ctcpVersionReply = ""),
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertTrue(defaultVersion is IncomingCtcpDecision.Reply)
    assertEquals(
      expectedDefaultReply,
      (defaultVersion as IncomingCtcpDecision.Reply).noticePayload
    )

    val upgradedLegacyVersion = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings.copy(ctcpVersionReply = "2600net IRC 1.0 (Android) — https://scuttled.net"),
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertTrue(upgradedLegacyVersion is IncomingCtcpDecision.Reply)
    assertEquals(
      expectedDefaultReply,
      (upgradedLegacyVersion as IncomingCtcpDecision.Reply).noticePayload
    )

    val unsupported = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "alice",
      target = "me",
      ctcp = CtcpPayload("FOOBAR", ""),
      settings = settings,
      realName = "Scuttle Operator",
      nickname = "me"
    )
    assertTrue(unsupported is IncomingCtcpDecision.Unsupported)
  }

  @Test
  fun stealthModeIgnoresIncomingCtcpRequests() {
    val engine = CtcpEngine(nowMillis = { 1_700_000_000_000L })
    val stealthSettings = defaultSettings(stealth = true)

    val decision = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "scanner",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = stealthSettings,
      realName = "Me",
      nickname = "me"
    )
    assertTrue(decision is IncomingCtcpDecision.IgnoredStealth)
    assertTrue((decision as IncomingCtcpDecision.IgnoredStealth).summaryLine.contains("stealth mode"))
  }

  @Test
  fun floodProtectionThrottlesPerSenderAndPerServerAndRecoversAfterWindow() {
    var clock = 1_700_000_000_000L
    val engine = CtcpEngine(nowMillis = { clock })
    val settings = defaultSettings(floodProtection = true)

    // First 3 from bob within 10s are allowed
    repeat(3) { idx ->
      clock += 100L
      val d = engine.handleIncomingRequest(
        serverId = 1L,
        senderNick = "bob",
        target = "me",
        ctcp = CtcpPayload("VERSION", ""),
        settings = settings,
        realName = "Me",
        nickname = "me"
      )
      assertTrue("Request ${idx + 1} should be allowed", d is IncomingCtcpDecision.Reply)
    }

    // 4th from bob is throttled and logs warning
    clock += 100L
    val fourth = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "bob",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings,
      realName = "Me",
      nickname = "me"
    )
    assertTrue(fourth is IncomingCtcpDecision.ThrottledFlood)
    assertTrue((fourth as IncomingCtcpDecision.ThrottledFlood).shouldLogWarning)

    // 5th from bob is throttled with coalesced warning (shouldLogWarning = false)
    clock += 100L
    val fifth = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "bob",
      target = "me",
      ctcp = CtcpPayload("TIME", ""),
      settings = settings,
      realName = "Me",
      nickname = "me"
    )
    assertTrue(fifth is IncomingCtcpDecision.ThrottledFlood)
    assertFalse((fifth as IncomingCtcpDecision.ThrottledFlood).shouldLogWarning)

    // Server cap is 6/10s total: 3 already used by bob, allow 3 from carol
    repeat(3) {
      clock += 100L
      val d = engine.handleIncomingRequest(
        serverId = 1L,
        senderNick = "carol",
        target = "me",
        ctcp = CtcpPayload("VERSION", ""),
        settings = settings,
        realName = "Me",
        nickname = "me"
      )
      assertTrue(d is IncomingCtcpDecision.Reply)
    }

    // 7th on same server from dave is throttled by server-wide cap
    clock += 100L
    val seventh = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "dave",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings,
      realName = "Me",
      nickname = "me"
    )
    assertTrue(seventh is IncomingCtcpDecision.ThrottledFlood)

    // Advance past 10s window -> bob is allowed again
    clock += CtcpEngine.FLOOD_WINDOW_MS + 500L
    val recovered = engine.handleIncomingRequest(
      serverId = 1L,
      senderNick = "bob",
      target = "me",
      ctcp = CtcpPayload("VERSION", ""),
      settings = settings,
      realName = "Me",
      nickname = "me"
    )
    assertTrue(recovered is IncomingCtcpDecision.Reply)
  }

  @Test
  fun outgoingPingCalculatesSubSecondAndMultiSecondRtt() {
    var clock = 1_700_000_100_000L
    val engine = CtcpEngine(nowMillis = { clock })

    val token = engine.createOutgoingPingToken(serverId = 1L, target = "phreak")
    clock += 42L
    val fastReply = engine.formatIncomingReply(
      serverId = 1L,
      senderNick = "Phreak",
      ctcp = CtcpPayload("PING", token)
    )
    assertEquals("[CTCP <- Phreak] PING reply: 42 ms", fastReply)

    val chanToken = engine.createOutgoingPingToken(serverId = 1L, target = "#2600")
    clock += 1_350L
    val slowChanReply = engine.formatIncomingReply(
      serverId = 1L,
      senderNick = "mod",
      ctcp = CtcpPayload("PING", chanToken)
    )
    assertEquals("[CTCP <- mod] PING reply: 1.35 s (1350 ms)", slowChanReply)

    // Fallback numeric epoch ms reply without pending entry
    val fallbackReply = engine.formatIncomingReply(
      serverId = 1L,
      senderNick = "other",
      ctcp = CtcpPayload("PING", (clock - 85L).toString())
    )
    assertEquals("[CTCP <- other] PING reply: 85 ms", fallbackReply)
  }
}
