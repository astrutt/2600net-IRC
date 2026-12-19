package com.example.data

import com.example.AppVersionInfo
import com.example.data.db.AuthType
import com.example.data.db.ChannelPrefEntity
import com.example.data.db.ChatLogEntity
import com.example.data.db.HighlightWordEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.LoggedBufferSummary
import com.example.data.db.MessageType
import com.example.data.db.PasteHistoryEntity
import com.example.data.db.ScuttleDatabase
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.irc.ChannelLoggingOverride
import com.example.security.BackupImportMode
import com.example.security.BackupSummary
import com.example.security.ConfigBackupManager
import com.example.security.CredentialCipher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

class IrcRepository(
  private val db: ScuttleDatabase,
  private val credentialCipher: CredentialCipher = CredentialCipher()
) {
  private val serverDao = db.serverProfileDao()
  private val channelPrefDao = db.channelPrefDao()
  private val logDao = db.chatLogDao()
  private val highlightDao = db.highlightWordDao()
  private val ignoreDao = db.ignoreEntryDao()
  private val pasteHistoryDao = db.pasteHistoryDao()

  val serversFlow: Flow<List<ServerProfileEntity>> = serverDao.observeAll().map { list ->
    list.map(credentialCipher::decryptProfile)
  }
  val channelPrefsFlow: Flow<List<ChannelPrefEntity>> = channelPrefDao.observeAll()
  val highlightWordsFlow: Flow<List<HighlightWordEntity>> = highlightDao.observeAll()
  val ignoreEntriesFlow: Flow<List<IgnoreEntryEntity>> = ignoreDao.observeAll()
  val pasteHistoryFlow: Flow<List<PasteHistoryEntity>> = pasteHistoryDao.observeAll()
  val loggedBuffersFlow: Flow<List<LoggedBufferSummary>> = logDao.observeLoggedBuffers()

  suspend fun migrateLegacyPlaintextCredentials(): Int {
    val rawProfiles = serverDao.getAllOnce()
    var migrated = 0
    for (raw in rawProfiles) {
      if (credentialCipher.needsMigration(raw)) {
        serverDao.update(credentialCipher.encryptProfile(raw))
        migrated++
      }
    }
    return migrated
  }

  /**
   * One-time background pass that restores any legacy `log:v1:` or `log:v2:` chat log rows
   * written by previous builds back to plaintext so local queries and channel switches stay instant.
   * Immediately exits on the first query when no legacy encrypted rows exist.
   */
  suspend fun decryptLegacyEncryptedChatLogs(batchSize: Int = 150): Int {
    val v1Pattern = "${CredentialCipher.LOG_V1_PREFIX}%"
    val v2Pattern = "${CredentialCipher.LOG_V2_PREFIX}%"
    var afterId = 0L
    var restored = 0
    while (true) {
      val batch = logDao.getLegacyEncryptedLogsBatch(afterId, v1Pattern, v2Pattern, batchSize)
      if (batch.isEmpty()) break
      afterId = batch.last().id
      val decrypted = batch.mapNotNull { row ->
        val next = credentialCipher.decryptLegacyChatLogIfNeeded(row)
        if (next == row) null else next
      }
      if (decrypted.isNotEmpty()) {
        logDao.updateAll(decrypted)
        restored += decrypted.size
      }
      if (batch.size < batchSize) break
      yield()
    }
    return restored
  }

  suspend fun ensureDefaultNetworkSeeded(): ServerProfileEntity {
    migrateLegacyPlaintextCredentials()
    val existing = serverDao.getAllOnce()
    if (existing.isNotEmpty()) return credentialCipher.decryptProfile(existing.first())

    val suffix = Random.nextInt(1000, 9999)
    val defaultNick = "scuttle$suffix"
    val defaultServer = ServerProfileEntity(
      name = "2600net",
      host = "irc.scuttled.net",
      port = 6697,
      useSsl = true,
      pinnedCertSha256 = "",
      nickname = defaultNick,
      altNickname = "${defaultNick}_",
      username = "scuttle",
      realName = "2600net IRC User",
      serverPassword = "",
      authType = AuthType.NONE.name,
      autoJoinChannels = "##2600",
      autoConnect = false,
      customQuitMessage = "",
      customPartMessage = "",
      customAwayMessage = ""
    )
    val id = serverDao.insert(credentialCipher.encryptProfile(defaultServer))
    return defaultServer.copy(id = id)
  }

  suspend fun getAllServersOnce(): List<ServerProfileEntity> =
    serverDao.getAllOnce().map(credentialCipher::decryptProfile)

  suspend fun getServerById(id: Long): ServerProfileEntity? =
    serverDao.getById(id)?.let(credentialCipher::decryptProfile)

  suspend fun saveServer(profile: ServerProfileEntity): Long {
    val encrypted = credentialCipher.encryptProfile(profile)
    return if (profile.id == 0L) {
      serverDao.insert(encrypted)
    } else {
      serverDao.update(encrypted)
      profile.id
    }
  }

  suspend fun toggleAutoJoinChannel(serverId: Long, channelName: String): Pair<String, Boolean>? {
    val normalized = ServerProfileEntity.normalizeChannelName(channelName)
    if (normalized.isEmpty()) return null
    val server = getServerById(serverId) ?: return null
    val (updated, isNowAutoJoin) = server.withToggledAutoJoinChannel(normalized)
    saveServer(updated)
    return updated.name to isNowAutoJoin
  }

  suspend fun deleteServer(serverId: Long) {
    serverDao.deleteById(serverId)
    channelPrefDao.deleteForServer(serverId)
    ignoreDao.deleteForServer(serverId)
    logDao.deleteServerLogs(serverId)
  }

  suspend fun isBufferMuted(serverId: Long, bufferKey: String): Boolean {
    return channelPrefDao.getPref(serverId, bufferKey.lowercase(Locale.ROOT))?.isMuted == true
  }

  suspend fun toggleBufferMuted(serverId: Long, bufferKey: String, displayName: String): Boolean {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    val existing = channelPrefDao.getPref(serverId, normalized)
    val nextMuted = !(existing?.isMuted ?: false)
    channelPrefDao.upsert(
      existing?.copy(isMuted = nextMuted, displayName = displayName)
        ?: ChannelPrefEntity(
          serverId = serverId,
          bufferKey = normalized,
          displayName = displayName,
          isMuted = nextMuted
        )
    )
    return nextMuted
  }

  suspend fun setBufferLoggingOverride(
    serverId: Long,
    bufferKey: String,
    displayName: String,
    override: ChannelLoggingOverride
  ) {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    val existing = channelPrefDao.getPref(serverId, normalized)
    channelPrefDao.upsert(
      existing?.copy(loggingOverride = override.dbValue, displayName = displayName)
        ?: ChannelPrefEntity(
          serverId = serverId,
          bufferKey = normalized,
          displayName = displayName,
          loggingOverride = override.dbValue
        )
    )
  }

  suspend fun updateBufferTopic(serverId: Long, bufferKey: String, displayName: String, topic: String) {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    val existing = channelPrefDao.getPref(serverId, normalized)
    channelPrefDao.upsert(
      existing?.copy(lastTopic = topic, displayName = displayName)
        ?: ChannelPrefEntity(
          serverId = serverId,
          bufferKey = normalized,
          displayName = displayName,
          lastTopic = topic
        )
    )
  }

  suspend fun markBufferRead(serverId: Long, bufferKey: String, displayName: String) {
    val normalized = bufferKey.lowercase(Locale.ROOT)
    val existing = channelPrefDao.getPref(serverId, normalized)
    channelPrefDao.upsert(
      existing?.copy(lastReadTimestamp = System.currentTimeMillis(), displayName = displayName)
        ?: ChannelPrefEntity(
          serverId = serverId,
          bufferKey = normalized,
          displayName = displayName,
          lastReadTimestamp = System.currentTimeMillis()
        )
    )
  }

  private fun restoreLegacyListIfNeeded(rows: List<ChatLogEntity>): List<ChatLogEntity> {
    var hasLegacy = false
    for (row in rows) {
      if (credentialCipher.hasLegacyEncryptedLogFields(row)) {
        hasLegacy = true
        break
      }
    }
    return if (hasLegacy) rows.map(credentialCipher::decryptLegacyChatLogIfNeeded) else rows
  }

  fun observeBufferLogs(serverId: Long, bufferKey: String, limit: Int = 600): Flow<List<ChatLogEntity>> {
    return logDao.observeBufferLogs(serverId, bufferKey.lowercase(Locale.ROOT), limit)
      .map(::restoreLegacyListIfNeeded)
  }

  fun searchLogs(query: String, serverId: Long?, bufferKey: String?): Flow<List<ChatLogEntity>> {
    return logDao.searchLogs(
      query = query.trim(),
      serverId = serverId,
      bufferKey = bufferKey?.lowercase(Locale.ROOT)
    ).map(::restoreLegacyListIfNeeded)
  }

  suspend fun appendLog(log: ChatLogEntity): Long {
    return logDao.insert(log.copy(bufferKey = log.bufferKey.lowercase(Locale.ROOT)))
  }

  suspend fun clearBufferLogs(serverId: Long, bufferKey: String) {
    logDao.deleteBufferLogs(serverId, bufferKey.lowercase(Locale.ROOT))
  }

  suspend fun clearServerLogs(serverId: Long) {
    logDao.deleteServerLogs(serverId)
  }

  suspend fun clearAllLogs() {
    logDao.deleteAllLogs()
  }

  suspend fun getHighlightWordsOnce(): List<String> {
    return highlightDao.getAllOnce().map { it.keyword }
  }

  suspend fun addHighlightWord(keyword: String) {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty()) return
    val existing = highlightDao.getAllOnce()
    if (existing.none { it.keyword.equals(trimmed, ignoreCase = true) }) {
      highlightDao.insert(HighlightWordEntity(keyword = trimmed))
    }
  }

  suspend fun removeHighlightWord(id: Long) {
    highlightDao.deleteById(id)
  }

  suspend fun getIgnoreEntriesOnce(): List<IgnoreEntryEntity> = ignoreDao.getAllOnce()

  /**
   * Adds a new ignore pattern (nick or wildcard hostmask) for [serverId] (or globally if null).
   * Returns true if inserted, false if blank or duplicate.
   */
  suspend fun addIgnoreEntry(pattern: String, serverId: Long?): Boolean {
    val trimmed = pattern.trim()
    if (trimmed.isEmpty()) return false
    val existing = ignoreDao.getAllOnce()
    val duplicate = existing.any {
      it.serverId == serverId && it.pattern.equals(trimmed, ignoreCase = true)
    }
    if (duplicate) return false
    ignoreDao.insert(IgnoreEntryEntity(pattern = trimmed, serverId = serverId))
    return true
  }

  suspend fun removeIgnoreEntry(id: Long) {
    ignoreDao.deleteById(id)
  }

  /**
   * Removes ignore rules matching [pattern] for [serverId] (or global rules matching [pattern]).
   * Returns count of removed entries.
   */
  suspend fun removeIgnoreByPattern(pattern: String, serverId: Long?): Int {
    val trimmed = pattern.trim()
    if (trimmed.isEmpty()) return 0
    val matches = ignoreDao.getAllOnce().filter { entry ->
      entry.pattern.equals(trimmed, ignoreCase = true) &&
        (serverId == null || entry.serverId == serverId || entry.serverId == null)
    }
    for (entry in matches) {
      ignoreDao.deleteById(entry.id)
    }
    return matches.size
  }

  suspend fun savePasteHistory(entry: PasteHistoryEntity): Long {
    return pasteHistoryDao.insert(entry)
  }

  suspend fun updatePasteVisibility(id: Long, isPublic: Boolean) {
    pasteHistoryDao.updateVisibility(id, isPublic)
  }

  suspend fun deletePasteHistory(id: Long) {
    pasteHistoryDao.deleteById(id)
  }

  suspend fun clearPasteHistory() {
    pasteHistoryDao.deleteAll()
  }

  suspend fun buildExportText(serverId: Long, bufferKey: String?): String {
    val server = serverDao.getById(serverId)
    val logs = restoreLegacyListIfNeeded(
      if (bufferKey != null) {
        logDao.getBufferLogsForExport(serverId, bufferKey.lowercase(Locale.ROOT))
      } else {
        logDao.getServerLogsForExport(serverId)
      }
    )
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    val sb = StringBuilder()
    sb.appendLine("# 2600net IRC ${AppVersionInfo.displayVersion} Log Export")
    sb.appendLine("# Network: ${server?.name ?: "Server #$serverId"} (${server?.host ?: ""}:${server?.port ?: ""})")
    if (bufferKey != null) {
      sb.appendLine("# Buffer: $bufferKey")
    }
    sb.appendLine("# Exported: ${formatter.format(Date())}")
    sb.appendLine("# Lines: ${logs.size}")
    sb.appendLine()
    for (entry in logs) {
      val ts = formatter.format(Date(entry.timestamp))
      val prefix = if (bufferKey == null) "[${entry.bufferDisplayName}] " else ""
      val type = MessageType.fromString(entry.messageType)
      val formattedLine = when (type) {
        MessageType.PRIVMSG -> "[$ts] $prefix<${entry.senderNick}> ${entry.plainContent}"
        MessageType.ACTION -> "[$ts] $prefix* ${entry.senderNick} ${entry.plainContent}"
        MessageType.NOTICE -> "[$ts] $prefix-${entry.senderNick}- ${entry.plainContent}"
        MessageType.JOIN -> "[$ts] $prefix--> ${entry.plainContent}"
        MessageType.PART, MessageType.QUIT -> "[$ts] $prefix<-- ${entry.plainContent}"
        MessageType.ERROR -> "[$ts] $prefix[ERR] ${entry.plainContent}"
        else -> "[$ts] $prefix*** ${entry.plainContent}"
      }
      sb.appendLine(formattedLine)
    }
    return sb.toString()
  }

  suspend fun exportPortableBackup(
    settings: AppSettings,
    includePasswords: Boolean,
    includeChatLogs: Boolean = false,
    passphrase: CharArray
  ): Pair<String, BackupSummary> {
    val servers = getAllServersOnce()
    val channelPrefs = channelPrefDao.getAllOnce()
    val highlights = highlightDao.getAllOnce()
    val ignores = ignoreDao.getAllOnce()
    val exportLogs = if (includeChatLogs) {
      restoreLegacyListIfNeeded(logDao.getAllLogsForBackup())
    } else {
      emptyList()
    }

    val payload = ConfigBackupManager.buildPayload(
      servers = servers,
      channelPrefs = channelPrefs,
      highlightWords = highlights,
      ignoreEntries = ignores,
      settings = settings,
      includePasswords = includePasswords,
      includeChatLogs = includeChatLogs,
      chatLogs = exportLogs
    )
    val envelope = ConfigBackupManager.encryptBackup(payload, passphrase)
    val summary = BackupSummary(
      serverCount = payload.servers.size,
      passwordsIncluded = payload.passwordsIncluded,
      highlightCount = payload.highlightWords.size,
      ignoreCount = payload.ignoreEntries.size,
      channelPrefCount = payload.channelPrefs.size,
      logsIncluded = payload.logsIncluded,
      chatLogCount = payload.chatLogs.size
    )
    return envelope to summary
  }

  suspend fun importPortableBackup(
    envelopeJson: String,
    passphrase: CharArray,
    mode: BackupImportMode,
    onApplySettings: suspend (AppSettings) -> Unit
  ): BackupSummary {
    val payload = ConfigBackupManager.decryptBackup(envelopeJson, passphrase)

    if (mode == BackupImportMode.REPLACE) {
      serverDao.deleteAll()
      channelPrefDao.deleteAll()
      highlightDao.deleteAll()
      ignoreDao.deleteAll()
      if (payload.logsIncluded) {
        logDao.deleteAllLogs()
      }
    }

    val existingByKey = if (mode == BackupImportMode.MERGE) {
      getAllServersOnce().associateBy { ConfigBackupManager.serverMatchKey(it.host, it.port, it.name) }
    } else {
      emptyMap()
    }

    val importedServerIds = HashMap<Int, Long>(payload.servers.size)
    payload.servers.forEachIndexed { index, rec ->
      val key = ConfigBackupManager.serverMatchKey(rec.host, rec.port, rec.name)
      val existing = existingByKey[key]
      val effectiveServerPassword = when {
        payload.passwordsIncluded -> rec.serverPassword
        existing != null -> existing.serverPassword
        else -> ""
      }
      val effectiveAuthPassword = when {
        payload.passwordsIncluded -> rec.authPassword
        existing != null -> existing.authPassword
        else -> ""
      }
      val entity = ServerProfileEntity(
        id = existing?.id ?: 0L,
        name = rec.name,
        host = rec.host,
        port = rec.port,
        useSsl = rec.useSsl,
        pinnedCertSha256 = rec.pinnedCertSha256,
        nickname = rec.nickname,
        altNickname = rec.altNickname.ifBlank { "${rec.nickname}_" },
        username = rec.username.ifBlank { rec.nickname },
        realName = rec.realName.ifBlank { "2600net IRC User" },
        serverPassword = effectiveServerPassword,
        authType = rec.authType,
        authUsername = rec.authUsername,
        authPassword = effectiveAuthPassword,
        autoJoinChannels = rec.autoJoinChannels,
        autoConnect = rec.autoConnect,
        loggingEnabled = rec.loggingEnabled,
        customQuitMessage = rec.customQuitMessage,
        customPartMessage = rec.customPartMessage,
        customAwayMessage = rec.customAwayMessage,
        createdAt = existing?.createdAt ?: System.currentTimeMillis()
      )
      val savedId = saveServer(entity)
      importedServerIds[index] = savedId
    }

    for (pref in payload.channelPrefs) {
      val serverId = importedServerIds[pref.serverIndex] ?: continue
      val existingPref = channelPrefDao.getPref(serverId, pref.bufferKey)
      channelPrefDao.upsert(
        existingPref?.copy(
          displayName = pref.displayName,
          isMuted = pref.isMuted,
          loggingOverride = pref.loggingOverride
        ) ?: ChannelPrefEntity(
          serverId = serverId,
          bufferKey = pref.bufferKey,
          displayName = pref.displayName,
          isMuted = pref.isMuted,
          loggingOverride = pref.loggingOverride
        )
      )
    }

    for (keyword in payload.highlightWords) {
      addHighlightWord(keyword)
    }

    for (ignore in payload.ignoreEntries) {
      val mappedServerId = ignore.serverIndex?.let { importedServerIds[it] }
      if (ignore.serverIndex != null && mappedServerId == null) continue
      addIgnoreEntry(ignore.pattern, mappedServerId)
    }

    var importedLogCount = 0
    if (payload.logsIncluded && payload.chatLogs.isNotEmpty()) {
      val existingDedupeKeys = if (mode == BackupImportMode.MERGE) {
        restoreLegacyListIfNeeded(logDao.getAllLogsForBackup())
          .map { logDedupeKey(it.serverId, it.bufferKey, it.timestamp, it.senderNick, it.messageType, it.plainContent) }
          .toHashSet()
      } else {
        HashSet()
      }

      val toInsert = ArrayList<ChatLogEntity>(250)
      for (rec in payload.chatLogs) {
        val mappedServerId = importedServerIds[rec.serverIndex] ?: continue
        val key = logDedupeKey(
          mappedServerId,
          rec.bufferKey,
          rec.timestamp,
          rec.senderNick,
          rec.messageType,
          rec.plainContent
        )
        if (mode == BackupImportMode.MERGE && !existingDedupeKeys.add(key)) {
          continue
        }
        toInsert.add(
          ChatLogEntity(
            serverId = mappedServerId,
            bufferKey = rec.bufferKey,
            bufferDisplayName = rec.bufferDisplayName,
            timestamp = rec.timestamp,
            senderNick = rec.senderNick,
            messageType = rec.messageType,
            rawContent = rec.rawContent,
            plainContent = rec.plainContent,
            isHighlight = rec.isHighlight,
            isOutgoing = rec.isOutgoing
          )
        )
        importedLogCount++
        if (toInsert.size >= 250) {
          logDao.insertAll(toInsert)
          toInsert.clear()
        }
      }
      if (toInsert.isNotEmpty()) {
        logDao.insertAll(toInsert)
      }
    }

    onApplySettings(payload.settings)

    return BackupSummary(
      serverCount = payload.servers.size,
      passwordsIncluded = payload.passwordsIncluded,
      highlightCount = payload.highlightWords.size,
      ignoreCount = payload.ignoreEntries.size,
      channelPrefCount = payload.channelPrefs.size,
      logsIncluded = payload.logsIncluded,
      chatLogCount = importedLogCount
    )
  }

  private fun logDedupeKey(
    serverId: Long,
    bufferKey: String,
    timestamp: Long,
    senderNick: String,
    messageType: String,
    plainContent: String
  ): String = "$serverId|$bufferKey|$timestamp|$messageType|$senderNick|$plainContent"
}
