package com.example

import com.example.irc.IrcTlsHelper
import com.example.irc.TlsUntrustedCertificateException
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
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
}
