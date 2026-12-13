package com.example.irc

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.example.ScuttleIrcApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class IrcForegroundService : Service() {

  companion object {
    const val ACTION_START = "com.example.irc.ACTION_START"
    const val ACTION_DISCONNECT_ALL = "com.example.irc.ACTION_DISCONNECT_ALL"
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as ScuttleIrcApp
    val manager = app.connectionManager

    if (intent?.action == ACTION_DISCONNECT_ALL) {
      manager.disconnectAll()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    promoteToForeground(manager)
    observeConnectionStates(manager)
    return START_STICKY
  }

  private fun promoteToForeground(manager: IrcConnectionManager) {
    val notif = buildNotification(manager, manager.runtimeStates.value)
    val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
    } else {
      0
    }
    ServiceCompat.startForeground(
      this,
      IrcNotificationHelper.SERVICE_NOTIFICATION_ID,
      notif,
      serviceType
    )
  }

  private fun observeConnectionStates(manager: IrcConnectionManager) {
    if (observerJob?.isActive == true) return
    observerJob = serviceScope.launch {
      manager.runtimeStates.collect { states ->
        if (!manager.hasAnyActiveConnection()) {
          stopForeground(STOP_FOREGROUND_REMOVE)
          stopSelf()
          return@collect
        }
        val notif = buildNotification(manager, states)
        runCatching {
          NotificationManagerCompat.from(this@IrcForegroundService)
            .notify(IrcNotificationHelper.SERVICE_NOTIFICATION_ID, notif)
        }
      }
    }
  }

  private fun buildNotification(
    manager: IrcConnectionManager,
    states: Map<Long, ServerRuntimeState>
  ) = run {
    val active = states.values.filter {
      it.status == ConnectionStatus.CONNECTED ||
        it.status == ConnectionStatus.CONNECTING ||
        it.status == ConnectionStatus.RECONNECTING
    }
    val connectedCount = active.count { it.status == ConnectionStatus.CONNECTED }
    val connectingCount = active.count {
      it.status == ConnectionStatus.CONNECTING || it.status == ConnectionStatus.RECONNECTING
    }
    val totalChannels = active.sumOf { srv ->
      srv.buffers.values.count { it.type == BufferType.CHANNEL && it.isJoined }
    }
    val names = active.map { manager.getServerDisplayName(it.serverId) }
    manager.notificationHelper.buildServiceNotification(
      connectedCount = connectedCount,
      connectingCount = connectingCount,
      channelCount = totalChannels,
      networkNames = names
    )
  }

  override fun onDestroy() {
    observerJob?.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }
}
