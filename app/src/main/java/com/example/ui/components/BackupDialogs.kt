package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.BackupCrypto
import com.example.security.BackupImportMode
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme

sealed interface BackupOperationState {
  data object Idle : BackupOperationState
  data class Busy(val message: String) : BackupOperationState
  data class Error(val message: String) : BackupOperationState
}

@Composable
fun ExportEncryptedBackupDialog(
  totalLoggedLines: Int,
  backupState: BackupOperationState,
  onClearError: () -> Unit,
  onConfirmExport: (passphrase: String, includePasswords: Boolean, includeChatLogs: Boolean) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  var passphrase by remember { mutableStateOf("") }
  var confirmPassphrase by remember { mutableStateOf("") }
  var showPassphrase by remember { mutableStateOf(false) }
  var includePasswords by remember { mutableStateOf(true) }
  var includeChatLogs by remember { mutableStateOf(false) }

  val isBusy = backupState is BackupOperationState.Busy
  val tooShort = passphrase.isNotEmpty() && passphrase.length < BackupCrypto.MIN_PASSPHRASE_LENGTH
  val mismatch = confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase
  val canProceed = !isBusy &&
    passphrase.length >= BackupCrypto.MIN_PASSPHRASE_LENGTH &&
    passphrase == confirmPassphrase

  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    containerColor = colors.surfaceElevated,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Upload,
          contentDescription = null,
          tint = colors.accent,
          modifier = Modifier.size(20.dp)
        )
        Text(
          text = "Export Encrypted Backup",
          style = MaterialTheme.typography.titleMedium,
          color = colors.textPrimary
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          text = "Choose a passphrase to encrypt your server profiles, pinned TLS certificates, ignore rules, highlights, and settings with PBKDF2 + AES-256-GCM.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary
        )

        OutlinedTextField(
          value = passphrase,
          onValueChange = {
            passphrase = it
            if (backupState is BackupOperationState.Error) onClearError()
          },
          label = { Text("Backup Passphrase (min ${BackupCrypto.MIN_PASSPHRASE_LENGTH} chars)") },
          singleLine = true,
          enabled = !isBusy,
          isError = tooShort,
          visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showPassphrase = !showPassphrase }) {
              Icon(
                imageVector = if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                contentDescription = stringResource(R.string.cd_toggle_backup_passphrase)
              )
            }
          },
          supportingText = if (tooShort) {
            { Text("Use at least ${BackupCrypto.MIN_PASSPHRASE_LENGTH} characters.") }
          } else {
            null
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_export_passphrase_input")
        )

        OutlinedTextField(
          value = confirmPassphrase,
          onValueChange = {
            confirmPassphrase = it
            if (backupState is BackupOperationState.Error) onClearError()
          },
          label = { Text("Confirm Passphrase") },
          singleLine = true,
          enabled = !isBusy,
          isError = mismatch,
          visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
          supportingText = if (mismatch) {
            { Text("Passphrases do not match.") }
          } else {
            null
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_export_confirm_input")
        )

        Surface(
          color = colors.canvas,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Include saved passwords",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
              )
              Text(
                text = "Server PASS, SASL, and NickServ passwords",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted
              )
            }
            Switch(
              checked = includePasswords,
              onCheckedChange = { includePasswords = it },
              enabled = !isBusy,
              colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.live
              ),
              modifier = Modifier.testTag("backup_export_include_passwords_switch")
            )
          }
        }

        Surface(
          color = colors.canvas,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Include encrypted chat logs",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
              )
              Text(
                text = if (totalLoggedLines > 0) {
                  "$totalLoggedLines stored log line(s) (increases backup file size)"
                } else {
                  "No local chat logs recorded yet"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted
              )
            }
            Switch(
              checked = includeChatLogs,
              onCheckedChange = { includeChatLogs = it },
              enabled = !isBusy && totalLoggedLines > 0,
              colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.live
              ),
              modifier = Modifier.testTag("backup_export_include_logs_switch")
            )
          }
        }

        Text(
          text = "There is no passphrase recovery—store your passphrase safely.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.mention
        )

        if (backupState is BackupOperationState.Busy) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
            Text(text = backupState.message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
          }
        } else if (backupState is BackupOperationState.Error) {
          Text(
            text = backupState.message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.alert
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = canProceed,
        onClick = { onConfirmExport(passphrase, includePasswords, includeChatLogs && totalLoggedLines > 0) },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("backup_export_confirm_button")
      ) {
        Text("Choose Save Location", color = colors.live, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(
        enabled = !isBusy,
        onClick = onDismiss,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("backup_export_cancel_button")
      ) {
        Text("Cancel", color = colors.textSecondary)
      }
    }
  )
}

