package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerProfileDao {
  @Query("SELECT * FROM server_profiles ORDER BY id ASC")
  fun observeAll(): Flow<List<ServerProfileEntity>>

  @Query("SELECT * FROM server_profiles ORDER BY id ASC")
  suspend fun getAllOnce(): List<ServerProfileEntity>

  @Query("SELECT * FROM server_profiles WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): ServerProfileEntity?

  @Query("SELECT COUNT(*) FROM server_profiles")
  suspend fun count(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(profile: ServerProfileEntity): Long

  @Update
  suspend fun update(profile: ServerProfileEntity)

  @Query("DELETE FROM server_profiles WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM server_profiles")
  suspend fun deleteAll()
}

@Dao
interface ChannelPrefDao {
  @Query("SELECT * FROM channel_prefs")
  fun observeAll(): Flow<List<ChannelPrefEntity>>

  @Query("SELECT * FROM channel_prefs")
  suspend fun getAllOnce(): List<ChannelPrefEntity>

  @Query("SELECT * FROM channel_prefs WHERE serverId = :serverId")
  fun observeForServer(serverId: Long): Flow<List<ChannelPrefEntity>>

  @Query("SELECT * FROM channel_prefs WHERE serverId = :serverId AND bufferKey = :bufferKey LIMIT 1")
  suspend fun getPref(serverId: Long, bufferKey: String): ChannelPrefEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(pref: ChannelPrefEntity)

  @Query("DELETE FROM channel_prefs WHERE serverId = :serverId")
  suspend fun deleteForServer(serverId: Long)

  @Query("DELETE FROM channel_prefs")
  suspend fun deleteAll()
}

@Dao
interface ChatLogDao {
  @Query(
    """
    SELECT * FROM (
      SELECT * FROM chat_logs
      WHERE serverId = :serverId AND bufferKey = :bufferKey
      ORDER BY timestamp DESC, id DESC
      LIMIT :limit
    ) ORDER BY timestamp ASC, id ASC
    """
  )
  fun observeBufferLogs(
    serverId: Long,
    bufferKey: String,
    limit: Int = 600
  ): Flow<List<ChatLogEntity>>

  @Query(
    """
    SELECT * FROM chat_logs
    WHERE serverId = :serverId AND bufferKey = :bufferKey
    ORDER BY timestamp ASC, id ASC
    """
  )
  suspend fun getBufferLogsForExport(serverId: Long, bufferKey: String): List<ChatLogEntity>

  @Query(
    """
    SELECT * FROM chat_logs
    WHERE serverId = :serverId
    ORDER BY timestamp ASC, id ASC
    """
  )
  suspend fun getServerLogsForExport(serverId: Long): List<ChatLogEntity>

  @Query(
    """
    SELECT * FROM chat_logs
    WHERE (:serverId IS NULL OR serverId = :serverId)
      AND (:bufferKey IS NULL OR bufferKey = :bufferKey)
      AND (
        :query = ''
        OR plainContent LIKE '%' || :query || '%'
        OR senderNick LIKE '%' || :query || '%'
        OR bufferDisplayName LIKE '%' || :query || '%'
      )
    ORDER BY timestamp DESC, id DESC
    LIMIT :limit
    """
  )
  fun searchLogs(
    query: String,
    serverId: Long?,
    bufferKey: String?,
    limit: Int = 500
  ): Flow<List<ChatLogEntity>>

  @Query("SELECT * FROM chat_logs ORDER BY timestamp ASC, id ASC")
  suspend fun getAllLogsForBackup(): List<ChatLogEntity>

  @Query(
    """
    SELECT * FROM chat_logs
    WHERE id > :afterId
      AND (
        plainContent LIKE :v1Pattern OR plainContent LIKE :v2Pattern
        OR rawContent LIKE :v1Pattern OR rawContent LIKE :v2Pattern
        OR senderNick LIKE :v1Pattern OR senderNick LIKE :v2Pattern
      )
    ORDER BY id ASC
    LIMIT :limit
    """
  )
  suspend fun getLegacyEncryptedLogsBatch(
    afterId: Long,
    v1Pattern: String,
    v2Pattern: String,
    limit: Int = 150
  ): List<ChatLogEntity>

  @Query(
    """
    SELECT serverId, bufferKey, MAX(bufferDisplayName) AS bufferDisplayName,
           COUNT(*) AS messageCount, MAX(timestamp) AS lastTimestamp
    FROM chat_logs
    GROUP BY serverId, bufferKey
    ORDER BY lastTimestamp DESC
    """
  )
  fun observeLoggedBuffers(): Flow<List<LoggedBufferSummary>>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insert(log: ChatLogEntity): Long

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAll(logs: List<ChatLogEntity>)

  @Update
  suspend fun updateAll(logs: List<ChatLogEntity>)

  @Query("DELETE FROM chat_logs WHERE serverId = :serverId AND bufferKey = :bufferKey")
  suspend fun deleteBufferLogs(serverId: Long, bufferKey: String)

  @Query("DELETE FROM chat_logs WHERE serverId = :serverId")
  suspend fun deleteServerLogs(serverId: Long)

  @Query("DELETE FROM chat_logs")
  suspend fun deleteAllLogs()
}

@Dao
interface HighlightWordDao {
  @Query("SELECT * FROM highlight_words ORDER BY keyword COLLATE NOCASE ASC")
  fun observeAll(): Flow<List<HighlightWordEntity>>

  @Query("SELECT * FROM highlight_words")
  suspend fun getAllOnce(): List<HighlightWordEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(word: HighlightWordEntity): Long

  @Query("DELETE FROM highlight_words WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM highlight_words")
  suspend fun deleteAll()
}

@Dao
interface IgnoreEntryDao {
  @Query("SELECT * FROM ignore_entries ORDER BY CASE WHEN serverId IS NULL THEN 0 ELSE 1 END, pattern COLLATE NOCASE ASC")
  fun observeAll(): Flow<List<IgnoreEntryEntity>>

  @Query("SELECT * FROM ignore_entries")
  suspend fun getAllOnce(): List<IgnoreEntryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entry: IgnoreEntryEntity): Long

  @Query("DELETE FROM ignore_entries WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM ignore_entries WHERE serverId = :serverId")
  suspend fun deleteForServer(serverId: Long)

  @Query("DELETE FROM ignore_entries")
  suspend fun deleteAll()
}

@Dao
interface PasteHistoryDao {
  @Query("SELECT * FROM paste_history ORDER BY createdAt DESC, id DESC LIMIT 100")
  fun observeAll(): Flow<List<PasteHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entry: PasteHistoryEntity): Long

  @Query("UPDATE paste_history SET isPublic = :isPublic WHERE id = :id")
  suspend fun updateVisibility(id: Long, isPublic: Boolean)

  @Query("DELETE FROM paste_history WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM paste_history")
  suspend fun deleteAll()
}
