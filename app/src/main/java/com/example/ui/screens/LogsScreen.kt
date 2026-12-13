package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.ChatLogEntity
import com.example.data.db.LoggedBufferSummary
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.ui.components.ChatMessageRow
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
  servers: List<ServerProfileEntity>,
  loggedBuffers: List<LoggedBufferSummary>,
  searchQuery: String,
  filterServerId: Long?,
  filterBufferKey: String?,
  results: List<ChatLogEntity>,
  settings: AppSettings,
  snackbarHostState: SnackbarHostState,
  onNavigateBack: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onFilterChange: (Long?, String?) -> Unit,
  onExportLogs: (Uri, Long, String?) -> Unit,
  onClearBufferLogs: (Long, String) -> Unit,
  onClearAllLogs: () -> Unit
) {
  BackHandler { onNavigateBack() }

  val colors = ScuttleTheme.colors
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboardManager.current
  var showClearConfirm by remember { mutableStateOf(false) }

  val exportServerId = filterServerId ?: servers.firstOrNull()?.id
  val createDocLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/plain")
  ) { uri ->
    if (uri != null && exportServerId != null) {
      onExportLogs(uri, exportServerId, filterBufferKey)
    }
  }

  val serverNameMap = remember(servers) { servers.associate { it.id to it.name } }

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
            modifier = Modifier.testTag("logs_back_button")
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
            Text("Logging", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "${results.size} lines shown",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary
            )
          }
        },
        actions = {
          if (exportServerId != null) {
            IconButton(
              onClick = {
                val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val srvPart = (serverNameMap[exportServerId] ?: "irc").replace(Regex("[^A-Za-z0-9_-]"), "_")
                val bufPart = filterBufferKey?.replace(Regex("[^A-Za-z0-9_-]"), "_") ?: "all"
                createDocLauncher.launch("scuttleirc_${srvPart}_${bufPart}_$dateStamp.log")
              },
              modifier = Modifier.testTag("logs_export_button")
            ) {
              Icon(
                imageVector = Icons.Default.Download,
                contentDescription = stringResource(R.string.action_export_log),
                tint = colors.accent
              )
            }
          }
          IconButton(
            onClick = { showClearConfirm = true },
            modifier = Modifier.testTag("logs_clear_button")
          ) {
            Icon(
              imageVector = Icons.Default.DeleteSweep,
              contentDescription = "Clear logs",
              tint = colors.alert
            )
          }
        }
      )
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding()
    ) {
      HorizontalDivider(color = colors.border)

      // Search box
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = { Text("Search messages, nicknames, channels...") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { onSearchQueryChange("") }) {
              Icon(Icons.Default.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp)
          .testTag("logs_search_input")
      )

      // Server & buffer filter chips
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilterChip(
          selected = filterServerId == null && filterBufferKey == null,
          onClick = { onFilterChange(null, null) },
          label = { Text("All Logs", fontSize = 12.sp) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.accentContainer,
            selectedLabelColor = colors.accent
          )
        )
        loggedBuffers.forEach { summary ->
          val srvLabel = serverNameMap[summary.serverId] ?: "Srv"
          val selected = filterServerId == summary.serverId && filterBufferKey == summary.bufferKey
          FilterChip(
            selected = selected,
            onClick = { onFilterChange(summary.serverId, summary.bufferKey) },
            label = {
              Text(
                text = "$srvLabel · ${summary.bufferDisplayName} (${summary.messageCount})",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = colors.accentContainer,
              selectedLabelColor = colors.accent
            )
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))
      HorizontalDivider(color = colors.border)

      if (results.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = if (searchQuery.isNotBlank()) "No matching log lines" else "No chat logs recorded yet",
              style = MaterialTheme.typography.titleMedium,
              color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Local logging is off by default. Enable it per server in Server Settings, or per channel from the log icon in the chat top bar.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textMuted
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .testTag("logs_results_list"),
          contentPadding = PaddingValues(vertical = 8.dp)
        ) {
          items(results, key = { it.id }) { log ->
            val tag = if (filterBufferKey == null) {
              "${serverNameMap[log.serverId] ?: "IRC"}/${log.bufferDisplayName}"
            } else {
              null
            }
            ChatMessageRow(
              log = log,
              settings = settings,
              showFullDate = true,
              bufferTag = tag,
              onLongPress = { entry ->
                clipboard.setText(AnnotatedString(entry.plainContent))
                scope.launch { snackbarHostState.showSnackbar("Copied log line") }
              },
              onNickTap = {}
            )
          }
        }
      }
    }
  }

  if (showClearConfirm) {
    val clearServerId = filterServerId
    val clearBufferKey = filterBufferKey
    val isSingleBuffer = clearServerId != null && clearBufferKey != null
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      containerColor = colors.surfaceElevated,
      title = {
        Text(
          text = if (isSingleBuffer) "Clear $clearBufferKey logs?" else "Clear all local logs?",
          color = colors.textPrimary
        )
      },
      text = {
        Text(
          text = "This permanently deletes stored log lines from the local database.",
          color = colors.textSecondary
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (clearServerId != null && clearBufferKey != null) {
              onClearBufferLogs(clearServerId, clearBufferKey)
            } else {
              onClearAllLogs()
            }
            showClearConfirm = false
          },
          modifier = Modifier.testTag("confirm_clear_logs_button")
        ) {
          Text("Clear", color = colors.alert)
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) {
          Text("Cancel", color = colors.textSecondary)
        }
      }
    )
  }
}
