package com.example.security

import com.example.data.db.AuthType
import com.example.data.db.ChannelPrefEntity
import com.example.data.db.ChatLogEntity
import com.example.data.db.HighlightWordEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.MessageType
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.irc.IrcTlsHelper
import com.example.ui.theme.AppThemeId
import java.util.Locale

enum class BackupImportMode {
  MERGE,
  REPLACE
}

data class BackupSummary(
  val serverCount: Int,
  val passwordsIncluded: Boolean,
  val highlightCount: Int,
  val ignoreCount: Int,
  val channelPrefCount: Int,
  val logsIncluded: Boolean = false,
  val chatLogCount: Int = 0
)

data class PortableServerRecord(
  val name: String,
  val host: String,
  val port: Int,
  val useSsl: Boolean,
  val pinnedCertSha256: String,
  val nickname: String,
  val altNickname: String,
  val username: String,
  val realName: String,
  val serverPassword: String,
  val authType: String,
  val authUsername: String,
  val authPassword: String,
  val autoJoinChannels: String,
  val autoConnect: Boolean,
  val loggingEnabled: Boolean,
  val customQuitMessage: String,
  val customPartMessage: String,
  val customAwayMessage: String
)

data class PortableChannelPrefRecord(
  val serverIndex: Int,
  val bufferKey: String,
  val displayName: String,
  val isMuted: Boolean,
  val loggingOverride: Int
)

data class PortableIgnoreRecord(
  val pattern: String,
  val serverIndex: Int?
)

data class PortableChatLogRecord(
  val serverIndex: Int,
  val bufferKey: String,
  val bufferDisplayName: String,
  val timestamp: Long,
  val senderNick: String,
  val messageType: String,
  val rawContent: String,
  val plainContent: String,
  val isHighlight: Boolean,
  val isOutgoing: Boolean
)

data class PortableConfigPayload(
  val exportedAt: Long,
  val passwordsIncluded: Boolean,
  val servers: List<PortableServerRecord>,
  val channelPrefs: List<PortableChannelPrefRecord>,
  val highlightWords: List<String>,
  val ignoreEntries: List<PortableIgnoreRecord>,
  val settings: AppSettings,
  val logsIncluded: Boolean = false,
  val chatLogs: List<PortableChatLogRecord> = emptyList()
)

object ConfigBackupManager {

  const val PAYLOAD_SCHEMA_VERSION = 1
  const val MAX_IMPORT_CHAT_LOGS = 100_000

  fun buildPayload(
    servers: List<ServerProfileEntity>,
    channelPrefs: List<ChannelPrefEntity>,
    highlightWords: List<HighlightWordEntity>,
    ignoreEntries: List<IgnoreEntryEntity>,
    settings: AppSettings,
    includePasswords: Boolean,
    includeChatLogs: Boolean = false,
    chatLogs: List<ChatLogEntity> = emptyList(),
    exportedAt: Long = System.currentTimeMillis()
  ): PortableConfigPayload {
    val serverIndexById = servers.mapIndexed { idx, srv -> srv.id to idx }.toMap()

    val portableServers = servers.map { s ->
      PortableServerRecord(
        name = s.name,
        host = s.host,
        port = s.port,
        useSsl = s.useSsl,
        pinnedCertSha256 = s.pinnedCertSha256,
        nickname = s.nickname,
        altNickname = s.altNickname,
        username = s.username,
        realName = s.realName,
        serverPassword = if (includePasswords) s.serverPassword else "",
        authType = s.authType,
        authUsername = s.authUsername,
        authPassword = if (includePasswords) s.authPassword else "",
        autoJoinChannels = s.autoJoinChannels,
        autoConnect = s.autoConnect,
        loggingEnabled = s.loggingEnabled,
        customQuitMessage = s.customQuitMessage,
        customPartMessage = s.customPartMessage,
        customAwayMessage = s.customAwayMessage
      )
    }

    val portablePrefs = channelPrefs.mapNotNull { pref ->
      val idx = serverIndexById[pref.serverId] ?: return@mapNotNull null
      if (!pref.isMuted && pref.loggingOverride == 0) return@mapNotNull null
      PortableChannelPrefRecord(
        serverIndex = idx,
        bufferKey = pref.bufferKey,
        displayName = pref.displayName,
        isMuted = pref.isMuted,
        loggingOverride = pref.loggingOverride
      )
    }

    val portableIgnores = ignoreEntries.mapNotNull { entry ->
      val srvIdx = if (entry.serverId == null) {
        null
      } else {
        serverIndexById[entry.serverId] ?: return@mapNotNull null
      }
      PortableIgnoreRecord(
        pattern = entry.pattern,
        serverIndex = srvIdx
      )
    }

    val portableLogs = if (includeChatLogs) {
      chatLogs.mapNotNull { log ->
        val srvIdx = serverIndexById[log.serverId] ?: return@mapNotNull null
        PortableChatLogRecord(
          serverIndex = srvIdx,
          bufferKey = log.bufferKey.lowercase(Locale.ROOT),
          bufferDisplayName = log.bufferDisplayName,
          timestamp = log.timestamp,
          senderNick = log.senderNick,
          messageType = MessageType.fromString(log.messageType).name,
          rawContent = log.rawContent,
          plainContent = log.plainContent,
          isHighlight = log.isHighlight,
          isOutgoing = log.isOutgoing
        )
      }
    } else {
      emptyList()
    }

    return PortableConfigPayload(
      exportedAt = exportedAt,
      passwordsIncluded = includePasswords,
      servers = portableServers,
      channelPrefs = portablePrefs,
      highlightWords = highlightWords.map { it.keyword }.distinctBy { it.lowercase(Locale.ROOT) },
      ignoreEntries = portableIgnores,
      settings = settings,
      logsIncluded = includeChatLogs,
      chatLogs = portableLogs
    )
  }

