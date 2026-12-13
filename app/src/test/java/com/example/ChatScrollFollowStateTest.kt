package com.example

import com.example.ui.components.BufferIdentity
import com.example.ui.components.ChatScrollFollowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollFollowStateTest {

  @Test
  fun defaultState_followsTailWithZeroPausedCount() {
    val state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "*status"))
    assertTrue(state.isFollowingTail)
    assertEquals(0, state.pausedNewCount)
    assertNull(state.lastSeenLogId)
  }

  @Test
  fun fastMotdBursts_stayPinnedToTailWithoutPausing() {
    var state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "*status"))

    val burst1 = state.onLogsUpdated((1L..15L).toList())
    assertTrue(burst1.shouldScrollToBottom)
    assertTrue(burst1.state.isFollowingTail)
    assertEquals(15L, burst1.state.lastSeenLogId)
    state = burst1.state

    val burst2 = state.onLogsUpdated((1L..45L).toList())
    assertTrue(burst2.shouldScrollToBottom)
    assertTrue(burst2.state.isFollowingTail)
    assertEquals(0, burst2.state.pausedNewCount)
    assertEquals(45L, burst2.state.lastSeenLogId)
  }

  @Test
  fun sixHundredLineCap_continuesScrollingAsLatestIdAdvances() {
    var state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "#2600"))

    // Initial full 600-line window
    val initial = state.onLogsUpdated((1L..600L).toList())
    assertTrue(initial.shouldScrollToBottom)
    assertEquals(600L, initial.state.lastSeenLogId)
    state = initial.state

    // Next message slides the 600-item window forward (size remains 600)
    val sliding1 = state.onLogsUpdated((2L..601L).toList())
    assertEquals(600, (2L..601L).count())
    assertTrue(sliding1.shouldScrollToBottom)
    assertTrue(sliding1.state.isFollowingTail)
    assertEquals(601L, sliding1.state.lastSeenLogId)
    state = sliding1.state

    // Burst of 5 more lines past cap
    val sliding2 = state.onLogsUpdated((7L..606L).toList())
    assertTrue(sliding2.shouldScrollToBottom)
    assertEquals(606L, sliding2.state.lastSeenLogId)
  }

  @Test
  fun userScrollUp_pausesAutoScrollAndTracksPausedNewCount() {
    var state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "#2600"))
      .onLogsUpdated((1L..50L).toList()).state

    state = state.onUserScrolledUp()
    assertFalse(state.isFollowingTail)
    assertEquals(0, state.pausedNewCount)

    // 3 new lines arrive while user is reading history
    val update1 = state.onLogsUpdated((1L..53L).toList())
    assertFalse(update1.shouldScrollToBottom)
    assertFalse(update1.state.isFollowingTail)
    assertEquals(3, update1.state.pausedNewCount)
    assertEquals(53L, update1.state.lastSeenLogId)
    state = update1.state

    // 2 more lines arrive
    val update2 = state.onLogsUpdated((1L..55L).toList())
    assertFalse(update2.shouldScrollToBottom)
    assertEquals(5, update2.state.pausedNewCount)
    assertEquals(55L, update2.state.lastSeenLogId)
  }

  @Test
  fun filteringOlderEventsWhilePaused_doesNotInflatePausedCount() {
    var state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "#2600"))
      .onLogsUpdated((1L..40L).toList()).state
      .onUserScrolledUp()

    // Suppose JOIN/PART toggle removes some older rows without adding newer IDs
    val filtered = state.onLogsUpdated((1L..40L).filter { it % 2L == 0L })
    assertFalse(filtered.shouldScrollToBottom)
    assertEquals(0, filtered.state.pausedNewCount)
    assertEquals(40L, filtered.state.lastSeenLogId)
  }

  @Test
  fun resumeActions_reengageFollowTailAndResetPausedCount() {
    val paused = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "#2600"))
      .onLogsUpdated((1L..20L).toList()).state
      .onUserScrolledUp()
      .onLogsUpdated((1L..27L).toList()).state
    assertFalse(paused.isFollowingTail)
    assertEquals(7, paused.pausedNewCount)

    val reachedBottom = paused.onReachedBottom()
    assertTrue(reachedBottom.isFollowingTail)
    assertEquals(0, reachedBottom.pausedNewCount)
    assertEquals(27L, reachedBottom.lastSeenLogId)

    val jumped = paused.onJumpToLatestClicked(27L)
    assertTrue(jumped.isFollowingTail)
    assertEquals(0, jumped.pausedNewCount)

    val sent = paused.onMessageSent(27L)
    assertTrue(sent.isFollowingTail)
    assertEquals(0, sent.pausedNewCount)
  }

  @Test
  fun switchingServersWithSameBufferKey_resetsToFollowTail() {
    val pausedServer1Status = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "*status"))
      .onLogsUpdated((1L..100L).toList()).state
      .onUserScrolledUp()
      .onLogsUpdated((1L..104L).toList()).state
    assertFalse(pausedServer1Status.isFollowingTail)
    assertEquals(4, pausedServer1Status.pausedNewCount)

    // Switch to *status on Server 2
    val server2Status = pausedServer1Status.onBufferChanged(BufferIdentity(2L, "*status"))
    assertEquals(BufferIdentity(2L, "*status"), server2Status.activeBuffer)
    assertTrue(server2Status.isFollowingTail)
    assertEquals(0, server2Status.pausedNewCount)
    assertNull(server2Status.lastSeenLogId)

    // Existing logs on Server 2 snap immediately to tail
    val loaded = server2Status.onLogsUpdated((500L..540L).toList())
    assertTrue(loaded.shouldScrollToBottom)
    assertEquals(540L, loaded.state.lastSeenLogId)
  }

  @Test
  fun emptyBuffer_clearsLastSeenIdAndDoesNotRequestScroll() {
    val state = ChatScrollFollowState(activeBuffer = BufferIdentity(1L, "#empty"))
      .onLogsUpdated((1L..10L).toList()).state

    val cleared = state.onLogsUpdated(emptyList())
    assertFalse(cleared.shouldScrollToBottom)
    assertNull(cleared.state.lastSeenLogId)
    assertEquals(0, cleared.state.pausedNewCount)
  }
}