@Composable
fun ImportEncryptedBackupDialog(
  fileName: String,
  backupState: BackupOperationState,
  onClearError: () -> Unit,
  onConfirmImport: (passphrase: String, mode: BackupImportMode) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  var passphrase by remember { mutableStateOf("") }
  var showPassphrase by remember { mutableStateOf(false) }
  var mode by remember { mutableStateOf(BackupImportMode.MERGE) }

  val isBusy = backupState is BackupOperationState.Busy

  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    containerColor = colors.surfaceElevated,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Download,
          contentDescription = null,
          tint = colors.accent,
          modifier = Modifier.size(20.dp)
        )
        Text(
          text = "Import Encrypted Backup",
          style = MaterialTheme.typography.titleMedium,
          color = colors.textPrimary
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Surface(
          color = colors.canvas,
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
              modifier = Modifier.size(16.dp)
            )
            Text(
              text = fileName,
              fontFamily = JetBrainsMonoFamily,
              fontSize = 11.sp,
              color = colors.textPrimary
            )
          }
        }

        OutlinedTextField(
          value = passphrase,
          onValueChange = {
            passphrase = it
            if (backupState is BackupOperationState.Error) onClearError()
          },
          label = { Text("Backup Passphrase") },
          singleLine = true,
          enabled = !isBusy,
          visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showPassphrase = !showPassphrase }) {
              Icon(
                imageVector = if (showPassphrase) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                contentDescription = stringResource(R.string.cd_toggle_backup_passphrase)
              )
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_import_passphrase_input")
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "IMPORT MODE",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = colors.accent
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            FilterChip(
              selected = mode == BackupImportMode.MERGE,
              onClick = { mode = BackupImportMode.MERGE },
              enabled = !isBusy,
              label = { Text("Merge") },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.accentContainer,
                selectedLabelColor = colors.accent
              ),
              modifier = Modifier.testTag("backup_import_mode_merge")
            )
            FilterChip(
              selected = mode == BackupImportMode.REPLACE,
              onClick = { mode = BackupImportMode.REPLACE },
              enabled = !isBusy,
              label = { Text("Replace All") },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.alertContainer,
                selectedLabelColor = colors.alert
              ),
              modifier = Modifier.testTag("backup_import_mode_replace")
            )
          }
          Text(
            text = if (mode == BackupImportMode.MERGE) {
              "Adds new servers, ignore rules, highlights, and any backed-up chat logs while updating matching servers. Passwords are re-encrypted with this device's Keystore."
            } else {
              "Replaces all local servers, highlights, ignore rules, and settings with the backup. Replaces local chat logs only if the backup includes logs."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (mode == BackupImportMode.REPLACE) colors.mention else colors.textMuted
          )
        }

        if (backupState is BackupOperationState.Busy) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
            Spacer(modifier = Modifier.width(2.dp))
            Text(text = backupState.message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
          }
        } else if (backupState is BackupOperationState.Error) {
          Text(
            text = backupState.message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.alert
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = !isBusy && passphrase.isNotEmpty(),
        onClick = { onConfirmImport(passphrase, mode) },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("backup_import_confirm_button")
      ) {
        Text(
          text = "Decrypt & Import",
          color = if (mode == BackupImportMode.REPLACE) colors.alert else colors.live,
          fontWeight = FontWeight.Bold
        )
      }
    },
    dismissButton = {
      TextButton(
        enabled = !isBusy,
        onClick = onDismiss,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("backup_import_cancel_button")
      ) {
        Text("Cancel", color = colors.textSecondary)
      }
    }
  )
}
