package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
  val showJoinPartEvents: Boolean = true,
  val routeNoticesToActiveBuffer: Boolean = false,
  val renderMircColors: Boolean = true,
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
    val SHOW_JOIN_PART = booleanPreferencesKey("show_join_part")
    val ROUTE_NOTICES_TO_ACTIVE = booleanPreferencesKey("route_notices_to_active")
    val RENDER_MIRC_COLORS = booleanPreferencesKey("render_mirc_colors")
    val NOTIFY_MENTIONS = booleanPreferencesKey("notify_mentions")
    val NOTIFY_DISCONNECT = booleanPreferencesKey("notify_disconnect")
    val DEFAULT_QUIT_MSG = stringPreferencesKey("default_quit_msg")
    val DEFAULT_PART_MSG = stringPreferencesKey("default_part_msg")
    val DEFAULT_AWAY_MSG = stringPreferencesKey("default_away_msg")
    val CTCP_STEALTH_MODE = booleanPreferencesKey("ctcp_stealth_mode")
    val CTCP_FLOOD_PROTECTION = booleanPreferencesKey("ctcp_flood_protection")
    val CTCP_VERSION_REPLY = stringPreferencesKey("ctcp_version_reply")
    val CTCP_USERINFO_REPLY = stringPreferencesKey("ctcp_userinfo_reply")
  }

  val settingsFlow: Flow<AppSettings> = context.scuttleDataStore.data.map { prefs ->
    AppSettings(
      themeId = AppThemeId.fromStorageKey(prefs[Keys.APP_THEME_ID]),
      chatFontSizeSp = (prefs[Keys.CHAT_FONT_SIZE_SP] ?: 13).coerceIn(10, 20),
      showTimestamps = prefs[Keys.SHOW_TIMESTAMPS] ?: true,
      showJoinPartEvents = prefs[Keys.SHOW_JOIN_PART] ?: true,
      routeNoticesToActiveBuffer = prefs[Keys.ROUTE_NOTICES_TO_ACTIVE] ?: false,
      renderMircColors = prefs[Keys.RENDER_MIRC_COLORS] ?: true,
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

  suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

  suspend fun setAppTheme(themeId: AppThemeId) {
    context.scuttleDataStore.edit { it[Keys.APP_THEME_ID] = themeId.name }
  }

  suspend fun setChatFontSize(sizeSp: Int) {
    context.scuttleDataStore.edit { it[Keys.CHAT_FONT_SIZE_SP] = sizeSp.coerceIn(10, 20) }
  }

  suspend fun setShowTimestamps(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_TIMESTAMPS] = enabled }
  }

  suspend fun setShowJoinPartEvents(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.SHOW_JOIN_PART] = enabled }
  }

  suspend fun setRouteNoticesToActiveBuffer(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.ROUTE_NOTICES_TO_ACTIVE] = enabled }
  }

  suspend fun setRenderMircColors(enabled: Boolean) {
    context.scuttleDataStore.edit { it[Keys.RENDER_MIRC_COLORS] = enabled }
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
      it[Keys.SHOW_JOIN_PART] = settings.showJoinPartEvents
      it[Keys.ROUTE_NOTICES_TO_ACTIVE] = settings.routeNoticesToActiveBuffer
      it[Keys.RENDER_MIRC_COLORS] = settings.renderMircColors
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
