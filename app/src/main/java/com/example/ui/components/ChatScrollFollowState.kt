package com.example.ui.components

data class BufferIdentity(
  val serverId: Long?,
  val bufferKey: String?
)

data class LogUpdateResult(
  val state: ChatScrollFollowState,
  val shouldScrollToBottom: Boolean
)

/**
 * Pure state machine governing auto-scroll ("follow tail") behavior for
 * IRC Status and chat buffers.
 *
 * - Defaults to following the live tail (`isFollowingTail = true`).
 * - Pauses only when the user explicitly scrolls upward into history.
 * - Counts new lines arriving while paused (`pausedNewCount`) without yanking the viewport.
 * - Resumes when switching buffers/servers, reaching the bottom, tapping Jump to Latest,
 *   or sending a message.
 */
data class ChatScrollFollowState(
  val activeBuffer: BufferIdentity = BufferIdentity(null, null),
  val isFollowingTail: Boolean = true,
  val pausedNewCount: Int = 0,
  val lastSeenLogId: Long? = null
) {

  fun onBufferChanged(newBuffer: BufferIdentity): ChatScrollFollowState {
    if (newBuffer == activeBuffer) return this
    return ChatScrollFollowState(
      activeBuffer = newBuffer,
      isFollowingTail = true,
      pausedNewCount = 0,
      lastSeenLogId = null
    )
  }

  fun onUserScrolledUp(): ChatScrollFollowState {
    if (!isFollowingTail) return this
    return copy(isFollowingTail = false)
  }

  fun onReachedBottom(latestLogId: Long? = lastSeenLogId): ChatScrollFollowState {
    val resolvedId = latestLogId ?: lastSeenLogId
    if (isFollowingTail && pausedNewCount == 0 && lastSeenLogId == resolvedId) return this
    return copy(
      isFollowingTail = true,
      pausedNewCount = 0,
      lastSeenLogId = resolvedId
    )
  }

  fun onJumpToLatestClicked(latestLogId: Long? = lastSeenLogId): ChatScrollFollowState {
    return copy(
      isFollowingTail = true,
      pausedNewCount = 0,
      lastSeenLogId = latestLogId ?: lastSeenLogId
    )
  }

  fun onMessageSent(latestLogId: Long? = lastSeenLogId): ChatScrollFollowState {
    return copy(
      isFollowingTail = true,
      pausedNewCount = 0,
      lastSeenLogId = latestLogId ?: lastSeenLogId
    )
  }

  /**
   * Processes an updated snapshot of visible log IDs for the active buffer.
   * Tracks monotonic Room log IDs so auto-scroll continues reliably even after
   * the 600-line display cap stops changing list size.
   */
  fun onLogsUpdated(logIds: List<Long>): LogUpdateResult {
    val latestId = logIds.lastOrNull()
    if (latestId == null) {
      return LogUpdateResult(
        state = copy(pausedNewCount = 0, lastSeenLogId = null),
        shouldScrollToBottom = false
      )
    }

    if (isFollowingTail) {
      return LogUpdateResult(
        state = copy(
          pausedNewCount = 0,
          lastSeenLogId = latestId
        ),
        shouldScrollToBottom = true
      )
    }

    val previousId = lastSeenLogId
    val newlyArrived = when {
      previousId == null -> 0
      latestId <= previousId -> 0
      else -> logIds.count { it > previousId }
    }
    return LogUpdateResult(
      state = copy(
        pausedNewCount = pausedNewCount + newlyArrived,
        lastSeenLogId = if (previousId == null) latestId else maxOf(previousId, latestId)
      ),
      shouldScrollToBottom = false
    )
  }
}
