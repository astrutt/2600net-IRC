package com.example.irc

import com.example.data.db.PasteKind
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ParsedPasteResponse(
  val publicUrl: String,
  val slug: String,
  val deleteToken: String?
)

object ScuttledPasteParser {
  const val PASTE_ENDPOINT = "https://scuttled.net/paste/"
  const val PASTE_ALLOWED_HOST = "scuttled.net"
  private const val PASTE_PATH_PREFIX = "/paste/"
  private const val LONG_PASTE_DELTA_THRESHOLD = 280
  const val MAX_DESCRIPTION_LENGTH = 200

  private val URL_REGEX = Regex("""https?://[^\s"'<>)\]]+""", RegexOption.IGNORE_CASE)
  private val JSON_FIELD_REGEX = Regex(""""([a-zA-Z0-9_]+)"\s*:\s*"([^"]*)"""")
  private val TOKEN_LINE_REGEX = Regex(
    """(?im)^(?:delete[-_\s]?)?token\s*[:=]\s*([A-Za-z0-9._~+/=-]+)\s*$"""
  )
  private val QUERY_TOKEN_REGEX = Regex("""[?&]token=([^&#\s]+)""", RegexOption.IGNORE_CASE)

  /**
   * Parses upload responses from https://scuttled.net/paste/ across plain text,
   * multi-line URL + token output, JSON responses, and HTTP headers.
   *
   * Security invariant:
   * - Validates the returned URL targets https://scuttled.net/paste/...
   * - Strips any `?token=...` query parameter from [ParsedPasteResponse.publicUrl]
   *   so private deletion tokens are never accidentally shared into IRC channels.
   */
  fun parseUploadResponse(
    body: String,
    headers: Map<String, String> = emptyMap()
  ): ParsedPasteResponse {
    val trimmed = body.trim()
    val lowerHeaders = headers.entries.associate { (k, v) -> k.lowercase(Locale.ROOT) to v.trim() }

    var candidateUrl: String? = null
    var deleteUrl: String? = null
    var token: String? = lowerHeaders["x-delete-token"]
      ?: lowerHeaders["x-token"]
      ?: lowerHeaders["delete-token"]
      ?: lowerHeaders["x-paste-token"]

    // 1. JSON payload support (if server returns JSON)
    if (trimmed.startsWith("{")) {
      val fields = mutableMapOf<String, String>()
      for (match in JSON_FIELD_REGEX.findAll(trimmed)) {
        val key = match.groupValues[1].lowercase(Locale.ROOT)
        val value = match.groupValues[2].replace("\\/", "/")
        fields[key] = value
      }
      candidateUrl = fields["url"] ?: fields["link"] ?: fields["paste_url"] ?: fields["raw_url"]
      deleteUrl = fields["delete_url"] ?: fields["deleteurl"]
      token = fields["delete_token"]
        ?: fields["deletetoken"]
        ?: fields["token"]
        ?: token
      val jsonSlug = fields["slug"] ?: fields["id"]
      if (candidateUrl == null && !jsonSlug.isNullOrBlank()) {
        candidateUrl = "$PASTE_ENDPOINT${jsonSlug.trimStart('/')}"
      }
    }

    // 2. Extract URLs from plain text / curl output
    val allUrls = URL_REGEX.findAll(trimmed).map { it.value.trimEnd('.', ',', ';') }.toList()
    if (candidateUrl == null) {
      candidateUrl = allUrls.firstOrNull { !it.contains("token=", ignoreCase = true) }
        ?: allUrls.firstOrNull()
        ?: lowerHeaders["location"]
    }
    if (deleteUrl == null) {
      deleteUrl = allUrls.firstOrNull { it.contains("token=", ignoreCase = true) }
    }

    // 3. Extract deletion token from deleteUrl, candidateUrl, or "Token: ..." line
    if (token.isNullOrBlank()) {
      token = deleteUrl?.let { extractQueryToken(it) }
        ?: candidateUrl?.let { extractQueryToken(it) }
        ?: TOKEN_LINE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    val rawUrl = candidateUrl?.trim()
      ?: throw IllegalArgumentException("Paste service returned an unrecognized response.")

    val parsedUri = runCatching { URI(rawUrl) }.getOrNull()
      ?: throw IllegalArgumentException("Invalid URL returned by paste service.")

    val scheme = parsedUri.scheme?.lowercase(Locale.ROOT)
    val host = parsedUri.host?.lowercase(Locale.ROOT)
    val path = parsedUri.path.orEmpty()

    if (scheme != "https" || host != PASTE_ALLOWED_HOST || !path.startsWith(PASTE_PATH_PREFIX)) {
      throw IllegalArgumentException("Unexpected paste URL host or scheme.")
    }

    val slug = path.removePrefix(PASTE_PATH_PREFIX).trim('/')
    if (slug.isEmpty() || slug.contains("..") || slug.any { it.isWhitespace() }) {
      throw IllegalArgumentException("Paste service response did not contain a valid paste ID.")
    }

    val cleanPublicUrl = "https://$PASTE_ALLOWED_HOST$PASTE_PATH_PREFIX$slug"
    return ParsedPasteResponse(
      publicUrl = cleanPublicUrl,
      slug = slug,
      deleteToken = token?.takeIf { it.isNotBlank() }
    )
  }

  /**
   * Builds a safe DELETE endpoint URL for https://scuttled.net/paste/<slug>?token=<token>.
   */
  fun buildDeleteUrl(slug: String, deleteToken: String): String? {
    val cleanSlug = slug.trim().trim('/')
    val cleanToken = deleteToken.trim()
    if (cleanSlug.isEmpty() || cleanToken.isEmpty()) return null
    if (cleanSlug.contains("..") || cleanSlug.contains('?') || cleanSlug.contains('#') || cleanSlug.any { it.isWhitespace() }) {
      return null
    }
    val encodedToken = URLEncoder.encode(cleanToken, StandardCharsets.UTF_8.name())
    return "$PASTE_ENDPOINT$cleanSlug?token=$encodedToken"
  }

  /**
   * Validates that a URL is safe to open externally on https://scuttled.net/paste/.
   */
  fun isValidScuttledPasteUrl(url: String): Boolean {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)
    val path = uri.path.orEmpty()
    return scheme == "https" && host == PASTE_ALLOWED_HOST && path.startsWith(PASTE_PATH_PREFIX)
  }

  /**
   * Detects when the user pasted multi-line or long text into the chat composer
   * and should be prompted to upload it to https://scuttled.net/paste instead.
   */
  fun shouldPromptPasteUpload(previousText: String, newText: String): Boolean {
    if (newText.length <= previousText.length) return false
    val trimmed = newText.trim()
    if (trimmed.isEmpty()) return false
    // Skip prompting if the user just pasted a single URL
    if (!newText.contains('\n') && !newText.contains('\r') && URL_REGEX.matches(trimmed)) {
      return false
    }
    val delta = newText.length - previousText.length
    val addedNewline = (newText.contains('\n') || newText.contains('\r')) &&
      !(previousText.contains('\n') || previousText.contains('\r'))
    return addedNewline || delta >= LONG_PASTE_DELTA_THRESHOLD
  }

  fun classifyKind(mimeType: String?, fileName: String?): PasteKind {
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
    return when {
      mime == "image/gif" || ext == "gif" -> PasteKind.GIF
      mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "heic", "avif", "svg") -> PasteKind.IMAGE
      mime.startsWith("video/") || ext in setOf("mp4", "webm", "mov", "mkv", "avi", "m4v", "3gp") -> PasteKind.VIDEO
      mime.startsWith("text/") || ext in setOf("txt", "log", "md", "json", "xml", "yaml", "yml", "kt", "java", "py", "sh", "c", "cpp", "h", "js", "ts", "html", "css", "sql", "diff", "patch") -> PasteKind.TEXT
      else -> PasteKind.FILE
    }
  }

  fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
      bytes < 1024L -> "$bytes B"
      bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
      else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
  }

  fun summarizeTextLabel(content: String): String {
    val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    if (firstLine.isEmpty()) return "Text paste"
    return if (firstLine.length > 48) firstLine.take(47) + "…" else firstLine
  }

  /**
   * Normalizes an optional paste description into a safe single-line string suitable for
   * multipart upload metadata, local history display, and IRC chat insertion.
   */
  fun sanitizeDescription(raw: String): String {
    if (raw.isBlank()) return ""
    val cleaned = buildString(raw.length) {
      for (ch in raw) {
        if (ch < ' ' || ch == '\u007F') {
          append(' ')
        } else {
          append(ch)
        }
      }
    }
      .replace(Regex("""\s+"""), " ")
      .trim()
    return if (cleaned.length > MAX_DESCRIPTION_LENGTH) {
      cleaned.take(MAX_DESCRIPTION_LENGTH).trimEnd()
    } else {
      cleaned
    }
  }

  /**
   * Formats a paste URL with its optional description for insertion into the IRC composer.
   */
  fun formatChatInsertion(url: String, description: String): String {
    val cleanUrl = url.trim()
    val cleanDesc = sanitizeDescription(description)
    return if (cleanDesc.isEmpty()) cleanUrl else "$cleanDesc - $cleanUrl"
  }

  private fun extractQueryToken(url: String): String? {
    return QUERY_TOKEN_REGEX.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
  }
}
