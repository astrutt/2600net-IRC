package com.example.irc

import com.example.AppVersionInfo
import com.example.data.prefs.AppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface IncomingCtcpDecision {
  data class Reply(val noticePayload: String, val summaryLine: String) : IncomingCtcpDecision
  data class IgnoredStealth(val summaryLine: String) : IncomingCtcpDecision
  data class ThrottledFlood(val shouldLogWarning: Boolean, val summaryLine: String) : IncomingCtcpDecision
  data class Unsupported(val summaryLine: String) : IncomingCtcpDecision
}

class CtcpEngine(
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
  private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
  companion object {
    const val FLOOD_WINDOW_MS = 10_000L
    const val MAX_REPLIES_PER_SENDER = 3
    const val MAX_REPLIES_PER_SERVER = 6
    private const val PENDING_PING_TTL_MS = 120_000L

    val SUPPORTED_COMMANDS: List<String> = listOf(
      "ACTION",
      "CLIENTINFO",
      "FINGER",
      "PING",
      "SOURCE",
      "TIME",
      "USERINFO",
      "VERSION"
    )

    private val commandDescriptions: Map<String, String> = mapOf(
      "ACTION" to "ACTION <text> :Displays a third-person action message",
      "CLIENTINFO" to "CLIENTINFO [cmd] :Lists supported CTCP commands or describes one",
      "FINGER" to "FINGER :Returns user real name and current idle duration",
      "PING" to "PING <timestamp> :Echoes timestamp to measure round-trip latency",
      "SOURCE" to "SOURCE :Returns client distribution information",
      "TIME" to "TIME :Returns local date and time of the client",
      "USERINFO" to "USERINFO :Returns user-configured profile bio",
      "VERSION" to "VERSION :Returns client name and version string"
    )
  }

  private val lock = Any()
  private var lastActivityMs: Long = nowMillis()

  private val senderReplyTimestamps = mutableMapOf<Pair<Long, String>, ArrayDeque<Long>>()
  private val serverReplyTimestamps = mutableMapOf<Long, ArrayDeque<Long>>()
  private val lastThrottleWarningMs = mutableMapOf<Long, Long>()

  // Key: Triple(serverId, normalizedTarget, token) -> sentEpochMs
  private val pendingPings = mutableMapOf<Triple<Long, String, String>, Long>()

  fun recordUserActivity() {
    synchronized(lock) {
      lastActivityMs = nowMillis()
    }
  }

  fun createOutgoingPingToken(serverId: Long, target: String, customArg: String? = null): String {
    val now = nowMillis()
    val token = customArg?.trim()?.takeIf { it.isNotEmpty() } ?: now.toString()
    synchronized(lock) {
      prunePendingPingsLocked(now)
      pendingPings[Triple(serverId, target.lowercase(Locale.ROOT), token)] = now
    }
    return token
  }

  fun handleIncomingRequest(
    serverId: Long,
    senderNick: String,
    target: String,
    ctcp: CtcpPayload,
    settings: AppSettings,
    realName: String,
    nickname: String
  ): IncomingCtcpDecision {
    val cmd = ctcp.command.uppercase(Locale.ROOT)
    val argText = ctcp.argument.trim()
    val argSuffix = if (argText.isNotEmpty()) " $argText" else ""
    val targetNote = if (target.startsWith("#") || target.startsWith("&")) " to $target" else ""

    if (settings.ctcpStealthMode) {
      return IncomingCtcpDecision.IgnoredStealth(
        summaryLine = "[CTCP <- $senderNick$targetNote] $cmd$argSuffix (ignored: stealth mode)"
      )
    }

    val replyBody = buildReplyValue(
      cmd = cmd,
      arg = argText,
      settings = settings,
      realName = realName,
      nickname = nickname
    ) ?: return IncomingCtcpDecision.Unsupported(
      summaryLine = "[CTCP <- $senderNick$targetNote] $cmd$argSuffix (unsupported)"
    )

    if (settings.ctcpFloodProtection) {
      val allowed = checkAndRecordRateLimit(serverId, senderNick)
      if (!allowed.first) {
        return IncomingCtcpDecision.ThrottledFlood(
          shouldLogWarning = allowed.second,
          summaryLine = "[CTCP] Flood rate limit triggered on $senderNick ($cmd suppressed)"
        )
      }
    }

    val cleanReply = replyBody.replace("\r", "").replace("\n", "").replace("\u0001", "")
    val noticePayload = if (cleanReply.isNotEmpty()) {
      "\u0001$cmd $cleanReply\u0001"
    } else {
      "\u0001$cmd\u0001"
    }

    return IncomingCtcpDecision.Reply(
      noticePayload = noticePayload,
      summaryLine = "[CTCP <- $senderNick$targetNote] $cmd$argSuffix -> replied"
    )
  }

  fun formatIncomingReply(
    serverId: Long,
    senderNick: String,
    ctcp: CtcpPayload
  ): String {
    val cmd = ctcp.command.uppercase(Locale.ROOT)
    val arg = ctcp.argument.trim()

    if (cmd == "PING") {
      val rttMs = resolvePingRttMs(serverId, senderNick, arg)
      return if (rttMs != null) {
        "[CTCP <- $senderNick] PING reply: ${formatRtt(rttMs)}"
      } else {
        "[CTCP <- $senderNick] PING reply: ${arg.ifBlank { "(empty)" }}"
      }
    }

    return "[CTCP <- $senderNick] $cmd: ${arg.ifBlank { "(empty)" }}"
  }

  private fun buildReplyValue(
    cmd: String,
    arg: String,
    settings: AppSettings,
    realName: String,
    nickname: String
  ): String? {
    return when (cmd) {
      "VERSION" -> AppVersionInfo.resolveCtcpVersionReply(settings.ctcpVersionReply)
      "PING" -> arg
      "TIME" -> {
        val fmt = SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", Locale.US).apply {
          timeZone = timeZoneProvider()
        }
        fmt.format(Date(nowMillis()))
      }
      "CLIENTINFO" -> {
        if (arg.isBlank()) {
          SUPPORTED_COMMANDS.joinToString(" ")
        } else {
          val queried = arg.substringBefore(' ').uppercase(Locale.ROOT)
          commandDescriptions[queried] ?: "Unknown CTCP command: $queried"
        }
      }
      "USERINFO" -> settings.ctcpUserInfoReply.trim().ifBlank { "2600net IRC User" }
      "FINGER" -> {
        val now = nowMillis()
        val idleSec = synchronized(lock) { ((now - lastActivityMs).coerceAtLeast(0L)) / 1000L }
        val identity = realName.trim().ifBlank { nickname.ifBlank { "2600net IRC User" } }
        "$identity (Idle ${formatIdleDuration(idleSec)})"
      }
      "SOURCE" -> "https://scuttled.net — 2600net IRC for Android"
      else -> null
    }
  }

  /**
   * Returns Pair(isAllowed, shouldLogThrottleWarning).
   */
  private fun checkAndRecordRateLimit(serverId: Long, senderNick: String): Pair<Boolean, Boolean> {
    val now = nowMillis()
    val cutoff = now - FLOOD_WINDOW_MS
    val senderKey = serverId to senderNick.lowercase(Locale.ROOT)

    synchronized(lock) {
      val senderQueue = senderReplyTimestamps.getOrPut(senderKey) { ArrayDeque() }
      while (senderQueue.isNotEmpty() && senderQueue.first() < cutoff) {
        senderQueue.removeFirst()
      }

      val serverQueue = serverReplyTimestamps.getOrPut(serverId) { ArrayDeque() }
      while (serverQueue.isNotEmpty() && serverQueue.first() < cutoff) {
        serverQueue.removeFirst()
      }

      if (senderQueue.size >= MAX_REPLIES_PER_SENDER || serverQueue.size >= MAX_REPLIES_PER_SERVER) {
        val lastWarn = lastThrottleWarningMs[serverId] ?: 0L
        val shouldWarn = (now - lastWarn) >= FLOOD_WINDOW_MS
        if (shouldWarn) {
          lastThrottleWarningMs[serverId] = now
        }
        return false to shouldWarn
      }

      senderQueue.addLast(now)
      serverQueue.addLast(now)
      return true to false
    }
  }

  private fun resolvePingRttMs(serverId: Long, senderNick: String, payload: String): Long? {
    val now = nowMillis()
    val normalizedSender = senderNick.lowercase(Locale.ROOT)
    synchronized(lock) {
      prunePendingPingsLocked(now)
      // 1. Direct match by (serverId, sender, token)
      val exactKey = Triple(serverId, normalizedSender, payload)
      pendingPings.remove(exactKey)?.let { sentMs ->
        return (now - sentMs).coerceAtLeast(0L)
      }
      // 2. Channel-targeted ping where a specific user replied with the same token
      val channelMatch = pendingPings.entries.firstOrNull { (k, _) ->
        k.first == serverId && k.third == payload && (k.second.startsWith("#") || k.second.startsWith("&"))
      }
      if (channelMatch != null) {
        return (now - channelMatch.value).coerceAtLeast(0L)
      }
    }

    // 3. Fallback: parse numeric epoch ms or epoch seconds directly from payload
    val numeric = payload.toLongOrNull() ?: return null
    val sentEpochMs = when {
      numeric in 1_000_000_000L..9_999_999_999L -> numeric * 1000L
      numeric in 1_000_000_000_000L..9_999_999_999_999L -> numeric
      else -> return null
    }
    val delta = now - sentEpochMs
    return if (delta in 0L..300_000L) delta else null
  }

  private fun prunePendingPingsLocked(now: Long) {
    val cutoff = now - PENDING_PING_TTL_MS
    pendingPings.entries.removeIf { it.value < cutoff }
  }

  fun formatIdleDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return when {
      hrs > 0 -> "${hrs}h ${mins}m ${secs}s"
      mins > 0 -> "${mins}m ${secs}s"
      else -> "${secs}s"
    }
  }

  fun formatRtt(rttMs: Long): String {
    return if (rttMs >= 1000L) {
      String.format(Locale.US, "%.2f s (%d ms)", rttMs / 1000.0, rttMs)
    } else {
      "$rttMs ms"
    }
  }
}
