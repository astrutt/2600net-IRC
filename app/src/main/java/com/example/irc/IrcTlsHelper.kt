package com.example.irc

import android.annotation.SuppressLint
import android.os.Build
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Provider
import java.security.SecureRandom
import java.security.cert.CertPathBuilderException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import org.bouncycastle.tls.TlsException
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

class TlsHandshakeDiagnosticException(
  message: String,
  val diagnosticLines: List<String>,
  cause: Throwable? = null
) : IOException(message, cause)

data class TlsConnectionResult(
  val socket: SSLSocket,
  val protocol: String,
  val cipherSuite: String,
  val peerCert: TlsCertInfo?,
  val usedPinnedCert: Boolean = false,
  val resolvedIp: String = "",
  val fallbackSummary: String? = null,
  val providerName: String = ""
)

object IrcTlsHelper {

  internal const val CONNECT_TIMEOUT_MS = 10_000
  internal const val SECONDARY_IPV6_CONNECT_TIMEOUT_MS = 4_000
  private const val HANDSHAKE_TIMEOUT_MS = 15_000
  private const val READ_TIMEOUT_MS = 180_000
  internal const val SAME_IP_RETRY_PACING_MS = 1_500L
  internal const val ANDROID_15_API_LEVEL = 35
  internal const val ANDROID_10_API_LEVEL = 29

  // Locally scoped Bouncy Castle JSSE provider (never registered globally in java.security.Security,
  // avoiding any collision with Android's internal "BC" provider, KeyStore, or OkHttp).
  internal val bundledBcJsseProvider: Provider? by lazy {
    runCatching {
      val bcProv = BouncyCastleProvider()
      BouncyCastleJsseProvider(bcProv)
    }.getOrNull()
  }

  internal fun shouldPreferBundledBcJsse(
    osSupportedProtocols: Set<String>,
    apiLevel: Int
  ): Boolean {
    if ("TLSv1.3" !in osSupportedProtocols) return true
    return apiLevel in 1 until ANDROID_10_API_LEVEL
  }

  internal fun connectTimeoutForAddress(addr: InetAddress, hasIpv4: Boolean): Int {
    return if (hasIpv4 && addr !is Inet4Address) {
      SECONDARY_IPV6_CONNECT_TIMEOUT_MS
    } else {
      CONNECT_TIMEOUT_MS
    }
  }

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

  internal enum class TlsEngine(val tag: String) {
    SYSTEM("System"),
    BCJSSE("BCJSSE")
  }

  internal data class TlsAttemptPlan(
    val profile: TlsHandshakeProfile,
    val engine: TlsEngine
  )

  internal enum class CipherMode {
    OS_DEFAULT,
    TLS12_COMPACT,
    TLS12_EXPANDED
  }

  internal enum class TlsHandshakeProfile(
    val label: String,
    val sendSni: Boolean,
    val cipherMode: CipherMode
  ) {
    MODERN(
      label = "Tier 1 (Modern TLS 1.3/1.2)",
      sendSni = true,
      cipherMode = CipherMode.OS_DEFAULT
    ),
    TLS12_COMPACT(
      label = "Tier 2 (TLS 1.2 Compact)",
      sendSni = true,
      cipherMode = CipherMode.TLS12_COMPACT
    ),
    TLS12_COMPAT(
      label = "Tier 3 (TLS 1.2 Expanded)",
      sendSni = true,
      cipherMode = CipherMode.TLS12_EXPANDED
    ),
    TLS12_NO_SNI(
      label = "Tier 4 (TLS 1.2 No-SNI)",
      sendSni = false,
      cipherMode = CipherMode.TLS12_EXPANDED
    ),
    LEGACY_TLS(
      label = "Tier 5 (Legacy TLS 1.2/1.1/1.0)",
      sendSni = false,
      cipherMode = CipherMode.TLS12_EXPANDED
    )
  }

