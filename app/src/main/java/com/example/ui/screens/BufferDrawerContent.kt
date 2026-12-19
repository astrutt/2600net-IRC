package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.ServerProfileEntity
import com.example.irc.BufferState
import com.example.irc.BufferTarget
import com.example.irc.BufferType
import com.example.irc.ChatDisplayHelpers
import com.example.irc.ConnectionStatus
import com.example.irc.PingQuality
import com.example.irc.STATUS_BUFFER_KEY
import com.example.irc.ServerLagTracker
import com.example.irc.ServerRuntimeState
import com.example.ui.components.StatusLed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun BufferDrawerContent(
  servers: List<ServerProfileEntity>,
  runtimeStates: Map<Long, ServerRuntimeState>,
  activeBuffer: BufferTarget?,
  mutedBuffers: Set<Pair<Long, String>>,
  collapsedServerIds: Set<Long>,
  collapsedChannelGroupServerIds: Set<Long>,
  sortChannelsAlphabetically: Boolean,
  sortAutoJoinChannelsFirst: Boolean,
  onSelectBuffer: (Long, String) -> Unit,
  onToggleServerCollapsed: (Long) -> Unit,
  onToggleChannelGroupCollapsed: (Long) -> Unit,
  onToggleAutoJoin: (Long, String) -> Unit,
  onConnectServer: (Long) -> Unit,
  onDisconnectServer: (Long) -> Unit,
  onOpenJoinDialog: (ServerProfileEntity) -> Unit,
  onCloseBuffer: (Long, String) -> Unit,
  onOpenNetworks: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = ScuttleTheme.colors
  val connectedCount = runtimeStates.values.count { it.status == ConnectionStatus.CONNECTED }
  var drawerToast by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  var drawerToastSeq by remember { mutableIntStateOf(0) }

  LaunchedEffect(drawerToastSeq) {
    if (drawerToastSeq > 0) {
      delay(2400L)
      drawerToast = null
    }
  }

  Column(
    modifier = modifier
      .fillMaxHeight()
      .background(colors.surface)
      .statusBarsPadding()
      .navigationBarsPadding()
  ) {
    // Brand Header
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.canvas),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "#_",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = colors.accent
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = "2600net IRC",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
          )
          Text(
            text = if (connectedCount == 0) "Offline" else "$connectedCount network${if (connectedCount == 1) "" else "s"} online",
            style = MaterialTheme.typography.labelSmall,
            color = if (connectedCount > 0) colors.live else colors.textMuted
          )
        }
      }
      IconButton(
        onClick = onOpenNetworks,
        modifier = Modifier.testTag("drawer_add_server_button")
      ) {
        Icon(
          imageVector = Icons.Default.Add,
          contentDescription = "Manage connections",
          tint = colors.accent
        )
      }
    }

    HorizontalDivider(color = colors.border)

    // Multi-server buffer tree
    LazyColumn(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .padding(vertical = 6.dp)
    ) {
      items(servers, key = { it.id }) { server ->
        val runtime = runtimeStates[server.id] ?: ServerRuntimeState(serverId = server.id)
        ServerTreeSection(
          server = server,
          runtime = runtime,
          activeBuffer = activeBuffer,
          mutedBuffers = mutedBuffers,
          isServerCollapsed = server.id in collapsedServerIds,
          isChannelsCollapsed = server.id in collapsedChannelGroupServerIds,
          sortChannelsAlphabetically = sortChannelsAlphabetically,
          sortAutoJoinChannelsFirst = sortAutoJoinChannelsFirst,
          onSelectBuffer = onSelectBuffer,
          onToggleServerCollapsed = { onToggleServerCollapsed(server.id) },
          onToggleChannelGroupCollapsed = { onToggleChannelGroupCollapsed(server.id) },
          onToggleAutoJoin = { channelName, currentlyAutoJoin ->
            onToggleAutoJoin(server.id, channelName)
            val willBeAutoJoin = !currentlyAutoJoin
            drawerToast = (
              if (willBeAutoJoin) "Saved $channelName to auto-join"
              else "Removed $channelName from auto-join"
            ) to willBeAutoJoin
            drawerToastSeq++
          },
          onConnect = { onConnectServer(server.id) },
          onDisconnect = { onDisconnectServer(server.id) },
          onJoinChannel = { onOpenJoinDialog(server) },
          onCloseBuffer = { key -> onCloseBuffer(server.id, key) }
        )
      }
    }

    AnimatedVisibility(
      visible = drawerToast != null,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically()
    ) {
      drawerToast?.let { (message, saved) ->
        Surface(
          color = colors.surfaceElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (saved) colors.live.copy(alpha = 0.5f) else colors.border),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("drawer_auto_join_toast")
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = if (saved) Icons.Filled.Forum else Icons.Outlined.Forum,
              contentDescription = null,
              tint = if (saved) colors.live else colors.textMuted,
              modifier = Modifier.size(16.dp)
            )
            Text(
              text = message,
              style = MaterialTheme.typography.labelSmall,
              color = colors.textPrimary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }

    HorizontalDivider(color = colors.border)

    // Footer navigation buttons
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
      DrawerFooterAction(
        icon = Icons.Default.Dns,
        label = "Connections",
        tag = "nav_networks_button",
        onClick = onOpenNetworks
      )
      DrawerFooterAction(
        icon = Icons.Default.Settings,
        label = "Settings",
        tag = "nav_settings_button",
        onClick = onOpenSettings
      )
    }
  }
}

