package com.example.irc

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class IrcNotificationHelper(private val context: Context) {

  companion object {
    const val CHANNEL_SERVICE = "irc_foreground_service"
    const val CHANNEL_MENTIONS = "irc_mentions_dm"
    const val CHANNEL_STATUS = "irc_connection_status"

    const val SERVICE_NOTIFICATION_ID = 1001
    const val EXTRA_SERVER_ID = "extra_server_id"
    const val EXTRA_BUFFER_KEY = "extra_buffer_key"
  }

  init {
    ensureChannels()
  }

  private fun ensureChannels() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val serviceChannel = NotificationChannel(
      CHANNEL_SERVICE,
      context.getString(R.string.notif_channel_service_name),
      NotificationManager.IMPORTANCE_LOW
    ).apply {
      description = context.getString(R.string.notif_channel_service_desc)
      setShowBadge(false)
    }

    val mentionChannel = NotificationChannel(
      CHANNEL_MENTIONS,
      context.getString(R.string.notif_channel_mentions_name),
      NotificationManager.IMPORTANCE_HIGH
    ).apply {
      description = context.getString(R.string.notif_channel_mentions_desc)
      enableVibration(true)
    }

    val statusChannel = NotificationChannel(
      CHANNEL_STATUS,
      context.getString(R.string.notif_channel_status_name),
      NotificationManager.IMPORTANCE_DEFAULT
    ).apply {
      description = context.getString(R.string.notif_channel_status_desc)
    }

    manager.createNotificationChannel(serviceChannel)
    manager.createNotificationChannel(mentionChannel)
    manager.createNotificationChannel(statusChannel)
  }

  fun canPostNotifications(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun buildServiceNotification(
    connectedCount: Int,
    connectingCount: Int,
    channelCount: Int,
    networkNames: List<String>
  ): Notification {
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openPending = PendingIntent.getActivity(
      context,
      0,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val disconnectIntent = Intent(context, IrcForegroundService::class.java).apply {
      action = IrcForegroundService.ACTION_DISCONNECT_ALL
    }
    val disconnectPending = PendingIntent.getService(
      context,
      1,
      disconnectIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val title = when {
      connectedCount > 0 && connectingCount > 0 ->
        "$connectedCount connected · $connectingCount reconnecting"
      connectedCount > 0 ->
        if (connectedCount == 1) "Connected to ${networkNames.firstOrNull() ?: "1 network"}"
        else "Connected to $connectedCount networks"
      connectingCount > 0 ->
        "Connecting to ${networkNames.firstOrNull() ?: "IRC"}..."
      else -> "2600net IRC active"
    }

    val subtitle = if (networkNames.isNotEmpty()) {
      "${networkNames.joinToString(", ")} · $channelCount active ${if (channelCount == 1) "channel" else "channels"}"
    } else {
      "Maintaining persistent IRC sockets"
    }

    return NotificationCompat.Builder(context, CHANNEL_SERVICE)
      .setSmallIcon(R.drawable.ic_stat_irc)
      .setContentTitle(title)
      .setContentText(subtitle)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setContentIntent(openPending)
      .addAction(0, context.getString(R.string.action_disconnect) + " All", disconnectPending)
      .build()
  }

  fun notifyMentionOrDm(
    serverId: Long,
    serverName: String,
    bufferKey: String,
    bufferDisplayName: String,
    senderNick: String,
    plainMessage: String,
    isDm: Boolean
  ) {
    if (!canPostNotifications()) return

    val notifId = bufferNotificationId(serverId, bufferKey)
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_SERVER_ID, serverId)
      putExtra(EXTRA_BUFFER_KEY, bufferKey)
    }
    val pending = PendingIntent.getActivity(
      context,
      notifId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val title = if (isDm) {
      "$senderNick · $serverName"
    } else {
      "$senderNick in $bufferDisplayName ($serverName)"
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_MENTIONS)
      .setSmallIcon(R.drawable.ic_stat_irc)
      .setContentTitle(title)
      .setContentText(plainMessage)
      .setStyle(NotificationCompat.BigTextStyle().bigText(plainMessage))
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setContentIntent(pending)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(notifId, notification)
    }
  }

  fun notifyConnectionEvent(
    serverId: Long,
    serverName: String,
    title: String,
    detail: String
  ) {
    if (!canPostNotifications()) return

    val notifId = 50_000 + (serverId.toInt() and 0x3FFF)
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_SERVER_ID, serverId)
      putExtra(EXTRA_BUFFER_KEY, STATUS_BUFFER_KEY)
    }
    val pending = PendingIntent.getActivity(
      context,
      notifId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
      .setSmallIcon(R.drawable.ic_stat_irc)
      .setContentTitle("$serverName — $title")
      .setContentText(detail)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .setContentIntent(pending)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(notifId, notification)
    }
  }

  fun cancelBufferNotification(serverId: Long, bufferKey: String) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(bufferNotificationId(serverId, bufferKey))
    }
  }

  private fun bufferNotificationId(serverId: Long, bufferKey: String): Int {
    return 10_000 + ((serverId.hashCode() * 31 + bufferKey.lowercase().hashCode()) and 0x7FFF)
  }
}
