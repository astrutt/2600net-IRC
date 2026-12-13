package com.example.security

import java.nio.charset.StandardCharsets
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupDecryptionException(
  message: String,
  cause: Throwable? = null
) : Exception(message, cause)

/**
 * Passphrase-based authenticated encryption for portable `.scuttlebackup` files.
 * Uses PBKDF2-HMAC-SHA256 (210,000 iterations, random 16-byte salt) + AES-256-GCM (random 12-byte IV)
 * with header parameters bound via GCM Additional Authenticated Data (AAD).
 */
object BackupCrypto {

  const val APP_ID = "2600net-irc"
  const val FORMAT_VERSION = 1
  const val MIN_PASSPHRASE_LENGTH = 8
  const val DEFAULT_ITERATIONS = 210_000
  private const val MIN_ALLOWED_ITERATIONS = 10_000
  private const val MAX_ALLOWED_ITERATIONS = 2_000_000

  private const val KDF_SHA256 = "PBKDF2WithHmacSHA256"
  private const val KDF_SHA1_LEGACY = "PBKDF2WithHmacSHA1"
  private const val CIPHER_LABEL = "AES-256-GCM"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val KEY_BITS = 256
  private const val SALT_BYTES = 16
  private const val IV_BYTES = 12
  private const val GCM_TAG_BITS = 128

  private val secureRandom = SecureRandom()

  fun encryptToEnvelope(
    plaintextJson: String,
    passphrase: CharArray,
    iterations: Int = DEFAULT_ITERATIONS
  ): String {
    require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
      "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
    }
    val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
    val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
    val (kdfName, derivedKey) = deriveKey(passphrase, salt, iterations, preferredKdf = null)
    val plainBytes = plaintextJson.toByteArray(StandardCharsets.UTF_8)
    try {
      val aad = buildAad(FORMAT_VERSION, kdfName, iterations)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(
        Cipher.ENCRYPT_MODE,
        SecretKeySpec(derivedKey, "AES"),
        GCMParameterSpec(GCM_TAG_BITS, iv)
      )
      cipher.updateAAD(aad)
      val ciphertext = cipher.doFinal(plainBytes)

      val envelope = linkedMapOf<String, Any?>(
        "app" to APP_ID,
        "formatVersion" to FORMAT_VERSION,
        "kdf" to kdfName,
        "iterations" to iterations,
        "cipher" to CIPHER_LABEL,
        "salt" to Base64Codec.encode(salt, urlSafe = false, pad = true),
        "iv" to Base64Codec.encode(iv, urlSafe = false, pad = true),
        "ciphertext" to Base64Codec.encode(ciphertext, urlSafe = false, pad = true)
      )
      return SimpleJson.stringify(envelope, pretty = true)
    } finally {
      derivedKey.fill(0)
      plainBytes.fill(0)
    }
  }

  fun decryptFromEnvelope(envelopeJson: String, passphrase: CharArray): String {
    if (passphrase.isEmpty()) {
      throw BackupDecryptionException("Enter your backup passphrase to decrypt this file.")
    }
    val root = try {
      SimpleJson.parseObject(envelopeJson)
    } catch (e: Exception) {
      throw BackupDecryptionException("This file is not a valid 2600net IRC backup.", e)
    }

    val app = root["app"] as? String
    if (app != APP_ID) {
      throw BackupDecryptionException("This file is not a 2600net IRC backup.")
    }

    val version = (root["formatVersion"] as? Number)?.toInt()
      ?: throw BackupDecryptionException("Backup file is missing a format version.")
    if (version != FORMAT_VERSION) {
      throw BackupDecryptionException("Unsupported backup format version ($version).")
    }

    val kdfName = root["kdf"] as? String
    if (kdfName != KDF_SHA256 && kdfName != KDF_SHA1_LEGACY) {
      throw BackupDecryptionException("Unsupported backup key derivation algorithm.")
    }

    val iterations = (root["iterations"] as? Number)?.toInt()
      ?: throw BackupDecryptionException("Backup file is missing KDF iterations.")
    if (iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
      throw BackupDecryptionException("Backup file contains an invalid iteration count.")
    }

    val cipherLabel = root["cipher"] as? String
    if (cipherLabel != CIPHER_LABEL) {
      throw BackupDecryptionException("Unsupported backup cipher ($cipherLabel).")
    }

    val salt = (root["salt"] as? String)?.let(Base64Codec::decode)
      ?.takeIf { it.size == SALT_BYTES }
      ?: throw BackupDecryptionException("Backup file has an invalid salt.")
    val iv = (root["iv"] as? String)?.let(Base64Codec::decode)
      ?.takeIf { it.size == IV_BYTES }
      ?: throw BackupDecryptionException("Backup file has an invalid IV.")
    val ciphertext = (root["ciphertext"] as? String)?.let(Base64Codec::decode)
      ?.takeIf { it.size >= GCM_TAG_BITS / 8 }
      ?: throw BackupDecryptionException("Backup file is truncated or corrupted.")

    val (_, derivedKey) = try {
      deriveKey(passphrase, salt, iterations, preferredKdf = kdfName)
    } catch (e: Exception) {
      throw BackupDecryptionException("Unable to initialize key derivation ($kdfName).", e)
    }

    try {
      val aad = buildAad(version, kdfName, iterations)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(
        Cipher.DECRYPT_MODE,
        SecretKeySpec(derivedKey, "AES"),
        GCMParameterSpec(GCM_TAG_BITS, iv)
      )
      cipher.updateAAD(aad)
      val plainBytes = cipher.doFinal(ciphertext)
      try {
        return String(plainBytes, StandardCharsets.UTF_8)
      } finally {
        plainBytes.fill(0)
      }
    } catch (e: AEADBadTagException) {
      throw BackupDecryptionException("Incorrect passphrase or tampered backup file.", e)
    } catch (e: Exception) {
      throw BackupDecryptionException("Incorrect passphrase or corrupted backup file.", e)
    } finally {
      derivedKey.fill(0)
    }
  }

  private fun buildAad(version: Int, kdfName: String, iterations: Int): ByteArray {
    return "$APP_ID|v=$version|kdf=$kdfName|iter=$iterations|cipher=$CIPHER_LABEL"
      .toByteArray(StandardCharsets.UTF_8)
  }

  private fun deriveKey(
    passphrase: CharArray,
    salt: ByteArray,
    iterations: Int,
    preferredKdf: String?
  ): Pair<String, ByteArray> {
    val factoryAndName = if (preferredKdf != null) {
      preferredKdf to SecretKeyFactory.getInstance(preferredKdf)
    } else {
      try {
        KDF_SHA256 to SecretKeyFactory.getInstance(KDF_SHA256)
      } catch (_: NoSuchAlgorithmException) {
        KDF_SHA1_LEGACY to SecretKeyFactory.getInstance(KDF_SHA1_LEGACY)
      }
    }
    val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
    try {
      val secret = factoryAndName.second.generateSecret(spec)
      return factoryAndName.first to secret.encoded
    } finally {
      spec.clearPassword()
    }
  }
}