  fun serializePayload(payload: PortableConfigPayload): String {
    val root = linkedMapOf<String, Any?>(
      "schemaVersion" to PAYLOAD_SCHEMA_VERSION,
      "exportedAt" to payload.exportedAt,
      "passwordsIncluded" to payload.passwordsIncluded,
      "logsIncluded" to payload.logsIncluded,
      "servers" to payload.servers.map { s ->
        linkedMapOf<String, Any?>(
          "name" to s.name,
          "host" to s.host,
          "port" to s.port,
          "useSsl" to s.useSsl,
          "pinnedCertSha256" to s.pinnedCertSha256,
          "nickname" to s.nickname,
          "altNickname" to s.altNickname,
          "username" to s.username,
          "realName" to s.realName,
          "serverPassword" to s.serverPassword,
          "authType" to s.authType,
          "authUsername" to s.authUsername,
          "authPassword" to s.authPassword,
          "autoJoinChannels" to s.autoJoinChannels,
          "autoConnect" to s.autoConnect,
          "loggingEnabled" to s.loggingEnabled,
          "customQuitMessage" to s.customQuitMessage,
          "customPartMessage" to s.customPartMessage,
          "customAwayMessage" to s.customAwayMessage
        )
      },
      "channelPrefs" to payload.channelPrefs.map { p ->
        linkedMapOf<String, Any?>(
          "serverIndex" to p.serverIndex,
          "bufferKey" to p.bufferKey,
          "displayName" to p.displayName,
          "isMuted" to p.isMuted,
          "loggingOverride" to p.loggingOverride
        )
      },
      "highlightWords" to payload.highlightWords,
      "ignoreEntries" to payload.ignoreEntries.map { ig ->
        linkedMapOf<String, Any?>(
          "pattern" to ig.pattern,
          "serverIndex" to ig.serverIndex
        )
      },
      "settings" to linkedMapOf<String, Any?>(
        "themeId" to payload.settings.themeId.name,
        "chatFontSizeSp" to payload.settings.chatFontSizeSp,
        "showTimestamps" to payload.settings.showTimestamps,
        "use24HourClock" to payload.settings.use24HourClock,
        "showSeconds" to payload.settings.showSeconds,
        "showUserModeSymbols" to payload.settings.showUserModeSymbols,
        "colorizeNicknames" to payload.settings.colorizeNicknames,
        "showJoinPartEvents" to payload.settings.showJoinPartEvents,
        "collapseJoinPartEvents" to payload.settings.collapseJoinPartEvents,
        "suggestNicknamesAsYouType" to payload.settings.suggestNicknamesAsYouType,
        "routeNoticesToActiveBuffer" to payload.settings.routeNoticesToActiveBuffer,
        "renderMircColors" to payload.settings.renderMircColors,
        "closeKeyboardOnSend" to payload.settings.closeKeyboardOnSend,
        "sortChannelsAlphabetically" to payload.settings.sortChannelsAlphabetically,
        "sortAutoJoinChannelsFirst" to payload.settings.sortAutoJoinChannelsFirst,
        "notifyOnMentions" to payload.settings.notifyOnMentions,
        "notifyOnDisconnect" to payload.settings.notifyOnDisconnect,
        "defaultQuitMessage" to payload.settings.defaultQuitMessage,
        "defaultPartMessage" to payload.settings.defaultPartMessage,
        "defaultAwayMessage" to payload.settings.defaultAwayMessage,
        "ctcpStealthMode" to payload.settings.ctcpStealthMode,
        "ctcpFloodProtection" to payload.settings.ctcpFloodProtection,
        "ctcpVersionReply" to payload.settings.ctcpVersionReply,
        "ctcpUserInfoReply" to payload.settings.ctcpUserInfoReply
      )
    )
    if (payload.logsIncluded) {
      root["chatLogs"] = payload.chatLogs.map { log ->
        linkedMapOf<String, Any?>(
          "serverIndex" to log.serverIndex,
          "bufferKey" to log.bufferKey,
          "bufferDisplayName" to log.bufferDisplayName,
          "timestamp" to log.timestamp,
          "senderNick" to log.senderNick,
          "messageType" to log.messageType,
          "rawContent" to log.rawContent,
          "plainContent" to log.plainContent,
          "isHighlight" to log.isHighlight,
          "isOutgoing" to log.isOutgoing
        )
      }
    }
    return SimpleJson.stringify(root, pretty = false)
  }