@Composable
private fun ServerTreeSection(
  server: ServerProfileEntity,
  runtime: ServerRuntimeState,
  activeBuffer: BufferTarget?,
  mutedBuffers: Set<Pair<Long, String>>,
  isServerCollapsed: Boolean,
  isChannelsCollapsed: Boolean,
  sortChannelsAlphabetically: Boolean,
  sortAutoJoinChannelsFirst: Boolean,
  onSelectBuffer: (Long, String) -> Unit,
  onToggleServerCollapsed: () -> Unit,
  onToggleChannelGroupCollapsed: () -> Unit,
  onToggleAutoJoin: (channelName: String, currentlyAutoJoin: Boolean) -> Unit,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onJoinChannel: () -> Unit,
  onCloseBuffer: (String) -> Unit
) {
  val colors = ScuttleTheme.colors
  val isLive = runtime.status == ConnectionStatus.CONNECTED ||
    runtime.status == ConnectionStatus.CONNECTING ||
    runtime.status == ConnectionStatus.RECONNECTING
  val autoJoinKeys = remember(server.autoJoinChannels) { server.autoJoinChannelKeys() }

  // Buffers ordered: Status -> Channels (respecting auto-join-first & alphabetical settings) -> Queries
  val orderedBuffers = remember(
    runtime.buffers,
    autoJoinKeys,
    sortChannelsAlphabetically,
    sortAutoJoinChannelsFirst
  ) {
    ChatDisplayHelpers.orderServerBuffers(
      buffers = runtime.buffers.values,
      autoJoinKeys = autoJoinKeys,
      sortChannelsAlphabetically = sortChannelsAlphabetically,
      sortAutoJoinChannelsFirst = sortAutoJoinChannelsFirst
    )
  }
  val statusBuffers = remember(orderedBuffers) {
    orderedBuffers.filter { it.type == BufferType.STATUS }
  }
  val channelBuffers = remember(orderedBuffers) {
    orderedBuffers.filter { it.type == BufferType.CHANNEL }
  }
  val queryBuffers = remember(orderedBuffers) {
    orderedBuffers.filter { it.type == BufferType.QUERY }
  }
  val serverBadgeTotals = remember(orderedBuffers) {
    ChatDisplayHelpers.aggregateBadgeTotals(orderedBuffers)
  }
  val channelBadgeTotals = remember(channelBuffers) {
    ChatDisplayHelpers.aggregateBadgeTotals(channelBuffers)
  }
  val serverToggleCd = stringResource(
    if (isServerCollapsed) R.string.cd_expand_server else R.string.cd_collapse_server,
    server.name
  )

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 8.dp, vertical = 4.dp)
  ) {
    // Collapsible Server Header Row
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(8.dp))
        .clickable(onClick = onToggleServerCollapsed)
        .padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
        .semantics { contentDescription = serverToggleCd }
        .testTag("drawer_server_header_${server.id}"),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = if (isServerCollapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
        contentDescription = null,
        tint = colors.textMuted,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(4.dp))
      StatusLed(status = runtime.status)
      Spacer(modifier = Modifier.width(8.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Text(
            text = server.name,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
          )
          if (server.useSsl) {
            Icon(
              imageVector = if (server.hasPinnedCert) Icons.Default.GppMaybe else Icons.Default.Lock,
              contentDescription = if (server.hasPinnedCert) "Pinned TLS certificate" else "SSL enabled",
              tint = if (server.hasPinnedCert) colors.mention else colors.live,
              modifier = Modifier.size(13.dp)
            )
          }
          val pingMs = runtime.pingMs
          if (runtime.status == ConnectionStatus.CONNECTED && pingMs != null) {
            val latencyText = ServerLagTracker.formatLatency(pingMs)
            val pingContentDescription = stringResource(R.string.cd_server_ping, latencyText)
            val (badgeBg, badgeFg) = when (ServerLagTracker.classifyQuality(pingMs)) {
              PingQuality.GOOD -> colors.liveContainer to colors.live
              PingQuality.FAIR -> colors.mentionContainer to colors.mention
              PingQuality.HIGH -> colors.alertContainer to colors.alert
            }
            Surface(
              color = badgeBg,
              shape = RoundedCornerShape(4.dp),
              modifier = Modifier
                .semantics(mergeDescendants = true) { contentDescription = pingContentDescription }
                .testTag("drawer_ping_${server.id}")
            ) {
              Text(
                text = latencyText,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = badgeFg,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
              )
            }
          }
        }
        Text(
          text = "${server.host}:${server.port}",
          fontFamily = JetBrainsMonoFamily,
          fontSize = 10.sp,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      if (isServerCollapsed) {
        AggregatedBadgePills(
          mentionCount = serverBadgeTotals.mentionCount,
          unreadCount = serverBadgeTotals.unreadCount,
          tagPrefix = "drawer_server_badge_${server.id}"
        )
      }
      if (runtime.status == ConnectionStatus.CONNECTED) {
        IconButton(
          onClick = onJoinChannel,
          modifier = Modifier.testTag("drawer_join_${server.id}")
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "Join channel on ${server.name}",
            tint = colors.accent,
            modifier = Modifier.size(18.dp)
          )
        }
      }
      IconButton(
        onClick = { if (isLive) onDisconnect() else onConnect() },
        modifier = Modifier.testTag("drawer_power_${server.id}")
      ) {
        Icon(
          imageVector = Icons.Default.PowerSettingsNew,
          contentDescription = if (isLive) "Disconnect ${server.name}" else "Connect ${server.name}",
          tint = if (isLive) colors.alert else colors.live,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    AnimatedVisibility(
      visible = !isServerCollapsed,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically()
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Status buffer row(s)
        for (buffer in statusBuffers) {
          val selected = activeBuffer?.serverId == server.id && activeBuffer.bufferKey == buffer.key
          val isMuted = (server.id to buffer.key) in mutedBuffers
          BufferRowItem(
            buffer = buffer,
            selected = selected,
            isMuted = isMuted,
            isAutoJoin = false,
            onClick = { onSelectBuffer(server.id, buffer.key) },
            onToggleAutoJoin = null,
            onClose = null
          )
        }

        // Collapsible Joined Channels Sub-list
        if (channelBuffers.isNotEmpty()) {
          val channelsToggleCd = stringResource(
            if (isChannelsCollapsed) R.string.cd_expand_channels else R.string.cd_collapse_channels,
            server.name
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 40.dp)
              .padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 1.dp)
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onToggleChannelGroupCollapsed)
              .padding(horizontal = 8.dp, vertical = 4.dp)
              .semantics(mergeDescendants = true) { contentDescription = channelsToggleCd }
              .testTag("drawer_channels_header_${server.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(
              imageVector = if (isChannelsCollapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
              contentDescription = null,
              tint = colors.textMuted,
              modifier = Modifier.size(16.dp)
            )
            Text(
              text = "Channels (${channelBuffers.size})",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.textMuted,
              modifier = Modifier.weight(1f)
            )
            if (isChannelsCollapsed) {
              AggregatedBadgePills(
                mentionCount = channelBadgeTotals.mentionCount,
                unreadCount = channelBadgeTotals.unreadCount,
                tagPrefix = "drawer_channels_badge_${server.id}"
              )
            }
          }

          AnimatedVisibility(
            visible = !isChannelsCollapsed,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              for (buffer in channelBuffers) {
                val selected = activeBuffer?.serverId == server.id && activeBuffer.bufferKey == buffer.key
                val isMuted = (server.id to buffer.key) in mutedBuffers
                val isAutoJoin = ServerProfileEntity.normalizeChannelName(buffer.displayName)
                  .lowercase(Locale.ROOT) in autoJoinKeys
                BufferRowItem(
                  buffer = buffer,
                  selected = selected,
                  isMuted = isMuted,
                  isAutoJoin = isAutoJoin,
                  onClick = { onSelectBuffer(server.id, buffer.key) },
                  onToggleAutoJoin = { onToggleAutoJoin(buffer.displayName, isAutoJoin) },
                  onClose = { onCloseBuffer(buffer.key) }
                )
              }
            }
          }
        }

        // Direct Messages / Queries
        for (buffer in queryBuffers) {
          val selected = activeBuffer?.serverId == server.id && activeBuffer.bufferKey == buffer.key
          val isMuted = (server.id to buffer.key) in mutedBuffers
          BufferRowItem(
            buffer = buffer,
            selected = selected,
            isMuted = isMuted,
            isAutoJoin = false,
            onClick = { onSelectBuffer(server.id, buffer.key) },
            onToggleAutoJoin = null,
            onClose = { onCloseBuffer(buffer.key) }
          )
        }
      }
    }
  }
}

