package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.AuthType
import com.example.data.db.ServerProfileEntity
import com.example.ui.ServerPreset
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerEditorScreen(
  existingServer: ServerProfileEntity?,
  preset: ServerPreset?,
  onNavigateBack: () -> Unit,
  onSave: (ServerProfileEntity) -> Unit
) {
  BackHandler { onNavigateBack() }

  val colors = ScuttleTheme.colors
  val defaultNick = remember { "scuttle${Random.nextInt(1000, 9999)}" }

  var name by remember(existingServer, preset) {
    mutableStateOf(existingServer?.name ?: preset?.name ?: "")
  }
  var host by remember(existingServer, preset) {
    mutableStateOf(existingServer?.host ?: preset?.host ?: "")
  }
  var portText by remember(existingServer, preset) {
    mutableStateOf((existingServer?.port ?: preset?.port ?: 6697).toString())
  }
  var useSsl by remember(existingServer, preset) {
    mutableStateOf(existingServer?.useSsl ?: preset?.useSsl ?: true)
  }
  var pinnedCertSha256 by remember(existingServer) {
    mutableStateOf(existingServer?.pinnedCertSha256 ?: "")
  }
  var serverPassword by remember(existingServer) {
    mutableStateOf(existingServer?.serverPassword ?: "")
  }
  var nickname by remember(existingServer) {
    mutableStateOf(existingServer?.nickname ?: defaultNick)
  }
  var altNickname by remember(existingServer) {
    mutableStateOf(existingServer?.altNickname ?: "${defaultNick}_")
  }
  var username by remember(existingServer) {
    mutableStateOf(existingServer?.username ?: "scuttle")
  }
  var realName by remember(existingServer) {
    mutableStateOf(existingServer?.realName ?: "2600net IRC User")
  }
  var authType by remember(existingServer) {
    mutableStateOf(existingServer?.let { AuthType.fromString(it.authType) } ?: AuthType.NONE)
  }
  var authUsername by remember(existingServer) {
    mutableStateOf(existingServer?.authUsername ?: "")
  }
  var authPassword by remember(existingServer) {
    mutableStateOf(existingServer?.authPassword ?: "")
  }
  var autoJoinChannels by remember(existingServer, preset) {
    mutableStateOf(existingServer?.autoJoinChannels ?: preset?.autoJoin ?: "")
  }
  var autoConnect by remember(existingServer) {
    mutableStateOf(existingServer?.autoConnect ?: false)
  }
  var loggingEnabled by remember(existingServer) {
    mutableStateOf(existingServer?.loggingEnabled ?: false)
  }
  var customQuit by remember(existingServer) {
    mutableStateOf(existingServer?.customQuitMessage ?: "")
  }
  var customPart by remember(existingServer) {
    mutableStateOf(existingServer?.customPartMessage ?: "")
  }
  var customAway by remember(existingServer) {
    mutableStateOf(existingServer?.customAwayMessage ?: "")
  }
  var showServerPass by remember { mutableStateOf(false) }
  var showAuthPass by remember { mutableStateOf(false) }
  var validationError by remember { mutableStateOf<String?>(null) }

  Scaffold(
    containerColor = colors.canvas,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = colors.surface,
          titleContentColor = colors.textPrimary
        ),
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("editor_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_back),
              tint = colors.textPrimary
            )
          }
        },
        title = {
          Text(
            text = if (existingServer != null) "Edit ${existingServer.name}" else "Add IRC Server",
            style = MaterialTheme.typography.titleMedium
          )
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
        if (validationError != null) {
          Surface(
            color = colors.alertContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, colors.alert, RoundedCornerShape(8.dp))
          ) {
            Text(
              text = validationError!!,
              color = colors.alert,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(12.dp)
            )
          }
        }

        // Section 1: Server & TLS
        EditorSectionCard(title = "CONNECTION & SSL/TLS") {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Network Name") },
            placeholder = { Text("2600net") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_name_input")
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            OutlinedTextField(
              value = host,
              onValueChange = { host = it },
              label = { Text("Hostname") },
              placeholder = { Text("irc.scuttled.net") },
              singleLine = true,
              modifier = Modifier
                .weight(2f)
                .testTag("editor_host_input")
            )
            OutlinedTextField(
              value = portText,
              onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
              label = { Text("Port") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier
                .weight(1f)
                .testTag("editor_port_input")
            )
          }

          SwitchRow(
            title = "Use SSL/TLS Encryption",
            subtitle = "Recommended (standard port 6697)",
            checked = useSsl,
            tag = "editor_ssl_switch",
            onCheckedChange = { enabled ->
              useSsl = enabled
              if (enabled && portText == "6667") portText = "6697"
              if (!enabled && portText == "6697") portText = "6667"
            }
          )

          if (useSsl) {
            if (pinnedCertSha256.isNotBlank()) {
              Surface(
                color = colors.mentionContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .border(1.dp, colors.mention.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    Icon(
                      imageVector = Icons.Default.GppMaybe,
                      contentDescription = null,
                      tint = colors.mention,
                      modifier = Modifier.size(18.dp)
                    )
                    Text(
                      text = "Pinned Certificate (TOFU)",
                      style = MaterialTheme.typography.titleSmall,
                      color = colors.mention
                    )
                  }
                  Surface(
                    color = colors.canvas,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                  ) {
                    Column(
                      modifier = Modifier.padding(8.dp),
                      verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                      Text(
                        text = "SHA-256 FINGERPRINT",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                      )
                      Text(
                        text = pinnedCertSha256,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.testTag("editor_pinned_fingerprint_text")
                      )
                    }
                  }
                  Text(
                    text = "Only this exact certificate is accepted for this server. If it rotates or changes, you'll be warned before connecting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                  )
                  OutlinedButton(
                    onClick = { pinnedCertSha256 = "" },
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = colors.alert
                    ),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("editor_clear_pin_button")
                  ) {
                    Icon(
                      imageVector = Icons.Default.DeleteOutline,
                      contentDescription = stringResource(R.string.cd_clear_pinned_cert),
                      modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Pin")
                  }
                }
              }
            } else {
              Surface(
                color = colors.surfaceElevated,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .border(1.dp, colors.border, RoundedCornerShape(8.dp))
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = colors.live,
                    modifier = Modifier.size(18.dp)
                  )
                  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = "System CA Verification (Strict)",
                      style = MaterialTheme.typography.labelLarge,
                      color = colors.textPrimary
                    )
                    Text(
                      text = "Validates certificates against Android's trust store. Untrusted certs will prompt to pin their SHA-256 fingerprint on connect.",
                      style = MaterialTheme.typography.bodySmall,
                      color = colors.textSecondary
                    )
                  }
                }
              }
            }
          }

          OutlinedTextField(
            value = serverPassword,
            onValueChange = { serverPassword = it },
            label = { Text("Server Password (PASS, optional)") },
            singleLine = true,
            visualTransformation = if (showServerPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              IconButton(onClick = { showServerPass = !showServerPass }) {
                Icon(
                  imageVector = if (showServerPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                  contentDescription = "Toggle server password visibility"
                )
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_server_pass_input")
          )
        }

        // Section 2: Identity
        EditorSectionCard(title = "IDENTITY") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            OutlinedTextField(
              value = nickname,
              onValueChange = { nickname = it.replace(" ", "") },
              label = { Text("Nickname") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("editor_nick_input")
            )
            OutlinedTextField(
              value = altNickname,
              onValueChange = { altNickname = it.replace(" ", "") },
              label = { Text("Alt Nick") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("editor_alt_nick_input")
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            OutlinedTextField(
              value = username,
              onValueChange = { username = it.replace(" ", "") },
              label = { Text("Username") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = realName,
              onValueChange = { realName = it },
              label = { Text("Real Name") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }

        // Section 3: Authentication (SASL PLAIN / NickServ)
        EditorSectionCard(title = "AUTHENTICATION (SASL / NICKSERV)") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            AuthType.entries.forEach { option ->
              FilterChip(
                selected = authType == option,
                onClick = { authType = option },
                label = {
                  Text(
                    text = option.displayLabel,
                    fontSize = 12.sp
                  )
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.accentContainer,
                  selectedLabelColor = colors.accent
                ),
                modifier = Modifier.testTag("editor_auth_${option.name}")
              )
            }
          }

          if (authType != AuthType.NONE) {
            OutlinedTextField(
              value = authUsername,
              onValueChange = { authUsername = it },
              label = {
                Text(
                  if (authType == AuthType.SASL_PLAIN) "SASL Account Username"
                  else "NickServ Account (optional)"
                )
              },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_auth_user_input")
            )
            OutlinedTextField(
              value = authPassword,
              onValueChange = { authPassword = it },
              label = { Text("Account Password") },
              singleLine = true,
              visualTransformation = if (showAuthPass) VisualTransformation.None else PasswordVisualTransformation(),
              trailingIcon = {
                IconButton(onClick = { showAuthPass = !showAuthPass }) {
                  Icon(
                    imageVector = if (showAuthPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = "Toggle account password visibility"
                  )
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("editor_auth_pass_input")
            )
          }
        }

        // Section 4: Channels & Startup
        EditorSectionCard(title = "CHANNELS & AUTOMATION") {
          OutlinedTextField(
            value = autoJoinChannels,
            onValueChange = { autoJoinChannels = it },
            label = { Text("Auto-Join Channels") },
            placeholder = { Text("##2600, #help") },
            supportingText = {
              Text(
                text = "Comma-separated. Include optional key after space: #secret mykey",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
              )
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_autojoin_input")
          )
          SwitchRow(
            title = "Auto-Connect on App Launch",
            subtitle = "Connect automatically when 2600net IRC starts",
            checked = autoConnect,
            tag = "editor_autoconnect_switch",
            onCheckedChange = { autoConnect = it }
          )
        }

        // Section 5: Logging & Privacy
        EditorSectionCard(title = "LOGGING & PRIVACY") {
          SwitchRow(
            title = "Save Chat Logs Locally",
            subtitle = "Off by default. Individual channels and DMs can override this from the chat top bar.",
            checked = loggingEnabled,
            tag = "editor_logging_switch",
            onCheckedChange = { loggingEnabled = it }
          )
        }

        // Section 6: Custom Quit, Part, Away Messages
        EditorSectionCard(title = "CUSTOM QUIT / PART / AWAY (OPTIONAL OVERRIDES)") {
          OutlinedTextField(
            value = customQuit,
            onValueChange = { customQuit = it },
            label = { Text("Custom Quit Message") },
            placeholder = { Text("Leave blank to use global default") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_quit_msg_input")
          )
          OutlinedTextField(
            value = customPart,
            onValueChange = { customPart = it },
            label = { Text("Custom Part Message") },
            placeholder = { Text("Leave blank to use global default") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_part_msg_input")
          )
          OutlinedTextField(
            value = customAway,
            onValueChange = { customAway = it },
            label = { Text("Custom Away Message") },
            placeholder = { Text("Leave blank to use global default") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("editor_away_msg_input")
          )
        }

        Button(
          onClick = {
            val trimmedHost = host.trim()
            val trimmedNick = nickname.trim()
            val parsedPort = portText.toIntOrNull()
            when {
              trimmedHost.isEmpty() -> validationError = "Hostname is required (e.g., irc.scuttled.net)."
              parsedPort == null || parsedPort !in 1..65535 -> validationError = "Port must be between 1 and 65535."
              trimmedNick.isEmpty() -> validationError = "Nickname is required."
              else -> {
                validationError = null
                onSave(
                  ServerProfileEntity(
                    id = existingServer?.id ?: 0L,
                    name = name.trim().ifBlank { trimmedHost },
                    host = trimmedHost,
                    port = parsedPort,
                    useSsl = useSsl,
                    pinnedCertSha256 = if (useSsl) pinnedCertSha256 else "",
                    nickname = trimmedNick,
                    altNickname = altNickname.trim().ifBlank { "${trimmedNick}_" },
                    username = username.trim().ifBlank { trimmedNick },
                    realName = realName.trim().ifBlank { "2600net IRC User" },
                    serverPassword = serverPassword,
                    authType = authType.name,
                    authUsername = authUsername.trim(),
                    authPassword = authPassword,
                    autoJoinChannels = autoJoinChannels.trim(),
                    autoConnect = autoConnect,
                    loggingEnabled = loggingEnabled,
                    customQuitMessage = customQuit.trim(),
                    customPartMessage = customPart.trim(),
                    customAwayMessage = customAway.trim(),
                    createdAt = existingServer?.createdAt ?: System.currentTimeMillis()
                  )
                )
              }
            }
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent
          ),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .testTag("editor_save_server_button")
        ) {
          Text(
            text = if (existingServer != null) "Save Changes" else "Add Server",
            fontWeight = FontWeight.Bold
          )
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun EditorSectionCard(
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
private fun SwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  tag: String,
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
      Text(text = title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
      Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.onAccent,
        checkedTrackColor = colors.live
      ),
      modifier = Modifier.testTag(tag)
    )
  }
}
