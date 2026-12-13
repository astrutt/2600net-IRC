package com.example.irc

import android.annotation.SuppressLint
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

data class TlsCertInfo(
  val subject: String,
  val issuer: String,
  val validFrom: String,
  val validUntil: String,
  val sha256Fingerprint: String,
  val sanEntries: List<String> = emptyList()
)

data class TlsCertificateChallenge(
  val serverId: Long,
  val serverName: String,
  val host: String,
  val port: Int,
  val reason: String,
  val certInfo: TlsCertInfo?,
  val previousPinnedFingerprint: String? = null
) {
  val isPinMismatch: Boolean
    get() = !previousPinnedFingerprint.isNullOrBlank()
}

class TlsUntrustedCertificateException(
  val reason: String,
  val certInfo: TlsCertInfo?,
  val previousPinnedFingerprint: String? = null,
  cause: Throwable? = null
) : IOException(reason, cause)

data class TlsConnectionResult(
  val socket: SSLSocket,
  val protocol: String,
  val cipherSuite: String,
  val peerCert: TlsCertInfo?,
  val usedPinnedCert: Boolean = false
)

object IrcTlsHelper {

  private const val CONNECT_TIMEOUT_MS = 12_000
  private const val HANDSHAKE_TIMEOUT_MS = 15_000
  private const val READ_TIMEOUT_MS = 180_000

  fun resolveAddressesPreferIpv4(host: String): List<InetAddress> {
    val all = InetAddress.getAllByName(host)
    val ipv4 = all.filterIsInstance<Inet4Address>()
    val others = all.filter { it !is Inet4Address }
    return ipv4 + others
  }

  fun isIpLiteral(host: String): Boolean {
    val trimmed = host.trim().removeSurrounding("[", "]")
    if (trimmed.contains(':')) return true // IPv6 literal
    val parts = trimmed.split('.')
    if (parts.size != 4) return false
    return parts.all { part ->
      val n = part.toIntOrNull()
      n != null && n in 0..255
    }
  }

  fun parseFingerprintBytes(raw: String?): ByteArray? {
    val cleaned = raw
      ?.replace(":", "")
      ?.replace(" ", "")
      ?.replace("\n", "")
      ?.replace("\r", "")
      ?.trim()
      ?.uppercase(Locale.US)
      ?: return null
    if (cleaned.length != 64) return null
    val bytes = ByteArray(32)
    for (i in 0 until 32) {
      val hi = Character.digit(cleaned[i * 2], 16)
      val lo = Character.digit(cleaned[i * 2 + 1], 16)
      if (hi == -1 || lo == -1) return null
      bytes[i] = ((hi shl 4) or lo).toByte()
    }
    return bytes
  }

  fun formatFingerprint(digest: ByteArray): String {
    return digest.joinToString(":") { byte ->
      String.format(Locale.US, "%02X", byte)
    }
  }

  fun normalizeFingerprint(raw: String?): String? {
    val bytes = parseFingerprintBytes(raw) ?: return null
    return formatFingerprint(bytes)
  }

  fun matchesPinnedFingerprint(presentedSha256: String?, pinnedSha256: String?): Boolean {
    val presentedBytes = parseFingerprintBytes(presentedSha256) ?: return false
    val pinnedBytes = parseFingerprintBytes(pinnedSha256) ?: return false
    return MessageDigest.isEqual(presentedBytes, pinnedBytes)
  }

  fun computeSha256Bytes(cert: X509Certificate): ByteArray {
    return MessageDigest.getInstance("SHA-256").digest(cert.encoded)
  }

  fun createConnectedPlainSocket(host: String, port: Int): Socket {
    val addresses = resolveAddressesPreferIpv4(host)
    var lastError: Exception? = null
    for (addr in addresses) {
      val sock = Socket()
      try {
        sock.keepAlive = true
        sock.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
        sock.soTimeout = READ_TIMEOUT_MS
        return sock
      } catch (e: Exception) {
        runCatching { sock.close() }
        lastError = e
      }
    }
    throw lastError ?: IOException("Unable to connect to $host:$port")
  }

  internal enum class TlsHandshakeProfile(
    val sendSni: Boolean,
    val expandCompatCiphers: Boolean
  ) {
    MODERN(sendSni = true, expandCompatCiphers = false),
    TLS12_COMPAT(sendSni = true, expandCompatCiphers = true),
    TLS12_NO_SNI(sendSni = false, expandCompatCiphers = true)
  }

  private val INSECURE_CIPHER_TOKENS = listOf(
    "NULL",
    "EXPORT",
    "ANON",
    "RC4",
    "DES",
    "MD5",
    "ADH",
    "AECDH",
    "PSK",
    "SRP",
    "KRB5",
    "SSL_",
    "SCSV"
  )

