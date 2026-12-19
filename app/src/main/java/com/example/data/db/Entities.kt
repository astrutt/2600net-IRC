package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AuthType(val displayLabel: String) {
  NONE("None"),
  SASL_PLAIN("SASL PLAIN"),
  NICKSERV("NickServ Identify");

  companion object {
    fun fromString(value: String): AuthType =
      entries.firstOrNull { it.name == value } ?: NONE
  }
}

enum class MessageType {
  PRIVMSG,
  ACTION,
  NOTICE,
  JOIN,
  PART,
  QUIT,
  NICK,
  TOPIC,
  MODE,
  SYSTEM,
  ERROR;

  companion object {
    fun fromString(value: String): MessageType =
      entries.firstOrNull { it.name == value } ?: SYSTEM
  }
}

@Entity(tableName = "server_profiles")
data class ServerProfileEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val host: String,
  val port: Int = 6697,
  val useSsl: Boolean = true,
  val pinnedCertSha256: String = "",
  val nickname: String,
  val altNickname: String,
  val username: String,
  val realName: String,
  val serverPassword: String = "",
  val authType: String = AuthType.NONE.name,
  val authUsername: String = "",
  val authPassword: String = "",
  val autoJoinChannels: String = "",
  val autoConnect: Boolean = false,
  val loggingEnabled: Boolean = false,
  val customQuitMessage: String = "",
  val customPartMessage: String = "",
  val customAwayMessage: String = "",
  val createdAt: Long = System.currentTimeMillis()
) {
  val hasPinnedCert: Boolean
    get() = pinnedCertSha256.isNotBlank()
  fun parsedAutoJoinChannels(): List<Pair<String, String?>> {
    return autoJoinChannels
      .split(",", "\n")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .map { entry ->
        val parts = entry.split(Regex("\\s+"), limit = 2)
        val rawChan = parts[0]
        val chan = normalizeChannelName(rawChan)
        val key = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        chan to key
      }
  }

  fun autoJoinChannelKeys(): Set<String> =
    parsedAutoJoinChannels().mapTo(mutableSetOf()) { (chan, _) -> chan.lowercase(java.util.Locale.ROOT) }

  fun isAutoJoinChannel(channelName: String): Boolean {
    val normalized = normalizeChannelName(channelName)
    if (normalized.isEmpty()) return false
    return normalized.lowercase(java.util.Locale.ROOT) in autoJoinChannelKeys()
  }

  fun withToggledAutoJoinChannel(channelName: String): Pair<ServerProfileEntity, Boolean> {
    val normalized = normalizeChannelName(channelName)
    if (normalized.isEmpty()) return this to false
    val targetKey = normalized.lowercase(java.util.Locale.ROOT)
    val existing = parsedAutoJoinChannels()
    val alreadySaved = existing.any { (chan, _) -> chan.lowercase(java.util.Locale.ROOT) == targetKey }
    val updatedEntries = if (alreadySaved) {
      existing.filterNot { (chan, _) -> chan.lowercase(java.util.Locale.ROOT) == targetKey }
    } else {
      existing + (normalized to null)
    }
    val serialized = updatedEntries.joinToString(", ") { (chan, key) ->
      if (key.isNullOrBlank()) chan else "$chan $key"
    }
    return copy(autoJoinChannels = serialized) to !alreadySaved
  }

  companion object {
    fun normalizeChannelName(raw: String): String {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return ""
      val token = trimmed.split(Regex("\\s+"), limit = 2).first()
      return if (token.startsWith("#") || token.startsWith("&")) token else "#$token"
    }
  }
}

@Entity(
  tableName = "channel_prefs",
  primaryKeys = ["serverId", "bufferKey"]
)
data class ChannelPrefEntity(
  val serverId: Long,
  val bufferKey: String,
  val displayName: String,
  val isMuted: Boolean = false,
  val loggingOverride: Int = 0,
  val lastTopic: String = "",
  val lastReadTimestamp: Long = 0L
)

@Entity(
  tableName = "chat_logs",
  indices = [
    Index(value = ["serverId", "bufferKey", "timestamp"]),
    Index(value = ["timestamp"])
  ]
)
data class ChatLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val serverId: Long,
  val bufferKey: String,
  val bufferDisplayName: String,
  val timestamp: Long = System.currentTimeMillis(),
  val senderNick: String = "",
  val messageType: String = MessageType.SYSTEM.name,
  val rawContent: String,
  val plainContent: String,
  val isHighlight: Boolean = false,
  val isOutgoing: Boolean = false
)

@Entity(tableName = "highlight_words")
data class HighlightWordEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val keyword: String
)

@Entity(
  tableName = "ignore_entries",
  indices = [Index(value = ["serverId"])]
)
data class IgnoreEntryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val pattern: String,
  val serverId: Long? = null,
  val createdAt: Long = System.currentTimeMillis()
)

enum class PasteKind(val badgeLabel: String) {
  TEXT("TEXT"),
  IMAGE("IMG"),
  VIDEO("VID"),
  GIF("GIF"),
  FILE("FILE");

  companion object {
    fun fromString(value: String): PasteKind =
      entries.firstOrNull { it.name == value } ?: FILE
  }
}

@Entity(
  tableName = "paste_history",
  indices = [Index(value = ["createdAt"])]
)
data class PasteHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val url: String,
  val slug: String,
  val deleteToken: String? = null,
  val kind: String = PasteKind.TEXT.name,
  val label: String,
  val description: String = "",
  val mimeType: String = "text/plain",
  val sizeBytes: Long = 0L,
  val language: String = "",
  val isPublic: Boolean = false,
  val isDeadDrop: Boolean = false,
  val expiresAt: String = "",
  val createdAt: Long = System.currentTimeMillis()
)

data class LoggedBufferSummary(
  val serverId: Long,
  val bufferKey: String,
  val bufferDisplayName: String,
  val messageCount: Int,
  val lastTimestamp: Long
)
