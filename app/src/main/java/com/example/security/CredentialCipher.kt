package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.data.db.ChatLogEntity
import com.example.data.db.ServerProfileEntity
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface SecretKeyProvider {
  fun getOrCreateKey(): SecretKey
}

interface WrappedKeyStore {
  fun loadWrappedKey(name: String): String?
  fun saveWrappedKey(name: String, wrappedValue: String)
}

/**
 * App-private SharedPreferences store used to read any legacy wrapped chat log DEK during
 * one-time plaintext restoration. Excluded from Android cloud backups and device transfers.
 */
class SharedPrefsWrappedKeyStore(context: Context) : WrappedKeyStore {
  private val prefs = context.applicationContext.getSharedPreferences(
    PREFS_NAME,
    Context.MODE_PRIVATE
  )

  override fun loadWrappedKey(name: String): String? = prefs.getString(name, null)

  override fun saveWrappedKey(name: String, wrappedValue: String) {
    prefs.edit().putString(name, wrappedValue).commit()
  }

  companion object {
    const val PREFS_NAME = "scuttle_irc_wrapped_keys"
  }
}

/**
 * In-memory wrapped key store for JVM unit tests and fallback contexts.
 */
class InMemoryWrappedKeyStore : WrappedKeyStore {
  private val map = HashMap<String, String>()

  override fun loadWrappedKey(name: String): String? = synchronized(this) { map[name] }

  override fun saveWrappedKey(name: String, wrappedValue: String) {
    synchronized(this) { map[name] = wrappedValue }
  }
}

/**
 * Hardware-backed Android Keystore AES-256-GCM Master Key provider.
 * Caches the Keystore key handle in memory to avoid repeated Binder IPC lookups.
 * The key material never leaves the device hardware keystore and is not included in OS backups.
 */
class AndroidKeyStoreKeyProvider(
  private val alias: String = DEFAULT_KEY_ALIAS
) : SecretKeyProvider {

  @Volatile
  private var cachedKey: SecretKey? = null

  override fun getOrCreateKey(): SecretKey {
    cachedKey?.let { return it }
    return synchronized(this) {
      cachedKey?.let { return it }
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      val existing = keyStore.getKey(alias, null) as? SecretKey
      if (existing != null) {
        cachedKey = existing
        return existing
      }

      val keyGenerator = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        ANDROID_KEYSTORE
      )
      val spec = KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build()

      keyGenerator.init(spec)
      keyGenerator.generateKey().also { cachedKey = it }
    }
  }

  companion object {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val DEFAULT_KEY_ALIAS = "scuttle_irc_credential_key_v1"
  }
}

/**
 * Encrypts and decrypts sensitive credential columns (server PASS, SASL, NickServ passwords)
 * stored in local Room tables using Android Keystore AES-256-GCM (`enc:v1:`).
 *
 * Also retains read-only legacy decryption helpers for `log:v1:` and `log:v2:` chat log rows
 * so any rows encrypted by earlier builds are transparently restored back to plaintext once.
 */
