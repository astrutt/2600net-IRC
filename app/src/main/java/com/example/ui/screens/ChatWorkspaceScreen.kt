package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.ChatLogEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.MessageType
import com.example.data.db.PasteHistoryEntity
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.irc.BufferState
import com.example.irc.BufferTarget
import com.example.irc.BufferType
import com.example.irc.ChannelLoggingOverride
import com.example.irc.ChannelUser
import com.example.irc.ChatDisplayHelpers
import com.example.irc.ChatFeedItem
import com.example.irc.ConnectionStatus
import com.example.irc.IgnoreMatcher
import com.example.irc.LoggingPolicy
import com.example.irc.MircFormatting
import com.example.irc.PasteUploadState
import com.example.irc.STATUS_BUFFER_KEY
import com.example.irc.ScuttledPasteParser
import com.example.irc.ServerRuntimeState
import com.example.irc.UploadedPasteInsertion
import com.example.ui.components.BufferIdentity
import com.example.ui.components.ChatMessageRow
import com.example.ui.components.ChatScrollFollowState
import com.example.ui.components.CollapsedPresenceGroupRow
import com.example.ui.components.JoinChannelDialog
import com.example.ui.components.LongPastePromptBanner
import com.example.ui.components.MircFormatToolbar
import com.example.ui.components.PasteUploadBottomSheet
import com.example.ui.components.StatusLed
import com.example.ui.components.UserActionSheet
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import java.util.Locale
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