  private val TLS13_ONLY_CIPHER_PREFIXES = listOf(
    "TLS_AES_",
    "TLS_CHACHA20_POLY1305_"
  )

  internal fun selectProtocols(
    supported: Set<String>,
    profile: TlsHandshakeProfile
  ): List<String> {
    return when (profile) {
      TlsHandshakeProfile.MODERN ->
        listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
      TlsHandshakeProfile.TLS12_COMPAT,
      TlsHandshakeProfile.TLS12_NO_SNI ->
        // Never request TLSv1 / TLSv1.1: blocked on Android 15+ (API 35+) and insecure
        listOf("TLSv1.2").filter { it in supported }
    }
  }

  internal fun filterSafeCompatCipherSuites(
    supported: Array<String>,
    enabledDefaults: Array<String>
  ): List<String> {
    fun isTls13Only(suite: String): Boolean =
      TLS13_ONLY_CIPHER_PREFIXES.any { suite.startsWith(it, ignoreCase = true) }

    fun isSafeCompat(suite: String): Boolean {
      val upper = suite.uppercase(Locale.US)
      if (isTls13Only(upper)) return false
      return INSECURE_CIPHER_TOKENS.none { upper.contains(it) }
    }

    val ordered = LinkedHashSet<String>()
    // Keep OS-preferred TLS 1.2 defaults first
    for (suite in enabledDefaults) {
      if (isSafeCompat(suite)) {
        ordered.add(suite)
      }
    }
    // Append remaining safe TLS 1.2 cipher suites (e.g., RSA/ECDSA GCM & CBC suites for older IRCds)
    for (suite in supported) {
      if (isSafeCompat(suite)) {
        ordered.add(suite)
      }
    }
    return ordered.toList()
  }

  fun createConnectedTlsSocket(
    host: String,
    port: Int,
    pinnedCertSha256: String? = null
  ): TlsConnectionResult {
    val addresses = resolveAddressesPreferIpv4(host)
    var lastError: Exception? = null
    val profiles = if (isIpLiteral(host)) {
      listOf(TlsHandshakeProfile.MODERN, TlsHandshakeProfile.TLS12_NO_SNI)
    } else {
      listOf(
        TlsHandshakeProfile.MODERN,
        TlsHandshakeProfile.TLS12_COMPAT,
        TlsHandshakeProfile.TLS12_NO_SNI
      )
    }

    for (addr in addresses) {
      for (profile in profiles) {
        try {
          return performHandshakeOnAddress(
            addr = addr,
            host = host,
            port = port,
            pinnedCertSha256 = pinnedCertSha256,
            profile = profile
          )
        } catch (certEx: TlsUntrustedCertificateException) {
          // Don't fall back or try other IPs on cert validation error—prompt user immediately
          throw certEx
        } catch (sslEx: SSLException) {
          lastError = sslEx
          // Continue down the TLS compatibility ladder on this IP
        } catch (ioEx: Exception) {
          lastError = ioEx
          // Non-TLS network failure (timeout/refused/unreachable): skip remaining TLS tiers on this IP
          break
        }
      }
    }

    throw lastError ?: IOException("TLS connection failed to $host:$port")
  }

