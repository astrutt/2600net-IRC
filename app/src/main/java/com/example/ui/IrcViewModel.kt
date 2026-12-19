package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ScuttleIrcApp
import com.example.data.db.ChatLogEntity
import com.example.data.db.HighlightWordEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.LoggedBufferSummary
import com.example.data.db.PasteHistoryEntity
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.irc.BufferTarget
import com.example.irc.ChannelLoggingOverride
import com.example.irc.IgnoreMatcher
import com.example.irc.LoggingPolicy
import com.example.irc.PasteUploadState
import com.example.irc.STATUS_BUFFER_KEY
import com.example.irc.ScuttledPasteClient
import com.example.irc.ServerRuntimeState
import com.example.irc.TlsCertificateChallenge
import com.example.irc.UploadedPasteInsertion
import com.example.security.BackupImportMode
import com.example.ui.components.BackupOperationState
import com.example.ui.theme.AppThemeId
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppDestination {
  data object Chat : AppDestination
  data object Networks : AppDestination
  data class ServerEditor(val serverId: Long? = null, val preset: ServerPreset? = null) : AppDestination
  data object Logs : AppDestination
  data object Settings : AppDestination
}

data class ServerPreset(
  val name: String,
  val host: String,
  val port: Int,
  val useSsl: Boolean,
  val autoJoin: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class IrcViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as ScuttleIrcApp
  private val repository = app.repository
  private val preferences = app.preferences
  private val connectionManager = app.connectionManager
  private val pasteClient = ScuttledPasteClient()
  private var activeUploadJob: Job? = null

  private val _backStack = MutableStateFlow<List<AppDestination>>(listOf(AppDestination.Chat))
  val currentDestination: StateFlow<AppDestination> = _backStack
    .map { it.lastOrNull() ?: AppDestination.Chat }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppDestination.Chat)

  val servers: StateFlow<List<ServerProfileEntity>> = repository.serversFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>> = connectionManager.runtimeStates

  val activeBuffer: StateFlow<BufferTarget?> = connectionManager.activeBuffer

  val tlsChallenge: StateFlow<TlsCertificateChallenge?> = connectionManager.tlsChallenge

  val activeBufferLogs: StateFlow<List<ChatLogEntity>> = activeBuffer
    .flatMapLatest { target ->
      if (target == null) {
        flowOf(emptyList())
      } else {
        combine(
          repository.observeBufferLogs(target.serverId, target.bufferKey, limit = 600),
          connectionManager.ephemeralLogs.map { it[target].orEmpty() }.distinctUntilChanged()
        ) { persisted, ephemeral ->
          when {
            ephemeral.isEmpty() -> persisted
            persisted.isEmpty() -> ephemeral
            else -> (persisted + ephemeral)
              .sortedWith(compareBy<ChatLogEntity> { it.timestamp }.thenBy { it.id })
              .takeLast(600)
          }
        }
      }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val mutedBuffers: StateFlow<Set<Pair<Long, String>>> = repository.channelPrefsFlow
    .map { list -> list.filter { it.isMuted }.map { it.serverId to it.bufferKey }.toSet() }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val bufferLoggingOverrides: StateFlow<Map<Pair<Long, String>, ChannelLoggingOverride>> =
    repository.channelPrefsFlow
      .map { list ->
        list
          .filter { it.loggingOverride != 0 }
          .associate { (it.serverId to it.bufferKey) to ChannelLoggingOverride.fromDbValue(it.loggingOverride) }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  val highlightWords: StateFlow<List<HighlightWordEntity>> = repository.highlightWordsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val ignoreEntries: StateFlow<List<IgnoreEntryEntity>> = repository.ignoreEntriesFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val pasteHistory: StateFlow<List<PasteHistoryEntity>> = repository.pasteHistoryFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val pasteLastPublic: StateFlow<Boolean> = preferences.pasteLastPublicFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val pasteLastDeadDrop: StateFlow<Boolean> = preferences.pasteLastDeadDropFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  private val _pasteUploadState = MutableStateFlow<PasteUploadState>(PasteUploadState.Idle)
  val pasteUploadState: StateFlow<PasteUploadState> = _pasteUploadState.asStateFlow()

  private val _uploadedPasteUrls = MutableSharedFlow<UploadedPasteInsertion>(extraBufferCapacity = 8)
  val uploadedPasteUrls: SharedFlow<UploadedPasteInsertion> = _uploadedPasteUrls.asSharedFlow()

  val settings: StateFlow<AppSettings> = preferences.settingsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

  val collapsedServerIds: StateFlow<Set<Long>> = preferences.collapsedServerIdsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val collapsedChannelGroupServerIds: StateFlow<Set<Long>> = preferences.collapsedChannelGroupServerIdsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val loggedBuffers: StateFlow<List<LoggedBufferSummary>> = repository.loggedBuffersFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _logSearchQuery = MutableStateFlow("")
  val logSearchQuery: StateFlow<String> = _logSearchQuery.asStateFlow()

  private val _logFilterServerId = MutableStateFlow<Long?>(null)
  val logFilterServerId: StateFlow<Long?> = _logFilterServerId.asStateFlow()

  private val _logFilterBufferKey = MutableStateFlow<String?>(null)
  val logFilterBufferKey: StateFlow<String?> = _logFilterBufferKey.asStateFlow()

  val logSearchResults: StateFlow<List<ChatLogEntity>> = combine(
    _logSearchQuery,
    _logFilterServerId,
    _logFilterBufferKey
  ) { query, srvId, bufKey ->
    Triple(query, srvId, bufKey)
  }.flatMapLatest { (query, srvId, bufKey) ->
    repository.searchLogs(query, srvId, bufKey)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

  private val _backupState = MutableStateFlow<BackupOperationState>(BackupOperationState.Idle)
  val backupState: StateFlow<BackupOperationState> = _backupState.asStateFlow()

  init {
    viewModelScope.launch {
      servers.collect { list ->
        val current = activeBuffer.value
        if (list.isNotEmpty() && (current == null || list.none { it.id == current.serverId })) {
          connectionManager.setActiveBuffer(list.first().id, STATUS_BUFFER_KEY)
        }
      }
    }
  }

  fun navigateTo(destination: AppDestination) {
    if (destination == AppDestination.Chat) {
      _backStack.value = listOf(AppDestination.Chat)
    } else {
      val current = _backStack.value
      if (current.lastOrNull() != destination) {
        _backStack.value = current + destination
      }
    }
  }

  fun navigateBack() {
    val current = _backStack.value
    if (current.size > 1) {
      _backStack.value = current.dropLast(1)
    }
  }

  fun setAppForeground(inForeground: Boolean) {
    connectionManager.isAppForeground.value = inForeground
    if (inForeground) {
      activeBuffer.value?.let { target ->
        connectionManager.setActiveBuffer(target.serverId, target.bufferKey)
      }
    }
  }

  fun handleNotificationNavigation(serverId: Long, bufferKey: String) {
    connectionManager.setActiveBuffer(serverId, bufferKey)
    navigateTo(AppDestination.Chat)
  }

  fun selectBuffer(serverId: Long, bufferKey: String) {
    connectionManager.setActiveBuffer(serverId, bufferKey)
    navigateTo(AppDestination.Chat)
  }

  fun connectServer(serverId: Long) {
    connectionManager.connect(serverId)
  }

  fun acceptTlsChallenge(serverId: Long, fingerprintSha256: String) {
    connectionManager.acceptTlsChallengeAndReconnect(serverId, fingerprintSha256)
    _snackbarEvents.tryEmit("Pinned certificate fingerprint and reconnecting over TLS...")
  }

  fun dismissTlsChallenge() {
    connectionManager.dismissTlsChallenge()
  }

  fun disconnectServer(serverId: Long) {
    connectionManager.disconnect(serverId)
  }

  fun disconnectAll() {
    connectionManager.disconnectAll()
  }

  fun joinChannel(serverId: Long, channel: String, key: String? = null) {
    connectionManager.joinChannel(serverId, channel, key)
  }

  fun toggleAutoJoinChannel(serverId: Long, channelName: String) {
    viewModelScope.launch {
      repository.toggleAutoJoinChannel(serverId, channelName)
    }
  }

  fun openQuery(serverId: Long, nick: String) {
    connectionManager.openQueryBuffer(serverId, nick)
    navigateTo(AppDestination.Chat)
  }

  fun closeBuffer(serverId: Long, bufferKey: String) {
    connectionManager.closeBuffer(serverId, bufferKey)
  }

  fun sendMessage(rawText: String) {
    val target = activeBuffer.value ?: return
    connectionManager.sendInput(target.serverId, target.bufferKey, rawText)
  }

  fun sendWhois(serverId: Long, nick: String) {
    connectionManager.sendInput(serverId, STATUS_BUFFER_KEY, "/whois $nick")
    _snackbarEvents.tryEmit("Sent /whois $nick (check Status console)")
  }

  fun clearAway(serverId: Long) {
    connectionManager.clearAway(serverId)
  }

  fun toggleBufferMute(serverId: Long, bufferKey: String, displayName: String) {
    viewModelScope.launch {
      val muted = repository.toggleBufferMuted(serverId, bufferKey, displayName)
      _snackbarEvents.tryEmit(
        if (muted) "Muted notifications for $displayName"
        else "Unmuted notifications for $displayName"
      )
    }
  }

  fun setBufferLoggingOverride(
    serverId: Long,
    bufferKey: String,
    displayName: String,
    override: ChannelLoggingOverride
  ) {
    viewModelScope.launch {
      repository.setBufferLoggingOverride(serverId, bufferKey, displayName, override)
      val serverLogging = servers.value.firstOrNull { it.id == serverId }?.loggingEnabled == true
      val effectiveOn = LoggingPolicy.resolve(serverLogging, override)
      val message = when (override) {
        ChannelLoggingOverride.FORCE_ON -> "Local logging enabled for $displayName"
        ChannelLoggingOverride.FORCE_OFF -> "Local logging disabled for $displayName (memory only)"
        ChannelLoggingOverride.INHERIT ->
          "$displayName follows server default (${if (effectiveOn) "Logging ON" else "Memory only"})"
      }
      _snackbarEvents.tryEmit(message)
    }
  }

  fun saveServer(profile: ServerProfileEntity, onSaved: (Long) -> Unit = {}) {
    viewModelScope.launch {
      val savedId = repository.saveServer(profile)
      if (activeBuffer.value == null) {
        connectionManager.setActiveBuffer(savedId, STATUS_BUFFER_KEY)
      }
      _snackbarEvents.tryEmit("Saved ${profile.name}")
      onSaved(savedId)
    }
  }

  fun deleteServer(serverId: Long) {
    viewModelScope.launch {
      connectionManager.disconnect(serverId)
      repository.deleteServer(serverId)
      _snackbarEvents.tryEmit("Server deleted")
    }
  }

  fun updateLogSearchQuery(query: String) {
    _logSearchQuery.value = query
  }

  fun setLogFilter(serverId: Long?, bufferKey: String?) {
    _logFilterServerId.value = serverId
    _logFilterBufferKey.value = bufferKey
  }

  fun clearBufferLogs(serverId: Long, bufferKey: String) {
    viewModelScope.launch {
      repository.clearBufferLogs(serverId, bufferKey)
      _snackbarEvents.tryEmit("Cleared logs for $bufferKey")
    }
  }

  fun clearAllLogs() {
    viewModelScope.launch {
      repository.clearAllLogs()
      _snackbarEvents.tryEmit("Cleared all local chat logs")
    }
  }

  fun exportLogsToUri(uri: Uri, serverId: Long, bufferKey: String?) {
    viewModelScope.launch {
      val result = withContext(Dispatchers.IO) {
        runCatching {
          val text = repository.buildExportText(serverId, bufferKey)
          app.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(text.toByteArray(StandardCharsets.UTF_8))
            out.flush()
          } ?: error("Unable to open destination file")
        }
      }
      if (result.isSuccess) {
        _snackbarEvents.tryEmit("Exported IRC log file successfully")
      } else {
        _snackbarEvents.tryEmit("Export failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}")
      }
    }
  }

  fun addHighlightWord(keyword: String) {
    viewModelScope.launch {
      repository.addHighlightWord(keyword)
    }
  }

  fun removeHighlightWord(id: Long) {
    viewModelScope.launch {
      repository.removeHighlightWord(id)
    }
  }

  fun addIgnoreEntry(pattern: String, serverId: Long?) {
    val trimmed = pattern.trim()
    if (trimmed.isEmpty()) return
    viewModelScope.launch {
      val added = repository.addIgnoreEntry(trimmed, serverId)
      val scopeLabel = if (serverId == null) "globally" else connectionManager.getServerDisplayName(serverId)
      _snackbarEvents.tryEmit(
        if (added) "Ignored $trimmed ($scopeLabel)"
        else "$trimmed is already in the ignore list"
      )
    }
  }

  fun removeIgnoreEntry(id: Long) {
    viewModelScope.launch {
      repository.removeIgnoreEntry(id)
      _snackbarEvents.tryEmit("Removed entry from ignore list")
    }
  }

  fun toggleIgnoreNick(serverId: Long, nick: String) {
    val trimmed = nick.trim()
    if (trimmed.isEmpty()) return
    viewModelScope.launch {
      val currentEntries = repository.getIgnoreEntriesOnce()
      val matchingIds = currentEntries.filter { entry ->
        (entry.serverId == null || entry.serverId == serverId) &&
          IgnoreMatcher.matchesPattern(entry.pattern, trimmed, trimmed)
      }
      if (matchingIds.isNotEmpty()) {
        matchingIds.forEach { repository.removeIgnoreEntry(it.id) }
        _snackbarEvents.tryEmit("Unignored $trimmed")
      } else {
        repository.addIgnoreEntry(trimmed, serverId)
        _snackbarEvents.tryEmit("Ignored $trimmed on ${connectionManager.getServerDisplayName(serverId)}")
      }
    }
  }

  fun setAppTheme(themeId: AppThemeId) {
    viewModelScope.launch { preferences.setAppTheme(themeId) }
  }

  fun setChatFontSize(sizeSp: Int) {
    viewModelScope.launch { preferences.setChatFontSize(sizeSp) }
  }

  fun setShowTimestamps(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowTimestamps(enabled) }
  }

  fun setUse24HourClock(enabled: Boolean) {
    viewModelScope.launch { preferences.setUse24HourClock(enabled) }
  }

  fun setShowSeconds(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowSeconds(enabled) }
  }

  fun setShowUserModeSymbols(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowUserModeSymbols(enabled) }
  }

  fun setColorizeNicknames(enabled: Boolean) {
    viewModelScope.launch { preferences.setColorizeNicknames(enabled) }
  }

  fun setShowJoinPartEvents(enabled: Boolean) {
    viewModelScope.launch { preferences.setShowJoinPartEvents(enabled) }
  }

  fun setCollapseJoinPartEvents(enabled: Boolean) {
    viewModelScope.launch { preferences.setCollapseJoinPartEvents(enabled) }
  }

  fun setSuggestNicknamesAsYouType(enabled: Boolean) {
    viewModelScope.launch { preferences.setSuggestNicknamesAsYouType(enabled) }
  }

  fun setRouteNoticesToActiveBuffer(enabled: Boolean) {
    viewModelScope.launch { preferences.setRouteNoticesToActiveBuffer(enabled) }
  }

  fun setRenderMircColors(enabled: Boolean) {
    viewModelScope.launch { preferences.setRenderMircColors(enabled) }
  }

  fun setCloseKeyboardOnSend(enabled: Boolean) {
    viewModelScope.launch { preferences.setCloseKeyboardOnSend(enabled) }
  }

  fun setSortChannelsAlphabetically(enabled: Boolean) {
    viewModelScope.launch { preferences.setSortChannelsAlphabetically(enabled) }
  }

  fun setSortAutoJoinChannelsFirst(enabled: Boolean) {
    viewModelScope.launch { preferences.setSortAutoJoinChannelsFirst(enabled) }
  }

  fun toggleServerCollapsed(serverId: Long) {
    viewModelScope.launch { preferences.toggleServerCollapsed(serverId) }
  }

  fun toggleChannelGroupCollapsed(serverId: Long) {
    viewModelScope.launch { preferences.toggleChannelGroupCollapsed(serverId) }
  }

  fun setNotifyOnMentions(enabled: Boolean) {
    viewModelScope.launch { preferences.setNotifyOnMentions(enabled) }
  }

  fun setNotifyOnDisconnect(enabled: Boolean) {
    viewModelScope.launch { preferences.setNotifyOnDisconnect(enabled) }
  }

  fun saveDefaultMessages(quit: String, part: String, away: String) {
    viewModelScope.launch {
      preferences.setDefaultMessages(quit, part, away)
      _snackbarEvents.tryEmit("Default Quit, Part, and Away messages saved")
    }
  }

  fun setCtcpStealthMode(enabled: Boolean) {
    viewModelScope.launch { preferences.setCtcpStealthMode(enabled) }
  }

  fun setCtcpFloodProtection(enabled: Boolean) {
    viewModelScope.launch { preferences.setCtcpFloodProtection(enabled) }
  }

  fun saveCtcpIdentityReplies(versionReply: String, userInfoReply: String) {
    viewModelScope.launch {
      preferences.setCtcpIdentityReplies(versionReply, userInfoReply)
      _snackbarEvents.tryEmit("CTCP VERSION and USERINFO replies saved")
    }
  }

  fun setPasteUploadVisibility(isPublic: Boolean) {
    viewModelScope.launch { preferences.setPasteLastPublic(isPublic) }
  }

  fun setPasteUploadDeadDrop(isDeadDrop: Boolean) {
    viewModelScope.launch { preferences.setPasteLastDeadDrop(isDeadDrop) }
  }

  fun uploadPasteText(
    content: String,
    language: String = "",
    description: String = "",
    isPublic: Boolean = pasteLastPublic.value,
    isDeadDrop: Boolean = pasteLastDeadDrop.value
  ) {
    if (content.isBlank()) return
    activeUploadJob?.cancel()
    activeUploadJob = viewModelScope.launch {
      _pasteUploadState.value = PasteUploadState.Uploading("text paste", 0.1f)
      try {
        val result = pasteClient.uploadText(
          content = content,
          language = language,
          description = description,
          isPublic = isPublic,
          isDeadDrop = isDeadDrop
        ) { progress ->
          _pasteUploadState.value = PasteUploadState.Uploading("text paste", progress)
        }
        result.fold(
          onSuccess = { entry ->
            repository.savePasteHistory(entry)
            _pasteUploadState.value = PasteUploadState.Idle
            _uploadedPasteUrls.tryEmit(
              UploadedPasteInsertion(entry.url, entry.description, entry.isDeadDrop)
            )
            val msg = if (entry.isDeadDrop) {
              "Dead drop uploaded — opens once then deleted (avoid link previews)"
            } else {
              "Uploaded to scuttled.net/paste — review & send"
            }
            _snackbarEvents.tryEmit(msg)
          },
          onFailure = { err ->
            if (err is CancellationException) throw err
            _pasteUploadState.value = PasteUploadState.Error(err.message ?: "Paste upload failed.")
          }
        )
      } catch (_: CancellationException) {
        _pasteUploadState.value = PasteUploadState.Idle
      }
    }
  }

  fun uploadPasteUri(
    uri: Uri,
    description: String = "",
    isPublic: Boolean = pasteLastPublic.value,
    isDeadDrop: Boolean = pasteLastDeadDrop.value
  ) {
    activeUploadJob?.cancel()
    activeUploadJob = viewModelScope.launch {
      _pasteUploadState.value = PasteUploadState.Uploading("file", 0.05f)
      try {
        val result = pasteClient.uploadUri(
          context = app,
          uri = uri,
          description = description,
          isPublic = isPublic,
          isDeadDrop = isDeadDrop
        ) { progress ->
          _pasteUploadState.value = PasteUploadState.Uploading("media/file", progress)
        }
        result.fold(
          onSuccess = { entry ->
            repository.savePasteHistory(entry)
            _pasteUploadState.value = PasteUploadState.Idle
            _uploadedPasteUrls.tryEmit(
              UploadedPasteInsertion(entry.url, entry.description, entry.isDeadDrop)
            )
            val name = entry.description.ifBlank { entry.label }
            val msg = if (entry.isDeadDrop) {
              "Dead drop $name uploaded — opens once then deleted (avoid link previews)"
            } else {
              "Uploaded $name — review & send"
            }
            _snackbarEvents.tryEmit(msg)
          },
          onFailure = { err ->
            if (err is CancellationException) throw err
            _pasteUploadState.value = PasteUploadState.Error(err.message ?: "File upload failed.")
          }
        )
      } catch (_: CancellationException) {
        _pasteUploadState.value = PasteUploadState.Idle
      }
    }
  }

  fun togglePasteEntryVisibility(entry: PasteHistoryEntity) {
    val token = entry.deleteToken
    if (entry.isDeadDrop || token.isNullOrBlank()) return
    val targetPublic = !entry.isPublic
    viewModelScope.launch {
      val displayName = entry.description.ifBlank { entry.label }
      val result = pasteClient.setPasteVisibility(entry.slug, token, targetPublic)
      result.fold(
        onSuccess = { updatedPublic ->
          repository.updatePasteVisibility(entry.id, updatedPublic)
          val label = if (updatedPublic) "public" else "unlisted"
          _snackbarEvents.tryEmit("$displayName is now $label")
        },
        onFailure = { err ->
          _snackbarEvents.tryEmit(err.message ?: "Failed to update visibility")
        }
      )
    }
  }

  fun cancelPasteUpload() {
    activeUploadJob?.cancel()
    activeUploadJob = null
    _pasteUploadState.value = PasteUploadState.Idle
  }

  fun clearPasteError() {
    if (_pasteUploadState.value is PasteUploadState.Error) {
      _pasteUploadState.value = PasteUploadState.Idle
    }
  }

  fun deletePasteEntry(entry: PasteHistoryEntity) {
    viewModelScope.launch {
      val displayName = entry.description.ifBlank { entry.label }
      val token = entry.deleteToken
      if (!token.isNullOrBlank()) {
        val result = pasteClient.deletePaste(entry.slug, token)
        result.fold(
          onSuccess = {
            repository.deletePasteHistory(entry.id)
            _snackbarEvents.tryEmit("Deleted $displayName from scuttled.net/paste")
          },
          onFailure = { err ->
            _snackbarEvents.tryEmit(err.message ?: "Failed to delete paste")
          }
        )
      } else {
        repository.deletePasteHistory(entry.id)
        _snackbarEvents.tryEmit("Removed $displayName from recent history")
      }
    }
  }

  fun notifyMessage(message: String) {
    _snackbarEvents.tryEmit(message)
  }

  fun clearBackupError() {
    if (_backupState.value is BackupOperationState.Error) {
      _backupState.value = BackupOperationState.Idle
    }
  }

  fun exportEncryptedBackupToUri(
    uri: Uri,
    passphrase: String,
    includePasswords: Boolean,
    includeChatLogs: Boolean = false,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      _backupState.value = BackupOperationState.Busy(
        if (includeChatLogs) "Encrypting backup & chat logs..." else "Encrypting backup..."
      )
      val passChars = passphrase.toCharArray()
      val result = try {
        withContext(Dispatchers.IO) {
          runCatching {
            val currentSettings = preferences.getCurrentSettings()
            val (envelope, summary) = repository.exportPortableBackup(
              settings = currentSettings,
              includePasswords = includePasswords,
              includeChatLogs = includeChatLogs,
              passphrase = passChars
            )
            app.contentResolver.openOutputStream(uri)?.use { out ->
              out.write(envelope.toByteArray(StandardCharsets.UTF_8))
              out.flush()
            } ?: error("Unable to open destination file")
            summary
          }
        }
      } finally {
        passChars.fill('\u0000')
      }

      result.fold(
        onSuccess = { summary ->
          _backupState.value = BackupOperationState.Idle
          val pwNote = if (summary.passwordsIncluded) "with encrypted passwords" else "without passwords"
          val logNote = if (summary.logsIncluded) " & ${summary.chatLogCount} log line(s)" else ""
          _snackbarEvents.tryEmit(
            "Exported ${summary.serverCount} server(s)$logNote ($pwNote)"
          )
          onSuccess()
        },
        onFailure = { err ->
          val msg = err.message ?: "Encrypted backup export failed."
          _backupState.value = BackupOperationState.Error(msg)
          _snackbarEvents.tryEmit("Export failed: $msg")
        }
      )
    }
  }

  fun importEncryptedBackupFromUri(
    uri: Uri,
    passphrase: String,
    mode: BackupImportMode,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      _backupState.value = BackupOperationState.Busy("Decrypting and importing backup...")
      val passChars = passphrase.toCharArray()
      val result = try {
        withContext(Dispatchers.IO) {
          runCatching {
            val maxBytes = 25 * 1024 * 1024
            val bytes = app.contentResolver.openInputStream(uri)?.use { input ->
              val buffer = ByteArrayOutputStream()
              val chunk = ByteArray(8192)
              var total = 0
              while (true) {
                val read = input.read(chunk)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                  error("Backup file is too large (max 25 MB).")
                }
                buffer.write(chunk, 0, read)
              }
              buffer.toByteArray()
            } ?: error("Unable to read selected backup file")

            val envelopeJson = String(bytes, StandardCharsets.UTF_8)
            repository.importPortableBackup(
              envelopeJson = envelopeJson,
              passphrase = passChars,
              mode = mode,
              onApplySettings = { importedSettings ->
                preferences.applySettings(importedSettings)
              }
            )
          }
        }
      } finally {
        passChars.fill('\u0000')
      }

      result.fold(
        onSuccess = { summary ->
          _backupState.value = BackupOperationState.Idle
          val pwNote = if (summary.passwordsIncluded) "passwords re-encrypted to Keystore" else "no passwords in file"
          val logNote = if (summary.logsIncluded) ", ${summary.chatLogCount} log line(s)" else ""
          _snackbarEvents.tryEmit(
            "Imported ${summary.serverCount} server(s)$logNote & settings ($pwNote)"
          )
          onSuccess()
        },
        onFailure = { err ->
          _backupState.value = BackupOperationState.Error(
            err.message ?: "Incorrect passphrase or invalid backup file."
          )
        }
      )
    }
  }
}