private val quickCommands = listOf(
  "/join ##2600",
  "/paste",
  "/nick ",
  "/me ",
  "/msg ",
  "/whois ",
  "/ignore ",
  "/unignore ",
  "/ping ",
  "/version ",
  "/time ",
  "/ctcp ",
  "/away ",
  "/back",
  "/part",
  "/topic ",
  "/log ",
  "/help"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatWorkspaceScreen(
  servers: List<ServerProfileEntity>,
  runtimeStates: Map<Long, ServerRuntimeState>,
  activeBuffer: BufferTarget?,
  logs: List<ChatLogEntity>,
  mutedBuffers: Set<Pair<Long, String>>,
  collapsedServerIds: Set<Long>,
  collapsedChannelGroupServerIds: Set<Long>,
  bufferLoggingOverrides: Map<Pair<Long, String>, ChannelLoggingOverride>,
  ignoreEntries: List<IgnoreEntryEntity>,
  pasteHistory: List<PasteHistoryEntity>,
  pasteLastPublic: Boolean,
  pasteLastDeadDrop: Boolean,
  pasteUploadState: PasteUploadState,
  uploadedPasteUrls: SharedFlow<UploadedPasteInsertion>,
  settings: AppSettings,
  snackbarHostState: SnackbarHostState,
  onSelectBuffer: (Long, String) -> Unit,
  onToggleServerCollapsed: (Long) -> Unit,
  onToggleChannelGroupCollapsed: (Long) -> Unit,
  onConnectServer: (Long) -> Unit,
  onDisconnectServer: (Long) -> Unit,
  onJoinChannel: (Long, String, String?) -> Unit,
  onToggleAutoJoinChannel: (Long, String) -> Unit,
  onCloseBuffer: (Long, String) -> Unit,
  onOpenQuery: (Long, String) -> Unit,
  onSendWhois: (Long, String) -> Unit,
  onToggleIgnore: (Long, String) -> Unit,
  onSendMessage: (String) -> Unit,
  onSetPasteVisibility: (Boolean) -> Unit,
  onSetPasteDeadDrop: (Boolean) -> Unit,
  onUploadPasteText: (content: String, language: String, description: String, isPublic: Boolean, isDeadDrop: Boolean) -> Unit,
  onUploadPasteUri: (uri: Uri, description: String, isPublic: Boolean, isDeadDrop: Boolean) -> Unit,
  onTogglePasteVisibility: (PasteHistoryEntity) -> Unit,
  onCancelPasteUpload: () -> Unit,
  onClearPasteError: () -> Unit,
  onDeletePasteEntry: (PasteHistoryEntity) -> Unit,
  onNotifyMessage: (String) -> Unit,
  onToggleMute: (Long, String, String) -> Unit,
  onSetBufferLoggingOverride: (Long, String, String, ChannelLoggingOverride) -> Unit,
  onOpenNetworks: () -> Unit,
  onEditServer: (Long) -> Unit,
  onOpenSettings: () -> Unit,
  onClearAway: (Long) -> Unit,
  onRequestNotificationPermission: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val scope = rememberCoroutineScope()
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  var joinDialogServer by remember { mutableStateOf<ServerProfileEntity?>(null) }
  var showUsersSheet by remember { mutableStateOf(false) }
  var showLoggingSheet by remember { mutableStateOf(false) }
  var selectedUser by remember { mutableStateOf<ChannelUser?>(null) }
  var showFormatBar by rememberSaveable { mutableStateOf(false) }
  var inputValue by remember { mutableStateOf(TextFieldValue("")) }
  var showPasteSheet by remember { mutableStateOf(false) }
  var pasteSheetInitialText by remember { mutableStateOf("") }
  var pendingLongPasteText by remember { mutableStateOf<String?>(null) }
  var pendingPickerDescription by remember { mutableStateOf("") }
  var pendingPickerIsPublic by remember { mutableStateOf(false) }
  var pendingPickerIsDeadDrop by remember { mutableStateOf(false) }
  var replaceInputOnNextPasteUrl by remember { mutableStateOf(false) }

  val mediaPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    val capturedDescription = pendingPickerDescription
    val capturedPublic = pendingPickerIsPublic
    val capturedDeadDrop = pendingPickerIsDeadDrop
    pendingPickerDescription = ""
    if (uri != null) {
      replaceInputOnNextPasteUrl = false
      onUploadPasteUri(uri, capturedDescription, capturedPublic, capturedDeadDrop)
    }
  }

  val anyFilePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    val capturedDescription = pendingPickerDescription
    val capturedPublic = pendingPickerIsPublic
    val capturedDeadDrop = pendingPickerIsDeadDrop
    pendingPickerDescription = ""
    if (uri != null) {
      replaceInputOnNextPasteUrl = false
      onUploadPasteUri(uri, capturedDescription, capturedPublic, capturedDeadDrop)
    }
  }

  val insertPasteIntoComposer: (String, String, Boolean) -> Unit = { url, description, replaceExisting ->
    val formatted = ScuttledPasteParser.formatChatInsertion(url, description)
    val current = inputValue.text
    val nextText = if (replaceExisting || current.isBlank()) {
      "$formatted "
    } else {
      "${current.trimEnd()} $formatted "
    }
    inputValue = TextFieldValue(nextText, TextRange(nextText.length))
  }

  LaunchedEffect(uploadedPasteUrls) {
    uploadedPasteUrls.collect { insertion ->
      insertPasteIntoComposer(insertion.url, insertion.description, replaceInputOnNextPasteUrl)
      replaceInputOnNextPasteUrl = false
      pendingLongPasteText = null
      pasteSheetInitialText = ""
      showPasteSheet = false
    }
  }

  val activeServer = remember(servers, activeBuffer) {
    servers.firstOrNull { it.id == activeBuffer?.serverId } ?: servers.firstOrNull()
  }
  val activeRuntime = activeServer?.let { runtimeStates[it.id] }
  val activeBufferState = activeRuntime?.buffers?.get(activeBuffer?.bufferKey ?: STATUS_BUFFER_KEY)
    ?: activeRuntime?.buffers?.get(STATUS_BUFFER_KEY)

  val isCurrentBufferMuted = remember(activeServer, activeBufferState, mutedBuffers) {
    if (activeServer == null || activeBufferState == null) false
    else (activeServer.id to activeBufferState.key) in mutedBuffers
  }

  val currentBufferLoggingOverride = remember(activeServer, activeBufferState, bufferLoggingOverrides) {
    if (activeServer == null || activeBufferState == null) ChannelLoggingOverride.INHERIT
    else bufferLoggingOverrides[activeServer.id to activeBufferState.key] ?: ChannelLoggingOverride.INHERIT
  }

  val isCurrentBufferLoggingEnabled = remember(activeServer, currentBufferLoggingOverride) {
    if (activeServer == null) false
    else LoggingPolicy.resolve(activeServer.loggingEnabled, currentBufferLoggingOverride)
  }

  val visibleLogs = remember(logs, settings.showJoinPartEvents) {
    ChatDisplayHelpers.filterVisibleLogs(
      logs = logs,
      showPresenceEvents = settings.showJoinPartEvents
    )
  }

  val feedItems = remember(visibleLogs, settings.showJoinPartEvents, settings.collapseJoinPartEvents) {
    ChatDisplayHelpers.buildChatFeedItems(
      logs = visibleLogs,
      showPresenceEvents = settings.showJoinPartEvents,
      collapsePresenceEvents = settings.collapseJoinPartEvents
    )
  }

  val nickPrefixes = remember(activeBufferState?.users) {
    buildMap<String, Char> {
      activeBufferState?.users.orEmpty().forEach { user ->
        user.prefix?.let { put(user.nick.lowercase(Locale.ROOT), it) }
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isExpandedLayout = maxWidth >= 840.dp

    val workspaceContent: @Composable () -> Unit = {
      WorkspaceScaffold(
        isExpandedLayout = isExpandedLayout,
        activeServer = activeServer,
        activeRuntime = activeRuntime,
        activeBufferState = activeBufferState,
        visibleLogs = visibleLogs,
        feedItems = feedItems,
        nickPrefixes = nickPrefixes,
        isCurrentBufferMuted = isCurrentBufferMuted,
        isCurrentBufferLoggingEnabled = isCurrentBufferLoggingEnabled,
        settings = settings,
        snackbarHostState = snackbarHostState,
        showFormatBar = showFormatBar,
        pasteUploadState = pasteUploadState,
        pendingLongPasteText = pendingLongPasteText,
        inputValue = inputValue,
        onInputValueChange = { nextValue ->
          val prevText = inputValue.text
          if (ScuttledPasteParser.shouldPromptPasteUpload(prevText, nextValue.text)) {
            pendingLongPasteText = nextValue.text
          } else if (nextValue.text.isBlank()) {
            pendingLongPasteText = null
          }
          inputValue = nextValue
        },
        onToggleFormatBar = { showFormatBar = !showFormatBar },
        onOpenPasteSheet = {
          onClearPasteError()
          pasteSheetInitialText = pendingLongPasteText.orEmpty()
          showPasteSheet = true
        },
        onUploadPendingLongPaste = {
          val textToUpload = pendingLongPasteText ?: inputValue.text
          if (textToUpload.isNotBlank()) {
            replaceInputOnNextPasteUrl = true
            onUploadPasteText(textToUpload, "", "", pasteLastPublic, pasteLastDeadDrop)
          }
        },
        onEditPendingLongPaste = {
          onClearPasteError()
          pasteSheetInitialText = pendingLongPasteText ?: inputValue.text
          replaceInputOnNextPasteUrl = true
          showPasteSheet = true
        },
        onKeepPendingLongPaste = {
          val flattened = inputValue.text.replace(Regex("""[\r\n]+"""), " ")
          inputValue = TextFieldValue(flattened, TextRange(flattened.length))
          pendingLongPasteText = null
        },
        onCancelPasteUpload = onCancelPasteUpload,
        onOpenDrawer = { scope.launch { drawerState.open() } },
        onConnect = { serverId ->
          onRequestNotificationPermission()
          onConnectServer(serverId)
        },
        onDisconnect = onDisconnectServer,
        onOpenJoinDialog = { activeServer?.let { joinDialogServer = it } },
        onEditServer = onEditServer,
        onToggleMute = onToggleMute,
        onClearAway = onClearAway,
        onOpenLoggingSheet = { showLoggingSheet = true },
        onOpenUsers = { showUsersSheet = true },
        onSendMessage = {
          val text = inputValue.text
          val trimmed = text.trim()
          if (trimmed.equals("/paste", ignoreCase = true)) {
            inputValue = TextFieldValue("")
            pendingLongPasteText = null
            pasteSheetInitialText = ""
            onClearPasteError()
            showPasteSheet = true
          } else if (trimmed.startsWith("/paste ", ignoreCase = true)) {
            val payload = trimmed.substring(7).trim()
            if (payload.isNotEmpty()) {
              inputValue = TextFieldValue("")
              pendingLongPasteText = null
              replaceInputOnNextPasteUrl = false
              onUploadPasteText(payload, "", "", pasteLastPublic, pasteLastDeadDrop)
            }
          } else if (text.isNotBlank()) {
            val singleLineSafe = text.replace(Regex("""[\r\n]+"""), " ")
            onSendMessage(singleLineSafe)
            inputValue = TextFieldValue("")
            pendingLongPasteText = null
          }
        },
        onNickTap = { nick ->
          val existing = activeBufferState?.users?.firstOrNull { it.nick.equals(nick, ignoreCase = true) }
          selectedUser = existing ?: ChannelUser(nick)
        }
      )
    }

    if (isExpandedLayout) {
      Row(modifier = Modifier.fillMaxSize()) {
        BufferDrawerContent(
          servers = servers,
          runtimeStates = runtimeStates,
          activeBuffer = activeBuffer,
          mutedBuffers = mutedBuffers,
          collapsedServerIds = collapsedServerIds,
          collapsedChannelGroupServerIds = collapsedChannelGroupServerIds,
          sortChannelsAlphabetically = settings.sortChannelsAlphabetically,
          sortAutoJoinChannelsFirst = settings.sortAutoJoinChannelsFirst,
          onSelectBuffer = onSelectBuffer,
          onToggleServerCollapsed = onToggleServerCollapsed,
          onToggleChannelGroupCollapsed = onToggleChannelGroupCollapsed,
          onToggleAutoJoin = onToggleAutoJoinChannel,
          onConnectServer = { id ->
            onRequestNotificationPermission()
            onConnectServer(id)
          },
          onDisconnectServer = onDisconnectServer,
          onOpenJoinDialog = { joinDialogServer = it },
          onCloseBuffer = onCloseBuffer,
          onOpenNetworks = onOpenNetworks,
          onOpenSettings = onOpenSettings,
          modifier = Modifier.width(292.dp)
        )
        VerticalDivider(color = colors.border)
        Box(modifier = Modifier.weight(1f)) {
          workspaceContent()
        }
      }
    } else {
      ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
          ModalDrawerSheet(
            drawerContainerColor = colors.surface,
            modifier = Modifier.width(304.dp)
          ) {
            BufferDrawerContent(
              servers = servers,
              runtimeStates = runtimeStates,
              activeBuffer = activeBuffer,
              mutedBuffers = mutedBuffers,
              collapsedServerIds = collapsedServerIds,
              collapsedChannelGroupServerIds = collapsedChannelGroupServerIds,
              sortChannelsAlphabetically = settings.sortChannelsAlphabetically,
              sortAutoJoinChannelsFirst = settings.sortAutoJoinChannelsFirst,
              onSelectBuffer = { srvId, key ->
                onSelectBuffer(srvId, key)
                scope.launch { drawerState.close() }
              },
              onToggleServerCollapsed = onToggleServerCollapsed,
              onToggleChannelGroupCollapsed = onToggleChannelGroupCollapsed,
              onToggleAutoJoin = onToggleAutoJoinChannel,
              onConnectServer = { id ->
                onRequestNotificationPermission()
                onConnectServer(id)
              },
              onDisconnectServer = onDisconnectServer,
              onOpenJoinDialog = { srv ->
                joinDialogServer = srv
                scope.launch { drawerState.close() }
              },
              onCloseBuffer = onCloseBuffer,
              onOpenNetworks = {
                scope.launch { drawerState.close() }
                onOpenNetworks()
              },
              onOpenSettings = {
                scope.launch { drawerState.close() }
                onOpenSettings()
              }
            )
          }
        },
        content = workspaceContent
      )
    }
  }

  joinDialogServer?.let { server ->
    JoinChannelDialog(
      serverName = server.name,
      onDismiss = { joinDialogServer = null },
      onJoin = { chan, key -> onJoinChannel(server.id, chan, key) }
    )
  }

  if (showUsersSheet && activeBufferState != null && activeServer != null) {
    ChannelUsersBottomSheet(
      channelName = activeBufferState.displayName,
      users = activeBufferState.users,
      showUserModeSymbols = settings.showUserModeSymbols,
      colorizeNicknames = settings.colorizeNicknames,
      onSelectUser = { user ->
        showUsersSheet = false
        selectedUser = user
      },
      onDismiss = { showUsersSheet = false }
    )
  }

  if (showLoggingSheet && activeBufferState != null && activeServer != null) {
    BufferLoggingBottomSheet(
      serverName = activeServer.name,
      serverLoggingEnabled = activeServer.loggingEnabled,
      bufferDisplayName = activeBufferState.displayName,
      currentOverride = currentBufferLoggingOverride,
      effectiveLoggingEnabled = isCurrentBufferLoggingEnabled,
      onSelectOverride = { override ->
        onSetBufferLoggingOverride(
          activeServer.id,
          activeBufferState.key,
          activeBufferState.displayName,
          override
        )
        showLoggingSheet = false
      },
      onDismiss = { showLoggingSheet = false }
    )
  }

  selectedUser?.let { user ->
    val srvId = activeServer?.id
    if (srvId != null) {
      val isIgnored = remember(srvId, user.nick, ignoreEntries) {
        IgnoreMatcher.isIgnored(srvId, user.nick, user.nick, ignoreEntries)
      }
      UserActionSheet(
        user = user,
        isIgnored = isIgnored,
        showUserModeSymbols = settings.showUserModeSymbols,
        colorizeNicknames = settings.colorizeNicknames,
        onPrivateMessage = { onOpenQuery(srvId, user.nick) },
        onWhois = { onSendWhois(srvId, user.nick) },
        onInsertMention = {
          val prefix = if (inputValue.text.isEmpty()) "${user.nick}: " else "${inputValue.text.trimEnd()} ${user.nick} "
          inputValue = TextFieldValue(prefix, TextRange(prefix.length))
        },
        onToggleIgnore = { onToggleIgnore(srvId, user.nick) },
        onDismiss = { selectedUser = null }
      )
    }
  }

  if (showPasteSheet) {
    PasteUploadBottomSheet(
      initialText = pasteSheetInitialText,
      uploadState = pasteUploadState,
      pasteHistory = pasteHistory,
      isPublicDefault = pasteLastPublic,
      isDeadDropDefault = pasteLastDeadDrop,
      onChangePublic = onSetPasteVisibility,
      onChangeDeadDrop = onSetPasteDeadDrop,
      onPickMedia = { description, isPublic, isDeadDrop ->
        pendingPickerDescription = description
        pendingPickerIsPublic = isPublic
        pendingPickerIsDeadDrop = isDeadDrop
        mediaPickerLauncher.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
      },
      onPickAnyFile = { description, isPublic, isDeadDrop ->
        pendingPickerDescription = description
        pendingPickerIsPublic = isPublic
        pendingPickerIsDeadDrop = isDeadDrop
        anyFilePickerLauncher.launch(arrayOf("*/*"))
      },
      onUploadText = { content, lang, description, isPublic, isDeadDrop ->
        onUploadPasteText(content, lang, description, isPublic, isDeadDrop)
      },
      onToggleVisibility = onTogglePasteVisibility,
      onCancelUpload = onCancelPasteUpload,
      onClearError = onClearPasteError,
      onInsertPaste = { url, description ->
        insertPasteIntoComposer(url, description, false)
      },
      onCopyUrl = {
        onNotifyMessage("Copied paste link to clipboard")
      },
      onDeletePaste = onDeletePasteEntry,
      onDismiss = {
        replaceInputOnNextPasteUrl = false
        showPasteSheet = false
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceScaffold(
  isExpandedLayout: Boolean,
  activeServer: ServerProfileEntity?,
  activeRuntime: ServerRuntimeState?,
  activeBufferState: BufferState?,
  visibleLogs: List<ChatLogEntity>,
  feedItems: List<ChatFeedItem>,
  nickPrefixes: Map<String, Char>,
  isCurrentBufferMuted: Boolean,
  isCurrentBufferLoggingEnabled: Boolean,
  settings: AppSettings,
  snackbarHostState: SnackbarHostState,
  showFormatBar: Boolean,
  pasteUploadState: PasteUploadState,
  pendingLongPasteText: String?,
  inputValue: TextFieldValue,
  onInputValueChange: (TextFieldValue) -> Unit,
  onToggleFormatBar: () -> Unit,
  onOpenPasteSheet: () -> Unit,
  onUploadPendingLongPaste: () -> Unit,
  onEditPendingLongPaste: () -> Unit,
  onKeepPendingLongPaste: () -> Unit,
  onCancelPasteUpload: () -> Unit,
  onOpenDrawer: () -> Unit,
  onConnect: (Long) -> Unit,
  onDisconnect: (Long) -> Unit,
  onOpenJoinDialog: () -> Unit,
  onEditServer: (Long) -> Unit,
  onToggleMute: (Long, String, String) -> Unit,
  onClearAway: (Long) -> Unit,
  onOpenLoggingSheet: () -> Unit,
  onOpenUsers: () -> Unit,
  onSendMessage: () -> Unit,
  onNickTap: (String) -> Unit
) {
  val colors = ScuttleTheme.colors
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboardManager.current

  val activeBufferIdentity = remember(activeServer?.id, activeBufferState?.key) {
    BufferIdentity(activeServer?.id, activeBufferState?.key)
  }
  var expandedPresenceGroups by remember(activeBufferIdentity) {
    mutableStateOf(emptySet<Long>())
  }
  val latestLogId = visibleLogs.lastOrNull()?.id
  val followStateHolder = remember {
    mutableStateOf(ChatScrollFollowState(activeBuffer = activeBufferIdentity))
  }
  val followState = followStateHolder.value
  var viewportHeightPx by remember { mutableIntStateOf(0) }

  LaunchedEffect(activeBufferIdentity, latestLogId, visibleLogs.size, feedItems.size) {
    val synced = followStateHolder.value.onBufferChanged(activeBufferIdentity)
    val result = synced.onLogsUpdated(visibleLogs.map { it.id })
    followStateHolder.value = result.state
    if (result.shouldScrollToBottom && feedItems.isNotEmpty()) {
      listState.scrollToItem(index = feedItems.size)
    }
  }

  LaunchedEffect(viewportHeightPx) {
    if (viewportHeightPx > 0 && followStateHolder.value.isFollowingTail && feedItems.isNotEmpty()) {
      listState.scrollToItem(index = feedItems.size)
    }
  }

  val nestedScrollConnection = remember(listState) {
    object : NestedScrollConnection {
      override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
      ): Offset {
        if (source == NestedScrollSource.UserInput) {
          if (consumed.y > 0f) {
            followStateHolder.value = followStateHolder.value.onUserScrolledUp()
          } else if ((consumed.y < 0f || available.y < 0f) && !listState.canScrollForward) {
            followStateHolder.value = followStateHolder.value.onReachedBottom()
          }
        }
        return Offset.Zero
      }
    }
  }

  LaunchedEffect(listState) {
    snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
      .collect { (inProgress, canScrollForward) ->
        if (!inProgress && !canScrollForward && !followStateHolder.value.isFollowingTail) {
          followStateHolder.value = followStateHolder.value.onReachedBottom()
        }
      }
  }

  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current

  val submitMessage: () -> Unit = {
    if (inputValue.text.isNotBlank()) {
      followStateHolder.value = followStateHolder.value.onMessageSent(latestLogId)
      onSendMessage()
      if (settings.closeKeyboardOnSend) {
        focusManager.clearFocus()
        keyboardController?.hide()
      }
      if (feedItems.isNotEmpty()) {
        scope.launch { listState.scrollToItem(index = feedItems.size) }
      }
    }
  }

  val status = activeRuntime?.status ?: ConnectionStatus.DISCONNECTED
  val isLive = status == ConnectionStatus.CONNECTED ||
    status == ConnectionStatus.CONNECTING ||
    status == ConnectionStatus.RECONNECTING

  Scaffold(
    containerColor = colors.canvas,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = colors.surface,
          titleContentColor = colors.textPrimary
        ),
        navigationIcon = {
          if (!isExpandedLayout) {
            IconButton(
              onClick = onOpenDrawer,
              modifier = Modifier.testTag("open_drawer_button")
            ) {
              Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = stringResource(R.string.cd_open_drawer),
                tint = colors.textPrimary
              )
            }
          }
        },
        title = {
          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              StatusLed(status = status)
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = activeBufferState?.displayName ?: activeServer?.name ?: "2600net IRC",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            if (activeServer != null) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeServer.useSsl) {
                  Icon(
                    imageVector = if (activeServer.hasPinnedCert) Icons.Default.GppMaybe else Icons.Default.Lock,
                    contentDescription = if (activeServer.hasPinnedCert) {
                      stringResource(R.string.cd_ssl_pinned)
                    } else {
                      stringResource(R.string.cd_ssl_enabled)
                    },
                    tint = if (activeServer.hasPinnedCert) colors.mention else colors.live,
                    modifier = Modifier.size(11.dp)
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                }
                val nickText = activeRuntime?.currentNick?.ifBlank { activeServer.nickname } ?: activeServer.nickname
                Text(
                  text = "${activeServer.name} · $nickText",
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 11.sp,
                  color = colors.textSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }
        },
        actions = {
          if (activeRuntime?.isAway == true && activeServer != null) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .clickable { onClearAway(activeServer.id) }
                .testTag("chat_top_bar_away_badge")
            ) {
              Surface(
                color = colors.mentionContainer,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, colors.mention.copy(alpha = 0.5f))
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                  Text(
                    text = "AWAY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.mention
                  )
                  Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.cd_clear_away),
                    tint = colors.mention,
                    modifier = Modifier.size(11.dp)
                  )
                }
              }
            }
          }
          if (activeServer != null && activeBufferState != null) {
            IconButton(
              onClick = onOpenLoggingSheet,
              modifier = Modifier.testTag("toggle_buffer_logging_button")
            ) {
              Icon(
                imageVector = Icons.Default.HistoryEdu,
                contentDescription = stringResource(R.string.cd_buffer_logging),
                tint = if (isCurrentBufferLoggingEnabled) colors.live else colors.textMuted
              )
            }
          }
          if (activeServer != null && activeBufferState != null && activeBufferState.type != BufferType.STATUS) {
            IconButton(
              onClick = { onToggleMute(activeServer.id, activeBufferState.key, activeBufferState.displayName) },
              modifier = Modifier.testTag("toggle_channel_mute_button")
            ) {
              Icon(
                imageVector = if (isCurrentBufferMuted) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                contentDescription = stringResource(R.string.cd_toggle_mute),
                tint = if (isCurrentBufferMuted) colors.mention else colors.textSecondary
              )
            }
          }
          if (activeBufferState?.type == BufferType.CHANNEL) {
            IconButton(
              onClick = onOpenUsers,
              modifier = Modifier.testTag("open_users_button")
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.Group,
                  contentDescription = stringResource(R.string.cd_open_users),
                  tint = colors.textPrimary,
                  modifier = Modifier.size(20.dp)
                )
                if (activeBufferState.users.isNotEmpty()) {
                  Spacer(modifier = Modifier.width(2.dp))
                  Text(
                    text = activeBufferState.users.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent
                  )
                }
              }
            }
          }
          if (activeServer != null) {
            if (status == ConnectionStatus.CONNECTED) {
              IconButton(
                onClick = onOpenJoinDialog,
                modifier = Modifier.testTag("topbar_join_channel_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Add,
                  contentDescription = stringResource(R.string.action_join_channel),
                  tint = colors.accent
                )
              }
            }
            IconButton(
              onClick = {
                if (isLive) onDisconnect(activeServer.id) else onConnect(activeServer.id)
              },
              modifier = Modifier.testTag("topbar_connect_toggle_button")
            ) {
              Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = if (isLive) stringResource(R.string.action_disconnect) else stringResource(R.string.action_connect),
                tint = if (isLive) colors.alert else colors.live
              )
            }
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
        .imePadding()
    ) {
      HorizontalDivider(color = colors.border)

      // Topic Bar (for channels with topics)
      val topic = activeBufferState?.topic.orEmpty()
      if (activeBufferState?.type == BufferType.CHANNEL && topic.isNotBlank()) {
        val topicStyled = remember(topic, settings.renderMircColors, colors) {
          MircFormatting.parseToAnnotatedString(
            input = topic,
            defaultForeground = colors.textSecondary,
            defaultBackground = colors.surfaceElevated,
            renderColors = settings.renderMircColors,
            linkColor = colors.accent,
            isDarkTheme = colors.isDark
          )
        }
        Surface(color = colors.surfaceElevated, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = topicStyled,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
          )
        }
        HorizontalDivider(color = colors.border)
      }

      // Connection Status Banner when offline or reconnecting
      AnimatedVisibility(
        visible = activeServer != null && status != ConnectionStatus.CONNECTED,
        enter = expandVertically(),
        exit = shrinkVertically()
      ) {
        if (activeServer != null) {
          ConnectionActionBanner(
            server = activeServer,
            status = status,
            statusDetail = activeRuntime?.statusDetail.orEmpty(),
            onConnect = { onConnect(activeServer.id) },
            onDisconnect = { onDisconnect(activeServer.id) },
            onEdit = { onEditServer(activeServer.id) }
          )
        }
      }

      // Monospace Chat Feed
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .onSizeChanged { viewportHeightPx = it.height }
          .nestedScroll(nestedScrollConnection)
      ) {
        if (feedItems.isEmpty()) {
          TerminalEmptyFeed(
            server = activeServer,
            bufferState = activeBufferState,
            status = status,
            onQuickConnect = { activeServer?.let { onConnect(it.id) } },
            onQuickCommand = { cmd ->
              onInputValueChange(TextFieldValue(cmd, TextRange(cmd.length)))
            }
          )
        } else {
          LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier
              .fillMaxSize()
              .testTag("chat_message_list")
          ) {
            items(feedItems, key = { it.stableKey }) { item ->
              val handleCopy: (ChatLogEntity) -> Unit = { entry ->
                clipboard.setText(AnnotatedString(entry.plainContent))
                scope.launch { snackbarHostState.showSnackbar("Copied message to clipboard") }
              }
              when (item) {
                is ChatFeedItem.SingleMessage -> {
                  ChatMessageRow(
                    log = item.log,
                    settings = settings,
                    nickPrefixes = nickPrefixes,
                    onLongPress = handleCopy,
                    onNickTap = onNickTap
                  )
                }
                is ChatFeedItem.CollapsedPresenceGroup -> {
                  val isExpanded = item.groupKey in expandedPresenceGroups
                  CollapsedPresenceGroupRow(
                    group = item,
                    expanded = isExpanded,
                    settings = settings,
                    onToggleExpand = {
                      expandedPresenceGroups = if (isExpanded) {
                        expandedPresenceGroups - item.groupKey
                      } else {
                        expandedPresenceGroups + item.groupKey
                      }
                    },
                    onLongPress = handleCopy,
                    onNickTap = onNickTap
                  )
                }
              }
            }
            item(key = "__bottom_anchor__") {
              Spacer(modifier = Modifier.height(1.dp))
            }
          }
        }

        if (!followState.isFollowingTail && feedItems.isNotEmpty()) {
          Surface(
            onClick = {
              followStateHolder.value = followStateHolder.value.onJumpToLatestClicked(latestLogId)
              scope.launch { listState.scrollToItem(index = feedItems.size) }
            },
            color = colors.surfaceElevated,
            contentColor = colors.accent,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f)),
            shadowElevation = 6.dp,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(12.dp)
              .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .testTag("scroll_to_bottom_fab")
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
              modifier = Modifier.padding(
                horizontal = if (followState.pausedNewCount > 0) 14.dp else 12.dp,
                vertical = 10.dp
              )
            ) {
              Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = stringResource(R.string.cd_jump_to_latest),
                modifier = Modifier.size(20.dp)
              )
              if (followState.pausedNewCount > 0) {
                Spacer(modifier = Modifier.width(6.dp))
                val badgeText = if (followState.pausedNewCount > 99) "99+" else "${followState.pausedNewCount}"
                Text(
                  text = "$badgeText new",
                  fontFamily = JetBrainsMonoFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                  color = colors.accent
                )
              }
            }
          }
        }
      }

      // Nick tab-completion & slash command helper strip
      val currentToken = remember(inputValue.text) {
        inputValue.text.substringAfterLast(' ')
      }
      val suggestedNicks = remember(currentToken, activeBufferState?.users, settings.suggestNicknamesAsYouType) {
        if (!settings.suggestNicknamesAsYouType) {
          emptyList()
        } else {
          val users = activeBufferState?.users.orEmpty()
          if (currentToken.isNotEmpty() && !currentToken.startsWith("/") && users.isNotEmpty()) {
            val query = currentToken.removePrefix("@")
            users.filter { it.nick.startsWith(query, ignoreCase = true) }.take(6)
          } else {
            emptyList()
          }
        }
      }
      val suggestedCommands = remember(inputValue.text) {
        if (inputValue.text.startsWith("/") && !inputValue.text.contains(' ')) {
          quickCommands.filter { it.startsWith(inputValue.text, ignoreCase = true) }
        } else {
          emptyList()
        }
      }

      AnimatedVisibility(visible = suggestedNicks.isNotEmpty() || suggestedCommands.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          suggestedCommands.forEach { cmd ->
            SuggestionChip(
              label = cmd,
              accentColor = colors.accent,
              onClick = { onInputValueChange(TextFieldValue(cmd, TextRange(cmd.length))) }
            )
          }
          suggestedNicks.forEach { user ->
            SuggestionChip(
              label = user.nick,
              accentColor = if (settings.colorizeNicknames) {
                MircFormatting.nickColor(user.nick, colors.isDark)
              } else {
                colors.textPrimary
              },
              onClick = {
                val base = inputValue.text
                val lastSpace = base.lastIndexOf(' ')
                val completed = if (lastSpace == -1) {
                  "${user.nick}: "
                } else {
                  "${base.substring(0, lastSpace + 1)}${user.nick} "
                }
                onInputValueChange(TextFieldValue(completed, TextRange(completed.length)))
              }
            )
          }
        }
      }

      // Expandable mIRC Formatting Toolbar
      AnimatedVisibility(visible = showFormatBar) {
        MircFormatToolbar(
          onInsertCode = { code ->
            val current = inputValue.text
            val cursor = inputValue.selection.end.coerceIn(0, current.length)
            val updated = current.substring(0, cursor) + code + current.substring(cursor)
            onInputValueChange(TextFieldValue(updated, TextRange(cursor + code.length)))
          }
        )
      }

      // Inline Upload Progress Banner (visible when uploading outside the bottom sheet)
      AnimatedVisibility(visible = pasteUploadState is PasteUploadState.Uploading) {
        val uploading = pasteUploadState as? PasteUploadState.Uploading
        if (uploading != null) {
          Surface(
            color = colors.surfaceElevated,
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Text(
                  text = "Uploading ${uploading.label} to scuttled.net/paste...",
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 11.sp,
                  color = colors.accent,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f)
                )
                TextButton(
                  onClick = onCancelPasteUpload,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                  Text("Cancel", color = colors.alert, fontSize = 11.sp)
                }
              }
              LinearProgressIndicator(
                progress = { uploading.progress.coerceIn(0f, 1f) },
                color = colors.accent,
                trackColor = colors.canvas,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(4.dp)
              )
            }
          }
        }
      }

      // Multi-Line / Long Paste Prompt Banner
      AnimatedVisibility(visible = pendingLongPasteText != null && pasteUploadState !is PasteUploadState.Uploading) {
        pendingLongPasteText?.let { pasted ->
          LongPastePromptBanner(
            pastedText = pasted,
            isUploading = pasteUploadState is PasteUploadState.Uploading,
            onUploadNow = onUploadPendingLongPaste,
            onOpenEditor = onEditPendingLongPaste,
            onKeepAsText = onKeepPendingLongPaste
          )
        }
      }

      HorizontalDivider(color = colors.border)

      // Composer Bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(colors.surface)
          .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        IconButton(
          onClick = onOpenPasteSheet,
          modifier = Modifier.testTag("attach_paste_button")
        ) {
          Icon(
            imageVector = Icons.Default.AttachFile,
            contentDescription = stringResource(R.string.cd_attach_paste),
            tint = if (pasteUploadState is PasteUploadState.Uploading) colors.accent else colors.textSecondary
          )
        }

        IconButton(
          onClick = onToggleFormatBar,
          modifier = Modifier.testTag("toggle_format_bar_button")
        ) {
          Icon(
            imageVector = Icons.Default.Palette,
            contentDescription = stringResource(R.string.cd_toggle_format_bar),
            tint = if (showFormatBar) colors.accent else colors.textSecondary
          )
        }

        val placeholderText = when (activeBufferState?.type) {
          BufferType.CHANNEL -> "Message ${activeBufferState.displayName} or /cmd..."
          BufferType.QUERY -> "Message ${activeBufferState.displayName}..."
          else -> "Enter /join ##2600, /paste, /help..."
        }

        OutlinedTextField(
          value = inputValue,
          onValueChange = onInputValueChange,
          placeholder = {
            Text(
              text = placeholderText,
              fontFamily = JetBrainsMonoFamily,
              fontSize = 13.sp,
              color = colors.textMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          },
          textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = JetBrainsMonoFamily,
            color = colors.textPrimary
          ),
          singleLine = false,
          maxLines = 3,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions = KeyboardActions(onSend = { submitMessage() }),
          shape = RoundedCornerShape(10.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.canvas,
            unfocusedContainerColor = colors.canvas,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.border,
            cursorColor = colors.accent
          ),
          modifier = Modifier
            .weight(1f)
            .onPreviewKeyEvent { event ->
              if (
                event.type == KeyEventType.KeyDown &&
                !event.isShiftPressed &&
                (event.key == Key.Enter || event.key == Key.NumPadEnter)
              ) {
                submitMessage()
                true
              } else {
                false
              }
            }
            .testTag("chat_message_input")
        )

        FilledTonalIconButton(
          onClick = { submitMessage() },
          enabled = inputValue.text.isNotBlank(),
          colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.surfaceElevated,
            disabledContentColor = colors.textMuted
          ),
          modifier = Modifier
            .size(48.dp)
            .testTag("send_message_button")
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = stringResource(R.string.cd_send_message)
          )
        }
      }
    }
  }
}

