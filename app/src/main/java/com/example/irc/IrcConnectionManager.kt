package com.example.irc

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.data.IrcRepository
import com.example.data.db.ChatLogEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.MessageType
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppPreferencesRepository
import com.example.data.prefs.AppSettings
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class IrcConnectionManager(
  private val appContext: Context,
  private val repository: IrcRepository,
  private val preferences: AppPreferencesRepository,
  val notificationHelper: IrcNotificationHelper
) : IrcSessionCallbacks {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sessions = ConcurrentHashMap<Long, IrcServerSession>()
  private val serverCache = ConcurrentHashMap<Long, ServerProfileEntity>()

  private val _runtimeStates = MutableStateFlow<Map<Long, ServerRuntimeState>>(emptyMap())
  val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>> = _runtimeStates.asStateFlow()

  private val _activeBuffer = MutableStateFlow<BufferTarget?>(null)
  val activeBuffer: StateFlow<BufferTarget?> = _activeBuffer.asStateFlow()

  private val _tlsChallenge = MutableStateFlow<TlsCertificateChallenge?>(null)
  val tlsChallenge: StateFlow<TlsCertificateChallenge?> = _tlsChallenge.asStateFlow()

  private val _ephemeralLogs = MutableStateFlow<Map<BufferTarget, List<ChatLogEntity>>>(emptyMap())
  val ephemeralLogs: StateFlow<Map<BufferTarget, List<ChatLogEntity>>> = _ephemeralLogs.asStateFlow()

  // Strictly increasing negative IDs for in-memory session logs (never collide with Room IDs)
  private val ephemeralIdGenerator = AtomicLong(Long.MIN_VALUE + 1L)

  private val ctcpEngine = CtcpEngine()

  val isAppForeground = MutableStateFlow(true)

  @Volatile
  private var cachedSettings: AppSettings = AppSettings()

  @Volatile
  private var cachedHighlights: List<String> = emptyList()

  @Volatile
  private var cachedMutedBuffers: Set<Pair<Long, String>> = emptySet()

  @Volatile
  private var cachedLoggingOverrides: Map<Pair<Long, String>, Int> = emptyMap()

  @Volatile
  private var cachedIgnoreEntries: List<IgnoreEntryEntity> = emptyList()

  init {
    scope.launch {
      val defaultServer = repository.ensureDefaultNetworkSeeded()
      if (_activeBuffer.value == null) {
        _activeBuffer.value = BufferTarget(defaultServer.id, STATUS_BUFFER_KEY)
      }
      val allServers = repository.getAllServersOnce()
      allServers.filter { it.autoConnect }.forEach { server ->
        connect(server.id)
      }
      launch(Dispatchers.IO) {
        runCatching { repository.decryptLegacyEncryptedChatLogs() }
      }
    }

    scope.launch {
      repository.serversFlow.collect { servers ->
        val validIds = servers.map { it.id }.toSet()
        servers.forEach { profile ->
          serverCache[profile.id] = profile
          sessions[profile.id]?.profile = profile
        }
        // Clean up deleted servers
        sessions.keys.filter { it !in validIds }.forEach { deletedId ->
          sessions.remove(deletedId)?.disconnect("Server removed")
          serverCache.remove(deletedId)
          clearEphemeralServer(deletedId)
        }
        _runtimeStates.update { current ->
          val next = current.filterKeys { it in validIds }.toMutableMap()
          for (profile in servers) {
            val existing = next[profile.id]
            if (existing == null) {
              next[profile.id] = ServerRuntimeState(
                serverId = profile.id,
                currentNick = profile.nickname,
                isSslActive = profile.useSsl,
                isCertPinned = profile.useSsl && profile.hasPinnedCert
              )
            } else if (existing.status == ConnectionStatus.DISCONNECTED) {
              next[profile.id] = existing.copy(
                currentNick = profile.nickname,
                isSslActive = profile.useSsl,
                isCertPinned = profile.useSsl && profile.hasPinnedCert
              )
            }
          }
          next
        }
      }
    }

    scope.launch {
      preferences.settingsFlow.collect { settings ->
        cachedSettings = settings
      }
    }

    scope.launch {
      repository.highlightWordsFlow.collect { words ->
        cachedHighlights = words.map { it.keyword }
      }
    }

    scope.launch {
      repository.channelPrefsFlow.collect { prefs ->
        cachedMutedBuffers = prefs.filter { it.isMuted }.map { it.serverId to it.bufferKey }.toSet()
        cachedLoggingOverrides = prefs
          .filter { it.loggingOverride != 0 }
          .associate { (it.serverId to it.bufferKey) to it.loggingOverride }
      }
    }

    scope.launch {
      repository.ignoreEntriesFlow.collect { entries ->
        cachedIgnoreEntries = entries
      }
    }
  }

  fun setActiveBuffer(serverId: Long, bufferKey: String) {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    _activeBuffer.value = BufferTarget(serverId, normalized)
    notificationHelper.cancelBufferNotification(serverId, normalized)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[normalized] ?: return@update map
      if (buf.unreadCount == 0 && buf.mentionCount == 0) return@update map
      val updatedBuffers = server.buffers.toMutableMap()
      updatedBuffers[normalized] = buf.copy(unreadCount = 0, mentionCount = 0)
      map + (serverId to server.copy(buffers = updatedBuffers))
    }
    scope.launch {
      val display = _runtimeStates.value[serverId]?.buffers?.get(normalized)?.displayName ?: bufferKey
      repository.markBufferRead(serverId, normalized, display)
    }
  }

  fun connect(serverId: Long) {
    scope.launch {
      val profile = repository.getServerById(serverId) ?: return@launch
      serverCache[serverId] = profile
      if (_tlsChallenge.value?.serverId == serverId) {
        _tlsChallenge.value = null
      }
      val existingStatus = _runtimeStates.value[serverId]?.status
      val shouldForceRestart = existingStatus == ConnectionStatus.RECONNECTING ||
        existingStatus == ConnectionStatus.ERROR ||
        existingStatus == ConnectionStatus.DISCONNECTED
      val session = sessions.compute(serverId) { _, existing ->
        if (existing != null) {
          existing.profile = profile
          existing
        } else {
          IrcServerSession(profile, scope, this@IrcConnectionManager)
        }
      } ?: return@launch
      startForegroundServiceIfNeeded()
      session.start(forceRestart = shouldForceRestart)
    }
  }

  fun acceptTlsChallengeAndReconnect(serverId: Long, fingerprintSha256: String) {
    val normalized = IrcTlsHelper.normalizeFingerprint(fingerprintSha256) ?: return
    scope.launch {
      val profile = repository.getServerById(serverId) ?: return@launch
      val updated = profile.copy(pinnedCertSha256 = normalized)
      repository.saveServer(updated)
      serverCache[serverId] = updated
      _tlsChallenge.value = null
      val session = sessions.compute(serverId) { _, existing ->
        if (existing != null) {
          existing.profile = updated
          existing
        } else {
          IrcServerSession(updated, scope, this@IrcConnectionManager)
        }
      } ?: return@launch
      startForegroundServiceIfNeeded()
      session.start(forceRestart = true)
    }
  }

  fun dismissTlsChallenge() {
    _tlsChallenge.value = null
  }

  fun disconnect(serverId: Long, customQuitReason: String? = null) {
    if (_tlsChallenge.value?.serverId == serverId) {
      _tlsChallenge.value = null
    }
    val profile = serverCache[serverId]
    val reason = customQuitReason?.takeIf { it.isNotBlank() }
      ?: profile?.customQuitMessage?.takeIf { it.isNotBlank() }
      ?: cachedSettings.defaultQuitMessage
    sessions.remove(serverId)?.disconnect(reason)
    syncForegroundServiceState()
  }

  fun disconnectAll() {
    val ids = sessions.keys.toList()
    for (id in ids) {
      disconnect(id)
    }
    syncForegroundServiceState()
  }

  fun openQueryBuffer(serverId: Long, targetNick: String) {
    val trimmed = targetNick.trim()
    if (trimmed.isEmpty()) return
    val key = trimmed.lowercase(Locale.ROOT)
    ensureBufferExists(serverId, key, trimmed, BufferType.QUERY)
    setActiveBuffer(serverId, key)
  }

  fun joinChannel(serverId: Long, channelInput: String, key: String? = null) {
    val raw = channelInput.trim()
    if (raw.isEmpty()) return
    val channel = if (raw.startsWith("#") || raw.startsWith("&")) raw else "#$raw"
    scope.launch {
      val session = sessions[serverId]
      if (session == null) {
        appendLocalSystem(serverId, STATUS_BUFFER_KEY, "Status", BufferType.STATUS, "Not connected. Connect to the server first.", isError = true)
        return@launch
      }
      val cmd = if (!key.isNullOrBlank()) "JOIN $channel $key" else "JOIN $channel"
      session.sendRaw(cmd)
    }
  }

  fun closeBuffer(serverId: Long, bufferKey: String) {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    if (normalized == STATUS_BUFFER_KEY) return
    val serverState = _runtimeStates.value[serverId]
    val buf = serverState?.buffers?.get(normalized)
    if (buf?.type == BufferType.CHANNEL && buf.isJoined) {
      val profile = serverCache[serverId]
      val partMsg = profile?.customPartMessage?.takeIf { it.isNotBlank() }
        ?: cachedSettings.defaultPartMessage
      scope.launch {
        sessions[serverId]?.sendRaw("PART ${buf.displayName} :$partMsg")
      }
    }
    _runtimeStates.update { map ->
      val current = map[serverId] ?: return@update map
      val updatedBuffers = current.buffers - normalized
      map + (serverId to current.copy(buffers = updatedBuffers))
    }
    if (_activeBuffer.value == BufferTarget(serverId, normalized)) {
      setActiveBuffer(serverId, STATUS_BUFFER_KEY)
    }
  }

  fun sendInput(serverId: Long, bufferKey: String, rawInput: String) {
    val trimmed = rawInput.trimEnd()
    if (trimmed.isEmpty()) return
    ctcpEngine.recordUserActivity()

    val normalizedKey = bufferKey.lowercase(Locale.ROOT)
    val serverState = _runtimeStates.value[serverId]
    val buffer = serverState?.buffers?.get(normalizedKey)
    val bufferDisplay = buffer?.displayName ?: "Status"
    val bufferType = buffer?.type ?: BufferType.STATUS

    scope.launch {
      if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
        handleSlashCommand(serverId, normalizedKey, bufferDisplay, bufferType, trimmed)
      } else {
        val textToSend = if (trimmed.startsWith("//")) trimmed.substring(1) else trimmed
        if (bufferType == BufferType.STATUS) {
          appendLocalSystem(
            serverId,
            STATUS_BUFFER_KEY,
            "Status",
            BufferType.STATUS,
            "Cannot send plain chat in Status console. Use /join #channel or /help.",
            isError = true
          )
          return@launch
        }
        val session = sessions[serverId]
        if (session == null || _runtimeStates.value[serverId]?.status != ConnectionStatus.CONNECTED) {
          appendLocalSystem(
            serverId,
            normalizedKey,
            bufferDisplay,
            bufferType,
            "Not connected to server. Tap Connect to send messages.",
            isError = true
          )
          return@launch
        }
        val sent = session.sendRaw("PRIVMSG $bufferDisplay :$textToSend")
        if (sent) {
          onLogLine(
            serverId = serverId,
            bufferKey = normalizedKey,
            bufferDisplayName = bufferDisplay,
            bufferType = bufferType,
            senderNick = session.currentNick,
            messageType = MessageType.PRIVMSG,
            rawContent = textToSend,
            isOutgoing = true
          )
        }
      }
    }
  }

  private suspend fun handleSlashCommand(
    serverId: Long,
    bufferKey: String,
    bufferDisplay: String,
    bufferType: BufferType,
    input: String
  ) {
    val body = input.substring(1).trim()
    if (body.isEmpty()) return
    val spaceIdx = body.indexOf(' ')
    val cmd = (if (spaceIdx == -1) body else body.substring(0, spaceIdx)).lowercase(Locale.ROOT)
    val args = if (spaceIdx == -1) "" else body.substring(spaceIdx + 1).trim()
    val session = sessions[serverId]
    val profile = serverCache[serverId]

    when (cmd) {
      "help" -> {
        appendLocalSystem(
          serverId,
          bufferKey,
          bufferDisplay,
          bufferType,
          "Commands: /join #chan [key], /part [msg], /paste [text], /log [on|off|default], /msg <nick> <text>, /query <nick>, /me <action>, /nick <new>, /topic <text>, /whois <nick>, /ignore [-global] [nick|mask], /unignore <nick|mask>, /away [msg], /back, /notice <target> <text>, /kick <nick> [reason], /mode <modes>, /ping <nick>, /version <nick>, /time <nick>, /finger <nick>, /userinfo <nick>, /clientinfo <nick>, /source <nick>, /ctcp <target> <cmd> [arg], /raw <line>, /clear, /quit [msg]"
        )
      }

      "clear" -> {
        clearEphemeralBuffer(serverId, bufferKey)
        repository.clearBufferLogs(serverId, bufferKey)
      }

      "log" -> {
        val normalizedKey = bufferKey.lowercase(Locale.ROOT)
        val serverDefaultOn = serverCache[serverId]?.loggingEnabled == true
        if (args.isBlank()) {
          val override = ChannelLoggingOverride.fromDbValue(cachedLoggingOverrides[serverId to normalizedKey] ?: 0)
          val effectiveOn = LoggingPolicy.resolve(serverDefaultOn, override)
          val effectiveLabel = if (effectiveOn) "ON" else "OFF (memory only)"
          val serverLabel = if (serverDefaultOn) "ON" else "OFF"
          appendLocalSystem(
            serverId,
            bufferKey,
            bufferDisplay,
            bufferType,
            "Logging for $bufferDisplay is $effectiveLabel · Mode: ${override.displayLabel} (server default: $serverLabel). Use /log on, /log off, or /log default."
          )
          return
        }
        val parsed = LoggingPolicy.parseSlashLogArg(args)
        if (parsed == null) {
          appendLocalSystem(
            serverId,
            bufferKey,
            bufferDisplay,
            bufferType,
            "Usage: /log [on|off|default]",
            isError = true
          )
          return
        }
        repository.setBufferLoggingOverride(serverId, normalizedKey, bufferDisplay, parsed)
        cachedLoggingOverrides = if (parsed == ChannelLoggingOverride.INHERIT) {
          cachedLoggingOverrides - (serverId to normalizedKey)
        } else {
          cachedLoggingOverrides + ((serverId to normalizedKey) to parsed.dbValue)
        }
        val effectiveOn = LoggingPolicy.resolve(serverDefaultOn, parsed)
        val statusMsg = when (parsed) {
          ChannelLoggingOverride.FORCE_ON -> "Logging enabled for $bufferDisplay."
          ChannelLoggingOverride.FORCE_OFF -> "Logging disabled for $bufferDisplay (new messages kept in memory only)."
          ChannelLoggingOverride.INHERIT ->
            "$bufferDisplay now follows server default (${if (effectiveOn) "ON" else "OFF — memory only"})."
        }
        appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, statusMsg)
      }

      "join", "j" -> {
        if (args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /join #channel [key]", isError = true)
          return
        }
        val parts = args.split(Regex("\\s+"), limit = 2)
        joinChannel(serverId, parts[0], parts.getOrNull(1))
      }

      "part", "leave" -> {
        if (bufferType != BufferType.CHANNEL) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Use /part inside a channel buffer.", isError = true)
          return
        }
        val reason = args.ifBlank {
          profile?.customPartMessage?.takeIf { it.isNotBlank() } ?: cachedSettings.defaultPartMessage
        }
        session?.sendRaw("PART $bufferDisplay :$reason")
      }

      "quit", "disconnect" -> {
        val reason = args.ifBlank {
          profile?.customQuitMessage?.takeIf { it.isNotBlank() } ?: cachedSettings.defaultQuitMessage
        }
        disconnect(serverId, reason)
      }

      "nick" -> {
        if (args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /nick <new_nickname>", isError = true)
          return
        }
        session?.sendRaw("NICK ${args.substringBefore(' ')}")
      }

      "me" -> {
        if (bufferType == BufferType.STATUS || args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /me <action> inside a channel or PM", isError = true)
          return
        }
        val sent = session?.sendRaw("PRIVMSG $bufferDisplay :\u0001ACTION $args\u0001") == true
        if (sent && session != null) {
          onLogLine(
            serverId = serverId,
            bufferKey = bufferKey,
            bufferDisplayName = bufferDisplay,
            bufferType = bufferType,
            senderNick = session.currentNick,
            messageType = MessageType.ACTION,
            rawContent = args,
            isOutgoing = true
          )
        }
      }

      "msg", "privmsg" -> {
        val parts = args.split(Regex("\\s+"), limit = 2)
        if (parts.size < 2) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /msg <target> <message>", isError = true)
          return
        }
        val target = parts[0]
        val text = parts[1]
        val sent = session?.sendRaw("PRIVMSG $target :$text") == true
        if (sent && session != null) {
          val targetIsChan = target.startsWith("#") || target.startsWith("&")
          val targetKey = target.lowercase(Locale.ROOT)
          val targetType = if (targetIsChan) BufferType.CHANNEL else BufferType.QUERY
          ensureBufferExists(serverId, targetKey, target, targetType)
          onLogLine(
            serverId = serverId,
            bufferKey = targetKey,
            bufferDisplayName = target,
            bufferType = targetType,
            senderNick = session.currentNick,
            messageType = MessageType.PRIVMSG,
            rawContent = text,
            isOutgoing = true
          )
        }
      }

      "query", "q" -> {
        val nick = args.substringBefore(' ').trim()
        if (nick.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /query <nickname>", isError = true)
          return
        }
        openQueryBuffer(serverId, nick)
      }

      "notice" -> {
        val parts = args.split(Regex("\\s+"), limit = 2)
        if (parts.size < 2) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /notice <target> <message>", isError = true)
          return
        }
        val sent = session?.sendRaw("NOTICE ${parts[0]} :${parts[1]}") == true
        if (sent && session != null) {
          onLogLine(
            serverId = serverId,
            bufferKey = bufferKey,
            bufferDisplayName = bufferDisplay,
            bufferType = bufferType,
            senderNick = session.currentNick,
            messageType = MessageType.NOTICE,
            rawContent = "[to ${parts[0]}] ${parts[1]}",
            isOutgoing = true
          )
        }
      }

      "topic" -> {
        if (bufferType != BufferType.CHANNEL) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Use /topic inside a channel.", isError = true)
          return
        }
        if (args.isBlank()) {
          session?.sendRaw("TOPIC $bufferDisplay")
        } else {
          session?.sendRaw("TOPIC $bufferDisplay :$args")
        }
      }

      "whois" -> {
        val target = args.substringBefore(' ').trim()
        if (target.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /whois <nickname>", isError = true)
          return
        }
        session?.sendRaw("WHOIS $target")
      }

      "away" -> {
        session?.sendRaw(formatAwayRawCommand(args))
      }

      "back" -> {
        session?.sendRaw("AWAY")
      }

      "kick" -> {
        if (bufferType != BufferType.CHANNEL || args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /kick <nick> [reason]", isError = true)
          return
        }
        val parts = args.split(Regex("\\s+"), limit = 2)
        val reason = parts.getOrNull(1) ?: "Kicked"
        session?.sendRaw("KICK $bufferDisplay ${parts[0]} :$reason")
      }

      "mode" -> {
        if (args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /mode <modes> [args]", isError = true)
          return
        }
        if (bufferType == BufferType.CHANNEL && !args.startsWith("#") && !args.startsWith("&")) {
          session?.sendRaw("MODE $bufferDisplay $args")
        } else {
          session?.sendRaw("MODE $args")
        }
      }

      "names" -> {
        if (bufferType == BufferType.CHANNEL) {
          session?.sendRaw("NAMES $bufferDisplay")
        }
      }

      "ping" -> {
        val target = args.substringBefore(' ').trim().ifBlank {
          if (bufferType == BufferType.QUERY) bufferDisplay else ""
        }
        val customArg = args.substringAfter(' ', "").trim().ifBlank { null }
        if (target.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /ping <nick|#channel>", isError = true)
          return
        }
        sendOutgoingCtcp(serverId, bufferKey, bufferDisplay, bufferType, target, "PING", customArg)
      }

      "version", "time", "finger", "userinfo", "source" -> {
        val target = args.substringBefore(' ').trim().ifBlank {
          if (bufferType == BufferType.QUERY) bufferDisplay else ""
        }
        if (target.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /$cmd <nick|#channel>", isError = true)
          return
        }
        sendOutgoingCtcp(serverId, bufferKey, bufferDisplay, bufferType, target, cmd.uppercase(Locale.ROOT), null)
      }

      "clientinfo" -> {
        val parts = args.split(Regex("\\s+"), limit = 2).filter { it.isNotBlank() }
        val target = parts.getOrNull(0) ?: if (bufferType == BufferType.QUERY) bufferDisplay else ""
        val subCmd = parts.getOrNull(1)
        if (target.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /clientinfo <nick> [command]", isError = true)
          return
        }
        sendOutgoingCtcp(serverId, bufferKey, bufferDisplay, bufferType, target, "CLIENTINFO", subCmd)
      }

      "ctcp" -> {
        val parts = args.split(Regex("\\s+"), limit = 3)
        if (parts.size < 2) {
          appendLocalSystem(
            serverId,
            bufferKey,
            bufferDisplay,
            bufferType,
            "Usage: /ctcp <target> <VERSION|PING|TIME|CLIENTINFO|USERINFO|FINGER|SOURCE> [arg]",
            isError = true
          )
          return
        }
        sendOutgoingCtcp(
          serverId = serverId,
          bufferKey = bufferKey,
          bufferDisplay = bufferDisplay,
          bufferType = bufferType,
          target = parts[0],
          command = parts[1].uppercase(Locale.ROOT),
          argument = parts.getOrNull(2)
        )
      }

      "ignore" -> {
        if (args.isBlank()) {
          val activeRules = cachedIgnoreEntries.filter { it.serverId == null || it.serverId == serverId }
          if (activeRules.isEmpty()) {
            appendLocalSystem(
              serverId,
              bufferKey,
              bufferDisplay,
              bufferType,
              "Ignore list is empty. Usage: /ignore [-global] <nick|hostmask>"
            )
          } else {
            val formatted = activeRules.joinToString(", ") { entry ->
              val scopeTag = if (entry.serverId == null) "Global" else "This server"
              "${entry.pattern} ($scopeTag)"
            }
            appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Ignored: $formatted")
          }
          return
        }
        val tokens = args.split(Regex("\\s+"), limit = 2)
        val isGlobal = tokens[0].equals("-global", ignoreCase = true) || tokens[0].equals("-g", ignoreCase = true)
        val pattern = (if (isGlobal) tokens.getOrNull(1) else tokens[0])?.trim().orEmpty()
        if (pattern.isEmpty()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /ignore [-global] <nick|hostmask>", isError = true)
          return
        }
        val targetServerId = if (isGlobal) null else serverId
        val added = repository.addIgnoreEntry(pattern, targetServerId)
        val scopeLabel = if (isGlobal) "globally" else "on ${getServerDisplayName(serverId)}"
        appendLocalSystem(
          serverId,
          bufferKey,
          bufferDisplay,
          bufferType,
          if (added) "Now ignoring $pattern ($scopeLabel)." else "$pattern is already ignored ($scopeLabel)."
        )
      }

      "unignore" -> {
        val pattern = args.substringBefore(' ').trim()
        if (pattern.isEmpty()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /unignore <nick|hostmask>", isError = true)
          return
        }
        val removed = repository.removeIgnoreByPattern(pattern, serverId)
        appendLocalSystem(
          serverId,
          bufferKey,
          bufferDisplay,
          bufferType,
          if (removed > 0) "Removed $pattern from ignore list." else "$pattern was not found in ignore list.",
          isError = removed == 0
        )
      }

      "raw", "quote" -> {
        if (args.isBlank()) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Usage: /raw <IRC protocol line>", isError = true)
          return
        }
        session?.sendRaw(args)
        appendLocalSystem(serverId, STATUS_BUFFER_KEY, "Status", BufferType.STATUS, ">> $args")
      }

      else -> {
        // Forward unrecognized slash commands as raw IRC commands for power users
        val rawCmd = if (args.isBlank()) cmd.uppercase(Locale.ROOT) else "${cmd.uppercase(Locale.ROOT)} $args"
        val sent = session?.sendRaw(rawCmd) == true
        if (!sent) {
          appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Unknown command /$cmd (not connected). Try /help.", isError = true)
        }
      }
    }
  }

  private fun appendLocalSystem(
    serverId: Long,
    bufferKey: String,
    bufferDisplay: String,
    bufferType: BufferType,
    message: String,
    isError: Boolean = false
  ) {
    onLogLine(
      serverId = serverId,
      bufferKey = bufferKey,
      bufferDisplayName = bufferDisplay,
      bufferType = bufferType,
      senderNick = "",
      messageType = if (isError) MessageType.ERROR else MessageType.SYSTEM,
      rawContent = message,
      isOutgoing = true
    )
  }

  override fun onStatusChanged(
    serverId: Long,
    status: ConnectionStatus,
    detail: String,
    currentNick: String?,
    isSslActive: Boolean?,
    isCertPinned: Boolean?,
    reconnectAttempt: Int
  ) {
    _runtimeStates.update { map ->
      val current = map[serverId] ?: ServerRuntimeState(serverId = serverId)
      map + (
        serverId to current.copy(
          status = status,
          statusDetail = detail,
          currentNick = currentNick ?: current.currentNick,
          isSslActive = isSslActive ?: current.isSslActive,
          isCertPinned = isCertPinned ?: current.isCertPinned,
          reconnectAttempt = reconnectAttempt,
          pingMs = if (status == ConnectionStatus.CONNECTED) current.pingMs else null
        )
      )
    }
    syncForegroundServiceState()
  }

  override fun onPingMeasured(serverId: Long, pingMs: Long?) {
    _runtimeStates.update { map ->
      val current = map[serverId] ?: return@update map
      if (current.status != ConnectionStatus.CONNECTED && pingMs != null) return@update map
      map + (serverId to current.copy(pingMs = pingMs))
    }
  }

  override fun onAwayStateChanged(serverId: Long, isAway: Boolean, awayMessage: String) {
    _runtimeStates.update { map ->
      val current = map[serverId] ?: return@update map
      map + (serverId to current.copy(isAway = isAway, awayMessage = awayMessage))
    }
  }

  override fun onLogLine(
    serverId: Long,
    bufferKey: String,
    bufferDisplayName: String,
    bufferType: BufferType,
    senderNick: String,
    messageType: MessageType,
    rawContent: String,
    isOutgoing: Boolean,
    senderHostmask: String
  ) {
    val isIgnorableType = !isOutgoing &&
      (messageType == MessageType.PRIVMSG || messageType == MessageType.ACTION || messageType == MessageType.NOTICE)
    if (isIgnorableType && IgnoreMatcher.isIgnored(serverId, senderNick, senderHostmask, cachedIgnoreEntries)) {
      return
    }

    val normalizedKey = bufferKey.lowercase(Locale.ROOT)
    ensureBufferExists(serverId, normalizedKey, bufferDisplayName, bufferType)

    val plainContent = MircFormatting.stripFormatting(rawContent)
    val myNick = _runtimeStates.value[serverId]?.currentNick ?: serverCache[serverId]?.nickname.orEmpty()
    val isAlertableMessage = !isOutgoing &&
      (messageType == MessageType.PRIVMSG || messageType == MessageType.ACTION || messageType == MessageType.NOTICE)

    val isDm = bufferType == BufferType.QUERY
    val isMention = isAlertableMessage && (isDm || matchesHighlight(plainContent, myNick))

    val activeTarget = _activeBuffer.value
    val isViewingBuffer = isAppForeground.value &&
      activeTarget?.serverId == serverId &&
      activeTarget.bufferKey == normalizedKey

    if (!isViewingBuffer && !isOutgoing && (messageType == MessageType.PRIVMSG || messageType == MessageType.ACTION)) {
      _runtimeStates.update { map ->
        val server = map[serverId] ?: return@update map
        val buf = server.buffers[normalizedKey] ?: return@update map
        val updated = buf.copy(
          unreadCount = buf.unreadCount + 1,
          mentionCount = if (isMention) buf.mentionCount + 1 else buf.mentionCount
        )
        map + (serverId to server.copy(buffers = server.buffers + (normalizedKey to updated)))
      }
    }

    if (isMention && !isViewingBuffer && cachedSettings.notifyOnMentions) {
      val isMuted = (serverId to normalizedKey) in cachedMutedBuffers
      if (!isMuted) {
        val serverName = serverCache[serverId]?.name ?: "IRC"
        notificationHelper.notifyMentionOrDm(
          serverId = serverId,
          serverName = serverName,
          bufferKey = normalizedKey,
          bufferDisplayName = bufferDisplayName,
          senderNick = senderNick.ifBlank { serverName },
          plainMessage = plainContent,
          isDm = isDm
        )
      }
    }

    val logEntity = ChatLogEntity(
      serverId = serverId,
      bufferKey = normalizedKey,
      bufferDisplayName = bufferDisplayName,
      timestamp = System.currentTimeMillis(),
      senderNick = senderNick,
      messageType = messageType.name,
      rawContent = rawContent,
      plainContent = plainContent,
      isHighlight = isMention,
      isOutgoing = isOutgoing
    )

    if (isLoggingEnabled(serverId, normalizedKey)) {
      scope.launch {
        repository.appendLog(logEntity)
      }
    } else {
      val target = BufferTarget(serverId, normalizedKey)
      val ephemeralEntry = logEntity.copy(id = ephemeralIdGenerator.incrementAndGet())
      _ephemeralLogs.update { map ->
        val existing = map[target].orEmpty()
        val updated = if (existing.size >= MAX_EPHEMERAL_BUFFER_LINES) {
          existing.drop(existing.size - MAX_EPHEMERAL_BUFFER_LINES + 1) + ephemeralEntry
        } else {
          existing + ephemeralEntry
        }
        map + (target to updated)
      }
    }
  }

  override fun onChannelJoined(serverId: Long, channel: String) {
    val key = channel.lowercase(Locale.ROOT)
    ensureBufferExists(serverId, key, channel, BufferType.CHANNEL)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(isJoined = true))))
    }
    // Auto-focus newly joined channel if user was viewing Status console
    val active = _activeBuffer.value
    if (active == null || (active.serverId == serverId && active.bufferKey == STATUS_BUFFER_KEY)) {
      setActiveBuffer(serverId, key)
    }
  }

  override fun onChannelParted(serverId: Long, channel: String) {
    val key = channel.lowercase(Locale.ROOT)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      map + (
        serverId to server.copy(
          buffers = server.buffers + (key to buf.copy(isJoined = false, users = emptyList()))
        )
      )
    }
  }

  override fun onChannelTopic(serverId: Long, channel: String, topic: String) {
    val key = channel.lowercase(Locale.ROOT)
    ensureBufferExists(serverId, key, channel, BufferType.CHANNEL)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(topic = topic))))
    }
    scope.launch {
      repository.updateBufferTopic(serverId, key, channel, topic)
    }
  }

  override fun onChannelNamesReplace(serverId: Long, channel: String, users: List<ChannelUser>) {
    val key = channel.lowercase(Locale.ROOT)
    ensureBufferExists(serverId, key, channel, BufferType.CHANNEL)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(users = users.sorted()))))
    }
  }

  override fun onChannelUserAdd(serverId: Long, channel: String, user: ChannelUser) {
    val key = channel.lowercase(Locale.ROOT)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      val filtered = buf.users.filterNot { it.nick.equals(user.nick, ignoreCase = true) }
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(users = (filtered + user).sorted()))))
    }
  }

  override fun onChannelUserRemove(serverId: Long, channel: String, nick: String) {
    val key = channel.lowercase(Locale.ROOT)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      val filtered = buf.users.filterNot { it.nick.equals(nick, ignoreCase = true) }
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(users = filtered))))
    }
  }

  override fun onUserQuitAllChannels(serverId: Long, nick: String, reason: String) {
    val server = _runtimeStates.value[serverId] ?: return
    val affectedChannels = server.buffers.values.filter { buf ->
      buf.type == BufferType.CHANNEL && buf.users.any { it.nick.equals(nick, ignoreCase = true) }
    }
    for (chan in affectedChannels) {
      onChannelUserRemove(serverId, chan.displayName, nick)
      val reasonPart = reason.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
      onLogLine(
        serverId = serverId,
        bufferKey = chan.key,
        bufferDisplayName = chan.displayName,
        bufferType = BufferType.CHANNEL,
        senderNick = nick,
        messageType = MessageType.QUIT,
        rawContent = "$nick quit$reasonPart"
      )
    }
  }

  override fun onUserNickChanged(serverId: Long, oldNick: String, newNick: String, isSelf: Boolean) {
    val server = _runtimeStates.value[serverId] ?: return
    val affected = server.buffers.values.filter { buf ->
      buf.type == BufferType.CHANNEL && buf.users.any { it.nick.equals(oldNick, ignoreCase = true) }
    }
    _runtimeStates.update { map ->
      val current = map[serverId] ?: return@update map
      val updatedBuffers = current.buffers.mapValues { (_, buf) ->
        if (buf.type != BufferType.CHANNEL) {
          buf
        } else {
          val updatedUsers = buf.users.map { u ->
            if (u.nick.equals(oldNick, ignoreCase = true)) u.copy(nick = newNick) else u
          }.sorted()
          buf.copy(users = updatedUsers)
        }
      }
      map + (
        serverId to current.copy(
          currentNick = if (isSelf) newNick else current.currentNick,
          buffers = updatedBuffers
        )
      )
    }
    val text = if (isSelf) "You are now known as $newNick" else "$oldNick is now known as $newNick"
    if (affected.isEmpty()) {
      onLogLine(serverId, STATUS_BUFFER_KEY, "Status", BufferType.STATUS, newNick, MessageType.NICK, text)
    } else {
      for (chan in affected) {
        onLogLine(serverId, chan.key, chan.displayName, BufferType.CHANNEL, newNick, MessageType.NICK, text)
      }
    }
  }

  override fun onChannelUserModeChanged(
    serverId: Long,
    channel: String,
    targetNick: String,
    prefix: Char,
    added: Boolean
  ) {
    val key = channel.lowercase(Locale.ROOT)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: return@update map
      val buf = server.buffers[key] ?: return@update map
      val updated = buf.users.map { user ->
        if (user.nick.equals(targetNick, ignoreCase = true)) {
          if (added) user.copy(prefix = prefix)
          else if (user.prefix == prefix) user.copy(prefix = null) else user
        } else {
          user
        }
      }.sorted()
      map + (serverId to server.copy(buffers = server.buffers + (key to buf.copy(users = updated))))
    }
  }

  override fun onConnectionEventNotification(
    serverId: Long,
    serverName: String,
    title: String,
    detail: String
  ) {
    if (cachedSettings.notifyOnDisconnect) {
      notificationHelper.notifyConnectionEvent(serverId, serverName, title, detail)
    }
  }

  override fun onTlsCertificateChallenge(challenge: TlsCertificateChallenge) {
    _tlsChallenge.value = challenge
  }

  override fun onCtcpRequest(
    serverId: Long,
    senderNick: String,
    target: String,
    ctcp: CtcpPayload,
    senderHostmask: String
  ) {
    if (IgnoreMatcher.isIgnored(serverId, senderNick, senderHostmask, cachedIgnoreEntries)) {
      return
    }
    val profile = serverCache[serverId]
    val runtimeNick = _runtimeStates.value[serverId]?.currentNick ?: profile?.nickname.orEmpty()
    val decision = ctcpEngine.handleIncomingRequest(
      serverId = serverId,
      senderNick = senderNick,
      target = target,
      ctcp = ctcp,
      settings = cachedSettings,
      realName = profile?.realName.orEmpty(),
      nickname = runtimeNick
    )

    val (bufKey, bufDisplay, bufType) = resolveInlineBuffer(
      serverId = serverId,
      fallbackChannel = target.takeIf { it.startsWith("#") || it.startsWith("&") }
    )

    when (decision) {
      is IncomingCtcpDecision.Reply -> {
        scope.launch {
          sessions[serverId]?.sendRaw("NOTICE $senderNick :${decision.noticePayload}")
        }
        appendLocalSystem(serverId, bufKey, bufDisplay, bufType, decision.summaryLine)
      }
      is IncomingCtcpDecision.IgnoredStealth -> {
        appendLocalSystem(serverId, bufKey, bufDisplay, bufType, decision.summaryLine)
      }
      is IncomingCtcpDecision.ThrottledFlood -> {
        if (decision.shouldLogWarning) {
          appendLocalSystem(serverId, bufKey, bufDisplay, bufType, decision.summaryLine, isError = true)
        }
      }
      is IncomingCtcpDecision.Unsupported -> {
        appendLocalSystem(serverId, bufKey, bufDisplay, bufType, decision.summaryLine)
      }
    }
  }

  override fun onCtcpReply(
    serverId: Long,
    senderNick: String,
    target: String,
    ctcp: CtcpPayload
  ) {
    val formatted = ctcpEngine.formatIncomingReply(serverId, senderNick, ctcp)
    val (bufKey, bufDisplay, bufType) = resolveInlineBuffer(
      serverId = serverId,
      fallbackChannel = target.takeIf { it.startsWith("#") || it.startsWith("&") }
    )
    appendLocalSystem(serverId, bufKey, bufDisplay, bufType, formatted)
  }

  override fun onNoticeReceived(
    serverId: Long,
    senderNick: String,
    senderHostmask: String,
    target: String,
    text: String
  ) {
    val serverHost = serverCache[serverId]?.host.orEmpty()
    val destination = NoticeRouter.resolveDestination(
      serverId = serverId,
      serverHost = serverHost,
      senderHostmask = senderHostmask,
      target = target,
      routeNoticesToActiveBuffer = cachedSettings.routeNoticesToActiveBuffer,
      activeBuffer = _activeBuffer.value,
      serverState = _runtimeStates.value[serverId]
    )
    onLogLine(
      serverId = serverId,
      bufferKey = destination.bufferKey,
      bufferDisplayName = destination.bufferDisplayName,
      bufferType = destination.bufferType,
      senderNick = senderNick,
      messageType = MessageType.NOTICE,
      rawContent = text,
      senderHostmask = senderHostmask
    )
  }

  private suspend fun sendOutgoingCtcp(
    serverId: Long,
    bufferKey: String,
    bufferDisplay: String,
    bufferType: BufferType,
    target: String,
    command: String,
    argument: String?
  ) {
    val session = sessions[serverId]
    if (session == null || _runtimeStates.value[serverId]?.status != ConnectionStatus.CONNECTED) {
      appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "Not connected to server.", isError = true)
      return
    }
    val effectiveArg = if (command == "PING") {
      ctcpEngine.createOutgoingPingToken(serverId, target, argument)
    } else {
      argument?.trim()?.takeIf { it.isNotEmpty() }
    }
    val body = if (effectiveArg != null) "$command $effectiveArg" else command
    val sent = session.sendRaw("PRIVMSG $target :\u0001$body\u0001")
    if (sent) {
      val displayArg = if (command == "PING" && argument.isNullOrBlank()) "" else effectiveArg?.let { " $it" }.orEmpty()
      appendLocalSystem(serverId, bufferKey, bufferDisplay, bufferType, "[CTCP -> $target] $command$displayArg")
    }
  }

  private fun resolveInlineBuffer(
    serverId: Long,
    fallbackChannel: String?
  ): Triple<String, String, BufferType> {
    val active = _activeBuffer.value
    val serverState = _runtimeStates.value[serverId]
    if (active != null && active.serverId == serverId) {
      val activeBuf = serverState?.buffers?.get(active.bufferKey)
      if (activeBuf != null) {
        return Triple(activeBuf.key, activeBuf.displayName, activeBuf.type)
      }
    }
    if (!fallbackChannel.isNullOrBlank()) {
      return Triple(fallbackChannel.lowercase(Locale.ROOT), fallbackChannel, BufferType.CHANNEL)
    }
    return Triple(STATUS_BUFFER_KEY, "Status", BufferType.STATUS)
  }

  fun hasAnyActiveConnection(): Boolean {
    return _runtimeStates.value.values.any {
      it.status == ConnectionStatus.CONNECTED ||
        it.status == ConnectionStatus.CONNECTING ||
        it.status == ConnectionStatus.RECONNECTING
    }
  }

  fun isLoggingEnabled(serverId: Long, bufferKey: String): Boolean {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    val serverLogging = serverCache[serverId]?.loggingEnabled == true
    val override = cachedLoggingOverrides[serverId to normalized] ?: 0
    return LoggingPolicy.resolve(serverLogging, override)
  }

  fun clearEphemeralBuffer(serverId: Long, bufferKey: String) {
    val target = BufferTarget(serverId, bufferKey.lowercase(Locale.ROOT))
    _ephemeralLogs.update { map -> if (target in map) map - target else map }
  }

  private fun clearEphemeralServer(serverId: Long) {
    _ephemeralLogs.update { map -> map.filterKeys { it.serverId != serverId } }
  }

  fun getServerDisplayName(serverId: Long): String {
    return serverCache[serverId]?.name ?: "Server #$serverId"
  }

  companion object {
    private const val MAX_EPHEMERAL_BUFFER_LINES = 600

    internal fun formatAwayRawCommand(args: String): String {
      val trimmed = args.trim()
      return if (trimmed.isEmpty()) "AWAY" else "AWAY :$trimmed"
    }
  }

  private fun ensureBufferExists(
    serverId: Long,
    key: String,
    displayName: String,
    type: BufferType
  ) {
    val normalized = key.lowercase(Locale.ROOT)
    _runtimeStates.update { map ->
      val server = map[serverId] ?: ServerRuntimeState(serverId = serverId)
      if (normalized in server.buffers) return@update map
      val buf = BufferState(
        serverId = serverId,
        key = normalized,
        displayName = displayName,
        type = type
      )
      map + (serverId to server.copy(buffers = server.buffers + (normalized to buf)))
    }
  }

  private fun matchesHighlight(plainMessage: String, myNick: String): Boolean {
    if (plainMessage.isBlank()) return false
    val keywords = buildList {
      if (myNick.isNotBlank()) add(myNick)
      addAll(cachedHighlights)
    }
    return keywords.any { kw ->
      val escaped = Regex.escape(kw)
      Regex("""(?i)(^|\W)$escaped($|\W)""").containsMatchIn(plainMessage)
    }
  }

  private fun startForegroundServiceIfNeeded() {
    val intent = Intent(appContext, IrcForegroundService::class.java).apply {
      action = IrcForegroundService.ACTION_START
    }
    runCatching {
      ContextCompat.startForegroundService(appContext, intent)
    }
  }

  fun clearAway(serverId: Long) {
    scope.launch {
      sessions[serverId]?.sendRaw("AWAY")
    }
  }

  private fun syncForegroundServiceState() {
    if (hasAnyActiveConnection()) {
      startForegroundServiceIfNeeded()
    } else {
      runCatching {
        appContext.stopService(Intent(appContext, IrcForegroundService::class.java))
      }
    }
  }
}
