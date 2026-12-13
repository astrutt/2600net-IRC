package com.example.irc

import java.util.Locale

enum class PingQuality {
  GOOD,
  FAIR,
  HIGH
}

/**
 * Tracks per-server IRC PING/PONG round-trip latency using a monotonic clock.
 */
class ServerLagTracker(
  private val nanoClock: () -> Long = System::nanoTime
) {
  private val lock = Any()
  private val pendingTokens = LinkedHashMap<String, Long>()
  private var sequence = 0L

  fun createPingToken(): String = synchronized(lock) {
    val now = nanoClock()
    pruneStaleLocked(now)
    sequence += 1L
    val token = "scuttle_lag_$sequence"
    pendingTokens[token] = now
    token
  }

  /**
   * Matches an incoming IRC PONG parameter list against pending ping tokens
   * and returns the measured round-trip latency in milliseconds, or null if
   * no pending token matched.
   */
  fun onPongReceived(params: List<String>): Long? = synchronized(lock) {
    val now = nanoClock()
    pruneStaleLocked(now)
    if (params.isEmpty() || pendingTokens.isEmpty()) return@synchronized null

    for (index in params.indices.reversed()) {
      val candidate = params[index].trim().removePrefix(":")
      if (candidate.isEmpty()) continue
      val sentNanos = pendingTokens.remove(candidate)
      if (sentNanos != null) {
        return@synchronized ((now - sentNanos) / 1_000_000L).coerceAtLeast(0L)
      }
    }
    null
  }

  fun clear() = synchronized(lock) {
    pendingTokens.clear()
  }

  internal fun pendingCount(): Int = synchronized(lock) {
    pendingTokens.size
  }

  private fun pruneStaleLocked(nowNanos: Long) {
    val iterator = pendingTokens.entries.iterator()
    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (nowNanos - entry.value > STALE_TOKEN_NANOS) {
        iterator.remove()
      }
    }
  }

  companion object {
    const val PING_INTERVAL_MS: Long = 60_000L
    const val STALE_TOKEN_NANOS: Long = 120_000_000_000L
    const val GOOD_THRESHOLD_MS: Long = 150L
    const val FAIR_THRESHOLD_MS: Long = 400L

    fun classifyQuality(pingMs: Long): PingQuality = when {
      pingMs < GOOD_THRESHOLD_MS -> PingQuality.GOOD
      pingMs <= FAIR_THRESHOLD_MS -> PingQuality.FAIR
      else -> PingQuality.HIGH
    }

    fun formatLatency(pingMs: Long): String = when {
      pingMs <= 0L -> "<1ms"
      pingMs < 1_000L -> "${pingMs}ms"
      else -> String.format(Locale.US, "%.2fs", pingMs / 1_000.0)
    }
  }
}
