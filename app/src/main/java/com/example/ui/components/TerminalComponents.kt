package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatClear
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.ChatLogEntity
import com.example.data.db.MessageType
import com.example.data.prefs.AppSettings
import com.example.irc.ChannelUser
import com.example.irc.ChatDisplayHelpers
import com.example.irc.ChatFeedItem
import com.example.irc.ConnectionStatus
import com.example.irc.MircFormatting
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import java.util.Locale

@Composable
fun StatusLed(
  status: ConnectionStatus,
  modifier: Modifier = Modifier
) {
  val colors = ScuttleTheme.colors
  val color = when (status) {
    ConnectionStatus.CONNECTED -> colors.live
    ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> colors.mention
    ConnectionStatus.ERROR -> colors.alert
    ConnectionStatus.DISCONNECTED -> colors.textMuted
  }
  val isPulsing = status == ConnectionStatus.CONNECTING || status == ConnectionStatus.RECONNECTING
  val alpha = if (isPulsing) {
    val transition = rememberInfiniteTransition(label = "status_pulse")
    transition.animateFloat(
      initialValue = 0.35f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 650),
        repeatMode = RepeatMode.Reverse
      ),
      label = "pulse_alpha"
    ).value
  } else {
    1f
  }

  Box(
    modifier = modifier
      .size(9.dp)
      .alpha(alpha)
      .clip(CircleShape)
      .background(color)
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMessageRow(
  log: ChatLogEntity,
  settings: AppSettings,
  showFullDate: Boolean = false,
  bufferTag: String? = null,
  nickPrefixes: Map<String, Char> = emptyMap(),
  onLongPress: (ChatLogEntity) -> Unit,
  onNickTap: (String) -> Unit
) {
  val colors = ScuttleTheme.colors
  val type = remember(log.messageType) { MessageType.fromString(log.messageType) }
  val timeText = remember(log.timestamp, showFullDate, settings.use24HourClock, settings.showSeconds) {
    ChatDisplayHelpers.formatChatTimestamp(
      timestampMs = log.timestamp,
      use24HourClock = settings.use24HourClock,
      showSeconds = settings.showSeconds,
      showFullDate = showFullDate
    )
  }
  val modeSymbol = remember(log.senderNick, nickPrefixes, settings.showUserModeSymbols) {
    if (settings.showUserModeSymbols && log.senderNick.isNotBlank()) {
      nickPrefixes[log.senderNick.lowercase(Locale.ROOT)]
    } else {
      null
    }
  }

  val isCtcpLine = remember(log.rawContent, type) {
    type == MessageType.SYSTEM && log.rawContent.startsWith("[CTCP")
  }

  val rowBg = when {
    log.isHighlight -> colors.highlightRowTint
    type == MessageType.NOTICE || isCtcpLine -> colors.noticeRowTint
    else -> Color.Transparent
  }

  val accentBarColor = when {
    log.isHighlight -> colors.mention
    type == MessageType.NOTICE || isCtcpLine -> colors.accent
    type == MessageType.ERROR -> colors.alert
    else -> Color.Transparent
  }

  val baseColor = when (type) {
    MessageType.PRIVMSG, MessageType.ACTION -> colors.textPrimary
    MessageType.NOTICE -> colors.accent
    MessageType.JOIN -> colors.live
    MessageType.PART, MessageType.QUIT -> colors.textMuted
    MessageType.TOPIC -> colors.mention
    MessageType.MODE, MessageType.NICK, MessageType.SYSTEM -> colors.textSecondary
    MessageType.ERROR -> colors.alert
  }

  val parsedBody = remember(log.rawContent, settings.renderMircColors, baseColor, colors) {
    MircFormatting.parseToAnnotatedString(
      input = log.rawContent,
      defaultForeground = baseColor,
      defaultBackground = colors.canvas,
      renderColors = settings.renderMircColors,
      linkColor = colors.accent,
      isDarkTheme = colors.isDark
    )
  }

  val lineText = remember(
    log,
    settings.showTimestamps,
    settings.colorizeNicknames,
    modeSymbol,
    timeText,
    bufferTag,
    parsedBody,
    type,
    colors
  ) {
    buildAnnotatedString {
      if (settings.showTimestamps) {
        withStyle(SpanStyle(color = colors.textMuted)) {
          append(timeText)
          append(" ")
        }
      }
      if (!bufferTag.isNullOrBlank()) {
        withStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold)) {
          append("[")
          append(bufferTag)
          append("] ")
        }
      }

      when (type) {
        MessageType.PRIVMSG -> {
          val nColor = if (settings.colorizeNicknames) {
            if (log.isOutgoing) colors.accent else MircFormatting.nickColor(log.senderNick, colors.isDark)
          } else {
            colors.textPrimary
          }
          withStyle(SpanStyle(color = colors.textMuted)) { append("<") }
          if (modeSymbol != null) {
            withStyle(SpanStyle(color = colors.live, fontWeight = FontWeight.Bold)) {
              append(modeSymbol)
            }
          }
          withStyle(SpanStyle(color = nColor, fontWeight = FontWeight.Bold)) {
            append(log.senderNick)
          }
          withStyle(SpanStyle(color = colors.textMuted)) { append("> ") }
          append(parsedBody)
        }
        MessageType.ACTION -> {
          val nColor = if (settings.colorizeNicknames) {
            if (log.isOutgoing) colors.accent else MircFormatting.nickColor(log.senderNick, colors.isDark)
          } else {
            colors.textPrimary
          }
          withStyle(SpanStyle(color = colors.mention, fontWeight = FontWeight.Bold)) { append("* ") }
          if (modeSymbol != null) {
            withStyle(SpanStyle(color = colors.live, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
              append(modeSymbol)
            }
          }
          withStyle(SpanStyle(color = nColor, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
            append(log.senderNick)
            append(" ")
          }
          withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
            append(parsedBody)
          }
        }
        MessageType.NOTICE -> {
          withStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.Bold)) {
            append("-${log.senderNick.ifBlank { "server" }}- ")
          }
          append(parsedBody)
        }
        MessageType.JOIN -> {
          withStyle(SpanStyle(color = colors.live, fontWeight = FontWeight.Bold)) { append("--> ") }
          withStyle(SpanStyle(color = colors.textSecondary)) { append(parsedBody) }
        }
        MessageType.PART, MessageType.QUIT -> {
          withStyle(SpanStyle(color = colors.textMuted, fontWeight = FontWeight.Bold)) { append("<-- ") }
          withStyle(SpanStyle(color = colors.textMuted)) { append(parsedBody) }
        }
        MessageType.ERROR -> {
          withStyle(SpanStyle(color = colors.alert, fontWeight = FontWeight.Bold)) { append("[!] ") }
          withStyle(SpanStyle(color = colors.alert)) { append(parsedBody) }
        }
        MessageType.TOPIC -> {
          withStyle(SpanStyle(color = colors.mention, fontWeight = FontWeight.Bold)) { append("==> ") }
          withStyle(SpanStyle(color = colors.mention)) { append(parsedBody) }
        }
        else -> {
          if (isCtcpLine) {
            val closeBracket = log.rawContent.indexOf(']')
            if (closeBracket > 0) {
              val prefixTag = log.rawContent.substring(0, closeBracket + 1)
              val bodyRest = log.rawContent.substring(closeBracket + 1)
              withStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.Bold)) {
                append(prefixTag)
              }
              val isPingReply = bodyRest.contains("PING reply:")
              withStyle(SpanStyle(color = if (isPingReply) colors.live else colors.textPrimary)) {
                append(bodyRest)
              }
            } else {
              withStyle(SpanStyle(color = colors.accent)) { append(parsedBody) }
            }
          } else {
            withStyle(SpanStyle(color = colors.textMuted)) { append("*** ") }
            withStyle(SpanStyle(color = colors.textSecondary)) { append(parsedBody) }
          }
        }
      }
    }
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .background(rowBg)
      .drawBehind {
        if (accentBarColor != Color.Transparent) {
          drawRect(
            color = accentBarColor,
            topLeft = Offset.Zero,
            size = Size(3.dp.toPx(), size.height)
          )
        }
      }
      .combinedClickable(
        onClick = {
          if (log.senderNick.isNotBlank() && (type == MessageType.PRIVMSG || type == MessageType.ACTION)) {
            onNickTap(log.senderNick)
          }
        },
        onLongClick = { onLongPress(log) }
      )
      .padding(horizontal = 12.dp, vertical = 3.dp)
  ) {
    Text(
      text = lineText,
      fontFamily = JetBrainsMonoFamily,
      fontSize = settings.chatFontSizeSp.sp,
      lineHeight = (settings.chatFontSizeSp + 6).sp,
      color = baseColor
    )
  }
}

