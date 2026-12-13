package com.example.irc

import java.util.Locale

data class NoticeDestination(
  val bufferKey: String,
  val bufferDisplayName: String,
  val bufferType: BufferType
)

object NoticeRouter {
  private val STATUSMSG_PREFIXES = setOf('~', '&', '@', '%', '+')

  /**
   * Extracts a channel target from a NOTICE destination, supporting standard
   * `#channel` / `&channel` targets as well as STATUSMSG prefixes (`@#channel`, `+#channel`).
   */
  fun extractChannelTarget(target: String): String? {
    val trimmed = target.trim()
    if (trimmed.isEmpty()) return null
    val hashIdx = trimmed.indexOf('#')
    if (hashIdx >= 0 && trimmed.substring(0, hashIdx).all { it in STATUSMSG_PREFIXES }) {
      return trimmed.substring(hashIdx).takeIf { it.length > 1 }
    }
    if (trimmed.startsWith("&") && trimmed.length > 1) {
      return trimmed
    }
    return null
  }

  /**
   * Returns true when a NOTICE originates from the IRC server itself rather than a user
   * or IRC service (such as NickServ or ChanServ).
   */
  fun isServerNotice(
    senderHostmask: String,
    target: String,
    serverHost: String
  ): Boolean {
    val trimmedPrefix = senderHostmask.trim()
    val trimmedTarget = target.trim()
    if (trimmedPrefix.isEmpty()) return true
    if (trimmedTarget == "*" || trimmedTarget.equals("AUTH", ignoreCase = true)) return true
    val hasUserMask = trimmedPrefix.contains('!') || trimmedPrefix.contains('@')
    if (!hasUserMask) {
      if (trimmedPrefix.contains('.') || trimmedPrefix.equals(serverHost.trim(), ignoreCase = true)) {
        return true
      }
    }
    return false
  }

  /**
   * Resolves the destination buffer for an incoming non-CTCP IRC NOTICE:
   * 1. Channel-targeted notices stay in their target channel.
   * 2. Server notices always stay in the server's Status console.
   * 3. User and services notices default to the server's Status console, or route to
   *    the currently active window on the same server when [routeNoticesToActiveBuffer]
   *    is enabled (falling back to that server's Status console when viewing another server).
   */
  fun resolveDestination(
    serverId: Long,
    serverHost: String,
    senderHostmask: String,
    target: String,
    routeNoticesToActiveBuffer: Boolean,
    activeBuffer: BufferTarget?,
    serverState: ServerRuntimeState?
  ): NoticeDestination {
    val channelTarget = extractChannelTarget(target)
    if (channelTarget != null) {
      return NoticeDestination(
        bufferKey = channelTarget.lowercase(Locale.ROOT),
        bufferDisplayName = channelTarget,
        bufferType = BufferType.CHANNEL
      )
    }

    if (isServerNotice(senderHostmask, target, serverHost)) {
      return statusDestination()
    }

    if (routeNoticesToActiveBuffer && activeBuffer != null && activeBuffer.serverId == serverId) {
      val activeBuf = serverState?.buffers?.get(activeBuffer.bufferKey)
      if (activeBuf != null) {
        return NoticeDestination(
          bufferKey = activeBuf.key,
          bufferDisplayName = activeBuf.displayName,
          bufferType = activeBuf.type
        )
      }
    }

    return statusDestination()
  }

  private fun statusDestination(): NoticeDestination = NoticeDestination(
    bufferKey = STATUS_BUFFER_KEY,
    bufferDisplayName = "Status",
    bufferType = BufferType.STATUS
  )
}
