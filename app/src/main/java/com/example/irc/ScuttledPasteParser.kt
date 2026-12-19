package com.example.irc

import com.example.data.db.PasteKind
import com.example.security.SimpleJson
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ParsedPasteResponse(
  val publicUrl: String,
  val slug: String,
  val deleteToken: String?,
  val isPublic: Boolean = false,
  val isDeadDrop: Boolean = false,
  val serverType: String? = null,
  val expiresAt: String = "",
  val sizeBytes: Long? = null
)

object ScuttledPasteParser {
  const val PASTE_ENDPOINT = "https://scuttled.net/paste/"
  const val PASTE_ALLOWED_HOST = "scuttled.net"
  private const val PASTE_PATH_PREFIX = "/paste/"
  private const val LONG_PASTE_DELTA_THRESHOLD = 280
  const val MAX_DESCRIPTION_LENGTH = 200

  // Server v1.1.5 upload limits
  const val MAX_PASTE_BYTES = 500L * 1024L // 500 KB
  const val MAX_IMAGE_BYTES = 10L * 1024L * 1024L // 10 MB
  const val MAX_VIDEO_BYTES = 50L * 1024L * 1024L // 50 MB
  const val MAX_FILE_BYTES = 50L * 1024L * 1024L // 50 MB

  private val URL_REGEX = Regex("""https?://[^\s"'<>)\]]+""", RegexOption.IGNORE_CASE)
  private val TOKEN_LINE_REGEX = Regex(
    """(?im)^(?:delete[-_\s]?)?token\s*[:=]\s*([A-Za-z0-9._~+/=-]+)\s*$"""
  )
  private val QUERY_TOKEN_REGEX = Regex("""[?&]token=([^&#\s]+)""", RegexOption.IGNORE_CASE)
  private val ISO_DATE_REGEX = Regex("""^(\d{4}-\d{2}-\d{2})""")