class CredentialCipher(
  private val keyProvider: SecretKeyProvider = AndroidKeyStoreKeyProvider(),
  private val wrappedKeyStore: WrappedKeyStore = InMemoryWrappedKeyStore()
) {
  private val dekLock = Any()

  @Volatile
  private var cachedLegacyLogDek: SecretKey? = null

  @Volatile
  private var legacyLogDekChecked: Boolean = false

  fun isEncrypted(storedValue: String): Boolean = storedValue.startsWith(PREFIX)

  fun encrypt(plaintext: String): String =
    encryptWithKeystore(plaintext, PREFIX, CREDENTIAL_AAD)

  /**
   * Decrypts a stored credential value.
   * - Legacy plaintext values (without [PREFIX]) are returned as-is until startup migration runs.
   * - Corrupted or undecryptable ciphertext (e.g., if keystore was reset) returns "" gracefully.
   */
  fun decrypt(storedValue: String): String =
    decryptWithKeystoreOrNull(storedValue, PREFIX, CREDENTIAL_AAD) ?: ""

  fun needsMigration(profile: ServerProfileEntity): Boolean {
    val serverNeeds = profile.serverPassword.isNotEmpty() && !isEncrypted(profile.serverPassword)
    val authNeeds = profile.authPassword.isNotEmpty() && !isEncrypted(profile.authPassword)
    return serverNeeds || authNeeds
  }

  fun encryptProfile(profile: ServerProfileEntity): ServerProfileEntity {
    return profile.copy(
      serverPassword = encrypt(profile.serverPassword),
      authPassword = encrypt(profile.authPassword)
    )
  }

  fun decryptProfile(profile: ServerProfileEntity): ServerProfileEntity {
    return profile.copy(
      serverPassword = decrypt(profile.serverPassword),
      authPassword = decrypt(profile.authPassword)
    )
  }

  fun isLegacyEncryptedLogField(value: String): Boolean =
    value.startsWith(LOG_V2_PREFIX) || value.startsWith(LOG_V1_PREFIX)

  fun hasLegacyEncryptedLogFields(log: ChatLogEntity): Boolean =
    isLegacyEncryptedLogField(log.plainContent) ||
      isLegacyEncryptedLogField(log.rawContent) ||
      isLegacyEncryptedLogField(log.senderNick)

  /**
   * Read-only helper that restores any legacy `log:v1:` or `log:v2:` fields back to plaintext.
   * Returns [log] untouched with zero allocations when no legacy prefix is present.
   */
  fun decryptLegacyChatLogIfNeeded(log: ChatLogEntity): ChatLogEntity {
    if (!hasLegacyEncryptedLogFields(log)) return log
    return log.copy(
      senderNick = decryptLegacyLogField(log.senderNick, fallbackOnError = ""),
      rawContent = decryptLegacyLogField(log.rawContent, fallbackOnError = UNAVAILABLE_LOG_PLACEHOLDER),
      plainContent = decryptLegacyLogField(log.plainContent, fallbackOnError = UNAVAILABLE_LOG_PLACEHOLDER)
    )
  }

  fun decryptLegacyLogField(
    storedValue: String,
    fallbackOnError: String = UNAVAILABLE_LOG_PLACEHOLDER
  ): String {
    if (storedValue.isEmpty()) return ""
    return when {
      storedValue.startsWith(LOG_V2_PREFIX) -> {
        val dek = loadExistingLegacyLogDekOrNull() ?: return fallbackOnError
        decryptWithDekOrNull(storedValue, dek, LOG_V2_PREFIX, LOG_V2_AAD) ?: fallbackOnError
      }
      storedValue.startsWith(LOG_V1_PREFIX) ->
        decryptWithKeystoreOrNull(storedValue, LOG_V1_PREFIX, LOG_V1_AAD) ?: fallbackOnError
      else -> storedValue
    }
  }

  private fun loadExistingLegacyLogDekOrNull(): SecretKey? {
    if (legacyLogDekChecked) return cachedLegacyLogDek
    return synchronized(dekLock) {
      if (legacyLogDekChecked) return cachedLegacyLogDek
      val existingWrapped = wrappedKeyStore.loadWrappedKey(LOG_DEK_STORAGE_KEY)
      val key = if (!existingWrapped.isNullOrBlank()) {
        val unwrappedBytes = unwrapKeyBytesWithMaster(existingWrapped)
        if (unwrappedBytes != null && unwrappedBytes.size == DEK_KEY_LENGTH_BYTES) {
          val spec = SecretKeySpec(unwrappedBytes, "AES")
          unwrappedBytes.fill(0)
          spec
        } else {
          unwrappedBytes?.fill(0)
          null
        }
      } else {
        null
      }
      cachedLegacyLogDek = key
      legacyLogDekChecked = true
      key
    }
  }

  private fun unwrapKeyBytesWithMaster(wrapped: String): ByteArray? {
    if (!wrapped.startsWith(DEK_WRAP_PREFIX)) return null
    return try {
      val payload = wrapped.removePrefix(DEK_WRAP_PREFIX)
      val colonIndex = payload.indexOf(':')
      if (colonIndex <= 0 || colonIndex >= payload.lastIndex) return null
      val iv = Base64Codec.decode(payload.substring(0, colonIndex)) ?: return null
      val ciphertext = Base64Codec.decode(payload.substring(colonIndex + 1)) ?: return null
      if (iv.size != GCM_IV_LENGTH_BYTES || ciphertext.size < GCM_TAG_LENGTH_BITS / 8) return null

      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(
        Cipher.DECRYPT_MODE,
        keyProvider.getOrCreateKey(),
        GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
      )
      cipher.updateAAD(DEK_WRAP_AAD)
      cipher.doFinal(ciphertext)
    } catch (_: Exception) {
      null
    }
  }

  private fun encryptWithKeystore(plaintext: String, prefix: String, aad: ByteArray): String {
    if (plaintext.isEmpty()) return ""
    if (plaintext.startsWith(prefix)) return plaintext

    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, keyProvider.getOrCreateKey())
    cipher.updateAAD(aad)
    val iv = cipher.iv
    val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
    val ciphertext = try {
      cipher.doFinal(plainBytes)
    } finally {
      plainBytes.fill(0)
    }

    val ivB64 = Base64Codec.encode(iv, urlSafe = true, pad = false)
    val ctB64 = Base64Codec.encode(ciphertext, urlSafe = true, pad = false)
    return "$prefix$ivB64:$ctB64"
  }

  private fun decryptWithKeystoreOrNull(storedValue: String, prefix: String, aad: ByteArray): String? {
    if (storedValue.isEmpty()) return ""
    if (!storedValue.startsWith(prefix)) return storedValue

    return try {
      val payload = storedValue.removePrefix(prefix)
      val colonIndex = payload.indexOf(':')
      if (colonIndex <= 0 || colonIndex >= payload.lastIndex) return null
      val iv = Base64Codec.decode(payload.substring(0, colonIndex)) ?: return null
      val ciphertext = Base64Codec.decode(payload.substring(colonIndex + 1)) ?: return null
      if (iv.size != GCM_IV_LENGTH_BYTES || ciphertext.size < GCM_TAG_LENGTH_BITS / 8) return null

      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(
        Cipher.DECRYPT_MODE,
        keyProvider.getOrCreateKey(),
        GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
      )
      cipher.updateAAD(aad)
      val plainBytes = cipher.doFinal(ciphertext)
      try {
        String(plainBytes, StandardCharsets.UTF_8)
      } finally {
        plainBytes.fill(0)
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun decryptWithDekOrNull(
    storedValue: String,
    dek: SecretKey,
    prefix: String,
    aad: ByteArray
  ): String? {
    return try {
      val payload = storedValue.removePrefix(prefix)
      val colonIndex = payload.indexOf(':')
      if (colonIndex <= 0 || colonIndex >= payload.lastIndex) return null
      val iv = Base64Codec.decode(payload.substring(0, colonIndex)) ?: return null
      val ciphertext = Base64Codec.decode(payload.substring(colonIndex + 1)) ?: return null
      if (iv.size != GCM_IV_LENGTH_BYTES || ciphertext.size < GCM_TAG_LENGTH_BITS / 8) return null

      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
      cipher.updateAAD(aad)
      val plainBytes = cipher.doFinal(ciphertext)
      try {
        String(plainBytes, StandardCharsets.UTF_8)
      } finally {
        plainBytes.fill(0)
      }
    } catch (_: Exception) {
      null
    }
  }

  /**
   * Test-only helpers to construct legacy `log:v1:` and `log:v2:` ciphertexts to verify
   * one-time plaintext restoration.
   */
  internal fun encryptLegacyLogFieldV1ForTest(plaintext: String): String =
    encryptWithKeystore(plaintext, LOG_V1_PREFIX, LOG_V1_AAD)

  internal fun encryptLegacyLogFieldV2ForTest(plaintext: String): String {
    val existing = loadExistingLegacyLogDekOrNull()
    val dek = if (existing != null) {
      existing
    } else {
      val raw = ByteArray(DEK_KEY_LENGTH_BYTES).also { SecureRandom().nextBytes(it) }
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, keyProvider.getOrCreateKey())
      cipher.updateAAD(DEK_WRAP_AAD)
      val wrapped = "$DEK_WRAP_PREFIX${Base64Codec.encode(cipher.iv, urlSafe = true, pad = false)}:${
        Base64Codec.encode(cipher.doFinal(raw), urlSafe = true, pad = false)
      }"
      wrappedKeyStore.saveWrappedKey(LOG_DEK_STORAGE_KEY, wrapped)
      val spec = SecretKeySpec(raw, "AES")
      raw.fill(0)
      cachedLegacyLogDek = spec
      legacyLogDekChecked = true
      spec
    }
    val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { SecureRandom().nextBytes(it) }
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
    cipher.updateAAD(LOG_V2_AAD)
    val ct = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    return "$LOG_V2_PREFIX${Base64Codec.encode(iv, urlSafe = true, pad = false)}:${
      Base64Codec.encode(ct, urlSafe = true, pad = false)
    }"
  }

  companion object {
    const val PREFIX = "enc:v1:"
    const val LOG_V1_PREFIX = "log:v1:"
    const val LOG_V2_PREFIX = "log:v2:"
    const val UNAVAILABLE_LOG_PLACEHOLDER = "[Encrypted log unavailable]"
    private const val DEK_WRAP_PREFIX = "dek:v1:"
    private const val LOG_DEK_STORAGE_KEY = "chat_log_dek_v1"
    private const val DEK_KEY_LENGTH_BYTES = 32
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private val CREDENTIAL_AAD = "scuttle-irc-cred-v1".toByteArray(StandardCharsets.UTF_8)
    private val LOG_V1_AAD = "scuttle-irc-chatlog-v1".toByteArray(StandardCharsets.UTF_8)
    private val LOG_V2_AAD = "scuttle-irc-chatlog-v2".toByteArray(StandardCharsets.UTF_8)
    private val DEK_WRAP_AAD = "scuttle-irc-dek-wrap-v1".toByteArray(StandardCharsets.UTF_8)
  }
}
