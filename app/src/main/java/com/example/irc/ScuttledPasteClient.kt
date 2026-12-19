package com.example.irc

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.AppVersionInfo
import com.example.data.db.PasteHistoryEntity
import com.example.data.db.PasteKind
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

sealed interface PasteUploadState {
  data object Idle : PasteUploadState
  data class Uploading(val label: String, val progress: Float) : PasteUploadState
  data class Error(val message: String) : PasteUploadState
}

data class UploadedPasteInsertion(
  val url: String,
  val description: String = "",
  val isDeadDrop: Boolean = false
)

private class PasteHttpException(
  val statusCode: Int,
  message: String
) : IOException(message)

class ScuttledPasteClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(120, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()
) {

  companion object {
    private const val STREAM_BUFFER_SIZE = 16 * 1024
    private const val ACCEPT_JSON = "application/json"
    private val USER_AGENT: String
      get() = AppVersionInfo.pasteUserAgent
  }

  suspend fun uploadText(
    content: String,
    language: String = "",
    description: String = "",
    isPublic: Boolean = false,
    isDeadDrop: Boolean = false,
    onProgress: (Float) -> Unit = {}
  ): Result<PasteHistoryEntity> = withContext(Dispatchers.IO) {
    runCatching {
      val trimmedCheck = content.trim()
      require(trimmedCheck.isNotEmpty()) { "Paste content cannot be empty." }
      val bytes = content.toByteArray(StandardCharsets.UTF_8)
      val maxBytes = ScuttledPasteParser.maxBytesForUpload(PasteKind.TEXT, isDirectTextPaste = true)
      require(bytes.size <= maxBytes) {
        "Text paste is too large (${ScuttledPasteParser.formatByteSize(bytes.size.toLong())}). Maximum size is 500 KB."
      }

      onProgress(0.2f)
      val cleanLang = language.trim().lowercase(Locale.ROOT)
      val cleanDescription = ScuttledPasteParser.sanitizeDescription(description)
      val effectivePublic = !isDeadDrop && isPublic

      fun buildTextRequest(includeDescription: Boolean): Request {
        val multipartBuilder = MultipartBody.Builder()
          .setType(MultipartBody.FORM)
          .addFormDataPart("content", content)
        if (!isDeadDrop) {
          multipartBuilder.addFormDataPart("token", "1")
        }
        if (effectivePublic) {
          multipartBuilder.addFormDataPart("public", "1")
        }
        if (isDeadDrop) {
          multipartBuilder.addFormDataPart("dead_drop", "1")
        }
        if (cleanLang.isNotEmpty() && cleanLang != "plain" && cleanLang != "text") {
          multipartBuilder.addFormDataPart("lang", cleanLang)
        }
        if (includeDescription && cleanDescription.isNotEmpty()) {
          multipartBuilder.addFormDataPart("description", cleanDescription)
        }
        return Request.Builder()
          .url(ScuttledPasteParser.PASTE_ENDPOINT)
          .header("User-Agent", USER_AGENT)
          .header("Accept", ACCEPT_JSON)
          .post(multipartBuilder.build())
          .build()
      }

      onProgress(0.55f)
      val parsed = executeUploadWithDescriptionFallback(
        hasDescription = cleanDescription.isNotEmpty(),
        buildRequest = ::buildTextRequest
      )
      onProgress(1f)

      val resolvedKind = ScuttledPasteParser.mapServerTypeToKind(
        serverType = parsed.serverType,
        mimeType = "text/plain",
        fileName = null
      )
      PasteHistoryEntity(
        url = parsed.publicUrl,
        slug = parsed.slug,
        deleteToken = parsed.deleteToken,
        kind = resolvedKind.name,
        label = ScuttledPasteParser.summarizeTextLabel(content),
        description = cleanDescription,
        mimeType = "text/plain",
        sizeBytes = parsed.sizeBytes ?: bytes.size.toLong(),
        language = cleanLang,
        isPublic = parsed.isPublic,
        isDeadDrop = parsed.isDeadDrop || isDeadDrop,
        expiresAt = parsed.expiresAt,
        createdAt = System.currentTimeMillis()
      )
    }
  }

  suspend fun uploadUri(
    context: Context,
    uri: Uri,
    description: String = "",
    isPublic: Boolean = false,
    isDeadDrop: Boolean = false,
    onProgress: (Float) -> Unit = {}
  ): Result<PasteHistoryEntity> = withContext(Dispatchers.IO) {
    runCatching {
      val resolver = context.contentResolver
      val rawMime = resolver.getType(uri) ?: "application/octet-stream"
      val meta = queryUriMetadata(context, uri, rawMime)
      val localKind = ScuttledPasteParser.classifyKind(rawMime, meta.fileName)
      val maxBytes = ScuttledPasteParser.maxBytesForUpload(localKind, isDirectTextPaste = false)
      val maxLabel = ScuttledPasteParser.maxBytesLabelForUpload(localKind, isDirectTextPaste = false)

      if (meta.sizeBytes > maxBytes) {
        throw IllegalArgumentException(
          "File is too large (${ScuttledPasteParser.formatByteSize(meta.sizeBytes)}). Maximum size is $maxLabel."
        )
      }

      val cleanDescription = ScuttledPasteParser.sanitizeDescription(description)
      val mediaType = rawMime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()
      val effectivePublic = !isDeadDrop && isPublic
      var lastBytesWritten = 0L

      fun buildFileRequest(includeDescription: Boolean): Request {
        val streamingBody = StreamingUriRequestBody(
          context = context,
          uri = uri,
          mediaType = mediaType,
          expectedBytes = meta.sizeBytes,
          maxBytes = maxBytes,
          maxLimitLabel = maxLabel,
          onProgress = onProgress,
          onBytesWritten = { written -> lastBytesWritten = written }
        )
        val multipartBuilder = MultipartBody.Builder()
          .setType(MultipartBody.FORM)
          .addFormDataPart("file", meta.fileName, streamingBody)
        if (!isDeadDrop) {
          multipartBuilder.addFormDataPart("token", "1")
        }
        if (effectivePublic) {
          multipartBuilder.addFormDataPart("public", "1")
        }
        if (isDeadDrop) {
          multipartBuilder.addFormDataPart("dead_drop", "1")
        }
        if (includeDescription && cleanDescription.isNotEmpty()) {
          multipartBuilder.addFormDataPart("description", cleanDescription)
        }
        return Request.Builder()
          .url(ScuttledPasteParser.PASTE_ENDPOINT)
          .header("User-Agent", USER_AGENT)
          .header("Accept", ACCEPT_JSON)
          .post(multipartBuilder.build())
          .build()
      }

      val parsed = executeUploadWithDescriptionFallback(
        hasDescription = cleanDescription.isNotEmpty(),
        buildRequest = ::buildFileRequest
      )
      onProgress(1f)

      val resolvedKind = ScuttledPasteParser.mapServerTypeToKind(
        serverType = parsed.serverType,
        mimeType = rawMime,
        fileName = meta.fileName
      )
      PasteHistoryEntity(
        url = parsed.publicUrl,
        slug = parsed.slug,
        deleteToken = parsed.deleteToken,
        kind = resolvedKind.name,
        label = meta.fileName,
        description = cleanDescription,
        mimeType = rawMime,
        sizeBytes = parsed.sizeBytes ?: maxOf(meta.sizeBytes, lastBytesWritten),
        language = "",
        isPublic = parsed.isPublic,
        isDeadDrop = parsed.isDeadDrop || isDeadDrop,
        expiresAt = parsed.expiresAt,
        createdAt = System.currentTimeMillis()
      )
    }
  }

  suspend fun setPasteVisibility(
    slug: String,
    deleteToken: String,
    isPublic: Boolean
  ): Result<Boolean> = withContext(Dispatchers.IO) {
    runCatching {
      val manageUrl = ScuttledPasteParser.buildManageUrl(slug)
        ?: throw IllegalArgumentException("Invalid paste identifier.")
      val cleanToken = deleteToken.trim()
      require(cleanToken.isNotEmpty()) { "Missing paste deletion token." }

      val body = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("token", cleanToken)
        .addFormDataPart("public", if (isPublic) "1" else "0")
        .build()

      val request = Request.Builder()
        .url(manageUrl)
        .header("User-Agent", USER_AGENT)
        .header("Accept", ACCEPT_JSON)
        .post(body)
        .build()

      httpClient.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          val snippet = bodyStr.trim().take(160)
          val detail = if (snippet.isNotEmpty()) ": $snippet" else ""
          throw IOException("Visibility update failed (HTTP ${response.code})$detail")
        }
        val headerMap = mutableMapOf<String, String>()
        for (i in 0 until response.headers.size) {
          headerMap[response.headers.name(i)] = response.headers.value(i)
        }
        ScuttledPasteParser.parseVisibilityFlag(bodyStr, headerMap) ?: isPublic
      }
    }
  }

  suspend fun deletePaste(slug: String, deleteToken: String): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val deleteUrl = ScuttledPasteParser.buildDeleteUrl(slug, deleteToken)
        ?: throw IllegalArgumentException("Missing or invalid paste deletion token.")

      val request = Request.Builder()
        .url(deleteUrl)
        .header("User-Agent", USER_AGENT)
        .header("Accept", ACCEPT_JSON)
        .delete()
        .build()

      httpClient.newCall(request).execute().use { response ->
        // 2xx = deleted, 404 = already deleted/expired on remote host
        if (!response.isSuccessful && response.code != 404) {
          val errBody = response.body?.string()?.trim().orEmpty().take(140)
          val detail = if (errBody.isNotEmpty()) ": $errBody" else ""
          throw IOException("Delete failed (HTTP ${response.code})$detail")
        }
      }
    }
  }

  private fun executeUploadWithDescriptionFallback(
    hasDescription: Boolean,
    buildRequest: (includeDescription: Boolean) -> Request
  ): ParsedPasteResponse {
    return try {
      executeUploadRequest(buildRequest(hasDescription))
    } catch (ex: PasteHttpException) {
      if (hasDescription && (ex.statusCode == 400 || ex.statusCode == 422)) {
        executeUploadRequest(buildRequest(false))
      } else {
        throw ex
      }
    }
  }

  private fun executeUploadRequest(request: Request): ParsedPasteResponse {
    httpClient.newCall(request).execute().use { response ->
      val bodyStr = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        val snippet = bodyStr.trim().take(160)
        val detail = if (snippet.isNotEmpty()) ": $snippet" else ""
        throw PasteHttpException(response.code, "Upload failed (HTTP ${response.code})$detail")
      }
      val headerMap = mutableMapOf<String, String>()
      for (i in 0 until response.headers.size) {
        headerMap[response.headers.name(i)] = response.headers.value(i)
      }
      return ScuttledPasteParser.parseUploadResponse(bodyStr, headerMap)
    }
  }

  private data class UriFileMeta(
    val fileName: String,
    val sizeBytes: Long
  )

  private fun queryUriMetadata(context: Context, uri: Uri, mimeType: String): UriFileMeta {
    var displayName: String? = null
    var size = -1L
    runCatching {
      context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
            displayName = cursor.getString(nameIdx)
          }
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            size = cursor.getLong(sizeIdx)
          }
        }
      }
    }

    val sanitized = sanitizeFileName(displayName, mimeType)
    return UriFileMeta(fileName = sanitized, sizeBytes = size.coerceAtLeast(0L))
  }

  private fun sanitizeFileName(rawName: String?, mimeType: String): String {
    val base = rawName
      ?.substringAfterLast('/')
      ?.substringAfterLast('\\')
      ?.replace(Regex("""[\r\n\t\u0000"']"""), "_")
      ?.trim()
      ?.takeIf { it.isNotEmpty() }

    if (base != null && base.contains('.')) {
      return base.take(120)
    }

    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
      ?: when {
        mimeType == "image/gif" -> "gif"
        mimeType.startsWith("image/") -> "png"
        mimeType.startsWith("video/") -> "mp4"
        mimeType.startsWith("text/") -> "txt"
        else -> "bin"
      }
    val prefix = base?.take(100) ?: "upload_${System.currentTimeMillis() / 1000}"
    return "$prefix.$ext"
  }

  private class StreamingUriRequestBody(
    private val context: Context,
    private val uri: Uri,
    private val mediaType: MediaType?,
    private val expectedBytes: Long,
    private val maxBytes: Long,
    private val maxLimitLabel: String,
    private val onProgress: (Float) -> Unit,
    private val onBytesWritten: (Long) -> Unit = {}
  ) : RequestBody() {

    @Volatile
    var bytesWritten: Long = 0L
      private set

    override fun contentType(): MediaType? = mediaType

    override fun contentLength(): Long = if (expectedBytes > 0L) expectedBytes else -1L

    override fun writeTo(sink: BufferedSink) {
      val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Unable to read selected file.")
      input.use { stream ->
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L
        var read: Int
        while (stream.read(buffer).also { read = it } != -1) {
          sink.write(buffer, 0, read)
          total += read
          bytesWritten = total
          onBytesWritten(total)
          if (total > maxBytes) {
            throw IOException("File exceeds $maxLimitLabel limit.")
          }
          val progress = if (expectedBytes > 0L) {
            (total.toFloat() / expectedBytes.toFloat()).coerceIn(0.05f, 0.95f)
          } else {
            0.5f
          }
          onProgress(progress)
        }
        if (total == 0L) {
          throw IOException("Selected file is empty.")
        }
      }
    }
  }
}
