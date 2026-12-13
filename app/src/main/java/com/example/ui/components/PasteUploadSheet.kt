package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.PasteHistoryEntity
import com.example.data.db.PasteKind
import com.example.irc.PasteUploadState
import com.example.irc.ScuttledPasteParser
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ScuttleTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val pasteLanguages = listOf(
  "" to "Plain",
  "bash" to "Bash",
  "python" to "Python",
  "kotlin" to "Kotlin",
  "javascript" to "JS",
  "json" to "JSON",
  "c" to "C/C++",
  "sql" to "SQL",
  "diff" to "Diff",
  "yaml" to "YAML"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasteUploadBottomSheet(
  initialText: String,
  uploadState: PasteUploadState,
  pasteHistory: List<PasteHistoryEntity>,
  onPickMedia: (description: String) -> Unit,
  onPickAnyFile: (description: String) -> Unit,
  onUploadText: (content: String, language: String, description: String) -> Unit,
  onCancelUpload: () -> Unit,
  onClearError: () -> Unit,
  onInsertPaste: (url: String, description: String) -> Unit,
  onCopyUrl: (String) -> Unit,
  onDeletePaste: (PasteHistoryEntity) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val clipboard = LocalClipboardManager.current
  val uriHandler = LocalUriHandler.current

  var selectedTab by remember { mutableIntStateOf(0) }
  var descriptionDraft by remember { mutableStateOf("") }
  var textDraft by remember(initialText) { mutableStateOf(initialText) }
  var selectedLang by remember { mutableStateOf("") }
  var pendingDeleteEntry by remember { mutableStateOf<PasteHistoryEntity?>(null) }

  val isUploading = uploadState is PasteUploadState.Uploading

  ModalBottomSheet(
    onDismissRequest = {
      if (!isUploading) onDismiss()
    },
    sheetState = sheetState,
    containerColor = colors.surface
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.84f)
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column {
          Text(
            text = "scuttled.net/paste",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = colors.accent
          )
          Text(
            text = "Upload text, images, videos, GIFs, or files and insert link",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
        }
        IconButton(
          onClick = { if (!isUploading) onDismiss() },
          enabled = !isUploading,
          modifier = Modifier.testTag("paste_sheet_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.action_cancel),
            tint = colors.textSecondary
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      TabRow(
        selectedTabIndex = selectedTab,
        containerColor = colors.surface,
        contentColor = colors.accent,
        indicator = { positions ->
          if (selectedTab < positions.size) {
            TabRowDefaults.SecondaryIndicator(
              modifier = Modifier.tabIndicatorOffset(positions[selectedTab]),
              color = colors.accent
            )
          }
        },
        divider = { HorizontalDivider(color = colors.border) }
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          modifier = Modifier.testTag("paste_tab_new"),
          text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.CloudUpload,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("New Upload", fontWeight = FontWeight.SemiBold)
            }
          }
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          modifier = Modifier.testTag("paste_tab_recent"),
          text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Recent (${pasteHistory.size})", fontWeight = FontWeight.SemiBold)
            }
          }
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Upload progress or error status banner
      when (uploadState) {
        is PasteUploadState.Uploading -> {
          Surface(
            color = colors.surfaceElevated,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 10.dp)
              .testTag("paste_upload_progress_card")
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Text(
                  text = "Uploading ${uploadState.label}...",
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 12.sp,
                  color = colors.accent,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f)
                )
                TextButton(
                  onClick = onCancelUpload,
                  modifier = Modifier.testTag("paste_cancel_upload_button")
                ) {
                  Text("Cancel", color = colors.alert, fontSize = 12.sp)
                }
              }
              LinearProgressIndicator(
                progress = { uploadState.progress.coerceIn(0f, 1f) },
                color = colors.accent,
                trackColor = colors.canvas,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(6.dp)
              )
            }
          }
        }

        is PasteUploadState.Error -> {
          Surface(
            color = colors.alertContainer,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, colors.alert.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 10.dp)
              .testTag("paste_upload_error_banner")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = uploadState.message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.alert,
                modifier = Modifier.weight(1f)
              )
              IconButton(onClick = onClearError) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = "Dismiss error",
                  tint = colors.alert,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
          }
        }

        PasteUploadState.Idle -> Unit
      }

      if (selectedTab == 0) {
        // New Upload tab
        Column(
          modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          // Optional Description input (applies to media, file, and text uploads)
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "DESCRIPTION (OPTIONAL)",
              fontFamily = JetBrainsMonoFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 11.sp,
              color = colors.textSecondary
            )
            OutlinedTextField(
              value = descriptionDraft,
              onValueChange = { next ->
                if (next.length <= ScuttledPasteParser.MAX_DESCRIPTION_LENGTH) {
                  descriptionDraft = next.replace("\r", "").replace("\n", " ")
                }
              },
              enabled = !isUploading,
              singleLine = true,
              placeholder = {
                Text(
                  text = "Optional caption (sent with upload & link)...",
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 12.sp,
                  color = colors.textMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              },
              trailingIcon = if (descriptionDraft.isNotEmpty() && !isUploading) {
                {
                  IconButton(
                    onClick = { descriptionDraft = "" },
                    modifier = Modifier.testTag("paste_clear_description_button")
                  ) {
                    Icon(
                      imageVector = Icons.Default.Close,
                      contentDescription = stringResource(R.string.cd_clear_paste_description),
                      tint = colors.textSecondary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              } else {
                null
              },
              textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                color = colors.textPrimary
              ),
              shape = RoundedCornerShape(10.dp),
              colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.canvas,
                unfocusedContainerColor = colors.canvas,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = colors.border,
                cursorColor = colors.accent
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("paste_description_input")
            )
          }

          // Media & File Pickers Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            PickerActionCard(
              title = "Photo / Video / GIF",
              subtitle = "Gallery & GIFs",
              icon = Icons.Default.PermMedia,
              accentColor = colors.live,
              enabled = !isUploading,
              tag = "paste_pick_media_button",
              onClick = { onPickMedia(descriptionDraft) },
              modifier = Modifier.weight(1f)
            )
            PickerActionCard(
              title = "Any File",
              subtitle = "Logs, PDFs, ZIPs",
              icon = Icons.Default.AttachFile,
              accentColor = colors.accent,
              enabled = !isUploading,
              tag = "paste_pick_file_button",
              onClick = { onPickAnyFile(descriptionDraft) },
              modifier = Modifier.weight(1f)
            )
          }

          HorizontalDivider(color = colors.border)

          // Text / Code Paste Section
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "TEXT / CODE PASTE",
              fontFamily = JetBrainsMonoFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 11.sp,
              color = colors.accent
            )
            TextButton(
              onClick = {
                val clipText = clipboard.getText()?.text
                if (!clipText.isNullOrEmpty()) {
                  textDraft = clipText
                }
              },
              enabled = !isUploading,
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
              modifier = Modifier.testTag("paste_from_clipboard_button")
            ) {
              Icon(
                imageVector = Icons.Default.ContentPaste,
                contentDescription = stringResource(R.string.cd_paste_clipboard),
                tint = colors.accent,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text("Paste Clipboard", fontSize = 12.sp, color = colors.accent)
            }
          }

          OutlinedTextField(
            value = textDraft,
            onValueChange = { textDraft = it },
            enabled = !isUploading,
            placeholder = {
              Text(
                text = "Paste code, terminal logs, or multi-line text...",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                color = colors.textMuted
              )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(
              fontFamily = JetBrainsMonoFamily,
              fontSize = 12.sp,
              color = colors.textPrimary
            ),
            minLines = 4,
            maxLines = 8,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = colors.canvas,
              unfocusedContainerColor = colors.canvas,
              focusedBorderColor = colors.accent,
              unfocusedBorderColor = colors.border,
              cursorColor = colors.accent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("paste_text_editor_input")
          )

          // Syntax language chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Lang:",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted
            )
            pasteLanguages.forEach { (code, label) ->
              FilterChip(
                selected = selectedLang == code,
                onClick = { selectedLang = code },
                enabled = !isUploading,
                label = { Text(label, fontSize = 11.sp, fontFamily = JetBrainsMonoFamily) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.accentContainer,
                  selectedLabelColor = colors.accent
                ),
                modifier = Modifier.testTag("paste_lang_chip_${code.ifEmpty { "plain" }}")
              )
            }
          }

          Button(
            onClick = { onUploadText(textDraft, selectedLang, descriptionDraft) },
            enabled = !isUploading && textDraft.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
              containerColor = colors.accent,
              contentColor = colors.onAccent
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("paste_upload_text_button")
          ) {
            Icon(
              imageVector = Icons.Default.CloudUpload,
              contentDescription = null,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Upload Text & Insert Link", fontWeight = FontWeight.Bold)
          }

          Spacer(modifier = Modifier.height(12.dp))
        }
      } else {
        // Recent Pastes History tab
        if (pasteHistory.isEmpty()) {
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            contentAlignment = Alignment.Center
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.padding(24.dp)
            ) {
              Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(32.dp)
              )
              Text(
                text = "No recent uploads yet",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
              )
              Text(
                text = "Uploads to scuttled.net/paste are saved here along with their deletion tokens so you can re-share or remove them anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            items(pasteHistory, key = { it.id }) { entry ->
              PasteHistoryRow(
                entry = entry,
                enabled = !isUploading,
                onInsert = {
                  onInsertPaste(entry.url, entry.description)
                  onDismiss()
                },
                onCopy = {
                  clipboard.setText(AnnotatedString(entry.url))
                  onCopyUrl(entry.url)
                },
                onOpen = {
                  if (ScuttledPasteParser.isValidScuttledPasteUrl(entry.url)) {
                    runCatching { uriHandler.openUri(entry.url) }
                  }
                },
                onRequestDelete = { pendingDeleteEntry = entry }
              )
            }
          }
        }
      }
    }
  }

  pendingDeleteEntry?.let { entry ->
    val hasToken = !entry.deleteToken.isNullOrBlank()
    val entryDisplayTitle = entry.description.ifBlank { entry.label }
    AlertDialog(
      onDismissRequest = { pendingDeleteEntry = null },
      containerColor = colors.surface,
      title = {
        Text(
          text = if (hasToken) "Delete from scuttled.net?" else "Remove from history?",
          color = colors.textPrimary,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Text(
          text = if (hasToken) {
            "This will permanently delete \"$entryDisplayTitle\" (${entry.url}) from scuttled.net/paste using your saved deletion token and remove it from your recent list."
          } else {
            "No remote deletion token was returned for \"$entryDisplayTitle\". Remove this item from your local recent uploads list?"
          },
          color = colors.textSecondary
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeletePaste(entry)
            pendingDeleteEntry = null
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = colors.alert,
            contentColor = colors.onAccent
          ),
          modifier = Modifier.testTag("confirm_delete_paste_button")
        ) {
          Text(if (hasToken) "Delete Permanently" else "Remove", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteEntry = null }) {
          Text("Cancel", color = colors.textSecondary)
        }
      }
    )
  }
}

