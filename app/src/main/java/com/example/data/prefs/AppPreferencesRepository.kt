package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.AppVersionInfo
import com.example.ui.theme.AppThemeId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.scuttleDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "scuttle_irc_prefs"
)

data class AppSettings(
  val themeId: AppThemeId = AppThemeId.OBSIDIAN,
  val chatFontSizeSp: Int = 13,
  val showTimestamps: Boolean = true,
  val use24HourClock: Boolean = true,
  val showSeconds: Boolean = false,
  val showUserModeSymbols: Boolean = false,
  val colorizeNicknames: Boolean = true,
  val showJoinPartEvents: Boolean = true,
  val collapseJoinPartEvents: Boolean = false,
  val suggestNicknamesAsYouType: Boolean = true,
  val routeNoticesToActiveBuffer: Boolean = false,
  val renderMircColors: Boolean = true,
  val closeKeyboardOnSend: Boolean = true,
  val sortChannelsAlphabetically: Boolean = true,
  val sortAutoJoinChannelsFirst: Boolean = false,
  val notifyOnMentions: Boolean = true,
  val notifyOnDisconnect: Boolean = true,
  val defaultQuitMessage: String = "2600net IRC — Leaving the network",
  val defaultPartMessage: String = "Leaving channel",
  val defaultAwayMessage: String = "Away from keyboard",
  val ctcpStealthMode: Boolean = false,
  val ctcpFloodProtection: Boolean = true,
  val ctcpVersionReply: String = AppVersionInfo.defaultCtcpVersionReply,
  val ctcpUserInfoReply: String = "2600net IRC User"
)

class AppPreferencesRepository(private val context: Context) {
  private object Keys {
    val APP_THEME_ID = stringPreferencesKey("app_theme_id")
    val CHAT_FONT_SIZE_SP = intPreferencesKey("chat_font_size_sp")
    val SHOW_TIMESTAMPS = booleanPreferencesKey("show_timestamps")
    val USE_24_HOUR_CLOCK = booleanPreferencesKey("use_24_hour_clock")
    val SHOW_SECONDS = booleanPreferencesKey("show_seconds")
    val SHOW_USER_MODE_SYMBOLS = booleanPreferencesKey("show_user_mode_symbols")
    val COLORIZE_NICKNAMES = booleanPreferencesKey("colorize_nicknames")
    val SHOW_JOIN_PART = booleanPreferencesKey("show_join_part")
    val COLLAPSE_JOIN_PART = booleanPreferencesKey("collapse_join_part")
    val SUGGEST_NICKNAMES = booleanPreferencesKey("suggest_nicknames")
    val ROUTE_NOTICES_TO_ACTIVE = booleanPreferencesKey("route_notices_to_active")
    val RENDER_MIRC_COLORS = booleanPreferencesKey("render_mirc_colors")
    val CLOSE_KEYBOARD_ON_SEND = booleanPreferencesKey("close_keyboard_on_send")
    val SORT_CHANNELS_ALPHA = booleanPreferencesKey("sort_channels_alphabetically")
    val SORT_AUTO_JOIN_FIRST = booleanPreferencesKey("sort_auto_join_first")
    val NOTIFY_MENTIONS = booleanPreferencesKey("notify_mentions")
    val NOTIFY_DISCONNECT = booleanPreferencesKey("notify_disconnect")
    val DEFAULT_QUIT_MSG = stringPreferencesKey("default_quit_msg")
    val DEFAULT_PART_MSG = stringPreferencesKey("default_part_msg")
    val DEFAULT_AWAY_MSG = stringPreferencesKey("default_away_msg")
    val CTCP_STEALTH_MODE = booleanPreferencesKey("ctcp_stealth_mode")
    val CTCP_FLOOD_PROTECTION = booleanPreferencesKey("ctcp_flood_protection")
    val CTCP_VERSION_REPLY = stringPreferencesKey("ctcp_version_reply")
    val CTCP_USERINFO_REPLY = stringPreferencesKey("ctcp_userinfo_reply")
    val COLLAPSED_SERVER_IDS = stringSetPreferencesKey("collapsed_server_ids")
    val COLLAPSED_CHANNEL_GROUP_SERVER_IDS = stringSetPreferencesKey("collapsed_channel_group_server_ids")
    val PASTE_LAST_PUBLIC = booleanPreferencesKey("paste_last_public")
    val PASTE_LAST_DEAD_DROP = booleanPreferencesKey("paste_last_dead_drop")
  }

