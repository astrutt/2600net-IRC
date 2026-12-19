package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    ServerProfileEntity::class,
    ChannelPrefEntity::class,
    ChatLogEntity::class,
    HighlightWordEntity::class,
    IgnoreEntryEntity::class,
    PasteHistoryEntity::class
  ],
  version = 7,
  exportSchema = false
)
abstract class ScuttleDatabase : RoomDatabase() {
  abstract fun serverProfileDao(): ServerProfileDao
  abstract fun channelPrefDao(): ChannelPrefDao
  abstract fun chatLogDao(): ChatLogDao
  abstract fun highlightWordDao(): HighlightWordDao
  abstract fun ignoreEntryDao(): IgnoreEntryDao
  abstract fun pasteHistoryDao(): PasteHistoryDao

  companion object {
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `ignore_entries` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `pattern` TEXT NOT NULL,
            `serverId` INTEGER,
            `createdAt` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ignore_entries_serverId` ON `ignore_entries` (`serverId`)")
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `paste_history` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `url` TEXT NOT NULL,
            `slug` TEXT NOT NULL,
            `deleteToken` TEXT,
            `kind` TEXT NOT NULL,
            `label` TEXT NOT NULL,
            `mimeType` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,
            `language` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_paste_history_createdAt` ON `paste_history` (`createdAt`)")
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          "ALTER TABLE `paste_history` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''"
        )
      }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          "ALTER TABLE `server_profiles` ADD COLUMN `loggingEnabled` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
          "ALTER TABLE `channel_prefs` ADD COLUMN `loggingOverride` INTEGER NOT NULL DEFAULT 0"
        )
      }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `server_profiles_new` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `name` TEXT NOT NULL,
            `host` TEXT NOT NULL,
            `port` INTEGER NOT NULL,
            `useSsl` INTEGER NOT NULL,
            `pinnedCertSha256` TEXT NOT NULL,
            `nickname` TEXT NOT NULL,
            `altNickname` TEXT NOT NULL,
            `username` TEXT NOT NULL,
            `realName` TEXT NOT NULL,
            `serverPassword` TEXT NOT NULL,
            `authType` TEXT NOT NULL,
            `authUsername` TEXT NOT NULL,
            `authPassword` TEXT NOT NULL,
            `autoJoinChannels` TEXT NOT NULL,
            `autoConnect` INTEGER NOT NULL,
            `loggingEnabled` INTEGER NOT NULL,
            `customQuitMessage` TEXT NOT NULL,
            `customPartMessage` TEXT NOT NULL,
            `customAwayMessage` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          INSERT INTO `server_profiles_new` (
            `id`, `name`, `host`, `port`, `useSsl`, `pinnedCertSha256`,
            `nickname`, `altNickname`, `username`, `realName`,
            `serverPassword`, `authType`, `authUsername`, `authPassword`,
            `autoJoinChannels`, `autoConnect`, `loggingEnabled`,
            `customQuitMessage`, `customPartMessage`, `customAwayMessage`, `createdAt`
          )
          SELECT
            `id`, `name`, `host`, `port`, `useSsl`, '',
            `nickname`, `altNickname`, `username`, `realName`,
            `serverPassword`, `authType`, `authUsername`, `authPassword`,
            `autoJoinChannels`, `autoConnect`, `loggingEnabled`,
            `customQuitMessage`, `customPartMessage`, `customAwayMessage`, `createdAt`
          FROM `server_profiles`
          """.trimIndent()
        )
        db.execSQL("DROP TABLE `server_profiles`")
        db.execSQL("ALTER TABLE `server_profiles_new` RENAME TO `server_profiles`")
      }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `paste_history` ADD COLUMN `isPublic` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `paste_history` ADD COLUMN `isDeadDrop` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `paste_history` ADD COLUMN `expiresAt` TEXT NOT NULL DEFAULT ''")
      }
    }

    @Volatile
    private var INSTANCE: ScuttleDatabase? = null

    fun getInstance(context: Context): ScuttleDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          ScuttleDatabase::class.java,
          "scuttle_irc.db"
        )
          .addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7
          )
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
