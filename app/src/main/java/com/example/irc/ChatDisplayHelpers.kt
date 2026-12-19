package com.example.irc

import com.example.data.db.ChatLogEntity
import com.example.data.db.MessageType
import com.example.data.db.ServerProfileEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface ChatFeedItem {
  val stableKey: String

  data class SingleMessage(val log: ChatLogEntity) : ChatFeedItem {
    override val stableKey: String = "msg_${log.id}"
  }

  data class CollapsedPresenceGroup(
    val groupKey: Long,
    val events: List<ChatLogEntity>
  ) : ChatFeedItem {
    override val stableKey: String = "grp_$groupKey"
  }
}

object ChatDisplayHelpers {

  fun formatChatTimestamp(
    timestampMs: Long,
    use24HourClock: Boolean,
    showSeconds: Boolean,
    showFullDate: Boolean = false,
    timeZone: TimeZone = TimeZone.getDefault()
  ): String {
    val timePattern = when {
      use24HourClock && showSeconds -> "HH:mm:ss"
      use24HourClock -> "HH:mm"
      showSeconds -> "h:mm:ss a"
      else -> "h:mm a"
    }
    val pattern = if (showFullDate) "MM-dd $timePattern" else timePattern
    val sdf = SimpleDateFormat(pattern, Locale.US).apply {
      this.timeZone = timeZone
    }
    return sdf.format(Date(timestampMs))
  }

  fun isPresenceEventType(type: MessageType): Boolean = when (type) {
    MessageType.JOIN,
    MessageType.PART,
    MessageType.QUIT,
    MessageType.NICK -> true
    else -> false
  }

  fun filterVisibleLogs(
    logs: List<ChatLogEntity>,
    showPresenceEvents: Boolean
  ): List<ChatLogEntity> {
    if (showPresenceEvents) return logs
    return logs.filterNot { isPresenceEventType(MessageType.fromString(it.messageType)) }
  }

  fun buildChatFeedItems(
    logs: List<ChatLogEntity>,
    showPresenceEvents: Boolean,
    collapsePresenceEvents: Boolean
  ): List<ChatFeedItem> {
    val visible = filterVisibleLogs(logs, showPresenceEvents)
    if (!collapsePresenceEvents || !showPresenceEvents) {
      return visible.map { ChatFeedItem.SingleMessage(it) }
    }

    val result = ArrayList<ChatFeedItem>(visible.size)
    val run = ArrayList<ChatLogEntity>()

    fun flushRun() {
      if (run.isNotEmpty()) {
        val snapshot = run.toList()
        result.add(
          ChatFeedItem.CollapsedPresenceGroup(
            groupKey = snapshot.first().id,
            events = snapshot
          )
        )
        run.clear()
      }
    }

    for (log in visible) {
      val type = MessageType.fromString(log.messageType)
      if (isPresenceEventType(type)) {
        run.add(log)
      } else {
        flushRun()
        result.add(ChatFeedItem.SingleMessage(log))
      }
    }
    flushRun()
    return result
  }

  fun summarizePresenceEvents(events: List<ChatLogEntity>): String {
    if (events.isEmpty()) return ""
    var joins = 0
    var parts = 0
    var quits = 0
    var nicks = 0
    for (event in events) {
      when (MessageType.fromString(event.messageType)) {
        MessageType.JOIN -> joins++
        MessageType.PART -> parts++
        MessageType.QUIT -> quits++
        MessageType.NICK -> nicks++
        else -> Unit
      }
    }
    val partsList = buildList {
      if (joins > 0) add(if (joins == 1) "1 join" else "$joins joins")
      if (parts > 0) add(if (parts == 1) "1 part" else "$parts parts")
      if (quits > 0) add(if (quits == 1) "1 quit" else "$quits quits")
      if (nicks > 0) add(if (nicks == 1) "1 nick change" else "$nicks nick changes")
    }
    val summary = partsList.joinToString(", ")
    if (events.size == 1) {
      val actor = events.first().senderNick.trim()
      if (actor.isNotEmpty()) {
        return "$summary · $actor"
      }
    }
    return summary
  }

  fun orderServerBuffers(
    buffers: Collection<BufferState>,
    autoJoinKeys: Set<String>,
    sortChannelsAlphabetically: Boolean,
    sortAutoJoinChannelsFirst: Boolean
  ): List<BufferState> {
    val indexed = buffers.mapIndexed { idx, buf -> idx to buf }
    return indexed.sortedWith(
      compareBy<Pair<Int, BufferState>> { (_, buf) ->
        when (buf.type) {
          BufferType.STATUS -> 0
          BufferType.CHANNEL -> 1
          BufferType.QUERY -> 2
        }
      }.thenBy { (_, buf) ->
        if (sortAutoJoinChannelsFirst && buf.type == BufferType.CHANNEL) {
          val normalizedKey = ServerProfileEntity.normalizeChannelName(buf.displayName).lowercase(Locale.ROOT)
          if (normalizedKey in autoJoinKeys) 0 else 1
        } else {
          0
        }
      }.thenBy { (_, buf) ->
        if (buf.type == BufferType.CHANNEL && !sortChannelsAlphabetically) {
          ""
        } else {
          buf.displayName.lowercase(Locale.ROOT)
        }
      }.thenBy { (idx, _) -> idx }
    ).map { it.second }
  }

  fun aggregateBadgeTotals(buffers: Collection<BufferState>): BufferBadgeTotals {
    var unread = 0
    var mentions = 0
    for (buf in buffers) {
      unread += buf.unreadCount.coerceAtLeast(0)
      mentions += buf.mentionCount.coerceAtLeast(0)
    }
    return BufferBadgeTotals(unreadCount = unread, mentionCount = mentions)
  }
}

data class BufferBadgeTotals(
  val unreadCount: Int = 0,
  val mentionCount: Int = 0
)
