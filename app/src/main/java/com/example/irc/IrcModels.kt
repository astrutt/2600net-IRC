package com.example.irc

const val STATUS_BUFFER_KEY = "*status"

enum class ConnectionStatus {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
  RECONNECTING,
  ERROR
}

enum class BufferType {
  STATUS,
  CHANNEL,
  QUERY
}

data class ChannelUser(
  val nick: String,
  val prefix: Char? = null
) : Comparable<ChannelUser> {
  private fun rank(): Int = when (prefix) {
    '~' -> 0
    '&' -> 1
    '@' -> 2
    '%' -> 3
    '+' -> 4
    else -> 5
  }

  override fun compareTo(other: ChannelUser): Int {
    val rankCmp = rank().compareTo(other.rank())
    return if (rankCmp != 0) rankCmp else nick.compareTo(other.nick, ignoreCase = true)
  }

  fun displayLabel(): String = if (prefix != null) "$prefix$nick" else nick
}

data class BufferState(
  val serverId: Long,
  val key: String,
  val displayName: String,
  val type: BufferType,
  val topic: String = "",
  val users: List<ChannelUser> = emptyList(),
  val unreadCount: Int = 0,
  val mentionCount: Int = 0,
  val isJoined: Boolean = true
)

data class ServerRuntimeState(
  val serverId: Long,
  val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
  val currentNick: String = "",
  val isAway: Boolean = false,
  val awayMessage: String = "",
  val statusDetail: String = "",
  val isSslActive: Boolean = false,
  val isCertPinned: Boolean = false,
  val reconnectAttempt: Int = 0,
  val pingMs: Long? = null,
  val buffers: Map<String, BufferState> = mapOf(
    STATUS_BUFFER_KEY to BufferState(
      serverId = serverId,
      key = STATUS_BUFFER_KEY,
      displayName = "Status",
      type = BufferType.STATUS
    )
  )
)

data class BufferTarget(
  val serverId: Long,
  val bufferKey: String
)
