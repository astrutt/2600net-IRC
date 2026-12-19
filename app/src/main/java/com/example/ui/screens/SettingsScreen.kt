package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppVersionInfo
import com.example.R
import com.example.data.db.HighlightWordEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.irc.MircFormatting
import com.example.security.BackupImportMode
import com.example.ui.components.BackupOperationState
import com.example.ui.components.ExportEncryptedBackupDialog
import com.example.ui.components.ImportEncryptedBackupDialog
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import com.example.ui.theme.resolveScuttlePalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  settings: AppSettings,
  servers: List<ServerProfileEntity>,
  highlightWords: List<HighlightWordEntity>,
  ignoreEntries: List<IgnoreEntryEntity>,
  totalLoggedLines: Int,
  backupState: BackupOperationState,
  snackbarHostState: SnackbarHostState,
  onNavigateBack: () -> Unit,
  onSetAppTheme: (AppThemeId) -> Unit,
  onSetFontSize: (Int) -> Unit,
  onSetShowTimestamps: (Boolean) -> Unit,
  onSetUse24HourClock: (Boolean) -> Unit,
  onSetShowSeconds: (Boolean) -> Unit,
  onSetShowUserModeSymbols: (Boolean) -> Unit,
  onSetColorizeNicknames: (Boolean) -> Unit,
  onSetShowJoinPart: (Boolean) -> Unit,
  onSetCollapseJoinPart: (Boolean) -> Unit,
  onSetSuggestNicknamesAsYouType: (Boolean) -> Unit,
  onSetRouteNoticesToActiveBuffer: (Boolean) -> Unit,
  onSetRenderMircColors: (Boolean) -> Unit,
  onSetCloseKeyboardOnSend: (Boolean) -> Unit,
  onSetSortChannelsAlphabetically: (Boolean) -> Unit,
  onSetSortAutoJoinChannelsFirst: (Boolean) -> Unit,
  onSetNotifyMentions: (Boolean) -> Unit,
  onSetNotifyDisconnect: (Boolean) -> Unit,
  onAddHighlightWord: (String) -> Unit,
  onRemoveHighlightWord: (Long) -> Unit,
  onAddIgnoreEntry: (pattern: String, serverId: Long?) -> Unit,
  onRemoveIgnoreEntry: (Long) -> Unit,
  onSaveDefaultMessages: (quit: String, part: String, away: String) -> Unit,
  onSetCtcpStealthMode: (Boolean) -> Unit,
  onSetCtcpFloodProtection: (Boolean) -> Unit,
  onSaveCtcpIdentityReplies: (version: String, userInfo: String) -> Unit,
  onExportEncryptedBackup: (
    uri: Uri,
    passphrase: String,
    includePasswords: Boolean,
    includeChatLogs: Boolean,
    onSuccess: () -> Unit
  ) -> Unit,
  onImportEncryptedBackup: (uri: Uri, passphrase: String, mode: BackupImportMode, onSuccess: () -> Unit) -> Unit,
  onClearBackupError: () -> Unit,
  onOpenLogs: () -> Unit
) {
  BackHandler { onNavigateBack() }

  val colors = ScuttleTheme.colors
  val context = LocalContext.current
  val systemInDark = isSystemInDarkTheme()
  val uriHandler = LocalUriHandler.current
  val serverNameMap = remember(servers) { servers.associate { it.id to it.name } }

  var newKeyword by remember { mutableStateOf("") }
  var newIgnorePattern by remember { mutableStateOf("") }
  var selectedIgnoreServerId by remember { mutableStateOf<Long?>(null) }
  var quitDraft by remember(settings.defaultQuitMessage) { mutableStateOf(settings.defaultQuitMessage) }
  var partDraft by remember(settings.defaultPartMessage) { mutableStateOf(settings.defaultPartMessage) }
  var awayDraft by remember(settings.defaultAwayMessage) { mutableStateOf(settings.defaultAwayMessage) }
  var versionDraft by remember(settings.ctcpVersionReply) { mutableStateOf(settings.ctcpVersionReply) }
  var userInfoDraft by remember(settings.ctcpUserInfoReply) { mutableStateOf(settings.ctcpUserInfoReply) }

  var showExportDialog by remember { mutableStateOf(false) }
  var pendingExportPassphrase by remember { mutableStateOf<String?>(null) }
  var pendingExportIncludePasswords by remember { mutableStateOf(true) }
  var pendingExportIncludeChatLogs by remember { mutableStateOf(false) }
  var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
  var pendingImportFileName by remember { mutableStateOf("backup.scuttlebackup") }

  val createBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/octet-stream")
  ) { uri ->
    val passphrase = pendingExportPassphrase
    val includePasswords = pendingExportIncludePasswords
    val includeChatLogs = pendingExportIncludeChatLogs
    pendingExportPassphrase = null
    if (uri != null && !passphrase.isNullOrEmpty()) {
      onExportEncryptedBackup(uri, passphrase, includePasswords, includeChatLogs) {
        showExportDialog = false
      }
    }
  }

  val openBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      val resolvedName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
          if (cursor.moveToFirst()) cursor.getString(0) else null
        }
      }.getOrNull()?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment ?: "backup.scuttlebackup")
      pendingImportFileName = resolvedName
      onClearBackupError()
      pendingImportUri = uri
    }
  }

  Scaffold(
    containerColor = colors.canvas,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = colors.surface,
          titleContentColor = colors.textPrimary
        ),
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("settings_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_back),
              tint = colors.textPrimary
            )
          }
        },
        title = {
          Text("Settings", style = MaterialTheme.typography.titleMedium)
        }
      )
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding()
        .imePadding(),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      HorizontalDivider(color = colors.border)
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // Appearance & Theme Picker Section
        SettingsCard(title = "APPEARANCE & THEME") {
          Text(
            text = "Choose a curated IRC palette or sync automatically with Android dark mode. Nicknames and mIRC colors adjust for legibility.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )

          // Follow System Row
          val isFollowSystem = settings.themeId == AppThemeId.SYSTEM
          Surface(
            color = if (isFollowSystem) colors.accentContainer else colors.canvas,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
              width = if (isFollowSystem) 1.5.dp else 1.dp,
              color = if (isFollowSystem) colors.accent else colors.border
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 52.dp)
              .clip(RoundedCornerShape(10.dp))
              .semantics { selected = isFollowSystem }
              .clickable(role = Role.RadioButton) { onSetAppTheme(AppThemeId.SYSTEM) }
              .testTag("theme_option_${AppThemeId.SYSTEM.name}")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
              ) {
                Icon(
                  imageVector = Icons.Default.BrightnessAuto,
                  contentDescription = null,
                  tint = if (isFollowSystem) colors.accent else colors.textSecondary,
                  modifier = Modifier.size(20.dp)
                )
                Column {
                  Text(
                    text = AppThemeId.SYSTEM.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isFollowSystem) FontWeight.SemiBold else FontWeight.Medium,
                    color = colors.textPrimary
                  )
                  Text(
                    text = "Currently ${if (systemInDark) "Obsidian (Dark)" else "Paper Light (Light)"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                  )
                }
              }
              if (isFollowSystem) {
                Icon(
                  imageVector = Icons.Default.CheckCircle,
                  contentDescription = stringResource(R.string.cd_theme_selected),
                  tint = colors.accent,
                  modifier = Modifier.size(20.dp)
                )
              }
            }
          }

          // 2-Column Visual Preset Grid
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppThemeId.presetThemes.chunked(2).forEach { rowPresets ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                rowPresets.forEach { preset ->
                  ThemePresetCard(
                    themeId = preset,
                    isSelected = settings.themeId == preset,
                    onClick = { onSetAppTheme(preset) },
                    modifier = Modifier.weight(1f)
                  )
                }
                if (rowPresets.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }

        // Terminal Display Section
        SettingsCard(title = "TERMINAL DISPLAY & COLORS") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Monospace Font Size", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
            Text(
              text = "${settings.chatFontSizeSp}sp",
              fontFamily = JetBrainsMonoFamily,
              fontWeight = FontWeight.Bold,
              color = colors.accent
            )
          }
          Slider(
            value = settings.chatFontSizeSp.toFloat(),
            onValueChange = { onSetFontSize(it.roundToInt()) },
            valueRange = 10f..20f,
            steps = 9,
            colors = SliderDefaults.colors(
              thumbColor = colors.accent,
              activeTrackColor = colors.accent
            ),
            modifier = Modifier.testTag("settings_font_slider")
          )
          Surface(
            color = colors.canvas,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, colors.border, RoundedCornerShape(8.dp))
          ) {
            val previewTime = when {
              settings.use24HourClock && settings.showSeconds -> "14:08:42"
              settings.use24HourClock -> "14:08"
              settings.showSeconds -> "2:08:42 PM"
              else -> "2:08 PM"
            }
            val previewLine = remember(
              colors,
              settings.showTimestamps,
              previewTime,
              settings.showUserModeSymbols,
              settings.colorizeNicknames
            ) {
              buildAnnotatedString {
                if (settings.showTimestamps) {
                  withStyle(SpanStyle(color = colors.textMuted)) { append("$previewTime ") }
                }
                withStyle(SpanStyle(color = colors.textMuted)) { append("<") }
                if (settings.showUserModeSymbols) {
                  withStyle(SpanStyle(color = colors.live, fontWeight = FontWeight.Bold)) { append("@") }
                }
                val previewNickColor = if (settings.colorizeNicknames) {
                  MircFormatting.nickColor("phreak", colors.isDark)
                } else {
                  colors.textPrimary
                }
                withStyle(
                  SpanStyle(
                    color = previewNickColor,
                    fontWeight = FontWeight.Bold
                  )
                ) { append("phreak") }
                withStyle(SpanStyle(color = colors.textMuted)) { append("> ") }
                withStyle(SpanStyle(color = colors.textPrimary)) {
                  append("Welcome to #2600 on irc.scuttled.net!")
                }
              }
            }
            Text(
              text = previewLine,
              fontFamily = JetBrainsMonoFamily,
              fontSize = settings.chatFontSizeSp.sp,
              modifier = Modifier.padding(10.dp)
            )
          }

          SettingsToggleRow(
            title = "Render mIRC Colors & Formatting",
            subtitle = "Display foreground/background colors, bold, italic, and underline codes",
            checked = settings.renderMircColors,
            tag = "settings_mirc_colors_switch",
            onCheckedChange = onSetRenderMircColors
          )
          SettingsToggleRow(
            title = "Colorize Nicknames",
            subtitle = "Assign consistent per-user colors to nicknames in chat, suggestions, and user lists",
            checked = settings.colorizeNicknames,
            tag = "settings_colorize_nicknames_switch",
            onCheckedChange = onSetColorizeNicknames
          )
          SettingsToggleRow(
            title = "Show User Mode Symbols",
            subtitle = "Display channel mode prefixes (~, &, @, %, +) in chat messages and channel user lists",
            checked = settings.showUserModeSymbols,
            tag = "settings_user_mode_symbols_switch",
            onCheckedChange = onSetShowUserModeSymbols
          )

          HorizontalDivider(color = colors.border)

          SettingsToggleRow(
            title = "Show Timestamps",
            subtitle = "Prefix each terminal line with its timestamp",
            checked = settings.showTimestamps,
            tag = "settings_timestamps_switch",
            onCheckedChange = onSetShowTimestamps
          )
          SettingsToggleRow(
            title = "24-Hour Clock",
            subtitle = "Use 24-hour time (14:08) instead of 12-hour AM/PM time (2:08 PM)",
            checked = settings.use24HourClock,
            tag = "settings_24_hour_clock_switch",
            enabled = settings.showTimestamps,
            onCheckedChange = onSetUse24HourClock
          )
          SettingsToggleRow(
            title = "Show Seconds",
            subtitle = "Include seconds in message and log timestamps",
            checked = settings.showSeconds,
            tag = "settings_show_seconds_switch",
            enabled = settings.showTimestamps,
            onCheckedChange = onSetShowSeconds
          )

          HorizontalDivider(color = colors.border)

          SettingsToggleRow(
            title = "Show Nick Changes, Joins & Parts",
            subtitle = "Display nick changes, joins, parts, and quits in channels",
            checked = settings.showJoinPartEvents,
            tag = "settings_join_part_switch",
            onCheckedChange = onSetShowJoinPart
          )
          SettingsToggleRow(
            title = "Collapse Nick Changes, Joins & Parts",
            subtitle = "Group consecutive nick changes, joins, parts, and quits into a compact expandable row",
            checked = settings.collapseJoinPartEvents,
            tag = "settings_collapse_join_part_switch",
            enabled = settings.showJoinPartEvents,
            onCheckedChange = onSetCollapseJoinPart
          )
          SettingsToggleRow(
            title = "Show Notices in Active Window",
            subtitle = "Default: route user & services notices to Status. When enabled, show them in the active channel or PM on that server (server notices stay in Status)",
            checked = settings.routeNoticesToActiveBuffer,
            tag = "settings_notices_active_window_switch",
            onCheckedChange = onSetRouteNoticesToActiveBuffer
          )

          HorizontalDivider(color = colors.border)

          SettingsToggleRow(
            title = "Suggest Nicknames as You Type",
            subtitle = "Show quick-complete nickname chips above the message composer in channels",
            checked = settings.suggestNicknamesAsYouType,
            tag = "settings_suggest_nicknames_switch",
            onCheckedChange = onSetSuggestNicknamesAsYouType
          )
          SettingsToggleRow(
            title = "Close Keyboard on Send",
            subtitle = "Hide the keyboard after pressing Enter or tapping the Send button; turn off to use system default behavior",
            checked = settings.closeKeyboardOnSend,
            tag = "settings_close_keyboard_on_send_switch",
            onCheckedChange = onSetCloseKeyboardOnSend
          )
          SettingsToggleRow(
            title = "Sort Channels Alphabetically",
            subtitle = "Order channels A–Z in the drawer; when off, keep the order channels were joined",
            checked = settings.sortChannelsAlphabetically,
            tag = "settings_sort_channels_alpha_switch",
            onCheckedChange = onSetSortChannelsAlphabetically
          )
          SettingsToggleRow(
            title = "Sort Auto-Join Channels First",
            subtitle = "Pin saved auto-join channels above other channels in the drawer list (long-press a channel icon to toggle auto-join)",
            checked = settings.sortAutoJoinChannelsFirst,
            tag = "settings_sort_auto_join_first_switch",
            onCheckedChange = onSetSortAutoJoinChannelsFirst
          )
        }

        // Notifications & Custom Highlight Words
        SettingsCard(title = "NOTIFICATIONS & HIGHLIGHT WORDS") {
          SettingsToggleRow(
            title = "Mentions & Private Messages",
            subtitle = "Alert when your nickname, a highlight word, or a DM arrives",
            checked = settings.notifyOnMentions,
            tag = "settings_notify_mentions_switch",
            onCheckedChange = onSetNotifyMentions
          )
          SettingsToggleRow(
            title = "Disconnect & Reconnect Alerts",
            subtitle = "Notify when a server socket drops or auto-reconnects",
            checked = settings.notifyOnDisconnect,
            tag = "settings_notify_disconnect_switch",
            onCheckedChange = onSetNotifyDisconnect
          )

          HorizontalDivider(color = colors.border)

          Text(
            text = "Custom Highlight Keywords",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary
          )
          Text(
            text = "Your active nickname always triggers highlights. Add extra keywords below (case-insensitive).",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = newKeyword,
              onValueChange = { newKeyword = it },
              placeholder = { Text("e.g. 2600, alert, ops") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("settings_highlight_input")
            )
            FilledTonalIconButton(
              onClick = {
                if (newKeyword.isNotBlank()) {
                  onAddHighlightWord(newKeyword)
                  newKeyword = ""
                }
              },
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.accent,
                contentColor = colors.onAccent
              ),
              modifier = Modifier
                .size(48.dp)
                .testTag("settings_add_highlight_button")
            ) {
              Icon(imageVector = Icons.Default.Add, contentDescription = "Add highlight word")
            }
          }

          if (highlightWords.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              highlightWords.forEach { word ->
                InputChip(
                  selected = true,
                  onClick = { onRemoveHighlightWord(word.id) },
                  label = {
                    Text(
                      text = word.keyword,
                      fontFamily = JetBrainsMonoFamily,
                      fontSize = 12.sp
                    )
                  },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Default.Close,
                      contentDescription = "Remove ${word.keyword}",
                      modifier = Modifier.size(16.dp)
                    )
                  },
                  colors = InputChipDefaults.inputChipColors(
                    selectedContainerColor = colors.mentionContainer,
                    selectedLabelColor = colors.mention,
                    selectedTrailingIconColor = colors.mention
                  )
                )
              }
            }
          }
        }

        // Default Quit / Part / Away Messages
        SettingsCard(title = "DEFAULT QUIT, PART & AWAY MESSAGES") {
          OutlinedTextField(
            value = quitDraft,
            onValueChange = { quitDraft = it },
            label = { Text("Default Quit Message") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_default_quit_input")
          )
          OutlinedTextField(
            value = partDraft,
            onValueChange = { partDraft = it },
            label = { Text("Default Part Message") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_default_part_input")
          )
          OutlinedTextField(
            value = awayDraft,
            onValueChange = { awayDraft = it },
            label = { Text("Default Away Message") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_default_away_input")
          )
          Button(
            onClick = { onSaveDefaultMessages(quitDraft, partDraft, awayDraft) },
            colors = ButtonDefaults.buttonColors(
              containerColor = colors.accent,
              contentColor = colors.onAccent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("settings_save_messages_button")
          ) {
            Text("Save Default Messages", fontWeight = FontWeight.Bold)
          }
        }

        // CTCP & Privacy Controls
        SettingsCard(title = "CTCP & PRIVACY") {
          SettingsToggleRow(
            title = "Ignore Incoming CTCP (Stealth Mode)",
            subtitle = "Silently ignore VERSION, PING, TIME, FINGER, and other queries (/me actions still work)",
            checked = settings.ctcpStealthMode,
            tag = "settings_ctcp_stealth_switch",
            onCheckedChange = onSetCtcpStealthMode
          )
          SettingsToggleRow(
            title = "CTCP Flood Rate-Limiting",
            subtitle = "Throttle auto-replies to max 3 per 10s per nick and 6 per 10s per server",
            checked = settings.ctcpFloodProtection,
            tag = "settings_ctcp_flood_switch",
            onCheckedChange = onSetCtcpFloodProtection
          )

          HorizontalDivider(color = colors.border)

          OutlinedTextField(
            value = versionDraft,
            onValueChange = { versionDraft = it },
            label = { Text("Custom VERSION Reply") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_ctcp_version_input")
          )
          OutlinedTextField(
            value = userInfoDraft,
            onValueChange = { userInfoDraft = it },
            label = { Text("Custom USERINFO Reply") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_ctcp_userinfo_input")
          )
          Button(
            onClick = { onSaveCtcpIdentityReplies(versionDraft, userInfoDraft) },
            colors = ButtonDefaults.buttonColors(
              containerColor = colors.accent,
              contentColor = colors.onAccent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("settings_save_ctcp_button")
          ) {
            Text("Save CTCP Settings", fontWeight = FontWeight.Bold)
          }
        }

        // Ignore List Management
        SettingsCard(title = "IGNORE LIST (NICKS & WILDCARD HOSTMASKS)") {
          Text(
            text = "Hides channel messages, /me actions, private messages, notices, and incoming CTCP requests from matching users. Supports * and ? wildcards.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = newIgnorePattern,
              onValueChange = { newIgnorePattern = it },
              placeholder = { Text("nick or *!*@bad.host") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("settings_ignore_input")
            )
            FilledTonalIconButton(
              onClick = {
                if (newIgnorePattern.isNotBlank()) {
                  onAddIgnoreEntry(newIgnorePattern, selectedIgnoreServerId)
                  newIgnorePattern = ""
                }
              },
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.alert,
                contentColor = colors.onAccent
              ),
              modifier = Modifier
                .size(48.dp)
                .testTag("settings_add_ignore_button")
            ) {
              Icon(imageVector = Icons.Default.Add, contentDescription = "Add ignore rule")
            }
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Scope:",
              style = MaterialTheme.typography.labelMedium,
              color = colors.textSecondary
            )
            FilterChip(
              selected = selectedIgnoreServerId == null,
              onClick = { selectedIgnoreServerId = null },
              label = { Text("Global", fontSize = 12.sp) },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.accentContainer,
                selectedLabelColor = colors.accent
              ),
              modifier = Modifier.testTag("settings_ignore_scope_global")
            )
            servers.forEach { server ->
              FilterChip(
                selected = selectedIgnoreServerId == server.id,
                onClick = { selectedIgnoreServerId = server.id },
                label = { Text(server.name, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.accentContainer,
                  selectedLabelColor = colors.accent
                ),
                modifier = Modifier.testTag("settings_ignore_scope_${server.id}")
              )
            }
          }

          if (ignoreEntries.isEmpty()) {
            Text(
              text = "No active ignore rules. Add a nickname or mask above, tap a user in chat, or use /ignore in any buffer.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textMuted
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ignoreEntries.forEach { entry ->
                val scopeLabel = entry.serverId?.let { serverNameMap[it] ?: "Server #$it" } ?: "Global"
                Surface(
                  color = colors.surfaceElevated,
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = entry.pattern,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                      )
                      Text(
                        text = scopeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (entry.serverId == null) colors.alert else colors.accent
                      )
                    }
                    IconButton(
                      onClick = { onRemoveIgnoreEntry(entry.id) },
                      modifier = Modifier.testTag("settings_remove_ignore_${entry.id}")
                    ) {
                      Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ignore ${entry.pattern}",
                        tint = colors.textSecondary
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Logging (Archive & Export)
        SettingsCard(title = "LOGGING") {
          Text(
            text = "Browse, search, export readable .log files, or clear local chat logs. Local logging is off by default per server and channel.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )
          Surface(
            color = colors.surfaceElevated,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable(role = Role.Button, onClick = onOpenLogs)
              .testTag("settings_open_logging_button")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
              ) {
                Text(
                  text = "Logging",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = colors.textPrimary
                )
                Text(
                  text = if (totalLoggedLines > 0) {
                    "$totalLoggedLines log line(s) stored · Search & export"
                  } else {
                    "No local chat logs recorded yet · Search & export"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.textSecondary
                )
              }
              Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open Logging",
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        // Security & Encrypted Backup
        SettingsCard(title = "SECURITY & ENCRYPTED BACKUP") {
          Surface(
            color = colors.liveContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, colors.live.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = colors.live,
                modifier = Modifier.size(18.dp)
              )
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "Android Keystore AES-256-GCM Active",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = colors.live
                )
                Text(
                  text = "Saved server, SASL, and NickServ passwords are encrypted on-device. The local database is excluded from Google Cloud Backup.",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.textSecondary
                )
              }
            }
          }

          Text(
            text = "Move your servers, passwords, pinned TLS certificates, ignore rules, highlights, settings, and optionally chat logs across devices with a passphrase-encrypted backup file.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Button(
              onClick = {
                onClearBackupError()
                showExportDialog = true
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.onAccent
              ),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_export_backup_button")
            ) {
              Icon(
                imageVector = Icons.Default.Upload,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Export", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
              onClick = {
                onClearBackupError()
                openBackupLauncher.launch(arrayOf("*/*"))
              },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("settings_import_backup_button")
            ) {
              Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Import", color = colors.accent, fontWeight = FontWeight.Bold)
            }
          }
        }

        // About 2600net IRC
        SettingsCard(title = "ABOUT 2600NET IRC") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "2600net IRC",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = colors.textPrimary
              )
              Text(
                text = "Default network: irc.scuttled.net:6697 (SSL/TLS)",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
              )
            }
            Surface(
              color = colors.accentContainer,
              shape = RoundedCornerShape(6.dp)
            ) {
              Text(
                text = AppVersionInfo.displayVersion,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = colors.accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
              )
            }
          }
          Text(
            text = "Multi-server TLS IRC client with SASL & NickServ authentication, CTCP, mIRC colors, wildcard ignore rules, and local chat log export.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
          )
          OutlinedButton(
            onClick = {
              runCatching { uriHandler.openUri("https://scuttled.net") }
            },
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("settings_about_scuttled_link")
          ) {
            Text(
              text = "https://scuttled.net",
              fontFamily = JetBrainsMonoFamily,
              fontWeight = FontWeight.Bold,
              color = colors.accent
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Filled.OpenInNew,
              contentDescription = "Open scuttled.net in browser",
              tint = colors.accent,
              modifier = Modifier.size(16.dp)
            )
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }

  if (showExportDialog) {
    ExportEncryptedBackupDialog(
      totalLoggedLines = totalLoggedLines,
      backupState = backupState,
      onClearError = onClearBackupError,
      onConfirmExport = { passphrase, includePasswords, includeChatLogs ->
        pendingExportPassphrase = passphrase
        pendingExportIncludePasswords = includePasswords
        pendingExportIncludeChatLogs = includeChatLogs
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        createBackupLauncher.launch("2600net-irc-backup-$dateStamp.scuttlebackup")
      },
      onDismiss = {
        pendingExportPassphrase = null
        onClearBackupError()
        showExportDialog = false
      }
    )
  }

  pendingImportUri?.let { importUri ->
    ImportEncryptedBackupDialog(
      fileName = pendingImportFileName,
      backupState = backupState,
      onClearError = onClearBackupError,
      onConfirmImport = { passphrase, mode ->
        onImportEncryptedBackup(importUri, passphrase, mode) {
          pendingImportUri = null
        }
      },
      onDismiss = {
        onClearBackupError()
        pendingImportUri = null
      }
    )
  }
}

@Composable
private fun ThemePresetCard(
  themeId: AppThemeId,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val appColors = ScuttleTheme.colors
  val previewPalette = remember(themeId) { resolveScuttlePalette(themeId, systemInDarkTheme = true) }

  Surface(
    color = if (isSelected) appColors.surfaceElevated else appColors.canvas,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(
      width = if (isSelected) 2.dp else 1.dp,
      color = if (isSelected) appColors.accent else appColors.border
    ),
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .semantics { selected = isSelected }
      .clickable(role = Role.RadioButton, onClick = onClick)
      .testTag("theme_option_${themeId.name}")
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // Miniature terminal preview window using the preset's own palette
      Surface(
        color = previewPalette.canvas,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, previewPalette.border),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(previewPalette.surface)
              .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(6.dp)
                  .clip(CircleShape)
                  .background(previewPalette.live)
              )
              Text(
                text = "#2600",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = previewPalette.textPrimary,
                maxLines = 1
              )
            }
            Box(
              modifier = Modifier
                .size(width = 14.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(previewPalette.accent)
            )
          }
          HorizontalDivider(color = previewPalette.border, thickness = 0.5.dp)
          val snippet = remember(previewPalette) {
            buildAnnotatedString {
              withStyle(SpanStyle(color = previewPalette.textMuted)) { append("08:42 <") }
              withStyle(
                SpanStyle(
                  color = MircFormatting.nickColor("phreak", previewPalette.isDark),
                  fontWeight = FontWeight.Bold
                )
              ) { append("nick") }
              withStyle(SpanStyle(color = previewPalette.textMuted)) { append("> ") }
              withStyle(SpanStyle(color = previewPalette.textPrimary)) { append("hi!") }
            }
          }
          Text(
            text = snippet,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = themeId.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = appColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = if (previewPalette.isDark) "Dark" else "Light",
            style = MaterialTheme.typography.labelSmall,
            color = appColors.textMuted
          )
        }
        if (isSelected) {
          Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = stringResource(R.string.cd_theme_selected),
            tint = appColors.accent,
            modifier = Modifier.size(18.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun SettingsCard(
  title: String,
  content: @Composable () -> Unit
) {
  val colors = ScuttleTheme.colors
  Surface(
    color = colors.surface,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.border, RoundedCornerShape(12.dp))
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(
        text = title,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = colors.accent
      )
      content()
    }
  }
}

@Composable
private fun SettingsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  tag: String,
  enabled: Boolean = true,
  onCheckedChange: (Boolean) -> Unit
) {
  val colors = ScuttleTheme.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (enabled) colors.textPrimary else colors.textMuted
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = if (enabled) colors.textMuted else colors.textMuted.copy(alpha = 0.65f)
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.onAccent,
        checkedTrackColor = colors.live
      ),
      modifier = Modifier.testTag(tag)
    )
  }
}