@Composable
private fun AggregatedBadgePills(
  mentionCount: Int,
  unreadCount: Int,
  tagPrefix: String
) {
  val colors = ScuttleTheme.colors
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    if (mentionCount > 0) {
      Surface(
        color = colors.mentionContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.testTag("${tagPrefix}_mentions")
      ) {
        Text(
          text = "@$mentionCount",
          style = MaterialTheme.typography.labelSmall,
          color = colors.mention,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    }
    if (unreadCount > 0) {
      Surface(
        color = colors.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.testTag("${tagPrefix}_unread")
      ) {
        Text(
          text = unreadCount.toString(),
          style = MaterialTheme.typography.labelSmall,
          color = colors.textPrimary,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BufferRowItem(
  buffer: BufferState,
  selected: Boolean,
  isMuted: Boolean,
  isAutoJoin: Boolean,
  onClick: () -> Unit,
  onToggleAutoJoin: (() -> Unit)?,
  onClose: (() -> Unit)?
) {
  val colors = ScuttleTheme.colors
  val haptics = LocalHapticFeedback.current
  val bg = if (selected) {
    if (colors.isDark) colors.accentContainer.copy(alpha = 0.45f) else colors.accentContainer
  } else {
    Color.Transparent
  }
  val textColor = when {
    selected -> colors.accent
    buffer.mentionCount > 0 -> colors.mention
    buffer.unreadCount > 0 -> colors.textPrimary
    else -> colors.textSecondary
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .padding(start = 8.dp, end = 2.dp, top = 1.dp, bottom = 1.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(bg)
      .clickable(onClick = onClick)
      .padding(start = 2.dp, end = 4.dp)
      .testTag("buffer_item_${buffer.serverId}_${buffer.key}"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (buffer.type == BufferType.CHANNEL && onToggleAutoJoin != null) {
      val autoJoinCd = stringResource(
        if (isAutoJoin) R.string.cd_channel_auto_join_on else R.string.cd_channel_auto_join_off,
        buffer.displayName
      )
      val longClickLabel = stringResource(
        if (isAutoJoin) R.string.action_remove_auto_join else R.string.action_add_auto_join
      )
      Box(
        modifier = Modifier
          .size(width = 36.dp, height = 44.dp)
          .clip(RoundedCornerShape(8.dp))
          .combinedClickable(
            onClick = onClick,
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onToggleAutoJoin()
            },
            onLongClickLabel = longClickLabel
          )
          .semantics { contentDescription = autoJoinCd }
          .testTag("buffer_auto_join_icon_${buffer.serverId}_${buffer.key}"),
        contentAlignment = Alignment.Center
      ) {
        Box(
          modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(
              if (isAutoJoin) colors.liveContainer.copy(alpha = if (colors.isDark) 0.85f else 1f)
              else Color.Transparent
            ),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = if (isAutoJoin) Icons.Filled.Forum else Icons.Outlined.Forum,
            contentDescription = null,
            tint = if (isAutoJoin) colors.live else textColor,
            modifier = Modifier.size(16.dp)
          )
        }
      }
    } else {
      val icon = when (buffer.type) {
        BufferType.STATUS -> Icons.Default.Terminal
        BufferType.CHANNEL -> Icons.Outlined.Forum
        BufferType.QUERY -> Icons.AutoMirrored.Filled.Chat
      }
      Box(
        modifier = Modifier.size(width = 36.dp, height = 44.dp),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = textColor,
          modifier = Modifier.size(16.dp)
        )
      }
    }
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = buffer.displayName,
      fontFamily = JetBrainsMonoFamily,
      fontSize = 13.sp,
      fontWeight = if (selected || buffer.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f)
    )
    if (isMuted) {
      Icon(
        imageVector = Icons.Default.NotificationsOff,
        contentDescription = "Muted",
        tint = colors.textMuted,
        modifier = Modifier
          .padding(horizontal = 4.dp)
          .size(14.dp)
      )
    }
    if (buffer.mentionCount > 0) {
      Surface(
        color = colors.mentionContainer,
        shape = RoundedCornerShape(10.dp)
      ) {
        Text(
          text = "@${buffer.mentionCount}",
          style = MaterialTheme.typography.labelSmall,
          color = colors.mention,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    } else if (buffer.unreadCount > 0) {
      Surface(
        color = colors.surfaceElevated,
        shape = RoundedCornerShape(10.dp)
      ) {
        Text(
          text = buffer.unreadCount.toString(),
          style = MaterialTheme.typography.labelSmall,
          color = colors.textPrimary,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    }
    if (onClose != null) {
      IconButton(
        onClick = onClose,
        modifier = Modifier.size(36.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Close,
          contentDescription = "Close ${buffer.displayName}",
          tint = colors.textMuted,
          modifier = Modifier.size(15.dp)
        )
      }
    }
  }
}

@Composable
private fun DrawerFooterAction(
  icon: ImageVector,
  label: String,
  tag: String,
  onClick: () -> Unit
) {
  val colors = ScuttleTheme.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = colors.textSecondary,
      modifier = Modifier.size(20.dp)
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = colors.textPrimary
    )
  }
}
