package com.example

import com.example.irc.PingQuality
import com.example.irc.ServerLagTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerLagTrackerTest {

  @Test
  fun measuresRoundTripLatencyForStandardServerPong() {
    var nowNanos = 1_000_000_000L
    val tracker = ServerLagTracker { nowNanos }

    val token = tracker.createPingToken()
    nowNanos += 42_500_000L // 42.5 ms

    val rtt = tracker.onPongReceived(listOf("irc.scuttled.net", token))
    assertEquals(42L, rtt)
    assertEquals(0, tracker.pendingCount())
  }

  @Test
  fun matchesSingleParamAndColonPrefixedPongTokens() {
    var nowNanos = 5_000_000_000L
    val tracker = ServerLagTracker { nowNanos }

    val t1 = tracker.createPingToken()
    nowNanos += 18_000_000L
    assertEquals(18L, tracker.onPongReceived(listOf(t1)))

    val t2 = tracker.createPingToken()
    assertNotEquals(t1, t2)
    nowNanos += 105_000_000L
    assertEquals(105L, tracker.onPongReceived(listOf("irc.libera.chat", ":$t2")))
  }

  @Test
  fun ignoresUnknownOrDuplicatePongResponses() {
    var nowNanos = 10_000_000_000L
    val tracker = ServerLagTracker { nowNanos }

    val token = tracker.createPingToken()
    nowNanos += 30_000_000L

    assertNull(tracker.onPongReceived(listOf("irc.scuttled.net", "unknown_cookie")))
    assertEquals(30L, tracker.onPongReceived(listOf("irc.scuttled.net", token)))
    // Duplicate PONG for already-consumed token returns null
    assertNull(tracker.onPongReceived(listOf("irc.scuttled.net", token)))
  }

  @Test
  fun prunesStalePendingTokensAfterTwoMinutes() {
    var nowNanos = 0L
    val tracker = ServerLagTracker { nowNanos }

    val staleToken = tracker.createPingToken()
    nowNanos += 121_000_000_000L // 121s > 120s stale window
    val freshToken = tracker.createPingToken()

    assertEquals(1, tracker.pendingCount())
    assertNull(tracker.onPongReceived(listOf("irc.scuttled.net", staleToken)))

    nowNanos += 55_000_000L
    assertEquals(55L, tracker.onPongReceived(listOf("irc.scuttled.net", freshToken)))
    assertEquals(0, tracker.pendingCount())
  }

  @Test
  fun clearDropsAllPendingTokensOnDisconnect() {
    var nowNanos = 1_000_000L
    val tracker = ServerLagTracker { nowNanos }

    val token = tracker.createPingToken()
    tracker.clear()
    nowNanos += 25_000_000L

    assertEquals(0, tracker.pendingCount())
    assertNull(tracker.onPongReceived(listOf("irc.scuttled.net", token)))
  }

  @Test
  fun formatsLatencyAcrossSubMillisecondMillisecondAndSecondRanges() {
    assertEquals("<1ms", ServerLagTracker.formatLatency(0L))
    assertEquals("1ms", ServerLagTracker.formatLatency(1L))
    assertEquals("42ms", ServerLagTracker.formatLatency(42L))
    assertEquals("999ms", ServerLagTracker.formatLatency(999L))
    assertEquals("1.00s", ServerLagTracker.formatLatency(1_000L))
    assertEquals("1.25s", ServerLagTracker.formatLatency(1_250L))
  }

  @Test
  fun classifiesPingQualityThresholdsAndUsesSixtySecondInterval() {
    assertEquals(60_000L, ServerLagTracker.PING_INTERVAL_MS)
    assertEquals(PingQuality.GOOD, ServerLagTracker.classifyQuality(0L))
    assertEquals(PingQuality.GOOD, ServerLagTracker.classifyQuality(149L))
    assertEquals(PingQuality.FAIR, ServerLagTracker.classifyQuality(150L))
    assertEquals(PingQuality.FAIR, ServerLagTracker.classifyQuality(400L))
    assertEquals(PingQuality.HIGH, ServerLagTracker.classifyQuality(401L))
  }
}