@Composable
fun CollapsedPresenceGroupRow(
  group: ChatFeedItem.CollapsedPresenceGroup,
  expanded: Boolean,
  settings: AppSettings,
  onToggleExpand: () -> Unit,
  onLongPress: (ChatLogEntity) -> Unit,
  onNickTap: (String) -> Unit
) {
  val colors = ScuttleTheme.colors
  val summary = remember(group.events) { ChatDisplayHelpers.summarizePresenceEvents(group.events) }
  val latestTimestamp = group.events.lastOrNull()?.timestamp ?: 0L
  val timeText = remember(latestTimestamp, settings.use24HourClock, settings.showSeconds) {
    ChatDisplayHelpers.formatChatTimestamp(
      timestampMs = latestTimestamp,
      use24HourClock = settings.use24HourClock,
      showSeconds = settings.showSeconds
    )
  }
  val toggleCd = if (expanded) {
    stringResource(R.string.cd_collapse_presence_group, group.events.size)
  } else {
    stringResource(R.string.cd_expand_presence_group, summary)
  }

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 38.dp)
        .clickable(onClick = onToggleExpand)
        .padding(horizontal = 12.dp, vertical = 4.dp)
        .semantics(mergeDescendants = true) { contentDescription = toggleCd }
        .testTag("collapsed_presence_${group.groupKey}"),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      if (settings.showTimestamps) {
        Text(
          text = timeText,
          fontFamily = JetBrainsMonoFamily,
          fontSize = settings.chatFontSizeSp.sp,
          color = colors.textMuted
        )
      }
      Icon(
        imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = colors.textMuted,
        modifier = Modifier.size(16.dp)
      )
      Text(
        text = if (expanded) "Hide $summary" else summary,
        fontFamily = JetBrainsMonoFamily,
        fontSize = (settings.chatFontSizeSp - 1).coerceAtLeast(10).sp,
        fontStyle = FontStyle.Italic,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
    }

    if (expanded) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 10.dp)
          .drawBehind {
            drawRect(
              color = colors.border,
              topLeft = Offset.Zero,
              size = Size(2.dp.toPx(), size.height)
            )
          }
      ) {
        group.events.forEach { entry ->
          ChatMessageRow(
            log = entry,
            settings = settings,
            onLongPress = onLongPress,
            onNickTap = onNickTap
          )
        }
      }
    }
  }
}

