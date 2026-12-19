package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.prefs.AppSettings
import com.example.irc.IrcNotificationHelper
import com.example.irc.STATUS_BUFFER_KEY
import com.example.ui.AppDestination
import com.example.ui.IrcViewModel
import com.example.ui.components.TlsCertificateChallengeDialog
import com.example.ui.screens.ChatWorkspaceScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.NetworksScreen
import com.example.ui.screens.ServerEditorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ScuttleIrcTheme
import com.example.ui.theme.ScuttleTheme

class MainActivity : ComponentActivity() {

  private val viewModel: IrcViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
    )
    handleNotificationIntent(intent)

    setContent {
      val settings by viewModel.settings.collectAsStateWithLifecycle()
      ScuttleIrcTheme(themeId = settings.themeId) {
        val isDark = ScuttleTheme.colors.isDark
        LaunchedEffect(isDark) {
          enableEdgeToEdge(
            statusBarStyle = if (isDark) {
              SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
              )
            },
            navigationBarStyle = if (isDark) {
              SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
              )
            }
          )
        }
        ScuttleIrcRoot(viewModel = viewModel, settings = settings)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleNotificationIntent(intent)
  }

  override fun onStart() {
    super.onStart()
    viewModel.setAppForeground(true)
  }

  override fun onStop() {
    super.onStop()
    viewModel.setAppForeground(false)
  }

  private fun handleNotificationIntent(intent: Intent?) {
    if (intent == null) return
    val serverId = intent.getLongExtra(IrcNotificationHelper.EXTRA_SERVER_ID, -1L)
    val bufferKey = intent.getStringExtra(IrcNotificationHelper.EXTRA_BUFFER_KEY)
    if (serverId != -1L && !bufferKey.isNullOrBlank()) {
      viewModel.handleNotificationNavigation(serverId, bufferKey)
    }
  }
}