  private class TcpConnectFailedException(cause: Exception) : IOException(cause.message, cause)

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
    // Exclude RFC 7507 anti-downgrade pseudo-suite while keeping RFC 5746 TLS_EMPTY_RENEGOTIATION_INFO_SCSV
    "FALLBACK_SCSV"
  )

  private val TLS13_ONLY_CIPHER_PREFIXES = listOf(
    "TLS_AES_",
    "TLS_CHACHA20_POLY1305_"
  )

  private fun isSafeTls12CipherSuite(suite: String): Boolean {
    val upper = suite.uppercase(Locale.US)
    if (TLS13_ONLY_CIPHER_PREFIXES.any { upper.startsWith(it) }) return false
    return INSECURE_CIPHER_TOKENS.none { upper.contains(it) }
  }

  internal fun defaultAndroidApiLevel(): Int {
    return runCatching { Build.VERSION.SDK_INT }.getOrDefault(0)
  }

  internal fun allowsLegacyTlsFallback(apiLevel: Int): Boolean {
    return apiLevel < ANDROID_15_API_LEVEL
  }

  internal fun buildHandshakeProfiles(
    host: String,
    deviceSupportedProtocols: Set<String>,
    apiLevel: Int = defaultAndroidApiLevel()
  ): List<TlsHandshakeProfile> {
    val profiles = mutableListOf(TlsHandshakeProfile.MODERN)
    // Skip TLS12_COMPACT on Android 8-9 (devices without TLSv1.3) since MODERN already sends TLSv1.2 + OS defaults
    if ("TLSv1.3" in deviceSupportedProtocols) {
      profiles += TlsHandshakeProfile.TLS12_COMPACT
    }
    if (!isIpLiteral(host)) {
      profiles += TlsHandshakeProfile.TLS12_COMPAT
    }
    profiles += TlsHandshakeProfile.TLS12_NO_SNI
    // Restore TLS 1.1/1.0 last-resort fallback strictly on Android 8-14 (API < 35); never request on Android 15+
    if (
      allowsLegacyTlsFallback(apiLevel) &&
      deviceSupportedProtocols.any { it == "TLSv1.1" || it == "TLSv1" }
    ) {
      profiles += TlsHandshakeProfile.LEGACY_TLS
    }
    return profiles
  }

  internal fun buildAttemptPlans(
    host: String,
    osSupportedProtocols: Set<String>,
    bcSupportedProtocols: Set<String>,
    apiLevel: Int = defaultAndroidApiLevel(),
    bcAvailable: Boolean = bundledBcJsseProvider != null
  ): List<TlsAttemptPlan> {
    if (!bcAvailable) {
      return buildHandshakeProfiles(host, osSupportedProtocols, apiLevel)
        .map { TlsAttemptPlan(it, TlsEngine.SYSTEM) }
    }

    val preferBcFirst = shouldPreferBundledBcJsse(osSupportedProtocols, apiLevel)
    val plans = mutableListOf<TlsAttemptPlan>()

    if (preferBcFirst) {
      // Android 8-9 (no OS TLS 1.3): lead with BCJSSE TLS 1.3/1.2 (ECDHE + DHE), then BCJSSE TLS 1.2,
      // then System OS TLS 1.2 fallback, then BCJSSE Legacy (API < 35).
      plans += TlsAttemptPlan(TlsHandshakeProfile.MODERN, TlsEngine.BCJSSE)
      if (!isIpLiteral(host)) {
        plans += TlsAttemptPlan(TlsHandshakeProfile.TLS12_COMPAT, TlsEngine.BCJSSE)
      }
      plans += TlsAttemptPlan(TlsHandshakeProfile.TLS12_NO_SNI, TlsEngine.BCJSSE)
      plans += TlsAttemptPlan(TlsHandshakeProfile.MODERN, TlsEngine.SYSTEM)
    } else {
      // Android 10-16 (native OS TLS 1.3): keep fast native BoringSSL first, then immediately
      // try BCJSSE Modern (TLS 1.3/1.2 with ECDHE + DHE) before TLS 1.2 compat & no-SNI tiers.
      plans += TlsAttemptPlan(TlsHandshakeProfile.MODERN, TlsEngine.SYSTEM)
      plans += TlsAttemptPlan(TlsHandshakeProfile.MODERN, TlsEngine.BCJSSE)
      if (!isIpLiteral(host)) {
        plans += TlsAttemptPlan(TlsHandshakeProfile.TLS12_COMPAT, TlsEngine.BCJSSE)
      }
      plans += TlsAttemptPlan(TlsHandshakeProfile.TLS12_NO_SNI, TlsEngine.BCJSSE)
    }

    if (
      allowsLegacyTlsFallback(apiLevel) &&
      bcSupportedProtocols.any { it == "TLSv1.1" || it == "TLSv1" }
    ) {
      plans += TlsAttemptPlan(TlsHandshakeProfile.LEGACY_TLS, TlsEngine.BCJSSE)
    }

    return plans
  }

  internal fun selectProtocols(
    supported: Set<String>,
    profile: TlsHandshakeProfile
  ): List<String> {
    return when (profile) {
      TlsHandshakeProfile.MODERN ->
        listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
      TlsHandshakeProfile.TLS12_COMPACT,
      TlsHandshakeProfile.TLS12_COMPAT,
      TlsHandshakeProfile.TLS12_NO_SNI ->
        // Strict TLSv1.2 floor for all standard fallback tiers
        listOf("TLSv1.2").filter { it in supported }
      TlsHandshakeProfile.LEGACY_TLS ->
        // Last-resort Android 8-14 compatibility for older IRCd leaf nodes
        listOf("TLSv1.2", "TLSv1.1", "TLSv1").filter { it in supported }
    }
  }

  internal fun filterCompactTls12CipherSuites(enabledDefaults: Array<String>): List<String> {
    val ordered = LinkedHashSet<String>()
    for (suite in enabledDefaults) {
      if (isSafeTls12CipherSuite(suite)) {
        ordered.add(suite)
      }
    }
    return ordered.toList()
  }

  internal fun filterSafeCompatCipherSuites(
    supported: Array<String>,
    enabledDefaults: Array<String>
  ): List<String> {
    val ordered = LinkedHashSet<String>()
    // Keep OS-preferred TLS 1.2 defaults first
    for (suite in enabledDefaults) {
      if (isSafeTls12CipherSuite(suite)) {
        ordered.add(suite)
      }
    }
    // Append remaining safe TLS 1.2 cipher suites (e.g., RSA/ECDSA GCM & CBC suites for older IRCds)
    for (suite in supported) {
      if (isSafeTls12CipherSuite(suite)) {
        ordered.add(suite)
      }
    }
    return ordered.toList()
  }

  private fun describeShortError(ex: Throwable?): String {
    if (ex == null) return "Unknown error"
    val cls = ex.javaClass.simpleName
    val msg = ex.message?.trim().orEmpty()
    val causeMsg = ex.cause?.message?.trim().takeIf { !it.isNullOrBlank() && it != msg }
    return when {
      msg.isNotEmpty() && causeMsg != null -> "$cls: $msg ($causeMsg)"
      msg.isNotEmpty() -> "$cls: $msg"
      else -> cls
    }
  }

  private fun detectSupportedProtocols(provider: Provider? = null): Set<String> {
    return runCatching {
      val ctx = if (provider != null) {
        SSLContext.getInstance("TLS", provider)
      } else {
        SSLContext.getInstance("TLS")
      }
      ctx.init(null, null, null)
      ctx.supportedSSLParameters.protocols?.toSet().orEmpty()
    }.getOrDefault(setOf("TLSv1.3", "TLSv1.2"))
  }

  private fun sleepCancelAware(durationMs: Long, isCancelled: () -> Boolean) {
    val deadline = System.currentTimeMillis() + durationMs
    while (true) {
      if (isCancelled() || Thread.currentThread().isInterrupted) {
        throw InterruptedIOException("TLS connection cancelled")
      }
      val remaining = deadline - System.currentTimeMillis()
      if (remaining <= 0L) return
      try {
        Thread.sleep(minOf(remaining, 100L))
      } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("TLS connection cancelled")
      }
    }
  }

  fun createConnectedTlsSocket(
    host: String,
    port: Int,
    pinnedCertSha256: String? = null,
    retryDelayMs: Long = SAME_IP_RETRY_PACING_MS,
    isCancelled: () -> Boolean = { false },
    addressesOverride: List<InetAddress>? = null,
    apiLevel: Int = defaultAndroidApiLevel(),
    useBundledBcJsse: Boolean = true
  ): TlsConnectionResult {
    val addresses = addressesOverride ?: resolveAddressesPreferIpv4(host)
    if (addresses.isEmpty()) {
      throw IOException("Unable to resolve $host")
    }
    var lastError: Exception? = null
    val diagnosticLines = mutableListOf<String>()
    val osProtocols = detectSupportedProtocols(provider = null)
    val bcProvider = if (useBundledBcJsse) bundledBcJsseProvider else null
    val bcProtocols = if (bcProvider != null) {
      detectSupportedProtocols(bcProvider)
    } else {
      emptySet()
    }
    val attemptPlans = buildAttemptPlans(
      host = host,
      osSupportedProtocols = osProtocols,
      bcSupportedProtocols = bcProtocols,
      apiLevel = apiLevel,
      bcAvailable = bcProvider != null
    )
    val hasIpv4 = addresses.any { it is Inet4Address }
    val unreachableIps = HashSet<String>()
    val lastAttemptAtByIp = HashMap<String, Long>()

    // Tier-outer x IP-inner: try all resolved round-robin IPs at the strongest TLS tier first,
    // and pace consecutive retries against the same IP to avoid tripping IRCd connect-flood throttles.
    for (plan in attemptPlans) {
      val profile = plan.profile
      val activeProvider = if (plan.engine == TlsEngine.BCJSSE) bcProvider else null
      val providerTag = plan.engine.tag
      var attemptedAnyIpInTier = false
      for (addr in addresses) {
        if (isCancelled() || Thread.currentThread().isInterrupted) {
          throw InterruptedIOException("TLS connection cancelled")
        }
        val ip = addr.hostAddress ?: addr.toString()
        if (ip in unreachableIps) continue

        val previousAttemptAt = lastAttemptAtByIp[ip]
        if (previousAttemptAt != null && retryDelayMs > 0L) {
          val elapsed = System.currentTimeMillis() - previousAttemptAt
          val remaining = retryDelayMs - elapsed
          if (remaining > 0L) {
            sleepCancelAware(remaining, isCancelled)
          }
        }

        val connectTimeoutMs = connectTimeoutForAddress(addr, hasIpv4)

        attemptedAnyIpInTier = true
        try {
          val result = performHandshakeOnAddress(
            addr = addr,
            host = host,
            port = port,
            pinnedCertSha256 = pinnedCertSha256,
            profile = profile,
            sslProvider = activeProvider,
            connectTimeoutMs = connectTimeoutMs
          )
          val fallbackNote = if (diagnosticLines.isNotEmpty()) {
            "TLS fallback succeeded via ${profile.label} [$providerTag] ($ip) after ${diagnosticLines.size} failed attempt(s)"
          } else {
            null
          }
          return result.copy(
            resolvedIp = ip,
            fallbackSummary = fallbackNote,
            providerName = if (plan.engine == TlsEngine.BCJSSE) TlsEngine.BCJSSE.tag else ""
          )
        } catch (certEx: TlsUntrustedCertificateException) {
          // Don't fall back or try other IPs on cert validation error—prompt user immediately
          throw certEx
        } catch (tcpEx: TcpConnectFailedException) {
          lastAttemptAtByIp[ip] = System.currentTimeMillis()
          val root = (tcpEx.cause as? Exception) ?: tcpEx
          lastError = root
          diagnosticLines += "$ip:$port · TCP connect failed: ${describeShortError(root)}"
          // TCP could not reach this IP at all: skip remaining TLS tiers on this IP
          unreachableIps += ip
        } catch (ex: Exception) {
          lastAttemptAtByIp[ip] = System.currentTimeMillis()
          lastError = ex
          diagnosticLines += "$ip:$port · ${profile.label} [$providerTag]: ${describeShortError(ex)}"
          val isRetryableHandshakeFailure =
            ex is SSLException ||
              ex is TlsException ||
              ex is SocketException ||
              ex is EOFException ||
              ex is SocketTimeoutException
          if (!isRetryableHandshakeFailure) {
            unreachableIps += ip
          }
          // Post-connect handshake reset / EOF / SSL alert: continue to next IP or paced TLS tier
        }
      }
      if (!attemptedAnyIpInTier) break
    }

    val summary = lastError?.let(::describeShortError) ?: "TLS connection failed to $host:$port"
    throw TlsHandshakeDiagnosticException(
      message = summary,
      diagnosticLines = diagnosticLines,
      cause = lastError
    )
  }

  private fun performHandshakeOnAddress(
    addr: InetAddress,
    host: String,
    port: Int,
    pinnedCertSha256: String?,
    profile: TlsHandshakeProfile,
    sslProvider: Provider? = null,
    connectTimeoutMs: Int = CONNECT_TIMEOUT_MS
  ): TlsConnectionResult {
    val pinnedBytes = parseFingerprintBytes(pinnedCertSha256)
    val normalizedPin = pinnedBytes?.let(::formatFingerprint)
    val capturedChain = arrayOfNulls<X509Certificate>(1)
    val matchedPinned = booleanArrayOf(false)

    val useSimpleChainTrustManager = sslProvider != null
    val trustManager = buildValidatingTrustManager(
      pinnedBytes = pinnedBytes,
      normalizedPin = normalizedPin,
      capturedLeaf = capturedChain,
      matchedPinned = matchedPinned,
      forceSimpleTrustManager = useSimpleChainTrustManager
    )

    val sslContext = if (sslProvider != null) {
      SSLContext.getInstance("TLS", sslProvider)
    } else {
      SSLContext.getInstance("TLS")
    }
    sslContext.init(null, arrayOf(trustManager), SecureRandom())
    val factory = sslContext.socketFactory

    val plainSocket = Socket()
    try {
      plainSocket.keepAlive = true
      plainSocket.connect(InetSocketAddress(addr, port), connectTimeoutMs)
      plainSocket.soTimeout = HANDSHAKE_TIMEOUT_MS
    } catch (connectEx: Exception) {
      runCatching { plainSocket.close() }
      throw TcpConnectFailedException(connectEx)
    }

    var sslSocket: SSLSocket? = null
    try {
      // Pass real hostname when sending SNI; pass IP literal on no-SNI fallback so SNI is omitted cleanly.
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
        // For BCJSSE sockets, perform strict HostnameVerifier.verify(host, session) immediately post-handshake
        // so Android's system TrustManagerImpl never rejects non-Conscrypt SSLSocket instances.
        verifyHostnameInHandshake = pinnedBytes == null && profile.sendSni && sslProvider == null,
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
        usedPinnedCert = matchedPinned[0],
        resolvedIp = addr.hostAddress ?: ""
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
      val peer = capturedChain[0]
      if (peer != null && isCertificateError(ex)) {
        val reason = if (normalizedPin != null) {
          "Pinned TLS certificate changed for $host. Review the old and new fingerprints before reconnecting."
        } else {
          describeCertificateFailure(ex, host)
        }
        throw TlsUntrustedCertificateException(
          reason = reason,
          certInfo = extractCertInfo(peer),
          previousPinnedFingerprint = normalizedPin,
          cause = ex
        )
      }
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

    when (profile.cipherMode) {
      CipherMode.OS_DEFAULT -> Unit
      CipherMode.TLS12_COMPACT -> {
        val compactCiphers = filterCompactTls12CipherSuites(sslSocket.enabledCipherSuites)
        if (compactCiphers.isNotEmpty()) {
          runCatching {
            sslSocket.enabledCipherSuites = compactCiphers.toTypedArray()
          }
        }
      }
      CipherMode.TLS12_EXPANDED -> {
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
    // on no-SNI or BCJSSE tiers, strict HostnameVerifier.verify(host, session) runs immediately post-handshake.
    params.endpointIdentificationAlgorithm = if (verifyHostnameInHandshake) "HTTPS" else null
    sslSocket.sslParameters = params
  }

  private fun buildValidatingTrustManager(
    pinnedBytes: ByteArray?,
    normalizedPin: String?,
    capturedLeaf: Array<X509Certificate?>,
    matchedPinned: BooleanArray,
    forceSimpleTrustManager: Boolean = false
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

    return if (delegate is X509ExtendedTrustManager && !forceSimpleTrustManager) {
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
      if (
        cursor is CertificateException ||
        cursor is CertPathValidatorException ||
        cursor is CertPathBuilderException
      ) {
        return true
      }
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