@Composable
private fun ConnectionActionBanner(
  server: ServerProfileEntity,
  status: ConnectionStatus,
  statusDetail: String,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onEdit: () -> Unit
) {
  val colors = ScuttleTheme.colors
  Surface(
    color = colors.surfaceElevated,
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = when (status) {
            ConnectionStatus.CONNECTING -> "Connecting to ${server.name}..."
            ConnectionStatus.RECONNECTING -> "Reconnecting to ${server.name}..."
            ConnectionStatus.ERROR -> "Connection error on ${server.name}"
            else -> "${server.name} · ${server.host}:${server.port}"
          },
          fontFamily = JetBrainsMonoFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 12.sp,
          color = if (status == ConnectionStatus.ERROR) colors.alert else colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = statusDetail.ifBlank {
            val sslText = if (server.useSsl) "SSL/TLS" else "Plain TCP"
            "$sslText · Nick: ${server.nickname}"
          },
          fontFamily = JetBrainsMonoFamily,
          fontSize = 11.sp,
          color = colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (status == ConnectionStatus.DISCONNECTED || status == ConnectionStatus.ERROR) {
          OutlinedButton(
            onClick = onEdit,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
              .heightIn(min = 40.dp)
              .testTag("banner_edit_server_button")
          ) {
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = "Edit server",
              tint = colors.textSecondary,
              modifier = Modifier.size(16.dp)
            )
          }
          Button(
            onClick = onConnect,
            colors = ButtonDefaults.buttonColors(
              containerColor = colors.live,
              contentColor = colors.onAccent
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier
              .heightIn(min = 40.dp)
              .testTag("banner_connect_button")
          ) {
            Text(
              text = "Connect",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold
            )
          }
        } else {
          OutlinedButton(
            onClick = onDisconnect,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier
              .heightIn(min = 40.dp)
              .testTag("banner_cancel_connect_button")
          ) {
            Text("Cancel", color = colors.alert, style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

@Composable
private fun TerminalEmptyFeed(
  server: ServerProfileEntity?,
  bufferState: BufferState?,
  status: ConnectionStatus,
  onQuickConnect: () -> Unit,
  onQuickCommand: (String) -> Unit
) {
  val colors = ScuttleTheme.colors
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Surface(
      color = colors.surface,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = if (server != null) {
            "${server.name} // ${server.host}:${server.port}"
          } else {
            "2600net IRC Terminal"
          },
          fontFamily = JetBrainsMonoFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 14.sp,
          color = colors.accent
        )
        Text(
          text = when {
            status == ConnectionStatus.DISCONNECTED && server != null ->
              "Ready to connect over ${if (server.useSsl) "SSL/TLS" else "TCP"} as ${server.nickname}. Auto-join: ${server.autoJoinChannels.ifBlank { "none" }}."
            bufferState?.type == BufferType.CHANNEL ->
              "No messages in ${bufferState.displayName} yet. Start typing or use /me, /topic, or /whois."
            else ->
              "Live server output and MOTD will stream here once connected. Tap a command below to get started."
          },
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary
        )
        if (status == ConnectionStatus.DISCONNECTED && server != null) {
          Spacer(modifier = Modifier.height(4.dp))
          Button(
            onClick = onQuickConnect,
            colors = ButtonDefaults.buttonColors(
              containerColor = colors.accent,
              contentColor = colors.onAccent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("empty_state_connect_button")
          ) {
            Text(
              text = "Connect to ${server.name}",
              fontWeight = FontWeight.Bold
            )
          }
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf("/join ##2600", "/nick ", "/help").forEach { cmd ->
            SuggestionChip(
              label = cmd.trim(),
              accentColor = colors.live,
              onClick = { onQuickCommand(cmd) }
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SuggestionChip(
  label: String,
  accentColor: androidx.compose.ui.graphics.Color,
  onClick: () -> Unit
) {
  val colors = ScuttleTheme.colors
  Surface(
    color = colors.surfaceElevated,
    shape = RoundedCornerShape(6.dp),
    modifier = Modifier
      .border(1.dp, colors.border, RoundedCornerShape(6.dp))
      .clip(RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
  ) {
    Text(
      text = label,
      fontFamily = JetBrainsMonoFamily,
      fontSize = 12.sp,
      color = accentColor,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelUsersBottomSheet(
  channelName: String,
  users: List<ChannelUser>,
  showUserModeSymbols: Boolean,
  colorizeNicknames: Boolean,
  onSelectUser: (ChannelUser) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  var filter by remember { mutableStateOf("") }
  val filtered = remember(users, filter) {
    if (filter.isBlank()) users
    else users.filter { it.nick.contains(filter.trim(), ignoreCase = true) }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.75f)
        .padding(horizontal = 16.dp)
    ) {
      Text(
        text = "$channelName · ${users.size} users",
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        color = colors.textPrimary
      )
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedTextField(
        value = filter,
        onValueChange = { filter = it },
        placeholder = { Text("Filter nicknames...") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("user_roster_filter_input")
      )
      Spacer(modifier = Modifier.height(8.dp))
      if (filtered.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "No users in roster yet",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted
          )
        }
      } else {
        LazyColumn(modifier = Modifier.weight(1f)) {
          items(filtered, key = { it.nick.lowercase() }) { user ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onSelectUser(user) }
                .padding(horizontal = 8.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (showUserModeSymbols && user.prefix != null) {
                  Surface(
                    color = colors.liveContainer,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(end = 8.dp)
                  ) {
                    Text(
                      text = user.prefix.toString(),
                      fontFamily = JetBrainsMonoFamily,
                      fontWeight = FontWeight.Bold,
                      fontSize = 12.sp,
                      color = colors.live,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                  }
                }
                Text(
                  text = user.nick,
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 14.sp,
                  color = if (colorizeNicknames) {
                    MircFormatting.nickColor(user.nick, colors.isDark)
                  } else {
                    colors.textPrimary
                  }
                )
              }
              Text(
                text = "Tap for PM / WHOIS",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
              )
            }
            HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BufferLoggingBottomSheet(
  serverName: String,
  serverLoggingEnabled: Boolean,
  bufferDisplayName: String,
  currentOverride: ChannelLoggingOverride,
  effectiveLoggingEnabled: Boolean,
  onSelectOverride: (ChannelLoggingOverride) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            text = "Local Logging · $bufferDisplayName",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = "Messages stay in memory while off; existing archive logs are kept.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )
        }
        Surface(
          color = if (effectiveLoggingEnabled) colors.liveContainer else colors.canvas,
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(
            width = 1.dp,
            color = if (effectiveLoggingEnabled) colors.live.copy(alpha = 0.45f) else colors.border
          ),
          modifier = Modifier.testTag("buffer_logging_status_pill")
        ) {
          Text(
            text = if (effectiveLoggingEnabled) "LOGGING ON" else "MEMORY ONLY",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = if (effectiveLoggingEnabled) colors.live else colors.textMuted,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }

      HorizontalDivider(color = colors.border)

      val options = listOf(
        Triple(
          ChannelLoggingOverride.INHERIT,
          "Follow Server Default",
          "$serverName default is currently ${if (serverLoggingEnabled) "ON" else "OFF (memory only)"}"
        ),
        Triple(
          ChannelLoggingOverride.FORCE_ON,
          "Always Log This Window",
          "Save new messages in $bufferDisplayName to local logs (Settings → Logging)"
        ),
        Triple(
          ChannelLoggingOverride.FORCE_OFF,
          "Never Log This Window",
          "Keep $bufferDisplayName in memory for this session only"
        )
      )

      options.forEach { (override, title, subtitle) ->
        val selected = currentOverride == override
        val tag = when (override) {
          ChannelLoggingOverride.INHERIT -> "logging_option_inherit"
          ChannelLoggingOverride.FORCE_ON -> "logging_option_on"
          ChannelLoggingOverride.FORCE_OFF -> "logging_option_off"
        }
        Surface(
          color = if (selected) colors.surfaceElevated else colors.canvas,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.accent.copy(alpha = 0.6f) else colors.border
          ),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onSelectOverride(override) }
            .testTag(tag)
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            RadioButton(
              selected = selected,
              onClick = { onSelectOverride(override) },
              colors = RadioButtonDefaults.colors(
                selectedColor = colors.accent,
                unselectedColor = colors.textMuted
              )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
              )
              Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}