@Composable
private fun ScuttleIrcRoot(
  viewModel: IrcViewModel,
  settings: AppSettings
) {
  val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
  val servers by viewModel.servers.collectAsStateWithLifecycle()
  val runtimeStates by viewModel.runtimeStates.collectAsStateWithLifecycle()
  val activeBuffer by viewModel.activeBuffer.collectAsStateWithLifecycle()
  val tlsChallenge by viewModel.tlsChallenge.collectAsStateWithLifecycle()
  val activeLogs by viewModel.activeBufferLogs.collectAsStateWithLifecycle()
  val mutedBuffers by viewModel.mutedBuffers.collectAsStateWithLifecycle()
  val bufferLoggingOverrides by viewModel.bufferLoggingOverrides.collectAsStateWithLifecycle()
  val highlightWords by viewModel.highlightWords.collectAsStateWithLifecycle()
  val ignoreEntries by viewModel.ignoreEntries.collectAsStateWithLifecycle()
  val pasteHistory by viewModel.pasteHistory.collectAsStateWithLifecycle()
  val pasteLastPublic by viewModel.pasteLastPublic.collectAsStateWithLifecycle()
  val pasteLastDeadDrop by viewModel.pasteLastDeadDrop.collectAsStateWithLifecycle()
  val pasteUploadState by viewModel.pasteUploadState.collectAsStateWithLifecycle()
  val backupState by viewModel.backupState.collectAsStateWithLifecycle()
  val collapsedServerIds by viewModel.collapsedServerIds.collectAsStateWithLifecycle()
  val collapsedChannelGroupServerIds by viewModel.collapsedChannelGroupServerIds.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(Unit) {
    viewModel.snackbarEvents.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
    onResult = { /* Graceful fallback handled in IrcNotificationHelper */ }
  )

  val requestNotifications: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  when (val dest = destination) {
    AppDestination.Chat -> {
      ChatWorkspaceScreen(
        servers = servers,
        runtimeStates = runtimeStates,
        activeBuffer = activeBuffer,
        logs = activeLogs,
        mutedBuffers = mutedBuffers,
        collapsedServerIds = collapsedServerIds,
        collapsedChannelGroupServerIds = collapsedChannelGroupServerIds,
        bufferLoggingOverrides = bufferLoggingOverrides,
        ignoreEntries = ignoreEntries,
        pasteHistory = pasteHistory,
        pasteLastPublic = pasteLastPublic,
        pasteLastDeadDrop = pasteLastDeadDrop,
        pasteUploadState = pasteUploadState,
        uploadedPasteUrls = viewModel.uploadedPasteUrls,
        settings = settings,
        snackbarHostState = snackbarHostState,
        onSelectBuffer = viewModel::selectBuffer,
        onToggleServerCollapsed = viewModel::toggleServerCollapsed,
        onToggleChannelGroupCollapsed = viewModel::toggleChannelGroupCollapsed,
        onConnectServer = viewModel::connectServer,
        onDisconnectServer = viewModel::disconnectServer,
        onJoinChannel = viewModel::joinChannel,
        onToggleAutoJoinChannel = viewModel::toggleAutoJoinChannel,
        onCloseBuffer = viewModel::closeBuffer,
        onOpenQuery = viewModel::openQuery,
        onSendWhois = viewModel::sendWhois,
        onToggleIgnore = viewModel::toggleIgnoreNick,
        onSendMessage = viewModel::sendMessage,
        onSetPasteVisibility = viewModel::setPasteUploadVisibility,
        onSetPasteDeadDrop = viewModel::setPasteUploadDeadDrop,
        onUploadPasteText = viewModel::uploadPasteText,
        onUploadPasteUri = viewModel::uploadPasteUri,
        onTogglePasteVisibility = viewModel::togglePasteEntryVisibility,
        onCancelPasteUpload = viewModel::cancelPasteUpload,
        onClearPasteError = viewModel::clearPasteError,
        onDeletePasteEntry = viewModel::deletePasteEntry,
        onNotifyMessage = viewModel::notifyMessage,
        onToggleMute = viewModel::toggleBufferMute,
        onSetBufferLoggingOverride = viewModel::setBufferLoggingOverride,
        onOpenNetworks = { viewModel.navigateTo(AppDestination.Networks) },
        onEditServer = { serverId -> viewModel.navigateTo(AppDestination.ServerEditor(serverId = serverId)) },
        onOpenSettings = { viewModel.navigateTo(AppDestination.Settings) },
        onClearAway = viewModel::clearAway,
        onRequestNotificationPermission = requestNotifications
      )
    }

    AppDestination.Networks -> {
      NetworksScreen(
        servers = servers,
        runtimeStates = runtimeStates,
        snackbarHostState = snackbarHostState,
        onNavigateBack = viewModel::navigateBack,
        onAddServer = { preset ->
          viewModel.navigateTo(AppDestination.ServerEditor(serverId = null, preset = preset))
        },
        onEditServer = { serverId ->
          viewModel.navigateTo(AppDestination.ServerEditor(serverId = serverId))
        },
        onDeleteServer = viewModel::deleteServer,
        onConnectServer = viewModel::connectServer,
        onDisconnectServer = viewModel::disconnectServer,
        onOpenServerConsole = { serverId ->
          viewModel.selectBuffer(serverId, STATUS_BUFFER_KEY)
        },
        onRequestNotificationPermission = requestNotifications
      )
    }

    is AppDestination.ServerEditor -> {
      val existing = remember(servers, dest.serverId) {
        dest.serverId?.let { id -> servers.firstOrNull { it.id == id } }
      }
      ServerEditorScreen(
        existingServer = existing,
        preset = dest.preset,
        onNavigateBack = viewModel::navigateBack,
        onSave = { profile ->
          viewModel.saveServer(profile) {
            viewModel.navigateBack()
          }
        }
      )
    }

    AppDestination.Logs -> {
      val loggedBuffers by viewModel.loggedBuffers.collectAsStateWithLifecycle()
      val logSearchQuery by viewModel.logSearchQuery.collectAsStateWithLifecycle()
      val logFilterServerId by viewModel.logFilterServerId.collectAsStateWithLifecycle()
      val logFilterBufferKey by viewModel.logFilterBufferKey.collectAsStateWithLifecycle()
      val logResults by viewModel.logSearchResults.collectAsStateWithLifecycle()
      LogsScreen(
        servers = servers,
        loggedBuffers = loggedBuffers,
        searchQuery = logSearchQuery,
        filterServerId = logFilterServerId,
        filterBufferKey = logFilterBufferKey,
        results = logResults,
        settings = settings,
        snackbarHostState = snackbarHostState,
        onNavigateBack = viewModel::navigateBack,
        onSearchQueryChange = viewModel::updateLogSearchQuery,
        onFilterChange = viewModel::setLogFilter,
        onExportLogs = viewModel::exportLogsToUri,
        onClearBufferLogs = viewModel::clearBufferLogs,
        onClearAllLogs = viewModel::clearAllLogs
      )
    }

    AppDestination.Settings -> {
      val loggedBuffers by viewModel.loggedBuffers.collectAsStateWithLifecycle()
      val totalLoggedLines = remember(loggedBuffers) {
        loggedBuffers.sumOf { it.messageCount }
      }
      SettingsScreen(
        settings = settings,
        servers = servers,
        highlightWords = highlightWords,
        ignoreEntries = ignoreEntries,
        totalLoggedLines = totalLoggedLines,
        backupState = backupState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = viewModel::navigateBack,
        onSetAppTheme = viewModel::setAppTheme,
        onSetFontSize = viewModel::setChatFontSize,
        onSetShowTimestamps = viewModel::setShowTimestamps,
        onSetUse24HourClock = viewModel::setUse24HourClock,
        onSetShowSeconds = viewModel::setShowSeconds,
        onSetShowUserModeSymbols = viewModel::setShowUserModeSymbols,
        onSetColorizeNicknames = viewModel::setColorizeNicknames,
        onSetShowJoinPart = viewModel::setShowJoinPartEvents,
        onSetCollapseJoinPart = viewModel::setCollapseJoinPartEvents,
        onSetSuggestNicknamesAsYouType = viewModel::setSuggestNicknamesAsYouType,
        onSetRouteNoticesToActiveBuffer = viewModel::setRouteNoticesToActiveBuffer,
        onSetRenderMircColors = viewModel::setRenderMircColors,
        onSetCloseKeyboardOnSend = viewModel::setCloseKeyboardOnSend,
        onSetSortChannelsAlphabetically = viewModel::setSortChannelsAlphabetically,
        onSetSortAutoJoinChannelsFirst = viewModel::setSortAutoJoinChannelsFirst,
        onSetNotifyMentions = viewModel::setNotifyOnMentions,
        onSetNotifyDisconnect = viewModel::setNotifyOnDisconnect,
        onAddHighlightWord = viewModel::addHighlightWord,
        onRemoveHighlightWord = viewModel::removeHighlightWord,
        onAddIgnoreEntry = viewModel::addIgnoreEntry,
        onRemoveIgnoreEntry = viewModel::removeIgnoreEntry,
        onSaveDefaultMessages = viewModel::saveDefaultMessages,
        onSetCtcpStealthMode = viewModel::setCtcpStealthMode,
        onSetCtcpFloodProtection = viewModel::setCtcpFloodProtection,
        onSaveCtcpIdentityReplies = viewModel::saveCtcpIdentityReplies,
        onExportEncryptedBackup = viewModel::exportEncryptedBackupToUri,
        onImportEncryptedBackup = viewModel::importEncryptedBackupFromUri,
        onClearBackupError = viewModel::clearBackupError,
        onOpenLogs = { viewModel.navigateTo(AppDestination.Logs) }
      )
    }
  }

  tlsChallenge?.let { challenge ->
    TlsCertificateChallengeDialog(
      challenge = challenge,
      onPinAndReconnect = { fingerprint ->
        viewModel.acceptTlsChallenge(challenge.serverId, fingerprint)
      },
      onDismiss = viewModel::dismissTlsChallenge
    )
  }
}
