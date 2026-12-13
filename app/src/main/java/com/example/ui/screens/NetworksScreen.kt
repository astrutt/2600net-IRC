package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.AuthType
import com.example.data.db.ServerProfileEntity
import com.example.irc.ConnectionStatus
import com.example.irc.PingQuality
import com.example.irc.ServerLagTracker
import com.example.irc.ServerRuntimeState
import com.example.ui.ServerPreset
import com.example.ui.components.StatusLed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme

private val quickNetworkPresets = listOf(
  ServerPreset("2600net", "irc.scuttled.net", 6697, true, "##2600"),
  ServerPreset("Libera.Chat", "irc.libera.chat", 6697, true, "#libera"),
  ServerPreset("OFTC", "irc.oftc.net", 6697, true, "#oftc"),
  ServerPreset("EFnet", "irc.efnet.org", 6697, true, "#efnet")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworksScreen(
  servers: List<ServerProfileEntity>,
  runtimeStates: Map<Long, ServerRuntimeState>,
  snackbarHostState: SnackbarHostState,
  onNavigateBack: () -> Unit,
  onAddServer: (ServerPreset?) -> Unit,
  onEditServer: (Long) -> Unit,
  onDeleteServer: (Long) -> Unit,
  onConnectServer: (Long) -> Unit,
  onDisconnectServer: (Long) -> Unit,
  onOpenServerConsole: (Long) -> Unit,
  onRequestNotificationPermission: () -> Unit
) {
  BackHandler { onNavigateBack() }
  val colors = ScuttleTheme.colors
  var pendingDelete by remember { mutableStateOf<ServerProfileEntity?>(null) }

  Scaffold(
    containerColor = colors.canvas,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = colors.surface,
          titleContentColor = colors.textPrimary
        ),
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("networks_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_back),
              tint = colors.textPrimary
            )
          }
        },
        title = {
          Column {
            Text("Connections", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "${servers.size} configured · Multi-server SSL ready",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary
            )
          }
        }
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { onAddServer(null) },
        containerColor = colors.accent,
        contentColor = colors.onAccent,
        modifier = Modifier
          .navigationBarsPadding()
          .testTag("add_server_fab")
      ) {
        Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.action_add_server))
      }
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      HorizontalDivider(color = colors.border)
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "QUICK-ADD NETWORK PRESETS",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              quickNetworkPresets.forEach { preset ->
                AssistChip(
                  onClick = { onAddServer(preset) },
                  label = {
                    Text(
                      text = "+ ${preset.name}",
                      fontFamily = JetBrainsMonoFamily,
                      fontSize = 12.sp
                    )
                  },
                  colors = AssistChipDefaults.assistChipColors(
                    containerColor = colors.surface,
                    labelColor = colors.accent
                  ),
                  modifier = Modifier.testTag("preset_${preset.name}")
                )
              }
            }
          }
        }

        items(servers, key = { it.id }) { server ->
          val runtime = runtimeStates[server.id] ?: ServerRuntimeState(serverId = server.id)
          ServerProfileCard(
            server = server,
            runtime = runtime,
            onConnect = {
              onRequestNotificationPermission()
              onConnectServer(server.id)
            },
            onDisconnect = { onDisconnectServer(server.id) },
            onOpenConsole = { onOpenServerConsole(server.id) },
            onEdit = { onEditServer(server.id) },
            onDelete = { pendingDelete = server }
          )
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
      }
    }
  }

  pendingDelete?.let { server ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      containerColor = colors.surfaceElevated,
      title = { Text("Delete ${server.name}?", color = colors.textPrimary) },
      text = {
        Text(
          text = "This will disconnect ${server.name} and delete its saved profile and local logs.",
          color = colors.textSecondary
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteServer(server.id)
            pendingDelete = null
          },
          modifier = Modifier.testTag("confirm_delete_server_button")
        ) {
          Text("Delete", color = colors.alert)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) {
          Text("Cancel", color = colors.textSecondary)
        }
      }
    )
  }
}