  private fun performHandshakeOnAddress(
    addr: InetAddress,
    host: String,
    port: Int,
    pinnedCertSha256: String?,
    profile: TlsHandshakeProfile
  ): TlsConnectionResult {
    val pinnedBytes = parseFingerprintBytes(pinnedCertSha256)
    val normalizedPin = pinnedBytes?.let(::formatFingerprint)
    val capturedChain = arrayOfNulls<X509Certificate>(1)
    val matchedPinned = booleanArrayOf(false)

    val trustManager = buildValidatingTrustManager(
      pinnedBytes = pinnedBytes,
      normalizedPin = normalizedPin,
      capturedLeaf = capturedChain,
      matchedPinned = matchedPinned
    )

    val sslContext = SSLContext.getInstance("TLS")
    sslContext.init(null, arrayOf(trustManager), SecureRandom())
    val factory = sslContext.socketFactory

    val plainSocket = Socket()
    var sslSocket: SSLSocket? = null
    try {
      plainSocket.keepAlive = true
      plainSocket.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
      plainSocket.soTimeout = HANDSHAKE_TIMEOUT_MS

      // Pass real hostname when sending SNI so Conscrypt sets peerHost cleanly;
      // pass IP literal on no-SNI fallback so Conscrypt omits the SNI extension completely.
      val socketPeerHost = if (profile.sendSni && !isIpLiteral(host) && host.isNotBlank()) {
        host
      } else {
        addr.hostAddress ?: host
      }
      val wrapped = factory.createSocket(plainSocket, socketPeerHost, port, true) as SSLSocket
      sslSocket = wrapped
      wrapped.soTimeout = HANDSHAKE_TIMEOUT_MS

      configureSocketParameters(
        sslSocket = wrapped,
        host = host,
        verifyHostnameInHandshake = pinnedBytes == null && profile.sendSni,
        profile = profile
      )

      wrapped.startHandshake()

      val session = wrapped.session
      val peerX509 = extractPeerCert(session, capturedChain[0])
      // Always enforce hostname verification against the real host in strict CA mode
      // (including on the no-SNI fallback tier)
      if (!matchedPinned[0]) {
        val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session)
        if (!verified) {
          runCatching { wrapped.close() }
          throw TlsUntrustedCertificateException(
            reason = "Certificate hostname does not match $host",
            certInfo = peerX509?.let(::extractCertInfo),
            previousPinnedFingerprint = normalizedPin
          )
        }
      }

      wrapped.soTimeout = READ_TIMEOUT_MS
      return TlsConnectionResult(
        socket = wrapped,
        protocol = session.protocol ?: "TLS",
        cipherSuite = session.cipherSuite ?: "unknown",
        peerCert = peerX509?.let(::extractCertInfo),
        usedPinnedCert = matchedPinned[0]
      )
    } catch (certEx: TlsUntrustedCertificateException) {
      runCatching { sslSocket?.close() ?: plainSocket.close() }
      throw certEx
    } catch (sslEx: SSLHandshakeException) {
      runCatching { sslSocket?.close() ?: plainSocket.close() }
      val peer = capturedChain[0]
      if (peer != null || isCertificateError(sslEx)) {
        val reason = if (normalizedPin != null && peer != null) {
          "Pinned TLS certificate changed for $host. Review the old and new fingerprints before reconnecting."
        } else {
          describeCertificateFailure(sslEx, host)
        }
        throw TlsUntrustedCertificateException(
          reason = reason,
          certInfo = peer?.let(::extractCertInfo),
          previousPinnedFingerprint = normalizedPin,
          cause = sslEx
        )
      }
      throw sslEx
    } catch (sslEx: SSLException) {
      runCatching { sslSocket?.close() ?: plainSocket.close() }
      val peer = capturedChain[0]
      if (peer != null && isCertificateError(sslEx)) {
        val reason = if (normalizedPin != null) {
          "Pinned TLS certificate changed for $host. Review the old and new fingerprints before reconnecting."
        } else {
          describeCertificateFailure(sslEx, host)
        }
        throw TlsUntrustedCertificateException(
          reason = reason,
          certInfo = extractCertInfo(peer),
          previousPinnedFingerprint = normalizedPin,
          cause = sslEx
        )
      }
      throw sslEx
    } catch (ex: Exception) {
      runCatching { sslSocket?.close() ?: plainSocket.close() }
      throw ex
    }
  }

  private fun configureSocketParameters(
    sslSocket: SSLSocket,
    host: String,
    verifyHostnameInHandshake: Boolean,
    profile: TlsHandshakeProfile
  ) {
    val desiredProtocols = selectProtocols(sslSocket.supportedProtocols.toSet(), profile)
    if (desiredProtocols.isNotEmpty()) {
      sslSocket.enabledProtocols = desiredProtocols.toTypedArray()
    }

    if (profile.expandCompatCiphers) {
      val compatCiphers = filterSafeCompatCipherSuites(
        supported = sslSocket.supportedCipherSuites,
        enabledDefaults = sslSocket.enabledCipherSuites
      )
      if (compatCiphers.isNotEmpty()) {
        runCatching {
          sslSocket.enabledCipherSuites = compatCiphers.toTypedArray()
        }
      }
    }

    val params = sslSocket.sslParameters
    if (profile.sendSni && !isIpLiteral(host) && host.isNotBlank()) {
      runCatching {
        params.serverNames = listOf(SNIHostName(host))
      }
    } else if (!profile.sendSni) {
      runCatching {
        params.serverNames = emptyList()
      }
    }
    // Enforce endpoint hostname verification during handshake when peerHost matches real host;
    // on no-SNI fallback, strict HostnameVerifier.verify(host, session) runs immediately post-handshake.
    params.endpointIdentificationAlgorithm = if (verifyHostnameInHandshake) "HTTPS" else null
    sslSocket.sslParameters = params
  }

  private fun buildValidatingTrustManager(
    pinnedBytes: ByteArray?,
    normalizedPin: String?,
    capturedLeaf: Array<X509Certificate?>,
    matchedPinned: BooleanArray
  ): X509TrustManager {
    val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    tmf.init(null as KeyStore?)
    val delegate = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
      ?: throw IllegalStateException("No system X509TrustManager available")

    fun verifyPinnedOrThrow(chain: Array<out X509Certificate>?, fallbackVerify: () -> Unit) {
      val leaf = chain?.firstOrNull()
        ?: throw CertificateException("Server presented an empty certificate chain")
      capturedLeaf[0] = leaf
      if (pinnedBytes != null) {
        val presentedBytes = computeSha256Bytes(leaf)
        if (MessageDigest.isEqual(presentedBytes, pinnedBytes)) {
          matchedPinned[0] = true
          return
        }
        throw CertificateException(
          "Pinned TLS certificate fingerprint mismatch (expected $normalizedPin)"
        )
      }
      fallbackVerify()
    }

    return if (delegate is X509ExtendedTrustManager) {
      @SuppressLint("CustomX509TrustManager")
      object : X509ExtendedTrustManager() {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
          delegate.checkClientTrusted(chain, authType)
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
          delegate.checkClientTrusted(chain, authType, socket)
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
          delegate.checkClientTrusted(chain, authType, engine)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
          verifyPinnedOrThrow(chain) {
            delegate.checkServerTrusted(chain, authType)
          }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
          verifyPinnedOrThrow(chain) {
            delegate.checkServerTrusted(chain, authType, socket)
          }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
          verifyPinnedOrThrow(chain) {
            delegate.checkServerTrusted(chain, authType, engine)
          }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
      }
    } else {
      @SuppressLint("CustomX509TrustManager")
      object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
          delegate.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
          verifyPinnedOrThrow(chain) {
            delegate.checkServerTrusted(chain, authType)
          }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
      }
    }
  }

  private fun extractPeerCert(
    session: javax.net.ssl.SSLSession,
    captured: X509Certificate?
  ): X509Certificate? {
    if (captured != null) return captured
    return try {
      session.peerCertificates.firstOrNull() as? X509Certificate
    } catch (_: SSLPeerUnverifiedException) {
      null
    }
  }

  fun extractCertInfo(cert: X509Certificate): TlsCertInfo {
    val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val fingerprint = formatFingerprint(computeSha256Bytes(cert))
    val sans = runCatching {
      cert.subjectAlternativeNames
        ?.mapNotNull { entry -> entry.getOrNull(1)?.toString() }
        .orEmpty()
    }.getOrDefault(emptyList())

    return TlsCertInfo(
      subject = cert.subjectX500Principal?.name ?: "Unknown",
      issuer = cert.issuerX500Principal?.name ?: "Unknown",
      validFrom = dateFmt.format(cert.notBefore),
      validUntil = dateFmt.format(cert.notAfter),
      sha256Fingerprint = fingerprint,
      sanEntries = sans
    )
  }

  private fun isCertificateError(ex: Throwable): Boolean {
    var cursor: Throwable? = ex
    while (cursor != null) {
      if (cursor is CertificateException) return true
      val msg = cursor.message.orEmpty().lowercase(Locale.ROOT)
      if (
        msg.contains("trust anchor") ||
        msg.contains("cert") ||
        msg.contains("self-signed") ||
        msg.contains("hostname") ||
        msg.contains("pkix") ||
        msg.contains("expired") ||
        msg.contains("chain validation") ||
        msg.contains("fingerprint")
      ) {
        return true
      }
      cursor = cursor.cause
    }
    return false
  }

  private fun describeCertificateFailure(ex: Throwable, host: String): String {
    val chainText = buildString {
      var c: Throwable? = ex
      while (c != null) {
        if (!c.message.isNullOrBlank()) {
          if (isNotEmpty()) append(" · ")
          append(c.message)
        }
        c = c.cause
      }
    }
    val lower = chainText.lowercase(Locale.ROOT)
    return when {
      lower.contains("fingerprint mismatch") ->
        "Pinned TLS certificate changed for $host"
      lower.contains("hostname") || lower.contains("subject alternative") || lower.contains("no subject") ->
        "Certificate hostname does not match $host"
      lower.contains("expired") ->
        "Server TLS certificate has expired"
      lower.contains("trust anchor") || lower.contains("chain validation") || lower.contains("pkix") ->
        "Self-signed or untrusted TLS certificate"
      chainText.isNotBlank() -> chainText
      else -> "Untrusted TLS certificate for $host"
    }
  }
}
