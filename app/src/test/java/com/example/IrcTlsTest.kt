package com.example

import com.example.irc.IrcTlsHelper
import com.example.irc.TlsHandshakeDiagnosticException
import com.example.irc.TlsUntrustedCertificateException
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyStore
import java.security.Security
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class IrcTlsTest {

  @Test
  fun ipLiteralDetectionWorksForIpv4Ipv6AndHostnames() {
    assertTrue(IrcTlsHelper.isIpLiteral("127.0.0.1"))
    assertTrue(IrcTlsHelper.isIpLiteral("192.168.1.10"))
    assertTrue(IrcTlsHelper.isIpLiteral("::1"))
    assertTrue(IrcTlsHelper.isIpLiteral("2001:db8::1"))
    assertFalse(IrcTlsHelper.isIpLiteral("irc.scuttled.net"))
    assertFalse(IrcTlsHelper.isIpLiteral("irc.libera.chat"))
  }

  @Test
  fun fingerprintNormalizationAndMatching() {
    val rawNoColons = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
    val canonical = IrcTlsHelper.normalizeFingerprint(rawNoColons)
    assertNotNull(canonical)
    assertEquals(
      "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90",
      canonical
    )
    assertTrue(IrcTlsHelper.matchesPinnedFingerprint(rawNoColons, canonical))
    assertFalse(
      IrcTlsHelper.matchesPinnedFingerprint(
        canonical,
        "00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00:00"
      )
    )
    assertNull(IrcTlsHelper.normalizeFingerprint(""))
    assertNull(IrcTlsHelper.normalizeFingerprint("not-a-sha256"))
    assertNull(IrcTlsHelper.normalizeFingerprint("AA:BB:CC"))
  }

  @Test
  fun tofuPinningRejectsUntrustedAcceptsPinnedAndDetectsCertChange() {
    val ksFile = File.createTempFile("scuttle_test_ks", ".p12")
    ksFile.delete()
    try {
      val genProc = ProcessBuilder(
        "keytool", "-genkeypair",
        "-alias", "ircserver",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "7",
        "-storetype", "PKCS12",
        "-keystore", ksFile.absolutePath,
        "-storepass", "changeit",
        "-dname", "CN=irc.scuttled.net, O=2600net Test"
      ).redirectErrorStream(true).start()
      val exit = genProc.waitFor()
      assertEquals("keytool failed to generate test keystore", 0, exit)

      val ks = KeyStore.getInstance("PKCS12")
      ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      kmf.init(ks, "changeit".toCharArray())
      val serverCtx = SSLContext.getInstance("TLS")
      serverCtx.init(kmf.keyManagers, null, null)

      val serverSocket = serverCtx.serverSocketFactory.createServerSocket(0) as SSLServerSocket
      val port = serverSocket.localPort

      val serverThread = thread(start = true) {
        while (!serverSocket.isClosed) {
          val accepted = runCatching { serverSocket.accept() as javax.net.ssl.SSLSocket }.getOrNull() ?: break
          thread(start = true) {
            runCatching {
              accepted.use { client ->
                client.soTimeout = 5000
                client.startHandshake()
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val writer = OutputStreamWriter(client.getOutputStream())
                val firstLine = reader.readLine()
                if (firstLine != null) {
                  writer.write(":irc.scuttled.net 001 testuser :Welcome to 2600net\r\n")
                  writer.flush()
                  reader.readLine()
                }
              }
            }
          }
        }
      }

      // 1. Strict mode (no pin) MUST reject self-signed cert AND capture full cert info + SHA-256
      var capturedFingerprint: String? = null
      try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = null
        )
        fail("Expected TlsUntrustedCertificateException in strict mode")
      } catch (e: TlsUntrustedCertificateException) {
        val cert = e.certInfo
        assertNotNull("Peer certificate info should be captured", cert)
        assertNull("First-time untrusted cert should have no previous pin", e.previousPinnedFingerprint)
        assertTrue(cert!!.subject.contains("irc.scuttled.net"))
        assertTrue(cert.sha256Fingerprint.contains(":"))
        capturedFingerprint = cert.sha256Fingerprint
      }

      // 2. TOFU pinned mode with matching SHA-256 MUST succeed and exchange IRC lines
      val res = IrcTlsHelper.createConnectedTlsSocket(
        host = "127.0.0.1",
        port = port,
        pinnedCertSha256 = capturedFingerprint
      )
      res.socket.use { sock ->
        assertTrue(res.protocol.startsWith("TLS"))
        assertTrue("Expected usedPinnedCert to be true", res.usedPinnedCert)
        assertNotNull(res.peerCert)
        assertEquals(capturedFingerprint, res.peerCert!!.sha256Fingerprint)
        val writer = OutputStreamWriter(sock.getOutputStream())
        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
        writer.write("NICK testuser\r\n")
        writer.flush()
        val line = reader.readLine()
        assertEquals(":irc.scuttled.net 001 testuser :Welcome to 2600net", line)
      }

      // 3. Mismatched pin MUST block connection and report both old pin and new presented fingerprint
      val differentOldPin =
        "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF"
      try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = differentOldPin
        )
        fail("Expected TlsUntrustedCertificateException when pinned cert does not match")
      } catch (e: TlsUntrustedCertificateException) {
        assertEquals(differentOldPin, e.previousPinnedFingerprint)
        assertNotNull("New presented cert should be captured on pin mismatch", e.certInfo)
        assertEquals(capturedFingerprint, e.certInfo!!.sha256Fingerprint)
        assertTrue(e.reason.contains("changed", ignoreCase = true))
      }

      serverSocket.close()
      serverThread.join(3000)
    } finally {
      ksFile.delete()
    }
  }

  @Test
  fun selectProtocolsNeverIncludesDeprecatedTls10OrTls11() {
    val allSupported = setOf("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1", "SSLv3")

    assertEquals(
      listOf("TLSv1.3", "TLSv1.2"),
      IrcTlsHelper.selectProtocols(allSupported, IrcTlsHelper.TlsHandshakeProfile.MODERN)
    )
    assertEquals(
      listOf("TLSv1.2"),
      IrcTlsHelper.selectProtocols(allSupported, IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPACT)
    )
    assertEquals(
      listOf("TLSv1.2"),
      IrcTlsHelper.selectProtocols(allSupported, IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT)
    )
    assertEquals(
      listOf("TLSv1.2"),
      IrcTlsHelper.selectProtocols(allSupported, IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI)
    )
    assertEquals(
      listOf("TLSv1.2", "TLSv1.1", "TLSv1"),
      IrcTlsHelper.selectProtocols(allSupported, IrcTlsHelper.TlsHandshakeProfile.LEGACY_TLS)
    )
  }

  @Test
  fun buildHandshakeProfilesAdaptsToAndroidApiAndTls13Support() {
    val android8Protocols = setOf("TLSv1.2", "TLSv1.1", "TLSv1")
    val android13Protocols = setOf("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1")

    // Android 8 (API 26, no TLS 1.3): skips duplicate TLS12_COMPACT and includes LEGACY_TLS
    assertEquals(
      listOf(
        IrcTlsHelper.TlsHandshakeProfile.MODERN,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI,
        IrcTlsHelper.TlsHandshakeProfile.LEGACY_TLS
      ),
      IrcTlsHelper.buildHandshakeProfiles("irc.scuttled.net", android8Protocols, apiLevel = 26)
    )

    // Android 13 (API 33, has TLS 1.3): includes TLS12_COMPACT and LEGACY_TLS
    assertEquals(
      listOf(
        IrcTlsHelper.TlsHandshakeProfile.MODERN,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPACT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI,
        IrcTlsHelper.TlsHandshakeProfile.LEGACY_TLS
      ),
      IrcTlsHelper.buildHandshakeProfiles("irc.scuttled.net", android13Protocols, apiLevel = 33)
    )

    // Android 15/16 (API 35+): strictly excludes LEGACY_TLS even if TLSv1/1.1 are listed
    assertEquals(
      listOf(
        IrcTlsHelper.TlsHandshakeProfile.MODERN,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPACT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI
      ),
      IrcTlsHelper.buildHandshakeProfiles("irc.scuttled.net", android13Protocols, apiLevel = 35)
    )
    assertEquals(
      listOf(
        IrcTlsHelper.TlsHandshakeProfile.MODERN,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPACT,
        IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI
      ),
      IrcTlsHelper.buildHandshakeProfiles("127.0.0.1", android13Protocols, apiLevel = 36)
    )
  }

  @Test
  fun buildAttemptPlansPrioritizesBcJsseOnAndroid8AndSystemFirstOnAndroid10Plus() {
    val android8OsProtocols = setOf("TLSv1.2", "TLSv1.1", "TLSv1")
    val modernProtocols = setOf("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1")

    // Android 8 (API 26, no OS TLS 1.3): BCJSSE Modern TLS 1.3/1.2 runs FIRST
    val api26Plans = IrcTlsHelper.buildAttemptPlans(
      host = "irc.scuttled.net",
      osSupportedProtocols = android8OsProtocols,
      bcSupportedProtocols = modernProtocols,
      apiLevel = 26,
      bcAvailable = true
    )
    assertEquals(
      listOf(
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.SYSTEM),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.LEGACY_TLS, IrcTlsHelper.TlsEngine.BCJSSE)
      ),
      api26Plans
    )

    // Android 13 (API 33): Native System TLS 1.3 runs first, then BCJSSE TLS 1.3/1.2 fallback, plus Legacy on API < 35
    val api33Plans = IrcTlsHelper.buildAttemptPlans(
      host = "irc.scuttled.net",
      osSupportedProtocols = modernProtocols,
      bcSupportedProtocols = modernProtocols,
      apiLevel = 33,
      bcAvailable = true
    )
    assertEquals(
      listOf(
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.SYSTEM),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.LEGACY_TLS, IrcTlsHelper.TlsEngine.BCJSSE)
      ),
      api33Plans
    )

    // Android 15/16 (API 35+): strictly excludes LEGACY_TLS
    val api35Plans = IrcTlsHelper.buildAttemptPlans(
      host = "irc.scuttled.net",
      osSupportedProtocols = modernProtocols,
      bcSupportedProtocols = modernProtocols,
      apiLevel = 35,
      bcAvailable = true
    )
    assertEquals(
      listOf(
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.SYSTEM),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.MODERN, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_COMPAT, IrcTlsHelper.TlsEngine.BCJSSE),
        IrcTlsHelper.TlsAttemptPlan(IrcTlsHelper.TlsHandshakeProfile.TLS12_NO_SNI, IrcTlsHelper.TlsEngine.BCJSSE)
      ),
      api35Plans
    )
  }

  @Test
  fun connectTimeoutCapsSecondaryIpv6WhenIpv4IsPresent() {
    val ipv4 = InetAddress.getByName("44.236.238.98")
    val ipv6 = InetAddress.getByName("2600:1f14:b65:f603:ccfa:af53:61de:e972")

    assertEquals(IrcTlsHelper.CONNECT_TIMEOUT_MS, IrcTlsHelper.connectTimeoutForAddress(ipv4, hasIpv4 = true))
    assertEquals(
      IrcTlsHelper.SECONDARY_IPV6_CONNECT_TIMEOUT_MS,
      IrcTlsHelper.connectTimeoutForAddress(ipv6, hasIpv4 = true)
    )
    assertEquals(IrcTlsHelper.CONNECT_TIMEOUT_MS, IrcTlsHelper.connectTimeoutForAddress(ipv6, hasIpv4 = false))
  }

  @Test
  fun filterCompactTls12CipherSuitesKeepsOnlySafeDefaultTls12Suites() {
    val defaults = arrayOf(
      "TLS_AES_256_GCM_SHA384",
      "TLS_CHACHA20_POLY1305_SHA256",
      "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
      "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
      "TLS_RSA_WITH_3DES_EDE_CBC_SHA",
      "TLS_EMPTY_RENEGOTIATION_INFO_SCSV",
      "TLS_FALLBACK_SCSV"
    )
    val supported = defaults + arrayOf(
      "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA",
      "TLS_RSA_WITH_AES_256_GCM_SHA384",
      "TLS_RSA_WITH_AES_128_CBC_SHA"
    )

    val compact = IrcTlsHelper.filterCompactTls12CipherSuites(defaults)
    val expanded = IrcTlsHelper.filterSafeCompatCipherSuites(supported, defaults)

    assertEquals(
      listOf(
        "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
        "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
        "TLS_EMPTY_RENEGOTIATION_INFO_SCSV"
      ),
      compact
    )
    assertTrue("Compact cipher list should be smaller than expanded list", compact.size < expanded.size)
  }

  @Test
  fun filterSafeCompatCipherSuitesBlocksWeakCiphersAndKeepsTls12Compat() {
    val defaults = arrayOf(
      "TLS_AES_256_GCM_SHA384",
      "TLS_CHACHA20_POLY1305_SHA256",
      "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256"
    )
    val supported = arrayOf(
      "TLS_AES_256_GCM_SHA384",
      "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
      "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA",
      "TLS_RSA_WITH_AES_256_GCM_SHA384",
      "TLS_RSA_WITH_AES_128_CBC_SHA",
      "TLS_RSA_WITH_NULL_SHA256",
      "TLS_RSA_WITH_RC4_128_SHA",
      "TLS_RSA_WITH_3DES_EDE_CBC_SHA",
      "TLS_DH_anon_WITH_AES_128_GCM_SHA256",
      "TLS_RSA_EXPORT_WITH_DES40_CBC_SHA",
      "TLS_RSA_WITH_NULL_MD5",
      "TLS_EMPTY_RENEGOTIATION_INFO_SCSV",
      "TLS_FALLBACK_SCSV"
    )

    val filtered = IrcTlsHelper.filterSafeCompatCipherSuites(supported, defaults)

    assertEquals(
      listOf(
        "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
        "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA",
        "TLS_RSA_WITH_AES_256_GCM_SHA384",
        "TLS_RSA_WITH_AES_128_CBC_SHA",
        "TLS_EMPTY_RENEGOTIATION_INFO_SCSV"
      ),
      filtered
    )
  }

  @Test
  fun tls12OnlyServerNegotiatesCleanlyWithPinnedCert() {
    val ksFile = File.createTempFile("scuttle_tls12_ks", ".p12")
    ksFile.delete()
    try {
      val genProc = ProcessBuilder(
        "keytool", "-genkeypair",
        "-alias", "ircserver",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "7",
        "-storetype", "PKCS12",
        "-keystore", ksFile.absolutePath,
        "-storepass", "changeit",
        "-dname", "CN=irc.scuttled.net, O=2600net TLS12 Test"
      ).redirectErrorStream(true).start()
      assertEquals(0, genProc.waitFor())

      val ks = KeyStore.getInstance("PKCS12")
      ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      kmf.init(ks, "changeit".toCharArray())
      val serverCtx = SSLContext.getInstance("TLS")
      serverCtx.init(kmf.keyManagers, null, null)

      val serverSocket = serverCtx.serverSocketFactory.createServerSocket(0) as SSLServerSocket
      serverSocket.enabledProtocols = arrayOf("TLSv1.2")
      val port = serverSocket.localPort

      val serverThread = thread(start = true) {
        while (!serverSocket.isClosed) {
          val accepted = runCatching { serverSocket.accept() as javax.net.ssl.SSLSocket }.getOrNull() ?: break
          thread(start = true) {
            runCatching {
              accepted.use { client ->
                client.soTimeout = 5000
                client.startHandshake()
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val writer = OutputStreamWriter(client.getOutputStream())
                if (reader.readLine() != null) {
                  writer.write(":irc.scuttled.net 001 testuser :Welcome over TLSv1.2\r\n")
                  writer.flush()
                }
              }
            }
          }
        }
      }

      val fingerprint = try {
        IrcTlsHelper.createConnectedTlsSocket("127.0.0.1", port, pinnedCertSha256 = null)
        fail("Expected TOFU challenge on self-signed cert")
        ""
      } catch (e: TlsUntrustedCertificateException) {
        assertNotNull(e.certInfo)
        e.certInfo!!.sha256Fingerprint
      }

      val connected = IrcTlsHelper.createConnectedTlsSocket("127.0.0.1", port, pinnedCertSha256 = fingerprint)
      connected.socket.use { sock ->
        assertEquals("TLSv1.2", connected.protocol)
        val writer = OutputStreamWriter(sock.getOutputStream())
        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
        writer.write("NICK testuser\r\n")
        writer.flush()
        assertEquals(":irc.scuttled.net 001 testuser :Welcome over TLSv1.2", reader.readLine())
      }

      serverSocket.close()
      serverThread.join(3000)
    } finally {
      ksFile.delete()
    }
  }

  @Test
  fun connectionResetDuringTier1HandshakeFallsBackToTier2Tls12Compact() {
    val ksFile = File.createTempFile("scuttle_reset_ks", ".p12")
    ksFile.delete()
    try {
      val genProc = ProcessBuilder(
        "keytool", "-genkeypair",
        "-alias", "ircserver",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "7",
        "-storetype", "PKCS12",
        "-keystore", ksFile.absolutePath,
        "-storepass", "changeit",
        "-dname", "CN=irc.scuttled.net, O=2600net Reset Fallback Test"
      ).redirectErrorStream(true).start()
      assertEquals(0, genProc.waitFor())

      val ks = KeyStore.getInstance("PKCS12")
      ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
      val cert = ks.getCertificate("ircserver") as X509Certificate
      val fingerprint = IrcTlsHelper.formatFingerprint(IrcTlsHelper.computeSha256Bytes(cert))

      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      kmf.init(ks, "changeit".toCharArray())
      val serverCtx = SSLContext.getInstance("TLS")
      serverCtx.init(kmf.keyManagers, null, null)

      val rawServer = ServerSocket(0)
      val port = rawServer.localPort
      val attemptCounter = AtomicInteger(0)

      val serverThread = thread(start = true) {
        while (!rawServer.isClosed) {
          val rawClient = runCatching { rawServer.accept() }.getOrNull() ?: break
          val attempt = attemptCounter.incrementAndGet()
          thread(start = true) {
            runCatching {
              rawClient.soTimeout = 5000
              if (attempt == 1) {
                // Simulate remote IRCd resetting TCP immediately upon receiving Tier 1 ClientHello
                rawClient.getInputStream().read()
                runCatching { rawClient.setSoLinger(true, 0) }
                rawClient.close()
              } else {
                val tlsClient = serverCtx.socketFactory.createSocket(
                  rawClient,
                  rawClient.inetAddress.hostAddress,
                  rawClient.port,
                  true
                ) as SSLSocket
                tlsClient.useClientMode = false
                tlsClient.enabledProtocols = arrayOf("TLSv1.2")
                tlsClient.use { client ->
                  client.soTimeout = 5000
                  client.startHandshake()
                  val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                  val writer = OutputStreamWriter(client.getOutputStream())
                  if (reader.readLine() != null) {
                    writer.write(":irc.scuttled.net 001 testuser :Welcome after reset fallback\r\n")
                    writer.flush()
                  }
                }
              }
            }
          }
        }
      }

      val connected = IrcTlsHelper.createConnectedTlsSocket(
        host = "127.0.0.1",
        port = port,
        pinnedCertSha256 = fingerprint,
        retryDelayMs = 0L,
        apiLevel = 35
      )
      connected.socket.use { sock ->
        assertEquals("TLSv1.2", connected.protocol)
        assertEquals("127.0.0.1", connected.resolvedIp)
        assertEquals("BCJSSE", connected.providerName)
        assertNotNull("Expected fallback summary after Tier 1 reset", connected.fallbackSummary)
        assertTrue(
          "Expected BCJSSE fallback in summary, got: ${connected.fallbackSummary}",
          connected.fallbackSummary!!.contains("BCJSSE")
        )
        assertEquals(2, attemptCounter.get())
        val writer = OutputStreamWriter(sock.getOutputStream())
        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
        writer.write("NICK testuser\r\n")
        writer.flush()
        assertEquals(":irc.scuttled.net 001 testuser :Welcome after reset fallback", reader.readLine())
      }

      rawServer.close()
      serverThread.join(3000)
    } finally {
      ksFile.delete()
    }
  }

  @Test
  fun allTiersFailingThrowsDiagnosticExceptionWithPerIpAndTierLines() {
    val rawServer = ServerSocket(0)
    val port = rawServer.localPort

    val serverThread = thread(start = true) {
      while (!rawServer.isClosed) {
        val rawClient = runCatching { rawServer.accept() }.getOrNull() ?: break
        thread(start = true) {
          runCatching {
            rawClient.soTimeout = 3000
            rawClient.getInputStream().read()
            runCatching { rawClient.setSoLinger(true, 0) }
            rawClient.close()
          }
        }
      }
    }

    try {
      try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = null,
          retryDelayMs = 0L,
          apiLevel = 35
        )
        fail("Expected TlsHandshakeDiagnosticException when all tiers are reset by server")
      } catch (ex: TlsHandshakeDiagnosticException) {
        // API 35 IP literal runs MODERN [System], MODERN [BCJSSE], TLS12_NO_SNI [BCJSSE] (3 tiers, no legacy TLS)
        assertEquals(
          "Expected 3 per-tier diagnostic lines, got: ${ex.diagnosticLines}",
          3,
          ex.diagnosticLines.size
        )
        assertTrue(ex.diagnosticLines[0].contains("127.0.0.1:$port"))
        assertTrue(ex.diagnosticLines[0].contains("Tier 1 (Modern TLS 1.3/1.2) [System]"))
        assertTrue(ex.diagnosticLines[1].contains("Tier 1 (Modern TLS 1.3/1.2) [BCJSSE]"))
        assertTrue(ex.diagnosticLines[2].contains("Tier 4 (TLS 1.2 No-SNI) [BCJSSE]"))
      }
    } finally {
      rawServer.close()
      serverThread.join(3000)
    }
  }

  @Test
  fun sameIpRetryPacingDelaysConsecutiveTiersAndRespectsCancellation() {
    val rawServer = ServerSocket(0)
    val port = rawServer.localPort
    val attemptTimes = mutableListOf<Long>()
    val cancelled = AtomicBoolean(false)

    val serverThread = thread(start = true) {
      while (!rawServer.isClosed) {
        val rawClient = runCatching { rawServer.accept() }.getOrNull() ?: break
        synchronized(attemptTimes) {
          attemptTimes += System.currentTimeMillis()
        }
        thread(start = true) {
          runCatching {
            rawClient.soTimeout = 3000
            rawClient.getInputStream().read()
            runCatching { rawClient.setSoLinger(true, 0) }
            rawClient.close()
          }
        }
      }
    }

    try {
      // 1. Verify pacing delay between consecutive tiers on the same IP
      try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = null,
          retryDelayMs = 220L,
          apiLevel = 35
        )
        fail("Expected TlsHandshakeDiagnosticException")
      } catch (_: TlsHandshakeDiagnosticException) {
        synchronized(attemptTimes) {
          assertTrue("Expected at least 2 attempts, got ${attemptTimes.size}", attemptTimes.size >= 2)
          val gapMs = attemptTimes[1] - attemptTimes[0]
          assertTrue("Expected pacing delay >= 180ms between tiers, got ${gapMs}ms", gapMs >= 180L)
        }
      }

      // 2. Verify cancellation stops immediately during pacing sleep before Tier 2
      synchronized(attemptTimes) { attemptTimes.clear() }
      val cancelAfterFirst = AtomicInteger(0)
      try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = null,
          retryDelayMs = 2_000L,
          isCancelled = {
            if (cancelAfterFirst.incrementAndGet() >= 2) {
              cancelled.set(true)
            }
            cancelled.get()
          },
          apiLevel = 35
        )
        fail("Expected InterruptedIOException on cancel")
      } catch (_: InterruptedIOException) {
        synchronized(attemptTimes) {
          assertEquals("Should abort before hitting Tier 2", 1, attemptTimes.size)
        }
      }
    } finally {
      rawServer.close()
      serverThread.join(3000)
    }
  }

  @Test
  fun tierOuterRotationConnectsToHealthySecondIpOnTier1BeforeFallingBack() {
    val ksFile = File.createTempFile("scuttle_multiip_ks", ".p12")
    ksFile.delete()
    try {
      val genProc = ProcessBuilder(
        "keytool", "-genkeypair",
        "-alias", "ircserver",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "7",
        "-storetype", "PKCS12",
        "-keystore", ksFile.absolutePath,
        "-storepass", "changeit",
        "-dname", "CN=irc.scuttled.net, O=2600net Multi-IP Test"
      ).redirectErrorStream(true).start()
      assertEquals(0, genProc.waitFor())

      val ks = KeyStore.getInstance("PKCS12")
      ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
      val cert = ks.getCertificate("ircserver") as X509Certificate
      val fingerprint = IrcTlsHelper.formatFingerprint(IrcTlsHelper.computeSha256Bytes(cert))

      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      kmf.init(ks, "changeit".toCharArray())
      val serverCtx = SSLContext.getInstance("TLS")
      serverCtx.init(kmf.keyManagers, null, null)

      val ip1 = InetAddress.getByName("127.0.0.1")
      val ip2 = InetAddress.getByName("127.0.0.2")
      val brokenIp1Server = ServerSocket(0, 16, ip1)
      val port = brokenIp1Server.localPort
      val healthyIp2Server = serverCtx.serverSocketFactory.createServerSocket(port, 16, ip2) as SSLServerSocket

      val ip1Attempts = AtomicInteger(0)
      val ip1Thread = thread(start = true) {
        while (!brokenIp1Server.isClosed) {
          val raw = runCatching { brokenIp1Server.accept() }.getOrNull() ?: break
          ip1Attempts.incrementAndGet()
          thread(start = true) {
            runCatching {
              raw.soTimeout = 3000
              raw.getInputStream().read()
              runCatching { raw.setSoLinger(true, 0) }
              raw.close()
            }
          }
        }
      }
      val ip2Thread = thread(start = true) {
        while (!healthyIp2Server.isClosed) {
          val client = runCatching { healthyIp2Server.accept() as SSLSocket }.getOrNull() ?: break
          thread(start = true) {
            runCatching {
              client.use { sock ->
                sock.soTimeout = 5000
                sock.startHandshake()
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = OutputStreamWriter(sock.getOutputStream())
                if (reader.readLine() != null) {
                  writer.write(":irc.scuttled.net 001 testuser :Welcome from IP2 Tier 1\r\n")
                  writer.flush()
                }
              }
            }
          }
        }
      }

      try {
        val connected = IrcTlsHelper.createConnectedTlsSocket(
          host = "irc.scuttled.net",
          port = port,
          pinnedCertSha256 = fingerprint,
          retryDelayMs = 2_000L, // Should NOT wait because IP2 is tried immediately on Tier 1
          addressesOverride = listOf(ip1, ip2),
          apiLevel = 35
        )
        connected.socket.use { sock ->
          assertEquals("127.0.0.2", connected.resolvedIp)
          assertEquals("Broken IP1 should only be tried once before rotating to IP2", 1, ip1Attempts.get())
          assertNotNull(connected.fallbackSummary)
          assertTrue(
            "Expected Tier 1 success on IP2, got: ${connected.fallbackSummary}",
            connected.fallbackSummary!!.contains("Tier 1")
          )
          val writer = OutputStreamWriter(sock.getOutputStream())
          val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
          writer.write("NICK testuser\r\n")
          writer.flush()
          assertEquals(":irc.scuttled.net 001 testuser :Welcome from IP2 Tier 1", reader.readLine())
        }
      } finally {
        brokenIp1Server.close()
        healthyIp2Server.close()
        ip1Thread.join(3000)
        ip2Thread.join(3000)
      }
    } finally {
      ksFile.delete()
    }
  }

  @Test
  fun bundledBcJsseNegotiatesRealTls13WithTofuPinningAndNoGlobalProviderMutation() {
    val providersBefore = Security.getProviders().map { it.name }
    assertNotNull("Bundled BCJSSE provider must initialize cleanly", IrcTlsHelper.bundledBcJsseProvider)

    val ksFile = File.createTempFile("scuttle_bcjsse_tls13_ks", ".p12")
    ksFile.delete()
    try {
      val genProc = ProcessBuilder(
        "keytool", "-genkeypair",
        "-alias", "ircserver",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "7",
        "-storetype", "PKCS12",
        "-keystore", ksFile.absolutePath,
        "-storepass", "changeit",
        "-dname", "CN=irc.scuttled.net, O=2600net BCJSSE TLS13 Test"
      ).redirectErrorStream(true).start()
      assertEquals(0, genProc.waitFor())

      val ks = KeyStore.getInstance("PKCS12")
      ksFile.inputStream().use { ks.load(it, "changeit".toCharArray()) }
      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      kmf.init(ks, "changeit".toCharArray())
      val serverCtx = SSLContext.getInstance("TLS")
      serverCtx.init(kmf.keyManagers, null, null)

      val serverSocket = serverCtx.serverSocketFactory.createServerSocket(0) as SSLServerSocket
      serverSocket.enabledProtocols = arrayOf("TLSv1.3")
      val port = serverSocket.localPort

      val serverThread = thread(start = true) {
        while (!serverSocket.isClosed) {
          val accepted = runCatching { serverSocket.accept() as SSLSocket }.getOrNull() ?: break
          thread(start = true) {
            runCatching {
              accepted.use { client ->
                client.soTimeout = 5000
                client.startHandshake()
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val writer = OutputStreamWriter(client.getOutputStream())
                if (reader.readLine() != null) {
                  writer.write(":irc.scuttled.net 001 testuser :Welcome over BCJSSE TLSv1.3\r\n")
                  writer.flush()
                }
              }
            }
          }
        }
      }

      // 1. Android 8 mode (apiLevel = 26) runs BCJSSE Tier 1 first; strict mode rejects self-signed cert
      val fingerprint = try {
        IrcTlsHelper.createConnectedTlsSocket(
          host = "127.0.0.1",
          port = port,
          pinnedCertSha256 = null,
          retryDelayMs = 0L,
          apiLevel = 26
        )
        fail("Expected TlsUntrustedCertificateException in strict mode")
        ""
      } catch (e: TlsUntrustedCertificateException) {
        assertNotNull(e.certInfo)
        e.certInfo!!.sha256Fingerprint
      }

      // 2. Pinned mode succeeds over TLSv1.3 via BCJSSE and exchanges IRC lines
      val connected = IrcTlsHelper.createConnectedTlsSocket(
        host = "127.0.0.1",
        port = port,
        pinnedCertSha256 = fingerprint,
        retryDelayMs = 0L,
        apiLevel = 26
      )
      connected.socket.use { sock ->
        assertEquals("TLSv1.3", connected.protocol)
        assertEquals("BCJSSE", connected.providerName)
        assertTrue(connected.usedPinnedCert)
        assertNull("Tier 1 BCJSSE should succeed without fallback", connected.fallbackSummary)
        val writer = OutputStreamWriter(sock.getOutputStream())
        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
        writer.write("NICK testuser\r\n")
        writer.flush()
        assertEquals(":irc.scuttled.net 001 testuser :Welcome over BCJSSE TLSv1.3", reader.readLine())
      }

      // 3. Global Security providers list must remain completely unmodified
      assertEquals(providersBefore, Security.getProviders().map { it.name })

      serverSocket.close()
      serverThread.join(3000)
    } finally {
      ksFile.delete()
    }
  }
}
