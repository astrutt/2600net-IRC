package com.example

import com.example.data.db.ChatLogEntity
import com.example.data.db.MessageType
import com.example.irc.BufferState
import com.example.irc.BufferType
import com.example.irc.ChatDisplayHelpers
import com.example.irc.ChatFeedItem
import com.example.irc.STATUS_BUFFER_KEY
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDisplayHelpersTest {

  private fun sampleLog(
    id: Long,
    type: MessageType,
    sender: String = "alice",
    content: String = "sample"
  ): ChatLogEntity = ChatLogEntity(
    id = id,
    serverId = 1L,
    bufferKey = "##2600",
    bufferDisplayName = "##2600",
    timestamp = 1_700_000_000_000L + id * 1000L,
    senderNick = sender,
    messageType = type.name,
    rawContent = content,
    plainContent = content
  )

  @Test
  fun formatChatTimestampSupports24Hour12HourSecondsAndFullDate() {
    val utc = TimeZone.getTimeZone("UTC")
    val cal = Calendar.getInstance(utc).apply {
      set(2026, Calendar.DECEMBER, 15, 14, 5, 9)
      set(Calendar.MILLISECOND, 0)
    }
    val ts = cal.timeInMillis

    assertEquals("14:05", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = true, showSeconds = false, showFullDate = false, timeZone = utc))
    assertEquals("14:05:09", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = true, showSeconds = true, showFullDate = false, timeZone = utc))
    assertEquals("2:05 PM", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = false, showSeconds = false, showFullDate = false, timeZone = utc))
    assertEquals("2:05:09 PM", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = false, showSeconds = true, showFullDate = false, timeZone = utc))
    assertEquals("12-15 14:05:09", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = true, showSeconds = true, showFullDate = true, timeZone = utc))
    assertEquals("12-15 2:05 PM", ChatDisplayHelpers.formatChatTimestamp(ts, use24HourClock = false, showSeconds = false, showFullDate = true, timeZone = utc))
  }

  @Test
  fun filterVisibleLogsHidesNickJoinPartAndQuitWhenPresenceDisabled() {
    val logs = listOf(
      sampleLog(1, MessageType.PRIVMSG, "alice", "hi"),
      sampleLog(2, MessageType.JOIN, "bob", "bob joined"),
      sampleLog(3, MessageType.NICK, "bob", "bob is now bob_away"),
      sampleLog(4, MessageType.PART, "bob_away", "bob_away left"),
      sampleLog(5, MessageType.QUIT, "carol", "carol quit"),
      sampleLog(6, MessageType.ACTION, "alice", "waves")
    )

    val hidden = ChatDisplayHelpers.filterVisibleLogs(logs, showPresenceEvents = false)
    assertEquals(listOf(1L, 6L), hidden.map { it.id })

    val shown = ChatDisplayHelpers.filterVisibleLogs(logs, showPresenceEvents = true)
    assertEquals(6, shown.size)
  }

  @Test
  fun buildChatFeedItemsCollapsesConsecutivePresenceRunsAndSummarizesCleanly() {
    val logs = listOf(
      sampleLog(1, MessageType.PRIVMSG, "alice", "hello"),
      sampleLog(2, MessageType.JOIN, "bob", "bob joined"),
      sampleLog(3, MessageType.JOIN, "carol", "carol joined"),
      sampleLog(4, MessageType.NICK, "bob", "bob is now bob2"),
      sampleLog(5, MessageType.PART, "carol", "carol left"),
      sampleLog(6, MessageType.PRIVMSG, "alice", "back to chat"),
      sampleLog(7, MessageType.QUIT, "dave", "dave quit")
    )

    val uncollapsed = ChatDisplayHelpers.buildChatFeedItems(
      logs = logs,
      showPresenceEvents = true,
      collapsePresenceEvents = false
    )
    assertEquals(7, uncollapsed.size)
    assertTrue(uncollapsed.all { it is ChatFeedItem.SingleMessage })

    val collapsed = ChatDisplayHelpers.buildChatFeedItems(
      logs = logs,
      showPresenceEvents = true,
      collapsePresenceEvents = true
    )
    assertEquals(4, collapsed.size)
    assertTrue(collapsed[0] is ChatFeedItem.SingleMessage)
    val firstGroup = collapsed[1] as ChatFeedItem.CollapsedPresenceGroup
    assertEquals(2L, firstGroup.groupKey)
    assertEquals(listOf(2L, 3L, 4L, 5L), firstGroup.events.map { it.id })
    assertEquals("2 joins, 1 part, 1 nick change", ChatDisplayHelpers.summarizePresenceEvents(firstGroup.events))

    assertTrue(collapsed[2] is ChatFeedItem.SingleMessage)
    val secondGroup = collapsed[3] as ChatFeedItem.CollapsedPresenceGroup
    assertEquals(7L, secondGroup.groupKey)
    assertEquals("1 quit · dave", ChatDisplayHelpers.summarizePresenceEvents(secondGroup.events))
  }

  @Test
  fun orderServerBuffersSupportsJoinOrderAlphabeticalAndAutoJoinFirst() {
    val buffers = listOf(
      BufferState(1L, STATUS_BUFFER_KEY, "Status", BufferType.STATUS),
      BufferState(1L, "#zeta", "#zeta", BufferType.CHANNEL),
      BufferState(1L, "#alpha", "#alpha", BufferType.CHANNEL),
      BufferState(1L, "##2600", "##2600", BufferType.CHANNEL),
      BufferState(1L, "#mid", "#mid", BufferType.CHANNEL),
      BufferState(1L, "bob", "bob", BufferType.QUERY),
      BufferState(1L, "alice", "alice", BufferType.QUERY)
    )
    val autoJoinKeys = setOf("#mid", "#zeta")

    // 1. Alphabetical ON, Auto-join first OFF
    val alphaOnly = ChatDisplayHelpers.orderServerBuffers(
      buffers = buffers,
      autoJoinKeys = autoJoinKeys,
      sortChannelsAlphabetically = true,
      sortAutoJoinChannelsFirst = false
    )
    assertEquals(
      listOf("Status", "##2600", "#alpha", "#mid", "#zeta", "alice", "bob"),
      alphaOnly.map { it.displayName }
    )

    // 2. Alphabetical OFF, Auto-join first OFF -> preserves channel join order
    val joinOrder = ChatDisplayHelpers.orderServerBuffers(
      buffers = buffers,
      autoJoinKeys = autoJoinKeys,
      sortChannelsAlphabetically = false,
      sortAutoJoinChannelsFirst = false
    )
    assertEquals(
      listOf("Status", "#zeta", "#alpha", "##2600", "#mid", "alice", "bob"),
      joinOrder.map { it.displayName }
    )

    // 3. Alphabetical ON, Auto-join first ON
    val autoJoinAlpha = ChatDisplayHelpers.orderServerBuffers(
      buffers = buffers,
      autoJoinKeys = autoJoinKeys,
      sortChannelsAlphabetically = true,
      sortAutoJoinChannelsFirst = true
    )
    assertEquals(
      listOf("Status", "#mid", "#zeta", "##2600", "#alpha", "alice", "bob"),
      autoJoinAlpha.map { it.displayName }
    )

    // 4. Alphabetical OFF, Auto-join first ON -> auto-join first in join order, then others in join order
    val autoJoinJoinOrder = ChatDisplayHelpers.orderServerBuffers(
      buffers = buffers,
      autoJoinKeys = autoJoinKeys,
      sortChannelsAlphabetically = false,
      sortAutoJoinChannelsFirst = true
    )
    assertEquals(
      listOf("Status", "#zeta", "#mid", "#alpha", "##2600", "alice", "bob"),
      autoJoinJoinOrder.map { it.displayName }
    )
  }

  @Test
  fun aggregateBadgeTotalsSumsUnreadAndMentionsAndClampsNegatives() {
    val emptyTotals = ChatDisplayHelpers.aggregateBadgeTotals(emptyList())
    assertEquals(0, emptyTotals.unreadCount)
    assertEquals(0, emptyTotals.mentionCount)

    val buffers = listOf(
      BufferState(1L, STATUS_BUFFER_KEY, "Status", BufferType.STATUS, unreadCount = 1, mentionCount = 0),
      BufferState(1L, "##2600", "##2600", BufferType.CHANNEL, unreadCount = 4, mentionCount = 2),
      BufferState(1L, "#linux", "#linux", BufferType.CHANNEL, unreadCount = -2, mentionCount = 1),
      BufferState(1L, "alice", "alice", BufferType.QUERY, unreadCount = 3, mentionCount = 3)
    )

    val serverTotals = ChatDisplayHelpers.aggregateBadgeTotals(buffers)
    assertEquals(8, serverTotals.unreadCount)
    assertEquals(6, serverTotals.mentionCount)

    val channelTotals = ChatDisplayHelpers.aggregateBadgeTotals(
      buffers.filter { it.type == BufferType.CHANNEL }
    )
    assertEquals(4, channelTotals.unreadCount)
    assertEquals(3, channelTotals.mentionCount)
  }
}