@Composable
private fun PickerActionCard(
  title: String,
  subtitle: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  accentColor: androidx.compose.ui.graphics.Color,
  enabled: Boolean,
  tag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = ScuttleTheme.colors
  Surface(
    onClick = onClick,
    enabled = enabled,
    color = colors.surfaceElevated,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, colors.border),
    modifier = modifier
      .heightIn(min = 76.dp)
      .testTag(tag)
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = accentColor,
        modifier = Modifier.size(22.dp)
      )
      Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun PasteHistoryRow(
  entry: PasteHistoryEntity,
  enabled: Boolean,
  onInsert: () -> Unit,
  onCopy: () -> Unit,
  onOpen: () -> Unit,
  onRequestDelete: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val kind = remember(entry.kind) { PasteKind.fromString(entry.kind) }
  val (badgeBg, badgeFg) = when (kind) {
    PasteKind.TEXT -> colors.accentContainer to colors.accent
    PasteKind.IMAGE, PasteKind.GIF -> colors.liveContainer to colors.live
    PasteKind.VIDEO -> colors.mentionContainer to colors.mention
    PasteKind.FILE -> colors.canvas to colors.textSecondary
  }
  val dateStr = remember(entry.createdAt) {
    SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(entry.createdAt))
  }
  val sizeStr = remember(entry.sizeBytes) { ScuttledPasteParser.formatByteSize(entry.sizeBytes) }

  Surface(
    color = colors.surfaceElevated,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, colors.border),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("paste_history_item_${entry.id}")
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Surface(color = badgeBg, shape = RoundedCornerShape(4.dp)) {
          Text(
            text = kind.badgeLabel,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = badgeFg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }
        Text(
          text = entry.description.ifBlank { entry.label },
          fontFamily = JetBrainsMonoFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 12.sp,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Text(
          text = listOfNotNull(sizeStr.takeIf { it.isNotEmpty() }, dateStr).joinToString(" · "),
          style = MaterialTheme.typography.labelSmall,
          color = colors.textMuted
        )
      }

      if (entry.description.isNotBlank() && entry.label.isNotBlank() && entry.label != entry.description) {
        Text(
          text = entry.label,
          fontFamily = JetBrainsMonoFamily,
          fontSize = 11.sp,
          color = colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Text(
        text = entry.url,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 11.sp,
        color = colors.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        OutlinedButton(
          onClick = onInsert,
          enabled = enabled,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          modifier = Modifier
            .heightIn(min = 40.dp)
            .testTag("paste_history_insert_${entry.id}")
        ) {
          Text("Insert Link", fontSize = 12.sp, color = colors.accent, fontWeight = FontWeight.SemiBold)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onCopy,
            enabled = enabled,
            modifier = Modifier.testTag("paste_history_copy_${entry.id}")
          ) {
            Icon(
              imageVector = Icons.Default.ContentCopy,
              contentDescription = stringResource(R.string.cd_copy_paste_url),
              tint = colors.textSecondary,
              modifier = Modifier.size(18.dp)
            )
          }
          IconButton(
            onClick = onOpen,
            enabled = enabled,
            modifier = Modifier.testTag("paste_history_open_${entry.id}")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.OpenInNew,
              contentDescription = stringResource(R.string.cd_open_paste_url),
              tint = colors.textSecondary,
              modifier = Modifier.size(18.dp)
            )
          }
          IconButton(
            onClick = onRequestDelete,
            enabled = enabled,
            modifier = Modifier.testTag("paste_history_delete_${entry.id}")
          ) {
            Icon(
              imageVector = Icons.Default.DeleteOutline,
              contentDescription = stringResource(R.string.cd_delete_paste),
              tint = colors.alert,
              modifier = Modifier.size(18.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
fun LongPastePromptBanner(
  pastedText: String,
  isUploading: Boolean,
  onUploadNow: () -> Unit,
  onOpenEditor: () -> Unit,
  onKeepAsText: () -> Unit
) {
  val colors = ScuttleTheme.colors
  val lineCount = remember(pastedText) { pastedText.lines().size }
  val charCount = pastedText.length
  val summary = if (lineCount > 1) {
    "Pasted $lineCount lines ($charCount chars) — upload to scuttled.net/paste?"
  } else {
    "Long text pasted ($charCount chars) — upload to scuttled.net/paste?"
  }

  Surface(
    color = colors.surfaceElevated,
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, colors.accent.copy(alpha = 0.45f))
      .testTag("long_paste_prompt_banner")
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = summary,
          fontFamily = JetBrainsMonoFamily,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          color = colors.accent,
          modifier = Modifier.weight(1f)
        )
        IconButton(
          onClick = onKeepAsText,
          modifier = Modifier.size(36.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Keep as plain text",
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp)
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Button(
          onClick = onUploadNow,
          enabled = !isUploading,
          colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent
          ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          modifier = Modifier
            .heightIn(min = 40.dp)
            .testTag("long_paste_upload_button")
        ) {
          Text("Upload & Insert Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
          onClick = onOpenEditor,
          enabled = !isUploading,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier
            .heightIn(min = 40.dp)
            .testTag("long_paste_edit_button")
        ) {
          Text("Edit / Lang", fontSize = 12.sp, color = colors.textPrimary)
        }
        TextButton(
          onClick = onKeepAsText,
          enabled = !isUploading,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
          modifier = Modifier
            .heightIn(min = 40.dp)
            .testTag("long_paste_keep_button")
        ) {
          Text("Keep", fontSize = 12.sp, color = colors.textSecondary)
        }
      }
    }
  }
}