@Composable
fun MircFormatToolbar(
  onInsertCode: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = ScuttleTheme.colors
  Surface(
    color = colors.surfaceElevated,
    tonalElevation = 2.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("mirc_format_toolbar")
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        FormatToggleChip(
          label = "Bold",
          icon = Icons.Default.FormatBold,
          tag = "fmt_bold",
          onClick = { onInsertCode(MircFormatting.BOLD.toString()) }
        )
        FormatToggleChip(
          label = "Italic",
          icon = Icons.Default.FormatItalic,
          tag = "fmt_italic",
          onClick = { onInsertCode(MircFormatting.ITALIC.toString()) }
        )
        FormatToggleChip(
          label = "Under",
          icon = Icons.Default.FormatUnderlined,
          tag = "fmt_underline",
          onClick = { onInsertCode(MircFormatting.UNDERLINE.toString()) }
        )
        FormatToggleChip(
          label = "Inv",
          icon = Icons.Default.SwapHoriz,
          tag = "fmt_reverse",
          onClick = { onInsertCode(MircFormatting.REVERSE.toString()) }
        )
        FormatToggleChip(
          label = "Reset",
          icon = Icons.Default.FormatClear,
          tag = "fmt_reset",
          onClick = { onInsertCode(MircFormatting.RESET.toString()) }
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        MircFormatting.standardSwatches(colors.isDark).forEach { swatch ->
          val codeStr = String.format(Locale.US, "%02d", swatch.code)
          Box(
            modifier = Modifier
              .size(28.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(swatch.color)
              .border(1.dp, colors.border, RoundedCornerShape(6.dp))
              .clickable { onInsertCode("${MircFormatting.COLOR}$codeStr") }
              .semantics { contentDescription = "Insert mIRC color ${swatch.name}" }
              .testTag("mirc_color_${swatch.code}"),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = codeStr,
              fontFamily = JetBrainsMonoFamily,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold,
              color = if (swatch.color.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
            )
          }
        }
      }
    }
  }
}

