package com.example

import com.example.irc.BufferState
import com.example.irc.BufferTarget
import com.example.irc.BufferType
import com.example.irc.NoticeRouter
import com.example.irc.STATUS_BUFFER_KEY
import com.example.irc.ServerRuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeRouterTest {

  private fun runtimeWithBuffers(serverId: Long): ServerRuntimeState {
    return ServerRuntimeState(
      serverId = serverId,
      buffers = mapOf(
        STATUS_BUFFER_KEY to BufferState(serverId, STATUS_BUFFER_KEY, "Status", BufferType.STATUS),
        "#2600" to BufferState(serverId, "#2600", "#2600", BufferType.CHANNEL),
        "alice" to BufferState(serverId, "alice", "Alice", BufferType.QUERY)
      )
    )
  }

  @Test
  fun defaultOff_routesUserAndServicesNoticesToStatus() {
    val state = runtimeWithBuffers(1L)
    val active = BufferTarget(1L, "#2600")

    val nickServ = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "NickServ!services@services.scuttled.net",
      target = "phreak",
      routeNoticesToActiveBuffer = false,
      activeBuffer = active,
      serverState = state
    )
    assertEquals(STATUS_BUFFER_KEY, nickServ.bufferKey)
    assertEquals(BufferType.STATUS, nickServ.bufferType)

    val userNotice = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "bob!bob@example.org",
      target = "phreak",
      routeNoticesToActiveBuffer = false,
      activeBuffer = active,
      serverState = state
    )
    assertEquals(STATUS_BUFFER_KEY, userNotice.bufferKey)
    assertEquals(BufferType.STATUS, userNotice.bufferType)
  }

  @Test
  fun toggleOn_routesUserAndServicesNoticesToActiveChannelOrQueryOnSameServer() {
    val state = runtimeWithBuffers(1L)

    val toChannel = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "NickServ!services@services.scuttled.net",
      target = "phreak",
      routeNoticesToActiveBuffer = true,
      activeBuffer = BufferTarget(1L, "#2600"),
      serverState = state
    )
    assertEquals("#2600", toChannel.bufferKey)
    assertEquals("#2600", toChannel.bufferDisplayName)
    assertEquals(BufferType.CHANNEL, toChannel.bufferType)

    val toQuery = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "bob!bob@example.org",
      target = "phreak",
      routeNoticesToActiveBuffer = true,
      activeBuffer = BufferTarget(1L, "alice"),
      serverState = state
    )
    assertEquals("alice", toQuery.bufferKey)
    assertEquals("Alice", toQuery.bufferDisplayName)
    assertEquals(BufferType.QUERY, toQuery.bufferType)
  }

  @Test
  fun toggleOn_serverNoticesAlwaysStayInStatus() {
    val state = runtimeWithBuffers(1L)
    val active = BufferTarget(1L, "#2600")

    val authNotice = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "",
      target = "AUTH",
      routeNoticesToActiveBuffer = true,
      activeBuffer = active,
      serverState = state
    )
    assertEquals(STATUS_BUFFER_KEY, authNotice.bufferKey)

    val starNotice = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "irc.scuttled.net",
      target = "*",
      routeNoticesToActiveBuffer = true,
      activeBuffer = active,
      serverState = state
    )
    assertEquals(STATUS_BUFFER_KEY, starNotice.bufferKey)

    val fqdnNotice = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "hub.scuttled.net",
      target = "phreak",
      routeNoticesToActiveBuffer = true,
      activeBuffer = active,
      serverState = state
    )
    assertEquals(STATUS_BUFFER_KEY, fqdnNotice.bufferKey)
  }

  @Test
  fun channelTargetedNotices_alwaysStayInTargetChannel() {
    val state = runtimeWithBuffers(1L)

    val standardChannel = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "alice!alice@example.org",
      target = "#2600",
      routeNoticesToActiveBuffer = false,
      activeBuffer = BufferTarget(1L, "alice"),
      serverState = state
    )
    assertEquals("#2600", standardChannel.bufferKey)
    assertEquals(BufferType.CHANNEL, standardChannel.bufferType)

    val statusMsgChannel = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "ChanServ!services@services.scuttled.net",
      target = "@#2600",
      routeNoticesToActiveBuffer = true,
      activeBuffer = BufferTarget(1L, "alice"),
      serverState = state
    )
    assertEquals("#2600", statusMsgChannel.bufferKey)
    assertEquals(BufferType.CHANNEL, statusMsgChannel.bufferType)

    assertEquals("&local", NoticeRouter.extractChannelTarget("&local"))
    assertNull(NoticeRouter.extractChannelTarget("phreak"))
  }

  @Test
  fun toggleOn_crossServerNoticeFallsBackToItsOwnServerStatus() {
    val server1State = runtimeWithBuffers(1L)
    val viewingServer2 = BufferTarget(2L, "#other")

    val dest = NoticeRouter.resolveDestination(
      serverId = 1L,
      serverHost = "irc.scuttled.net",
      senderHostmask = "NickServ!services@services.scuttled.net",
      target = "phreak",
      routeNoticesToActiveBuffer = true,
      activeBuffer = viewingServer2,
      serverState = server1State
    )
    assertEquals(STATUS_BUFFER_KEY, dest.bufferKey)
    assertEquals(BufferType.STATUS, dest.bufferType)
  }

  @Test
  fun isServerNoticeClassification_distinguishesServerVsServices() {
    assertTrue(NoticeRouter.isServerNotice("", "AUTH", "irc.scuttled.net"))
    assertTrue(NoticeRouter.isServerNotice("irc.scuttled.net", "phreak", "irc.scuttled.net"))
    assertFalse(NoticeRouter.isServerNotice("NickServ!services@scuttled.net", "phreak", "irc.scuttled.net"))
    assertFalse(NoticeRouter.isServerNotice("NickServ", "phreak", "irc.scuttled.net"))
  }
}
