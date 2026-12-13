package com.example.irc

import com.example.data.db.IgnoreEntryEntity

/**
 * Matches incoming IRC senders against user-configured ignore rules.
 *
 * Rules containing '!' or '@' are matched against the full IRC hostmask
 * (nick!user@host) if available; plain rules (e.g. "troll" or "bot*") are
 * matched against the sender's nickname. Both forms support case-insensitive
 * '*' (0+ chars) and '?' (single char) IRC wildcards.
 */
object IgnoreMatcher {

  fun isIgnored(
    serverId: Long,
    senderNick: String,
    senderHostmask: String,
    entries: List<IgnoreEntryEntity>
  ): Boolean {
    if (entries.isEmpty()) return false
    val nick = senderNick.trim()
    val hostmask = senderHostmask.trim().ifBlank { nick }
    if (nick.isEmpty() && hostmask.isEmpty()) return false

    return entries.any { entry ->
      (entry.serverId == null || entry.serverId == serverId) &&
        matchesPattern(entry.pattern, nick, hostmask)
    }
  }

  fun matchesPattern(
    rawPattern: String,
    senderNick: String,
    senderHostmask: String = senderNick
  ): Boolean {
    val pattern = rawPattern.trim()
    if (pattern.isEmpty()) return false
    val isHostmaskPattern = pattern.contains('!') || pattern.contains('@')
    val candidate = if (isHostmaskPattern) {
      senderHostmask.trim().ifBlank { senderNick.trim() }
    } else {
      senderNick.trim()
    }
    if (candidate.isEmpty()) return false
    return globMatchesIgnoreCase(pattern, candidate)
  }

  fun globMatchesIgnoreCase(pattern: String, text: String): Boolean {
    val p = pattern.lowercase()
    val t = text.lowercase()
    var pi = 0
    var ti = 0
    var starIdx = -1
    var matchIdx = 0

    while (ti < t.length) {
      when {
        pi < p.length && (p[pi] == '?' || p[pi] == t[ti]) -> {
          pi++
          ti++
        }
        pi < p.length && p[pi] == '*' -> {
          starIdx = pi
          matchIdx = ti
          pi++
        }
        starIdx != -1 -> {
          pi = starIdx + 1
          matchIdx++
          ti = matchIdx
        }
        else -> return false
      }
    }

    while (pi < p.length && p[pi] == '*') {
      pi++
    }
    return pi == p.length
  }
}
