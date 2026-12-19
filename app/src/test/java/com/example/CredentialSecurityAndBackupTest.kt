package com.example

import com.example.data.db.AuthType
import com.example.data.db.ChannelPrefEntity
import com.example.data.db.ChatLogEntity
import com.example.data.db.HighlightWordEntity
import com.example.data.db.IgnoreEntryEntity
import com.example.data.db.MessageType
import com.example.data.db.ServerProfileEntity
import com.example.data.prefs.AppSettings
import com.example.security.BackupCrypto
import com.example.security.BackupDecryptionException
import com.example.security.Base64Codec
import com.example.security.ConfigBackupManager
import com.example.security.CredentialCipher
import com.example.security.InMemoryWrappedKeyStore
import com.example.security.SecretKeyProvider
import com.example.ui.theme.AppThemeId
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CredentialSecurityAndBackupTest {

  private fun newInMemoryKeyProvider(): SecretKeyProvider {
    val gen = KeyGenerator.getInstance("AES").apply { init(256) }
    val key = gen.generateKey()
    return object : SecretKeyProvider {
      override fun getOrCreateKey(): SecretKey = key
    }
  }

  @Test
  fun base64CodecRoundTripsStandardAndUrlSafe() {
    val samples = listOf(
      ByteArray(0),
      byteArrayOf(0),
      byteArrayOf(0, 1, 2, 3, 250.toByte(), 251.toByte(), 252.toByte(), 255.toByte()),
      "2600net IRC :: UTF-8 \u2605 test".toByteArray(Charsets.UTF_8)
    )
    for (bytes in samples) {
      val std = Base64Codec.encode(bytes, urlSafe = false, pad = true)
      assertArrayEquals(bytes, Base64Codec.decode(std))
      val url = Base64Codec.encode(bytes, urlSafe = true, pad = false)
      assertArrayEquals(bytes, Base64Codec.decode(url))
    }
  }

  @Test
  fun credentialCipherEncryptsWithUniqueIvsAndRoundTrips() {
    val cipher = CredentialCipher(newInMemoryKeyProvider())
    val secret = "s3cr3t-ZNC/pass:with#specials!"

    val enc1 = cipher.encrypt(secret)
    val enc2 = cipher.encrypt(secret)

    assertTrue(cipher.isEncrypted(enc1))
    assertTrue(cipher.isEncrypted(enc2))
    assertFalse(enc1.contains(secret))
    assertNotEquals("Each encryption must use a fresh random IV", enc1, enc2)
    assertEquals(secret, cipher.decrypt(enc1))
    assertEquals(secret, cipher.decrypt(enc2))
    // Encrypting an already encrypted value is idempotent
    assertEquals(enc1, cipher.encrypt(enc1))
  }

  @Test
  fun credentialCipherHandlesEmptyLegacyPlaintextTamperingAndWrongKey() {
    val cipherA = CredentialCipher(newInMemoryKeyProvider())
    val cipherB = CredentialCipher(newInMemoryKeyProvider())

    assertEquals("", cipherA.encrypt(""))
    assertEquals("", cipherA.decrypt(""))

    // Legacy plaintext transparently passes through decrypt until startup migration runs
    assertEquals("legacyPlaintextPw", cipherA.decrypt("legacyPlaintextPw"))

    // Wrong key (e.g. keystore reset / different device) fails gracefully without crashing
    val encryptedByA = cipherA.encrypt("topSecretSasl")
    assertEquals("", cipherB.decrypt(encryptedByA))

    // Tampered ciphertext fails GCM authentication and returns empty string gracefully
    val tamperIdx = encryptedByA.length - 4
    val flipped = if (encryptedByA[tamperIdx] == 'A') 'B' else 'A'
    val tampered = encryptedByA.substring(0, tamperIdx) + flipped + encryptedByA.substring(tamperIdx + 1)
    assertEquals("", cipherA.decrypt(tampered))
  }

  @Test
  fun credentialCipherDetectsAndEncryptsLegacyProfileCredentials() {
    val cipher = CredentialCipher(newInMemoryKeyProvider())
    val legacyProfile = ServerProfileEntity(
      id = 7L,
      name = "My ZNC",
      host = "znc.example.net",
      port = 6697,
      useSsl = true,
      nickname = "phreak",
      altNickname = "phreak_",
      username = "phreak/2600net",
      realName = "Test",
      serverPassword = "znc-pass-value",
      authType = AuthType.SASL_PLAIN.name,
      authUsername = "phreak",
      authPassword = "sasl-secret-value"
    )

    assertTrue(cipher.needsMigration(legacyProfile))
    val encrypted = cipher.encryptProfile(legacyProfile)
    assertFalse(cipher.needsMigration(encrypted))
    assertTrue(cipher.isEncrypted(encrypted.serverPassword))
    assertTrue(cipher.isEncrypted(encrypted.authPassword))
    assertFalse(encrypted.serverPassword.contains("znc-pass-value"))
    assertFalse(encrypted.authPassword.contains("sasl-secret-value"))

    val decrypted = cipher.decryptProfile(encrypted)
    assertEquals("znc-pass-value", decrypted.serverPassword)
    assertEquals("sasl-secret-value", decrypted.authPassword)
  }

  @Test
  fun backupCryptoRejectsWrongPassphraseAndTamperedAadHeader() {
    val payload = """{"hello":"world","secret":"znc-pass-123"}"""
    val passphrase = "correct-horse-battery".toCharArray()
    val envelope = BackupCrypto.encryptToEnvelope(payload, passphrase, iterations = 20_000)

    assertFalse("Plaintext must not appear in encrypted envelope", envelope.contains("znc-pass-123"))
    assertEquals(payload, BackupCrypto.decryptFromEnvelope(envelope, passphrase))

    // Wrong passphrase must throw BackupDecryptionException
    try {
      BackupCrypto.decryptFromEnvelope(envelope, "wrong-passphrase-123".toCharArray())
      fail("Expected BackupDecryptionException for wrong passphrase")
    } catch (e: BackupDecryptionException) {
      assertTrue(e.message!!.contains("passphrase", ignoreCase = true))
    }

    // Tampering with header iterations (bound to GCM AAD) must fail authentication
    val tamperedHeader = envelope.replace("20000", "20001")
    try {
      BackupCrypto.decryptFromEnvelope(tamperedHeader, passphrase)
      fail("Expected BackupDecryptionException for tampered AAD header")
    } catch (_: BackupDecryptionException) {
      // expected
    }
  }

  @Test
  fun configBackupRoundTripPreservesServersPinsRulesSettingsAndOptionalPasswords() {
    val pinnedFp =
      "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
    val servers = listOf(
      ServerProfileEntity(
        id = 10L,
        name = "2600net ZNC",
        host = "znc.scuttled.net",
        port = 6697,
        useSsl = true,
        pinnedCertSha256 = pinnedFp,
        nickname = "andrew",
        altNickname = "andrew_",
        username = "andrew/2600net",
        realName = "Andrew",
        serverPassword = "znc-server-password",
        authType = AuthType.SASL_PLAIN.name,
        authUsername = "andrew",
        authPassword = "my-sasl-password",
        autoJoinChannels = "##2600, #ops secretkey",
        autoConnect = true,
        loggingEnabled = true,
        customQuitMessage = "Later!"
      )
    )
    val channelPrefs = listOf(
      ChannelPrefEntity(
        serverId = 10L,
        bufferKey = "##2600",
        displayName = "##2600",
        isMuted = true,
        loggingOverride = -1
      )
    )
    val highlights = listOf(HighlightWordEntity(id = 1L, keyword = "bouncer"))
    val ignores = listOf(
      IgnoreEntryEntity(id = 1L, pattern = "spammer!*@*", serverId = null),
      IgnoreEntryEntity(id = 2L, pattern = "troll", serverId = 10L)
    )
    val defaultSettings = AppSettings()
    assertTrue("closeKeyboardOnSend should default to true", defaultSettings.closeKeyboardOnSend)
    assertTrue("sortChannelsAlphabetically should default to true", defaultSettings.sortChannelsAlphabetically)
    assertFalse("sortAutoJoinChannelsFirst should default to false", defaultSettings.sortAutoJoinChannelsFirst)
    assertTrue("use24HourClock should default to true", defaultSettings.use24HourClock)
    assertFalse("showSeconds should default to false", defaultSettings.showSeconds)
    assertFalse("showUserModeSymbols should default to false", defaultSettings.showUserModeSymbols)
    assertTrue("colorizeNicknames should default to true", defaultSettings.colorizeNicknames)
    assertFalse("collapseJoinPartEvents should default to false", defaultSettings.collapseJoinPartEvents)
    assertTrue("suggestNicknamesAsYouType should default to true", defaultSettings.suggestNicknamesAsYouType)
    val settings = AppSettings(
      themeId = AppThemeId.RETRO_CRT,
      chatFontSizeSp = 15,
      showTimestamps = false,
      use24HourClock = false,
      showSeconds = true,
      showUserModeSymbols = true,
      colorizeNicknames = false,
      collapseJoinPartEvents = true,
      suggestNicknamesAsYouType = false,
      routeNoticesToActiveBuffer = true,
      closeKeyboardOnSend = false,
      sortChannelsAlphabetically = false,
      sortAutoJoinChannelsFirst = true,
      ctcpStealthMode = true,
      defaultQuitMessage = "Peace out"
    )

    // 1. Export WITH passwords
    val payloadWithPw = ConfigBackupManager.buildPayload(
      servers = servers,
      channelPrefs = channelPrefs,
      highlightWords = highlights,
      ignoreEntries = ignores,
      settings = settings,
      includePasswords = true
    )
    val encryptedWithPw = ConfigBackupManager.encryptBackup(
      payload = payloadWithPw,
      passphrase = "my-strong-passphrase".toCharArray(),
      iterations = 20_000
    )
    assertFalse(encryptedWithPw.contains("znc-server-password"))
    assertFalse(encryptedWithPw.contains("my-sasl-password"))

    val restoredWithPw = ConfigBackupManager.decryptBackup(
      envelopeJson = encryptedWithPw,
      passphrase = "my-strong-passphrase".toCharArray()
    )
    assertTrue(restoredWithPw.passwordsIncluded)
    assertEquals(1, restoredWithPw.servers.size)
    val s = restoredWithPw.servers.first()
    assertEquals("2600net ZNC", s.name)
    assertEquals(pinnedFp, s.pinnedCertSha256)
    assertEquals("znc-server-password", s.serverPassword)
    assertEquals("my-sasl-password", s.authPassword)
    assertEquals("##2600, #ops secretkey", s.autoJoinChannels)
    assertEquals(1, restoredWithPw.channelPrefs.size)
    assertEquals(-1, restoredWithPw.channelPrefs.first().loggingOverride)
    assertEquals(listOf("bouncer"), restoredWithPw.highlightWords)
    assertEquals(2, restoredWithPw.ignoreEntries.size)
    assertEquals(null, restoredWithPw.ignoreEntries[0].serverIndex)
    assertEquals(0, restoredWithPw.ignoreEntries[1].serverIndex)
    assertEquals(AppThemeId.RETRO_CRT, restoredWithPw.settings.themeId)
    assertEquals(15, restoredWithPw.settings.chatFontSizeSp)
    assertFalse(restoredWithPw.settings.closeKeyboardOnSend)
    assertFalse(restoredWithPw.settings.sortChannelsAlphabetically)
    assertTrue(restoredWithPw.settings.sortAutoJoinChannelsFirst)
    assertFalse(restoredWithPw.settings.use24HourClock)
    assertTrue(restoredWithPw.settings.showSeconds)
    assertTrue(restoredWithPw.settings.showUserModeSymbols)
    assertFalse(restoredWithPw.settings.colorizeNicknames)
    assertTrue(restoredWithPw.settings.collapseJoinPartEvents)
    assertFalse(restoredWithPw.settings.suggestNicknamesAsYouType)
    assertTrue(restoredWithPw.settings.ctcpStealthMode)

    // 2. Export WITHOUT passwords strips secrets cleanly
    val payloadNoPw = ConfigBackupManager.buildPayload(
      servers = servers,
      channelPrefs = channelPrefs,
      highlightWords = highlights,
      ignoreEntries = ignores,
      settings = settings,
      includePasswords = false
    )
    val encryptedNoPw = ConfigBackupManager.encryptBackup(
      payload = payloadNoPw,
      passphrase = "my-strong-passphrase".toCharArray(),
      iterations = 20_000
    )
    val restoredNoPw = ConfigBackupManager.decryptBackup(
      envelopeJson = encryptedNoPw,
      passphrase = "my-strong-passphrase".toCharArray()
    )
    assertFalse(restoredNoPw.passwordsIncluded)
    assertEquals("", restoredNoPw.servers.first().serverPassword)
    assertEquals("", restoredNoPw.servers.first().authPassword)
    assertEquals(pinnedFp, restoredNoPw.servers.first().pinnedCertSha256)
  }

  @Test
  fun legacyEncryptedChatLogsV1AndV2RestoreCleanlyWhilePlaintextPassesThroughUntouched() {
    val sharedKeyProvider = newInMemoryKeyProvider()
    val wrappedStore = InMemoryWrappedKeyStore()
    val cipherA = CredentialCipher(sharedKeyProvider, wrappedStore)
    val cipherB = CredentialCipher(newInMemoryKeyProvider(), InMemoryWrappedKeyStore())

    val plaintextLog = ChatLogEntity(
      id = 42L,
      serverId = 10L,
      bufferKey = "##2600",
      bufferDisplayName = "##2600",
      timestamp = 1_700_000_000_000L,
      senderNick = "phreak",
      messageType = MessageType.PRIVMSG.name,
      rawContent = "\u0002Meet at midnight\u0002",
      plainContent = "Meet at midnight",
      isHighlight = true,
      isOutgoing = false
    )

    // Plaintext logs do not trigger decryption and return the exact same instance
    assertFalse(cipherA.hasLegacyEncryptedLogFields(plaintextLog))
    assertSame(plaintextLog, cipherA.decryptLegacyChatLogIfNeeded(plaintextLog))

    // Legacy log:v1: row restores cleanly back to plaintext
    val legacyV1Row = plaintextLog.copy(
      id = 43L,
      senderNick = cipherA.encryptLegacyLogFieldV1ForTest("phreak"),
      rawContent = cipherA.encryptLegacyLogFieldV1ForTest("\u0002Meet at midnight\u0002"),
      plainContent = cipherA.encryptLegacyLogFieldV1ForTest("Meet at midnight")
    )
    assertTrue(cipherA.hasLegacyEncryptedLogFields(legacyV1Row))
    val restoredV1 = cipherA.decryptLegacyChatLogIfNeeded(legacyV1Row)
    assertFalse(cipherA.hasLegacyEncryptedLogFields(restoredV1))
    assertEquals("phreak", restoredV1.senderNick)
    assertEquals("\u0002Meet at midnight\u0002", restoredV1.rawContent)
    assertEquals("Meet at midnight", restoredV1.plainContent)

    // Legacy log:v2: row restores cleanly even across a simulated restart with a fresh CredentialCipher
    val legacyV2Row = plaintextLog.copy(
      id = 44L,
      senderNick = cipherA.encryptLegacyLogFieldV2ForTest("phreak"),
      rawContent = cipherA.encryptLegacyLogFieldV2ForTest("\u0002Meet at midnight\u0002"),
      plainContent = cipherA.encryptLegacyLogFieldV2ForTest("Meet at midnight")
    )
    val cipherAfterRestart = CredentialCipher(sharedKeyProvider, wrappedStore)
    assertTrue(cipherAfterRestart.hasLegacyEncryptedLogFields(legacyV2Row))
    val restoredV2 = cipherAfterRestart.decryptLegacyChatLogIfNeeded(legacyV2Row)
    assertFalse(cipherAfterRestart.hasLegacyEncryptedLogFields(restoredV2))
    assertEquals("phreak", restoredV2.senderNick)
    assertEquals("\u0002Meet at midnight\u0002", restoredV2.rawContent)
    assertEquals("Meet at midnight", restoredV2.plainContent)

    // Domain separation: credential enc:v1: ciphertext cannot decrypt as log:v1: or log:v2:
    val credCiphertext = cipherA.encrypt("Meet at midnight")
    val crossDomainV1 = CredentialCipher.LOG_V1_PREFIX + credCiphertext.removePrefix(CredentialCipher.PREFIX)
    val crossDomainV2 = CredentialCipher.LOG_V2_PREFIX + credCiphertext.removePrefix(CredentialCipher.PREFIX)
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, cipherA.decryptLegacyLogField(crossDomainV1))
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, cipherA.decryptLegacyLogField(crossDomainV2))

    // Wrong key / keystore reset falls back gracefully without crashing
    val wrongKeyV1 = cipherB.decryptLegacyChatLogIfNeeded(legacyV1Row)
    assertEquals("", wrongKeyV1.senderNick)
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, wrongKeyV1.rawContent)
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, wrongKeyV1.plainContent)

    val wrongKeyV2 = cipherB.decryptLegacyChatLogIfNeeded(legacyV2Row)
    assertEquals("", wrongKeyV2.senderNick)
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, wrongKeyV2.rawContent)
    assertEquals(CredentialCipher.UNAVAILABLE_LOG_PLACEHOLDER, wrongKeyV2.plainContent)
  }

  @Test
  fun configBackupRoundTripsOptionalChatLogsAndMaintainsV1Compatibility() {
    val servers = listOf(
      ServerProfileEntity(
        id = 10L,
        name = "2600net",
        host = "irc.scuttled.net",
        port = 6697,
        useSsl = true,
        nickname = "andrew",
        altNickname = "andrew_",
        username = "andrew",
        realName = "Andrew"
      )
    )
    val logs = listOf(
      ChatLogEntity(
        id = 1L,
        serverId = 10L,
        bufferKey = "##2600",
        bufferDisplayName = "##2600",
        timestamp = 1_700_000_001_000L,
        senderNick = "alice",
        messageType = MessageType.PRIVMSG.name,
        rawContent = "Secret channel message",
        plainContent = "Secret channel message",
        isHighlight = true,
        isOutgoing = false
      ),
      ChatLogEntity(
        id = 2L,
        serverId = 10L,
        bufferKey = "bob",
        bufferDisplayName = "Bob",
        timestamp = 1_700_000_002_000L,
        senderNick = "andrew",
        messageType = MessageType.ACTION.name,
        rawContent = "waves",
        plainContent = "waves",
        isHighlight = false,
        isOutgoing = true
      )
    )
    val settings = AppSettings()

    // 1. Export WITH chat logs
    val withLogsPayload = ConfigBackupManager.buildPayload(
      servers = servers,
      channelPrefs = emptyList(),
      highlightWords = emptyList(),
      ignoreEntries = emptyList(),
      settings = settings,
      includePasswords = false,
      includeChatLogs = true,
      chatLogs = logs
    )
    val encryptedWithLogs = ConfigBackupManager.encryptBackup(
      payload = withLogsPayload,
      passphrase = "backup-log-passphrase".toCharArray(),
      iterations = 20_000
    )
    assertFalse(encryptedWithLogs.contains("Secret channel message"))
    assertFalse(encryptedWithLogs.contains("alice"))

    val restoredWithLogs = ConfigBackupManager.decryptBackup(
      envelopeJson = encryptedWithLogs,
      passphrase = "backup-log-passphrase".toCharArray()
    )
    assertTrue(restoredWithLogs.logsIncluded)
    assertEquals(2, restoredWithLogs.chatLogs.size)
    assertEquals("##2600", restoredWithLogs.chatLogs[0].bufferKey)
    assertEquals("alice", restoredWithLogs.chatLogs[0].senderNick)
    assertEquals("Secret channel message", restoredWithLogs.chatLogs[0].plainContent)
    assertTrue(restoredWithLogs.chatLogs[0].isHighlight)
    assertEquals(MessageType.ACTION.name, restoredWithLogs.chatLogs[1].messageType)
    assertTrue(restoredWithLogs.chatLogs[1].isOutgoing)

    // 2. Export WITHOUT chat logs omits logs cleanly
    val withoutLogsPayload = ConfigBackupManager.buildPayload(
      servers = servers,
      channelPrefs = emptyList(),
      highlightWords = emptyList(),
      ignoreEntries = emptyList(),
      settings = settings,
      includePasswords = false,
      includeChatLogs = false,
      chatLogs = logs
    )
    val restoredWithoutLogs = ConfigBackupManager.decryptBackup(
      envelopeJson = ConfigBackupManager.encryptBackup(
        payload = withoutLogsPayload,
        passphrase = "backup-log-passphrase".toCharArray(),
        iterations = 20_000
      ),
      passphrase = "backup-log-passphrase".toCharArray()
    )
    assertFalse(restoredWithoutLogs.logsIncluded)
    assertTrue(restoredWithoutLogs.chatLogs.isEmpty())

    // 3. Backward compatibility: legacy v1 payload lacking logsIncluded/chatLogs parses cleanly
    val legacyV1Json =
      """{"schemaVersion":1,"exportedAt":1700000000000,"passwordsIncluded":false,"servers":[{"name":"2600net","host":"irc.scuttled.net","port":6697,"useSsl":true,"nickname":"andrew"}],"channelPrefs":[],"highlightWords":[],"ignoreEntries":[],"settings":{}}"""
    val parsedLegacy = ConfigBackupManager.parsePayload(legacyV1Json)
    assertFalse(parsedLegacy.logsIncluded)
    assertTrue(parsedLegacy.chatLogs.isEmpty())
    assertEquals(1, parsedLegacy.servers.size)
    assertTrue(parsedLegacy.settings.sortChannelsAlphabetically)
    assertFalse(parsedLegacy.settings.sortAutoJoinChannelsFirst)
    assertTrue(parsedLegacy.settings.use24HourClock)
    assertFalse(parsedLegacy.settings.showSeconds)
    assertFalse(parsedLegacy.settings.showUserModeSymbols)
    assertTrue(parsedLegacy.settings.colorizeNicknames)
    assertFalse(parsedLegacy.settings.collapseJoinPartEvents)
    assertTrue(parsedLegacy.settings.suggestNicknamesAsYouType)
  }

  @Test
  fun serverProfileAutoJoinTogglePreservesKeysAndHandlesCaseInsensitively() {
    val base = ServerProfileEntity(
      id = 1L,
      name = "2600net",
      host = "irc.scuttled.net",
      nickname = "phreak",
      altNickname = "phreak_",
      username = "phreak",
      realName = "Phreak",
      autoJoinChannels = "##2600, #Ops secretkey"
    )

    assertTrue(base.isAutoJoinChannel("##2600"))
    assertTrue(base.isAutoJoinChannel("#ops"))
    assertFalse(base.isAutoJoinChannel("#linux"))

    // Adding a new channel appends it while preserving existing channel keys
    val (afterAdd, addedFlag) = base.withToggledAutoJoinChannel("#Linux")
    assertTrue(addedFlag)
    assertEquals("##2600, #Ops secretkey, #Linux", afterAdd.autoJoinChannels)
    assertTrue(afterAdd.isAutoJoinChannel("#linux"))

    // Removing a channel is case-insensitive and leaves unrelated entries + keys intact
    val (afterRemove, removedFlag) = afterAdd.withToggledAutoJoinChannel("##2600")
    assertFalse(removedFlag)
    assertEquals("#Ops secretkey, #Linux", afterRemove.autoJoinChannels)
    assertFalse(afterRemove.isAutoJoinChannel("##2600"))
    assertEquals(listOf("#Ops" to "secretkey", "#Linux" to null), afterRemove.parsedAutoJoinChannels())

    // Missing # prefix is normalized, and & local channels keep their & prefix
    val (afterLocalAdd, localAdded) = afterRemove.withToggledAutoJoinChannel("&local")
    assertTrue(localAdded)
    assertTrue(afterLocalAdd.isAutoJoinChannel("&LOCAL"))
    assertEquals("#Ops secretkey, #Linux, &local", afterLocalAdd.autoJoinChannels)
  }
}