  private val IMAGE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "webp", "avif", "bmp", "tif", "tiff", "heic", "heif", "svg"
  )
  private val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "webm", "mov", "mkv", "avi", "mpg", "mpeg", "ogv", "3gp"
  )
  private val TEXT_EXTENSIONS = setOf(
    "txt", "log", "md", "json", "xml", "yaml", "yml", "kt", "java", "py", "sh",
    "c", "cpp", "h", "js", "ts", "html", "css", "sql", "diff", "patch"
  )

  /**
   * Parses upload responses from https://scuttled.net/paste/ across JSON
   * (`Accept: application/json`), plain text, multi-line URL + token output, and HTTP headers.
   *
   * Security invariants:
   * - Validates the returned URL targets https://scuttled.net/paste/...
   * - Strips any `?token=...` query parameter from [ParsedPasteResponse.publicUrl]
   *   so private deletion tokens are never accidentally shared into IRC channels.
   * - Dead drops are never listed publicly (`isPublic` is always forced false when `isDeadDrop` is true).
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
    var isPublic = parseTruthyFlag(lowerHeaders["x-public"])
    var isDeadDrop = parseTruthyFlag(lowerHeaders["x-dead-drop"])
    var serverType: String? = null
    var expiresAt = ""
    var sizeBytes: Long? = null

    // 1. RFC 8259 JSON payload support (handles strings, booleans, numbers, nulls)
    if (trimmed.startsWith("{")) {
      val jsonObj = runCatching { SimpleJson.parseObject(trimmed) }.getOrNull()
      if (jsonObj != null) {
        val normalized = jsonObj.entries.associate { (k, v) -> k.lowercase(Locale.ROOT) to v }
        candidateUrl = asNonBlankString(normalized["url"])
          ?: asNonBlankString(normalized["link"])
          ?: asNonBlankString(normalized["paste_url"])
          ?: asNonBlankString(normalized["raw_url"])
        deleteUrl = asNonBlankString(normalized["delete_url"])
          ?: asNonBlankString(normalized["deleteurl"])
        token = asNonBlankString(normalized["delete_token"])
          ?: asNonBlankString(normalized["deletetoken"])
          ?: asNonBlankString(normalized["token"])
          ?: token
        val jsonSlug = asNonBlankString(normalized["slug"])
          ?: asNonBlankString(normalized["id"])
        if (candidateUrl == null && jsonSlug != null) {
          candidateUrl = "$PASTE_ENDPOINT${jsonSlug.trimStart('/')}"
        }
        if (normalized.containsKey("public")) {
          isPublic = parseTruthyFlag(normalized["public"])
        }
        val deadDropValue = normalized["dead_drop"] ?: normalized["deaddrop"] ?: normalized["burn"]
        if (deadDropValue != null) {
          isDeadDrop = parseTruthyFlag(deadDropValue)
        }
        serverType = asNonBlankString(normalized["type"])?.lowercase(Locale.ROOT)
        expiresAt = formatExpiresValue(normalized["expires"])
        sizeBytes = (normalized["size"] as? Number)?.toLong()?.takeIf { it >= 0L }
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
      deleteToken = token?.takeIf { it.isNotBlank() },
      isPublic = if (isDeadDrop) false else isPublic,
      isDeadDrop = isDeadDrop,
      serverType = serverType,
      expiresAt = expiresAt,
      sizeBytes = sizeBytes
    )
  }

  /**
   * Parses the response of `POST /paste/<slug>` (public/unlisted toggle).
   * Returns `null` when the server omits an explicit visibility flag in the response.
   */
  fun parseVisibilityFlag(body: String, headers: Map<String, String> = emptyMap()): Boolean? {
    val trimmed = body.trim()
    if (trimmed.startsWith("{")) {
      val jsonObj = runCatching { SimpleJson.parseObject(trimmed) }.getOrNull()
      if (jsonObj != null) {
        val entry = jsonObj.entries.firstOrNull { (k, _) -> k.equals("public", ignoreCase = true) }
        if (entry != null) {
          return parseTruthyFlag(entry.value)
        }
      }
    }
    val xPublic = headers.entries
      .firstOrNull { (k, _) -> k.equals("x-public", ignoreCase = true) }
      ?.value
    return xPublic?.let(::parseTruthyFlag)
  }

  /**
   * Builds a safe DELETE endpoint URL for `https://scuttled.net/paste/<slug>?token=<token>`.
   */
  fun buildDeleteUrl(slug: String, deleteToken: String): String? {
    val cleanSlug = sanitizeSlug(slug) ?: return null
    val cleanToken = deleteToken.trim()
    if (cleanToken.isEmpty()) return null
    val encodedToken = URLEncoder.encode(cleanToken, StandardCharsets.UTF_8.name())
    return "$PASTE_ENDPOINT$cleanSlug?token=$encodedToken"
  }

  /**
   * Builds a safe POST management endpoint URL for `https://scuttled.net/paste/<slug>`
   * (used to switch between public and unlisted with a deletion token).
   */
  fun buildManageUrl(slug: String): String? {
    val cleanSlug = sanitizeSlug(slug) ?: return null
    return "$PASTE_ENDPOINT$cleanSlug"
  }

  private fun sanitizeSlug(slug: String): String? {
    val cleanSlug = slug.trim().trim('/')
    if (
      cleanSlug.isEmpty() ||
      cleanSlug.contains("..") ||
      cleanSlug.contains('?') ||
      cleanSlug.contains('#') ||
      cleanSlug.any { it.isWhitespace() }
    ) {
      return null
    }
    return cleanSlug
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

  /**
   * Returns the maximum allowed upload size in bytes for a given [PasteKind].
   * Note: text files sent via the `file` field are allowed up to [MAX_FILE_BYTES] because
   * scuttled.net/paste automatically stores oversized text files as download-only files.
   */
  fun maxBytesForUpload(kind: PasteKind, isDirectTextPaste: Boolean): Long {
    if (isDirectTextPaste) return MAX_PASTE_BYTES
    return when (kind) {
      PasteKind.IMAGE -> MAX_IMAGE_BYTES
      PasteKind.VIDEO, PasteKind.GIF -> MAX_VIDEO_BYTES
      PasteKind.TEXT, PasteKind.FILE -> MAX_FILE_BYTES
    }
  }

  fun maxBytesLabelForUpload(kind: PasteKind, isDirectTextPaste: Boolean): String {
    if (isDirectTextPaste) return "500 KB"
    return when (kind) {
      PasteKind.IMAGE -> "10 MB"
      PasteKind.VIDEO, PasteKind.GIF, PasteKind.TEXT, PasteKind.FILE -> "50 MB"
    }
  }

  fun classifyKind(mimeType: String?, fileName: String?): PasteKind {
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
    return when {
      mime == "image/gif" || ext == "gif" -> PasteKind.GIF
      mime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> PasteKind.IMAGE
      mime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> PasteKind.VIDEO
      mime.startsWith("text/") || ext in TEXT_EXTENSIONS -> PasteKind.TEXT
      else -> PasteKind.FILE
    }
  }

  fun mapServerTypeToKind(
    serverType: String?,
    mimeType: String?,
    fileName: String?
  ): PasteKind {
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
    val isGif = mime == "image/gif" || ext == "gif"
    return when (serverType?.trim()?.lowercase(Locale.ROOT)) {
      "paste", "text" -> PasteKind.TEXT
      "image" -> if (isGif) PasteKind.GIF else PasteKind.IMAGE
      "video" -> if (isGif) PasteKind.GIF else PasteKind.VIDEO
      "file" -> PasteKind.FILE
      else -> classifyKind(mimeType, fileName)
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

  private fun asNonBlankString(value: Any?): String? {
    return (value as? String)?.trim()?.takeIf { it.isNotEmpty() }
  }

  private fun parseTruthyFlag(value: Any?): Boolean {
    return when (value) {
      is Boolean -> value
      is Number -> value.toInt() != 0
      is String -> {
        val v = value.trim().lowercase(Locale.ROOT)
        v == "1" || v == "true" || v == "yes" || v == "on"
      }
      else -> false
    }
  }

  private fun formatExpiresValue(value: Any?): String {
    return when (value) {
      null -> ""
      is String -> {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        ISO_DATE_REGEX.find(trimmed)?.groupValues?.getOrNull(1) ?: trimmed.take(32)
      }
      is Number -> {
        val raw = value.toLong()
        if (raw <= 0L) return ""
        val millis = if (raw < 10_000_000_000L) raw * 1000L else raw
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
          timeZone = TimeZone.getTimeZone("UTC")
        }
        fmt.format(Date(millis))
      }
      else -> ""
    }
  }
}