  val settingsFlow: Flow<AppSettings> = context.scuttleDataStore.data.map { prefs ->
    AppSettings(
      themeId = AppThemeId.fromStorageKey(prefs[Keys.APP_THEME_ID]),
      chatFontSizeSp = (prefs[Keys.CHAT_FONT_SIZE_SP] ?: 13).coerceIn(10, 20),
      showTimestamps = prefs[Keys.SHOW_TIMESTAMPS] ?: true,
      use24HourClock = prefs[Keys.USE_24_HOUR_CLOCK] ?: true,
      showSeconds = prefs[Keys.SHOW_SECONDS] ?: false,
      showUserModeSymbols = prefs[Keys.SHOW_USER_MODE_SYMBOLS] ?: false,
      colorizeNicknames = prefs[Keys.COLORIZE_NICKNAMES] ?: true,
      showJoinPartEvents = prefs[Keys.SHOW_JOIN_PART] ?: true,
      collapseJoinPartEvents = prefs[Keys.COLLAPSE_JOIN_PART] ?: false,
      suggestNicknamesAsYouType = prefs[Keys.SUGGEST_NICKNAMES] ?: true,
      routeNoticesToActiveBuffer = prefs[Keys.ROUTE_NOTICES_TO_ACTIVE] ?: false,
      renderMircColors = prefs[Keys.RENDER_MIRC_COLORS] ?: true,
      closeKeyboardOnSend = prefs[Keys.CLOSE_KEYBOARD_ON_SEND] ?: true,
      sortChannelsAlphabetically = prefs[Keys.SORT_CHANNELS_ALPHA] ?: true,
      sortAutoJoinChannelsFirst = prefs[Keys.SORT_AUTO_JOIN_FIRST] ?: false,
      notifyOnMentions = prefs[Keys.NOTIFY_MENTIONS] ?: true,
      notifyOnDisconnect = prefs[Keys.NOTIFY_DISCONNECT] ?: true,
      defaultQuitMessage = prefs[Keys.DEFAULT_QUIT_MSG] ?: "2600net IRC — Leaving the network",
      defaultPartMessage = prefs[Keys.DEFAULT_PART_MSG] ?: "Leaving channel",
      defaultAwayMessage = prefs[Keys.DEFAULT_AWAY_MSG] ?: "Away from keyboard",
      ctcpStealthMode = prefs[Keys.CTCP_STEALTH_MODE] ?: false,
      ctcpFloodProtection = prefs[Keys.CTCP_FLOOD_PROTECTION] ?: true,
      ctcpVersionReply = AppVersionInfo.resolveCtcpVersionReply(prefs[Keys.CTCP_VERSION_REPLY]),
      ctcpUserInfoReply = prefs[Keys.CTCP_USERINFO_REPLY] ?: "2600net IRC User"
    )
  }

  val collapsedServerIdsFlow: Flow<Set<Long>> = context.scuttleDataStore.data.map { prefs ->
    prefs[Keys.COLLAPSED_SERVER_IDS].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
  }

  val collapsedChannelGroupServerIdsFlow: Flow<Set<Long>> = context.scuttleDataStore.data.map { prefs ->
    prefs[Keys.COLLAPSED_CHANNEL_GROUP_SERVER_IDS].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
  }

  val pasteLastPublicFlow: Flow<Boolean> = context.scuttleDataStore.data.map { prefs ->
    prefs[Keys.PASTE_LAST_PUBLIC] ?: false
  }

  val pasteLastDeadDropFlow: Flow<Boolean> = context.scuttleDataStore.data.map { prefs ->
    prefs[Keys.PASTE_LAST_DEAD_DROP] ?: false
  }

  suspend fun setPasteLastPublic(isPublic: Boolean) {
    context.scuttleDataStore.edit { it[Keys.PASTE_LAST_PUBLIC] = isPublic }
  }

  suspend fun setPasteLastDeadDrop(deadDrop: Boolean) {
    context.scuttleDataStore.edit { it[Keys.PASTE_LAST_DEAD_DROP] = deadDrop }
  }

  suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

  suspend fun toggleServerCollapsed(serverId: Long) {
    context.scuttleDataStore.edit { prefs ->
      val current = prefs[Keys.COLLAPSED_SERVER_IDS].orEmpty().toMutableSet()
      val key = serverId.toString()
      if (!current.add(key)) current.remove(key)
      prefs[Keys.COLLAPSED_SERVER_IDS] = current
    }
  }

  suspend fun toggleChannelGroupCollapsed(serverId: Long) {
    context.scuttleDataStore.edit { prefs ->
      val current = prefs[Keys.COLLAPSED_CHANNEL_GROUP_SERVER_IDS].orEmpty().toMutableSet()
      val key = serverId.toString()
      if (!current.add(key)) current.remove(key)
      prefs[Keys.COLLAPSED_CHANNEL_GROUP_SERVER_IDS] = current
    }
  }

  suspend fun setAppTheme(themeId: AppThemeId) {
    context.scuttleDataStore.edit { it[Keys.APP_THEME_ID] = themeId.name }
  }

  suspend fun setChatFontSize(sizeSp: Int) {
    context.scuttleDataStore.edit { it[Keys.CHAT_FONT_SIZE_SP] = sizeSp.coerceIn(10, 20) }
  }