@Composable
private fun ServerProfileCard(
  server: ServerProfileEntity,
  runtime: ServerRuntimeState,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onOpenConsole: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val isLive = runtime.status == ConnectionStatus.CONNECTED ||
    runtime.status == ConnectionStatus.CONNECTING ||
    runtime.status == ConnectionStatus.RECONNECTING
  val authType = AuthType.fromString(server.authType)

  Surface(
    color = colors.surface,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.border, RoundedCornerShape(12.dp))
      .testTag("server_card_${server.id}")
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          StatusLed(status = runtime.status)
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = server.name,
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary
            )
            Text(
              text = "${server.host}:${server.port}",
              fontFamily = JetBrainsMonoFamily,
              fontSize = 12.sp,
              color = colors.accent
            )
          }
        }
        Row {
          IconButton(
            onClick = onEdit,
            modifier = Modifier.testTag("edit_server_${server.id}")
          ) {
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = "Edit ${server.name}",
              tint = colors.textSecondary
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_server_${server.id}")
          ) {
            Icon(
              imageVector = Icons.Default.Delete,
              contentDescription = "Delete ${server.name}",
              tint = colors.alert
            )
          }
        }
      }

      // Badges row: TLS / Self-signed / Ping / Logging / Auth / Auto-join
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        if (server.useSsl) {
          BadgePill(
            text = if (server.hasPinnedCert) "SSL (Pinned)" else "SSL/TLS",
            icon = if (server.hasPinnedCert) Icons.Default.GppMaybe else Icons.Default.Lock,
            bg = if (server.hasPinnedCert) colors.mentionContainer else colors.liveContainer,
            fg = if (server.hasPinnedCert) colors.mention else colors.live
          )
        } else {
          BadgePill(
            text = "Plain TCP",
            icon = null,
            bg = colors.surfaceElevated,
            fg = colors.textSecondary
          )
        }

        val pingMs = runtime.pingMs
        if (runtime.status == ConnectionStatus.CONNECTED && pingMs != null) {
          val latencyText = ServerLagTracker.formatLatency(pingMs)
          val pingContentDescription = stringResource(R.string.cd_server_ping, latencyText)
          val (pingBg, pingFg) = when (ServerLagTracker.classifyQuality(pingMs)) {
            PingQuality.GOOD -> colors.liveContainer to colors.live
            PingQuality.FAIR -> colors.mentionContainer to colors.mention
            PingQuality.HIGH -> colors.alertContainer to colors.alert
          }
          BadgePill(
            text = latencyText,
            icon = Icons.Default.NetworkCheck,
            bg = pingBg,
            fg = pingFg,
            modifier = Modifier
              .semantics(mergeDescendants = true) { contentDescription = pingContentDescription }
              .testTag("network_ping_${server.id}")
          )
        }

        if (server.loggingEnabled) {
          BadgePill(
            text = "Logs ON",
            icon = Icons.Default.HistoryEdu,
            bg = colors.liveContainer,
            fg = colors.live,
            modifier = Modifier.testTag("network_logging_${server.id}")
          )
        }

        if (authType != AuthType.NONE) {
          BadgePill(
            text = authType.displayLabel,
            icon = Icons.Default.Shield,
            bg = colors.accentContainer,
            fg = colors.accent
          )
        }

        BadgePill(
          text = "Nick: ${runtime.currentNick.ifBlank { server.nickname }}",
          icon = null,
          bg = colors.surfaceElevated,
          fg = colors.textPrimary
        )

        if (server.autoJoinChannels.isNotBlank()) {
          BadgePill(
            text = "Auto: ${server.autoJoinChannels}",
            icon = null,
            bg = colors.surfaceElevated,
            fg = colors.textSecondary
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Button(
          onClick = { if (isLive) onDisconnect() else onConnect() },
          colors = ButtonDefaults.buttonColors(
            containerColor = if (isLive) colors.alert else colors.live,
            contentColor = colors.onAccent
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("card_connect_${server.id}")
        ) {
          Icon(
            imageVector = Icons.Default.PowerSettingsNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isLive) "Disconnect" else "Connect",
            fontWeight = FontWeight.Bold
          )
        }
        OutlinedButton(
          onClick = onOpenConsole,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("card_console_${server.id}")
        ) {
          Text("Console", color = colors.accent)
        }
      }
    }
  }
}

@Composable
private fun BadgePill(
  text: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector?,
  bg: androidx.compose.ui.graphics.Color,
  fg: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier
) {
  Surface(color = bg, shape = RoundedCornerShape(6.dp), modifier = modifier) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      if (icon != null) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
      }
      Text(
        text = text,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 11.sp,
        color = fg
      )
    }
  }
}