  @Suppress("UNCHECKED_CAST")
  fun parsePayload(json: String): PortableConfigPayload {
    val root = try {
      SimpleJson.parseObject(json)
    } catch (e: Exception) {
      throw BackupDecryptionException("Decrypted backup payload is malformed.", e)
    }

    val schemaVersion = (root["schemaVersion"] as? Number)?.toInt() ?: 0
    if (schemaVersion != PAYLOAD_SCHEMA_VERSION) {
      throw BackupDecryptionException("Unsupported backup payload version ($schemaVersion).")
    }

    val exportedAt = (root["exportedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
    val passwordsIncluded = root["passwordsIncluded"] as? Boolean ?: true
    val logsIncluded = root["logsIncluded"] as? Boolean ?: false

    val rawServers = root["servers"] as? List<*> ?: emptyList<Any?>()
    val servers = rawServers.mapNotNull { item ->
      val obj = item as? Map<String, Any?> ?: return@mapNotNull null
      val host = (obj["host"] as? String)?.trim().orEmpty()
      if (host.isEmpty()) return@mapNotNull null
      val port = ((obj["port"] as? Number)?.toInt() ?: 6697).coerceIn(1, 65535)
      val useSsl = obj["useSsl"] as? Boolean ?: true
      val rawPin = (obj["pinnedCertSha256"] as? String).orEmpty()
      val normalizedPin = if (useSsl && rawPin.isNotBlank()) {
        IrcTlsHelper.normalizeFingerprint(rawPin).orEmpty()
      } else {
        ""
      }
      val authType = AuthType.fromString((obj["authType"] as? String).orEmpty()).name
      PortableServerRecord(
        name = (obj["name"] as? String)?.trim()?.ifBlank { host } ?: host,
        host = host,
        port = port,
        useSsl = useSsl,
        pinnedCertSha256 = normalizedPin,
        nickname = (obj["nickname"] as? String)?.trim()?.ifBlank { "scuttleUser" } ?: "scuttleUser",
        altNickname = (obj["altNickname"] as? String)?.trim().orEmpty(),
        username = (obj["username"] as? String)?.trim().orEmpty(),
        realName = (obj["realName"] as? String)?.trim().orEmpty(),
        serverPassword = (obj["serverPassword"] as? String).orEmpty(),
        authType = authType,
        authUsername = (obj["authUsername"] as? String)?.trim().orEmpty(),
        authPassword = (obj["authPassword"] as? String).orEmpty(),
        autoJoinChannels = (obj["autoJoinChannels"] as? String)?.trim().orEmpty(),
        autoConnect = obj["autoConnect"] as? Boolean ?: false,
        loggingEnabled = obj["loggingEnabled"] as? Boolean ?: false,
        customQuitMessage = (obj["customQuitMessage"] as? String)?.trim().orEmpty(),
        customPartMessage = (obj["customPartMessage"] as? String)?.trim().orEmpty(),
        customAwayMessage = (obj["customAwayMessage"] as? String)?.trim().orEmpty()
      )
    }

    val rawPrefs = root["channelPrefs"] as? List<*> ?: emptyList<Any?>()
    val channelPrefs = rawPrefs.mapNotNull { item ->
      val obj = item as? Map<String, Any?> ?: return@mapNotNull null
      val idx = (obj["serverIndex"] as? Number)?.toInt() ?: return@mapNotNull null
      if (idx !in servers.indices) return@mapNotNull null
      val key = (obj["bufferKey"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
      if (key.isEmpty()) return@mapNotNull null
      val display = (obj["displayName"] as? String)?.trim()?.ifBlank { key } ?: key
      val override = ((obj["loggingOverride"] as? Number)?.toInt() ?: 0).coerceIn(-1, 1)
      PortableChannelPrefRecord(
        serverIndex = idx,
        bufferKey = key,
        displayName = display,
        isMuted = obj["isMuted"] as? Boolean ?: false,
        loggingOverride = override
      )
    }

    val rawHighlights = root["highlightWords"] as? List<*> ?: emptyList<Any?>()
    val highlights = rawHighlights
      .mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
      .distinctBy { it.lowercase(Locale.ROOT) }

    val rawIgnores = root["ignoreEntries"] as? List<*> ?: emptyList<Any?>()
    val ignores = rawIgnores.mapNotNull { item ->
      val obj = item as? Map<String, Any?> ?: return@mapNotNull null
      val pattern = (obj["pattern"] as? String)?.trim().orEmpty()
      if (pattern.isEmpty()) return@mapNotNull null
      val srvIdx = (obj["serverIndex"] as? Number)?.toInt()
      if (srvIdx != null && srvIdx !in servers.indices) return@mapNotNull null
      PortableIgnoreRecord(pattern = pattern, serverIndex = srvIdx)
    }

    val rawLogs = if (logsIncluded) root["chatLogs"] as? List<*> ?: emptyList<Any?>() else emptyList<Any?>()
    if (rawLogs.size > MAX_IMPORT_CHAT_LOGS) {
      throw BackupDecryptionException("Backup contains too many chat log rows (max $MAX_IMPORT_CHAT_LOGS).")
    }
    val chatLogs = rawLogs.mapNotNull { item ->
      val obj = item as? Map<String, Any?> ?: return@mapNotNull null
      val idx = (obj["serverIndex"] as? Number)?.toInt() ?: return@mapNotNull null
      if (idx !in servers.indices) return@mapNotNull null
      val key = (obj["bufferKey"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
      if (key.isEmpty()) return@mapNotNull null
      val display = (obj["bufferDisplayName"] as? String)?.trim()?.ifBlank { key } ?: key
      val ts = (obj["timestamp"] as? Number)?.toLong() ?: return@mapNotNull null
      val rawContent = (obj["rawContent"] as? String).orEmpty()
      val plainContent = (obj["plainContent"] as? String) ?: rawContent
      PortableChatLogRecord(
        serverIndex = idx,
        bufferKey = key,
        bufferDisplayName = display,
        timestamp = ts,
        senderNick = (obj["senderNick"] as? String).orEmpty(),
        messageType = MessageType.fromString((obj["messageType"] as? String).orEmpty()).name,
        rawContent = rawContent,
        plainContent = plainContent,
        isHighlight = obj["isHighlight"] as? Boolean ?: false,
        isOutgoing = obj["isOutgoing"] as? Boolean ?: false
      )
    }

    val defaults = AppSettings()
    val rawSettings = root["settings"] as? Map<String, Any?> ?: emptyMap()
    val settings = AppSettings(
      themeId = AppThemeId.fromStorageKey(rawSettings["themeId"] as? String),
      chatFontSizeSp = ((rawSettings["chatFontSizeSp"] as? Number)?.toInt() ?: defaults.chatFontSizeSp)
        .coerceIn(10, 20),
      showTimestamps = rawSettings["showTimestamps"] as? Boolean ?: defaults.showTimestamps,
      use24HourClock = rawSettings["use24HourClock"] as? Boolean ?: defaults.use24HourClock,
      showSeconds = rawSettings["showSeconds"] as? Boolean ?: defaults.showSeconds,
      showUserModeSymbols = rawSettings["showUserModeSymbols"] as? Boolean ?: defaults.showUserModeSymbols,
      colorizeNicknames = rawSettings["colorizeNicknames"] as? Boolean ?: defaults.colorizeNicknames,
      showJoinPartEvents = rawSettings["showJoinPartEvents"] as? Boolean ?: defaults.showJoinPartEvents,
      collapseJoinPartEvents = rawSettings["collapseJoinPartEvents"] as? Boolean ?: defaults.collapseJoinPartEvents,
      suggestNicknamesAsYouType = rawSettings["suggestNicknamesAsYouType"] as? Boolean
        ?: defaults.suggestNicknamesAsYouType,
      routeNoticesToActiveBuffer = rawSettings["routeNoticesToActiveBuffer"] as? Boolean
        ?: defaults.routeNoticesToActiveBuffer,
      renderMircColors = rawSettings["renderMircColors"] as? Boolean ?: defaults.renderMircColors,
      closeKeyboardOnSend = rawSettings["closeKeyboardOnSend"] as? Boolean ?: defaults.closeKeyboardOnSend,
      sortChannelsAlphabetically = rawSettings["sortChannelsAlphabetically"] as? Boolean
        ?: defaults.sortChannelsAlphabetically,
      sortAutoJoinChannelsFirst = rawSettings["sortAutoJoinChannelsFirst"] as? Boolean
        ?: defaults.sortAutoJoinChannelsFirst,
      notifyOnMentions = rawSettings["notifyOnMentions"] as? Boolean ?: defaults.notifyOnMentions,
      notifyOnDisconnect = rawSettings["notifyOnDisconnect"] as? Boolean ?: defaults.notifyOnDisconnect,
      defaultQuitMessage = (rawSettings["defaultQuitMessage"] as? String)?.ifBlank { defaults.defaultQuitMessage }
        ?: defaults.defaultQuitMessage,
      defaultPartMessage = (rawSettings["defaultPartMessage"] as? String)?.ifBlank { defaults.defaultPartMessage }
        ?: defaults.defaultPartMessage,
      defaultAwayMessage = (rawSettings["defaultAwayMessage"] as? String)?.ifBlank { defaults.defaultAwayMessage }
        ?: defaults.defaultAwayMessage,
      ctcpStealthMode = rawSettings["ctcpStealthMode"] as? Boolean ?: defaults.ctcpStealthMode,
      ctcpFloodProtection = rawSettings["ctcpFloodProtection"] as? Boolean ?: defaults.ctcpFloodProtection,
      ctcpVersionReply = (rawSettings["ctcpVersionReply"] as? String)?.trim()?.ifBlank { defaults.ctcpVersionReply }
        ?: defaults.ctcpVersionReply,
      ctcpUserInfoReply = (rawSettings["ctcpUserInfoReply"] as? String)?.trim()?.ifBlank { defaults.ctcpUserInfoReply }
        ?: defaults.ctcpUserInfoReply
    )

    return PortableConfigPayload(
      exportedAt = exportedAt,
      passwordsIncluded = passwordsIncluded,
      servers = servers,
      channelPrefs = channelPrefs,
      highlightWords = highlights,
      ignoreEntries = ignores,
      settings = settings,
      logsIncluded = logsIncluded,
      chatLogs = chatLogs
    )
  }

  fun encryptBackup(
    payload: PortableConfigPayload,
    passphrase: CharArray,
    iterations: Int = BackupCrypto.DEFAULT_ITERATIONS
  ): String {
    val plaintextJson = serializePayload(payload)
    return BackupCrypto.encryptToEnvelope(plaintextJson, passphrase, iterations)
  }

  fun decryptBackup(envelopeJson: String, passphrase: CharArray): PortableConfigPayload {
    val plaintextJson = BackupCrypto.decryptFromEnvelope(envelopeJson, passphrase)
    return parsePayload(plaintextJson)
  }

  fun serverMatchKey(host: String, port: Int, name: String): String {
    return "${host.trim().lowercase(Locale.ROOT)}:$port:${name.trim().lowercase(Locale.ROOT)}"
  }
}