@Composable
private fun FormatToggleChip(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  tag: String,
  onClick: () -> Unit
) {
  val colors = ScuttleTheme.colors
  Surface(
    color = colors.canvas,
    shape = RoundedCornerShape(6.dp),
    modifier = Modifier
      .border(1.dp, colors.border, RoundedCornerShape(6.dp))
      .clip(RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .testTag(tag)
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = colors.accent,
        modifier = Modifier.size(16.dp)
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = colors.textPrimary
      )
    }
  }
}

@Composable
fun JoinChannelDialog(
  serverName: String,
  onDismiss: () -> Unit,
  onJoin: (channel: String, key: String?) -> Unit
) {
  val colors = ScuttleTheme.colors
  var channel by remember { mutableStateOf("#") }
  var key by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.surfaceElevated,
    title = {
      Text(
        text = "Join Channel on $serverName",
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = channel,
          onValueChange = { channel = it },
          label = { Text("Channel Name") },
          placeholder = { Text("##2600") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("join_channel_input")
        )
        OutlinedTextField(
          value = key,
          onValueChange = { key = it },
          label = { Text("Channel Key (optional)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("join_channel_key_input")
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          if (channel.trim().length > 1) {
            onJoin(channel.trim(), key.trim().ifBlank { null })
            onDismiss()
          }
        },
        modifier = Modifier.testTag("confirm_join_channel_button")
      ) {
        Text("Join", color = colors.accent)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = colors.textSecondary)
      }
    }
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserActionSheet(
  user: ChannelUser,
  isIgnored: Boolean,
  showUserModeSymbols: Boolean = false,
  colorizeNicknames: Boolean = true,
  onPrivateMessage: () -> Unit,
  onWhois: () -> Unit,
  onInsertMention: () -> Unit,
  onToggleIgnore: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surfaceElevated
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = 12.dp)
      ) {
        Text(
          text = if (showUserModeSymbols) user.displayLabel() else user.nick,
          fontFamily = JetBrainsMonoFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 18.sp,
          color = if (colorizeNicknames) MircFormatting.nickColor(user.nick, colors.isDark) else colors.textPrimary
        )
        Spacer(modifier = Modifier.width(8.dp))
        if (user.prefix != null) {
          val role = when (user.prefix) {
            '~' -> "Owner"
            '&' -> "Admin"
            '@' -> "Operator"
            '%' -> "Half-Op"
            '+' -> "Voiced"
            else -> "Member"
          }
          Surface(
            color = colors.canvas,
            shape = RoundedCornerShape(4.dp)
          ) {
            Text(
              text = role,
              style = MaterialTheme.typography.labelSmall,
              color = colors.live,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
        if (isIgnored) {
          Spacer(modifier = Modifier.width(6.dp))
          Surface(
            color = colors.alert.copy(alpha = 0.16f),
            shape = RoundedCornerShape(4.dp)
          ) {
            Text(
              text = "IGNORED",
              style = MaterialTheme.typography.labelSmall,
              color = colors.alert,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
      }
      HorizontalDivider(color = colors.border)
      ActionSheetItem(
        icon = Icons.AutoMirrored.Filled.Chat,
        label = "Open Private Message",
        tag = "user_action_pm",
        onClick = {
          onPrivateMessage()
          onDismiss()
        }
      )
      ActionSheetItem(
        icon = Icons.Default.AlternateEmail,
        label = "Mention in Composer",
        tag = "user_action_mention",
        onClick = {
          onInsertMention()
          onDismiss()
        }
      )
      ActionSheetItem(
        icon = Icons.Default.Info,
        label = "Run /WHOIS ${user.nick}",
        tag = "user_action_whois",
        onClick = {
          onWhois()
          onDismiss()
        }
      )
      HorizontalDivider(color = colors.border)
      ActionSheetItem(
        icon = if (isIgnored) Icons.Default.CheckCircle else Icons.Default.Block,
        label = if (isIgnored) "Unignore ${user.nick}" else "Ignore ${user.nick}",
        tag = "user_action_toggle_ignore",
        tint = if (isIgnored) colors.live else colors.alert,
        textColor = if (isIgnored) colors.live else colors.alert,
        onClick = {
          onToggleIgnore()
          onDismiss()
        }
      )
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun ActionSheetItem(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tag: String,
  tint: Color = ScuttleTheme.colors.accent,
  textColor: Color = ScuttleTheme.colors.textPrimary,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .minimumInteractiveComponentSize()
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp, vertical = 12.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = tint)
    Text(text = label, style = MaterialTheme.typography.bodyLarge, color = textColor)
  }
}

@Composable
fun TlsCertificateChallengeDialog(
  challenge: com.example.irc.TlsCertificateChallenge,
  onPinAndReconnect: (String) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val isMismatch = challenge.isPinMismatch
  val presentedFingerprint = challenge.certInfo?.sha256Fingerprint

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.surfaceElevated,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = if (isMismatch) Icons.Default.Warning else Icons.Default.GppMaybe,
          contentDescription = null,
          tint = if (isMismatch) colors.alert else colors.mention,
          modifier = Modifier.size(22.dp)
        )
        Text(
          text = if (isMismatch) "TLS Certificate Changed" else "Untrusted TLS Certificate",
          style = MaterialTheme.typography.titleMedium,
          color = if (isMismatch) colors.alert else colors.mention
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "${challenge.serverName} (${challenge.host}:${challenge.port})",
          fontFamily = JetBrainsMonoFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 13.sp,
          color = colors.accent
        )
        Text(
          text = challenge.reason,
          style = MaterialTheme.typography.bodySmall,
          color = colors.alert
        )

        if (isMismatch && !challenge.previousPinnedFingerprint.isNullOrBlank()) {
          Surface(
            color = colors.canvas,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, colors.border, RoundedCornerShape(8.dp))
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Text(
                text = "PREVIOUSLY PINNED SHA-256",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = challenge.previousPinnedFingerprint,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = colors.mention
              )
            }
          }
        }

        challenge.certInfo?.let { cert ->
          val cardBg = if (isMismatch) colors.alertContainer else colors.canvas
          val cardBorder = if (isMismatch) colors.alert.copy(alpha = 0.55f) else colors.border
          Surface(
            color = cardBg,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, cardBorder, RoundedCornerShape(8.dp))
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              if (isMismatch) {
                Text(
                  text = "NEW PRESENTED CERTIFICATE",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.alert,
                  fontWeight = FontWeight.Bold
                )
              }
              Text(
                text = "Subject: ${cert.subject}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = colors.textPrimary
              )
              Text(
                text = "Issuer: ${cert.issuer}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
              )
              Text(
                text = "Valid: ${cert.validFrom} to ${cert.validUntil}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
              )
              Text(
                text = if (isMismatch) {
                  "New SHA-256:\n${cert.sha256Fingerprint}"
                } else {
                  "SHA-256:\n${cert.sha256Fingerprint}"
                },
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = if (isMismatch) colors.alert else colors.mention
              )
            }
          }
        }

        Text(
          text = if (isMismatch) {
            "This server's certificate no longer matches your pinned fingerprint. This can happen after a server or ZNC certificate renewal, or could indicate interception. Verify before re-pinning."
          } else {
            "Pinning trusts only this exact certificate for this server (TOFU). If the certificate ever changes, you'll be warned before reconnecting."
          },
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary
        )
      }
    },
    confirmButton = {
      TextButton(
        enabled = !presentedFingerprint.isNullOrBlank(),
        onClick = {
          presentedFingerprint?.let(onPinAndReconnect)
        },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("tls_trust_reconnect_button")
      ) {
        Text(
          text = if (isMismatch) "Pin New & Reconnect" else "Pin & Reconnect",
          color = if (isMismatch) colors.alert else colors.live,
          fontWeight = FontWeight.Bold
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("tls_cancel_button")
      ) {
        Text("Cancel", color = colors.textSecondary)
      }
    }
  )
}