  suspend fun setShowTimestamps(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_TIMESTAMPS] = enabled }
  }

  suspend fun setUse24HourClock(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.USE_24_HOUR_CLOCK] = enabled }
  }

  suspend fun setShowSeconds(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_SECONDS] = enabled }
  }

  suspend fun setShowUserModeSymbols(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_USER_MODE_SYMBOLS] = enabled }
  }

  suspend fun setColorizeNicknames(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.COLORIZE_NICKNAMES] = enabled }
  }

  suspend fun setShowJoinPartEvents(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_JOIN_PART] = enabled }
  }

  suspend fun setCollapseJoinPartEvents(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.COLLAPSE_JOIN_PART] = enabled }
  }

  suspend fun setSuggestNicknamesAsYouType(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SUGGEST_NICKNAMES] = enabled }
  }

  suspend fun setRouteNoticesToActiveBuffer(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.ROUTE_NOTICES_TO_ACTIVE] = enabled }
  }

  suspend fun setRenderMircColors(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.RENDER_MIRC_COLORS] = enabled }
  }

  suspend fun setCloseKeyboardOnSend(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.CLOSE_KEYBOARD_ON_SEND] = enabled }
  }

  suspend fun setSortChannelsAlphabetically(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SORT_CHANNELS_ALPHA] = enabled }
  }

  suspend fun setSortAutoJoinChannelsFirst(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SORT_AUTO_JOIN_FIRST] = enabled }
  }

  suspend fun setNotifyOnMentions(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.NOTIFY_MENTIONS] = enabled }
  }

  suspend fun setNotifyOnDisconnect(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.NOTIFY_DISCONNECT] = enabled }
  }

  suspend fun setDefaultMessages(quit: String, part: String, away: String) {
    context.scuttleDataStore.edit {
      it[Keys.DEFAULT_QUIT_MSG] = quit.ifBlank { "2600net IRC — Leaving the network" }
      it[Keys.DEFAULT_PART_MSG] = part.ifBlank { "Leaving channel" }
      it[Keys.DEFAULT_AWAY_MSG] = away.ifBlank { "Away from keyboard" }
    }
  }

  suspend fun setCtcpStealthMode(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.CTCP_STEALTH_MODE] = enabled }
  }

  suspend fun setCtcpFloodProtection(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.CTCP_FLOOD_PROTECTION] = enabled }
  }

  suspend fun setCtcpIdentityReplies(versionReply: String, userInfoReply: String) {
    context.scuttleDataStore.edit {
      if (AppVersionInfo.isDefaultCtcpVersionReply(versionReply)) {
        it.remove(Keys.CTCP_VERSION_REPLY)
      } else {
        it[Keys.CTCP_VERSION_REPLY] = versionReply.trim()
      }
      it[Keys.CTCP_USERINFO_REPLY] = userInfoReply.trim().ifBlank { "2600net IRC User" }
    }
  }

  suspend fun applySettings(settings: AppSettings) {
    context.scuttleDataStore.edit {
      it[Keys.APP_THEME_ID] = settings.themeId.name
      it[Keys.CHAT_FONT_SIZE_SP] = settings.chatFontSizeSp.coerceIn(10, 20)
      it[Keys.SHOW_TIMESTAMPS] = settings.showTimestamps
      it[Keys.USE_24_HOUR_CLOCK] = settings.use24HourClock
      it[Keys.SHOW_SECONDS] = settings.showSeconds
      it[Keys.SHOW_USER_MODE_SYMBOLS] = settings.showUserModeSymbols
      it[Keys.COLORIZE_NICKNAMES] = settings.colorizeNicknames
      it[Keys.SHOW_JOIN_PART] = settings.showJoinPartEvents
      it[Keys.COLLAPSE_JOIN_PART] = settings.collapseJoinPartEvents
      it[Keys.SUGGEST_NICKNAMES] = settings.suggestNicknamesAsYouType
      it[Keys.ROUTE_NOTICES_TO_ACTIVE] = settings.routeNoticesToActiveBuffer
      it[Keys.RENDER_MIRC_COLORS] = settings.renderMircColors
      it[Keys.CLOSE_KEYBOARD_ON_SEND] = settings.closeKeyboardOnSend
      it[Keys.SORT_CHANNELS_ALPHA] = settings.sortChannelsAlphabetically
      it[Keys.SORT_AUTO_JOIN_FIRST] = settings.sortAutoJoinChannelsFirst
      it[Keys.NOTIFY_MENTIONS] = settings.notifyOnMentions
      it[Keys.NOTIFY_DISCONNECT] = settings.notifyOnDisconnect
      it[Keys.DEFAULT_QUIT_MSG] = settings.defaultQuitMessage.ifBlank { "2600net IRC — Leaving the network" }
      it[Keys.DEFAULT_PART_MSG] = settings.defaultPartMessage.ifBlank { "Leaving channel" }
      it[Keys.DEFAULT_AWAY_MSG] = settings.defaultAwayMessage.ifBlank { "Away from keyboard" }
      it[Keys.CTCP_STEALTH_MODE] = settings.ctcpStealthMode
      it[Keys.CTCP_FLOOD_PROTECTION] = settings.ctcpFloodProtection
      if (AppVersionInfo.isDefaultCtcpVersionReply(settings.ctcpVersionReply)) {
        it.remove(Keys.CTCP_VERSION_REPLY)
      } else {
        it[Keys.CTCP_VERSION_REPLY] = settings.ctcpVersionReply.trim()
      }
      it[Keys.CTCP_USERINFO_REPLY] = settings.ctcpUserInfoReply.trim().ifBlank { "2600net IRC User" }
    }
  }
}
