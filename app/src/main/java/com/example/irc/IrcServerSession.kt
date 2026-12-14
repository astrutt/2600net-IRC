package com.example.irc

import android.util.Base64
import com.example.data.db.AuthType
import com.example.data.db.MessageType
import com.example.data.db.ServerProfileEntity
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface IrcSessionCallbacks {
  fun onStatusChanged(
    serverId: Long,
    status: ConnectionStatus,
    detail: String,
    currentNick: String? = null,
    isSslActive: Boolean? = null,
    isCertPinned: Boolean? = null,
    reconnectAttempt: Int = 0
  )

  fun onAwayStateChanged(serverId: Long, isAway: Boolean, awayMessage: String)

  fun onLogLine(
    serverId: Long,
    bufferKey: String,
    bufferDisplayName: String,
    bufferType: BufferType,
    senderNick: String,
    messageType: MessageType,
    rawContent: String,
    isOutgoing: Boolean = false,
    senderHostmask: String = ""
  )

  fun onChannelJoined(serverId: Long, channel: String)
  fun onChannelParted(serverId: Long, channel: String)
  fun onChannelTopic(serverId: Long, channel: String, topic: String)
  fun onChannelNamesReplace(serverId: Long, channel: String, users: List<ChannelUser>)
  fun onChannelUserAdd(serverId: Long, channel: String, user: ChannelUser)
  fun onChannelUserRemove(serverId: Long, channel: String, nick: String)
  fun onUserQuitAllChannels(serverId: Long, nick: String, reason: String)
  fun onUserNickChanged(serverId: Long, oldNick: String, newNick: String, isSelf: Boolean)
  fun onChannelUserModeChanged(serverId: Long, channel: String, targetNick: String, prefix: Char, added: Boolean)
  fun onConnectionEventNotification(serverId: Long, serverName: String, title: String, detail: String)
  fun onTlsCertificateChallenge(challenge: TlsCertificateChallenge)
  fun onCtcpRequest(
    serverId: Long,
    senderNick: String,
    target: String,
    ctcp: CtcpPayload,
    senderHostmask: String = ""
  )
  fun onCtcpReply(serverId: Long, senderNick: String, target: String, ctcp: CtcpPayload)
  fun onNoticeReceived(
    serverId: Long,
    senderNick: String,
    senderHostmask: String,
    target: String,
    text: String
  )
  fun onPingMeasured(serverId: Long, pingMs: Long?)
}

class IrcServerSession(
  @Volatile var profile: ServerProfileEntity,
  private val scope: CoroutineScope,
  private val callbacks: IrcSessionCallbacks
) {
  private val writeMutex = Mutex()
  private var sessionJob: Job? = null
  private var keepaliveJob: Job? = null

  @Volatile
  private var socket: Socket? = null

  @Volatile
  private var writer: BufferedWriter? = null

  @Volatile
  private var manualDisconnect = false

  @Volatile
  var currentNick: String = profile.nickname
    private set

  @Volatile
  private var nickAttemptIndex = 0

  @Volatile
  private var saslInProgress = false

  @Volatile
  private var wasConnectedOnce = false

  private val pendingNames = mutableMapOf<String, MutableList<ChannelUser>>()
  private val lagTracker = ServerLagTracker()

  fun start(forceRestart: Boolean = false) {
    if (sessionJob?.isActive == true) {
      if (!forceRestart) return
      manualDisconnect = true
      closeSocketQuietly()
      sessionJob?.cancel()
      sessionJob = null
    }
    manualDisconnect = false
    wasConnectedOnce = false
    nickAttemptIndex = 0
    currentNick = profile.nickname

    sessionJob = scope.launch(Dispatchers.IO) {
      var attempt = 0
      var haltedOnTlsChallenge = false
      while (isActive && !manualDisconnect) {
        val currentProfile = profile
        val isReconnect = attempt > 0
        callbacks.onStatusChanged(
          serverId = currentProfile.id,
          status = if (isReconnect) ConnectionStatus.RECONNECTING else ConnectionStatus.CONNECTING,
          detail = if (isReconnect) {
            "Reconnecting to ${currentProfile.host}:${currentProfile.port} (attempt $attempt)..."
          } else {
            "Connecting to ${currentProfile.host}:${currentProfile.port}${if (currentProfile.useSsl) " (TLS)" else ""}..."
          },
          currentNick = currentNick,
          isSslActive = currentProfile.useSsl,
          isCertPinned = currentProfile.useSsl && currentProfile.hasPinnedCert,
          reconnectAttempt = attempt
        )

        callbacks.onLogLine(
          serverId = currentProfile.id,
          bufferKey = STATUS_BUFFER_KEY,
          bufferDisplayName = "Status",
          bufferType = BufferType.STATUS,
          senderNick = "",
          messageType = MessageType.SYSTEM,
          rawContent = if (isReconnect) {
            "Reconnecting to ${currentProfile.host}:${currentProfile.port} (attempt #$attempt)..."
          } else {
            "Connecting to ${currentProfile.host}:${currentProfile.port} " +
              if (currentProfile.useSsl) {
                if (currentProfile.hasPinnedCert) "[SSL/TLS · Pinned Cert]" else "[SSL/TLS]"
              } else {
                "[Plain TCP]"
              }
          }
        )

        try {
          connectAndReadLoop(currentProfile, wasReconnect = isReconnect)
          if (!manualDisconnect) {
            throw java.io.EOFException("Remote server closed the connection")
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (tlsEx: TlsUntrustedCertificateException) {
          closeSocketQuietly()
          haltedOnTlsChallenge = true
          val fpText = tlsEx.certInfo?.sha256Fingerprint?.let { " | SHA-256: $it" } ?: ""
          val logAction = if (!tlsEx.previousPinnedFingerprint.isNullOrBlank()) {
            "Review old vs new fingerprint to re-pin & reconnect."
          } else {
            "Review certificate to pin & reconnect."
          }
          callbacks.onLogLine(
            serverId = currentProfile.id,
            bufferKey = STATUS_BUFFER_KEY,
            bufferDisplayName = "Status",
            bufferType = BufferType.STATUS,
            senderNick = "",
            messageType = MessageType.ERROR,
            rawContent = "TLS verification failed: ${tlsEx.reason}$fpText. $logAction"
          )
          callbacks.onStatusChanged(
            serverId = currentProfile.id,
            status = ConnectionStatus.ERROR,
            detail = if (!tlsEx.previousPinnedFingerprint.isNullOrBlank()) {
              "TLS certificate changed (pin mismatch)"
            } else {
              "TLS certificate untrusted (${tlsEx.reason})"
            },
            currentNick = currentNick,
            isSslActive = currentProfile.useSsl,
            isCertPinned = false,
            reconnectAttempt = 0
          )
          callbacks.onTlsCertificateChallenge(
            TlsCertificateChallenge(
              serverId = currentProfile.id,
              serverName = currentProfile.name,
              host = currentProfile.host,
              port = currentProfile.port,
              reason = tlsEx.reason,
              certInfo = tlsEx.certInfo,
              previousPinnedFingerprint = tlsEx.previousPinnedFingerprint
            )
          )
          break
        } catch (ex: Exception) {
          closeSocketQuietly()
          if (manualDisconnect) break

          if (ex is TlsHandshakeDiagnosticException && ex.diagnosticLines.isNotEmpty()) {
            for (diag in ex.diagnosticLines) {
              callbacks.onLogLine(
                serverId = currentProfile.id,
                bufferKey = STATUS_BUFFER_KEY,
                bufferDisplayName = "Status",
                bufferType = BufferType.STATUS,
                senderNick = "",
                messageType = MessageType.ERROR,
                rawContent = "[TLS] $diag"
              )
            }
          }

          val rootMsg = ex.cause?.message?.takeIf { it.isNotBlank() && it != ex.message }
          val baseMsg = ex.message?.takeIf { it.isNotBlank() } ?: ex.javaClass.simpleName
          val reason = if (rootMsg != null) "$baseMsg ($rootMsg)" else baseMsg
          callbacks.onLogLine(
            serverId = currentProfile.id,
            bufferKey = STATUS_BUFFER_KEY,
            bufferDisplayName = "Status",
            bufferType = BufferType.STATUS,
            senderNick = "",
            messageType = MessageType.ERROR,
            rawContent = "Connection lost: $reason"
          )

          if (wasConnectedOnce) {
            callbacks.onConnectionEventNotification(
              serverId = currentProfile.id,
              serverName = currentProfile.name,
              title = "Disconnected",
              detail = "Lost connection ($reason). Auto-reconnecting..."
            )
            wasConnectedOnce = false
          }

          attempt++
          val backoffMs = minOf(60_000L, 3_000L * (1L shl minOf(attempt - 1, 4)))
          callbacks.onStatusChanged(
            serverId = currentProfile.id,
            status = ConnectionStatus.RECONNECTING,
            detail = "Disconnected ($reason). Retrying in ${backoffMs / 1000}s...",
            currentNick = currentNick,
            isSslActive = currentProfile.useSsl,
            isCertPinned = currentProfile.useSsl && currentProfile.hasPinnedCert,
            reconnectAttempt = attempt
          )
          delay(backoffMs)
        }
      }

      closeSocketQuietly()
      if (!haltedOnTlsChallenge) {
        callbacks.onStatusChanged(
          serverId = profile.id,
          status = ConnectionStatus.DISCONNECTED,
          detail = "Disconnected",
          currentNick = currentNick,
          isSslActive = profile.useSsl,
          isCertPinned = profile.useSsl && profile.hasPinnedCert,
          reconnectAttempt = 0
        )
      }
    }
  }

  fun disconnect(quitMessage: String) {
    manualDisconnect = true
    scope.launch(Dispatchers.IO) {
      runCatching {
        if (writer != null) {
          sendRaw("QUIT :$quitMessage")
        }
      }
      delay(150)
      closeSocketQuietly()
      sessionJob?.cancel()
      sessionJob = null
      callbacks.onStatusChanged(
        serverId = profile.id,
        status = ConnectionStatus.DISCONNECTED,
        detail = "Disconnected",
        currentNick = currentNick,
        isSslActive = profile.useSsl,
        isCertPinned = profile.useSsl && profile.hasPinnedCert,
        reconnectAttempt = 0
      )
      callbacks.onLogLine(
        serverId = profile.id,
        bufferKey = STATUS_BUFFER_KEY,
        bufferDisplayName = "Status",
        bufferType = BufferType.STATUS,
        senderNick = "",
        messageType = MessageType.SYSTEM,
        rawContent = "Disconnected ($quitMessage)"
      )
    }
  }

  suspend fun sendRaw(line: String): Boolean {
    val cleanLine = line.replace("\r", "").replace("\n", "")
    return writeMutex.withLock {
      val out = writer ?: return false
      try {
        out.write(cleanLine)
        out.write("\r\n")
        out.flush()
        true
      } catch (_: Exception) {
        false
      }
    }
  }

  private suspend fun connectAndReadLoop(p: ServerProfileEntity, wasReconnect: Boolean) {
    lagTracker.clear()
    callbacks.onPingMeasured(p.id, null)
    val activeJob = coroutineContext[Job]
    val sock: Socket = if (p.useSsl) {
      val tls = IrcTlsHelper.createConnectedTlsSocket(
        host = p.host,
        port = p.port,
        pinnedCertSha256 = p.pinnedCertSha256.takeIf { it.isNotBlank() },
        isCancelled = { manualDisconnect || activeJob?.isActive == false }
      )
      val certSubject = tls.peerCert?.subject?.let { " · $it" } ?: ""
      val ipNote = tls.resolvedIp.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
      val providerNote = tls.providerName.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
      val trustNote = if (tls.usedPinnedCert) " [pinned cert]" else " [verified]"
      tls.fallbackSummary?.let { note ->
        logStatus(p.id, MessageType.SYSTEM, note)
      }
      logStatus(
        p.id,
        MessageType.SYSTEM,
        "TLS handshake OK: ${tls.protocol} (${tls.cipherSuite})$providerNote$trustNote$ipNote$certSubject"
      )
      tls.socket
    } else {
      IrcTlsHelper.createConnectedPlainSocket(p.host, p.port)
    }
    socket = sock
    writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))

    val authType = AuthType.fromString(p.authType)
    saslInProgress = authType == AuthType.SASL_PLAIN && p.authPassword.isNotBlank()

    // IRCv3 CAP / SASL negotiation before NICK/USER
    if (saslInProgress) {
      sendRaw("CAP LS 302")
    }
    if (p.serverPassword.isNotBlank()) {
      sendRaw("PASS :${p.serverPassword}")
    }
    currentNick = p.nickname.ifBlank { "scuttleUser" }
    val user = p.username.ifBlank { currentNick }
    val realName = p.realName.ifBlank { "2600net IRC User" }
    sendRaw("NICK $currentNick")
    sendRaw("USER $user 0 * :$realName")

    startKeepaliveLoop()

    var registered = false
    while (scope.isActive && !manualDisconnect) {
      val line = try {
        reader.readLine()
      } catch (_: SocketTimeoutException) {
        sendMeasuredPing()
        continue
      } ?: break

      val msg = IrcProtocolParser.parse(line) ?: continue
      if (msg.command == "001" && !registered) {
        registered = true
        wasConnectedOnce = true
        if (wasReconnect) {
          callbacks.onConnectionEventNotification(
            serverId = p.id,
            serverName = p.name,
            title = "Reconnected",
            detail = "Back online as $currentNick on ${p.host}"
          )
        }
      }
      handleIncomingMessage(p, msg)
    }
  }

  private fun startKeepaliveLoop() {
    keepaliveJob?.cancel()
    keepaliveJob = scope.launch(Dispatchers.IO) {
      while (isActive && !manualDisconnect) {
        delay(ServerLagTracker.PING_INTERVAL_MS)
        if (writer != null) {
          sendMeasuredPing()
        }
      }
    }
  }

  private suspend fun sendMeasuredPing(): Boolean {
    if (writer == null) return false
    val token = lagTracker.createPingToken()
    return sendRaw("PING :$token")
  }

  private suspend fun handleIncomingMessage(p: ServerProfileEntity, msg: IrcMessage) {
    when (msg.command) {
      "PING" -> {
        val token = msg.params.firstOrNull() ?: p.host
        sendRaw("PONG :$token")
      }

      "PONG" -> {
        lagTracker.onPongReceived(msg.params)?.let { rttMs ->
          callbacks.onPingMeasured(p.id, rttMs)
        }
      }

      "CAP" -> handleCap(p, msg)

      "AUTHENTICATE" -> handleAuthenticate(p, msg)

      "903" -> {
        // SASL authentication successful
        saslInProgress = false
        sendRaw("CAP END")
        logStatus(p.id, MessageType.SYSTEM, "SASL PLAIN authentication succeeded.")
      }

      "904", "905", "906", "907" -> {
        saslInProgress = false
        sendRaw("CAP END")
        logStatus(p.id, MessageType.ERROR, "SASL authentication failed: ${msg.trailing}")
      }

      "001" -> {
        val welcomeNick = msg.params.firstOrNull()
        if (!welcomeNick.isNullOrBlank()) {
          currentNick = welcomeNick
        }
        callbacks.onStatusChanged(
          serverId = p.id,
          status = ConnectionStatus.CONNECTED,
          detail = "Connected to ${p.host}:${p.port}",
          currentNick = currentNick,
          isSslActive = p.useSsl,
          isCertPinned = p.useSsl && p.hasPinnedCert,
          reconnectAttempt = 0
        )
        logStatus(p.id, MessageType.SYSTEM, msg.trailing.ifBlank { "Registered on ${p.name}" })

        // NickServ auto-identify if configured
        val authType = AuthType.fromString(p.authType)
        if (authType == AuthType.NICKSERV && p.authPassword.isNotBlank()) {
          val identifyPayload = if (p.authUsername.isNotBlank()) {
            "IDENTIFY ${p.authUsername} ${p.authPassword}"
          } else {
            "IDENTIFY ${p.authPassword}"
          }
          sendRaw("PRIVMSG NickServ :$identifyPayload")
          logStatus(p.id, MessageType.SYSTEM, "Sent NickServ IDENTIFY request.")
        }

        // Auto-join channels
        for ((channel, key) in p.parsedAutoJoinChannels()) {
          if (key != null) {
            sendRaw("JOIN $channel $key")
          } else {
            sendRaw("JOIN $channel")
          }
        }

        // Measure initial server RTT right after registration and align the 60s keepalive loop
        sendMeasuredPing()
        startKeepaliveLoop()
      }

      "002", "003", "004", "005", "251", "252", "253", "254", "255", "265", "266" -> {
        val text = msg.params.drop(1).joinToString(" ")
        if (text.isNotBlank()) {
          logStatus(p.id, MessageType.SYSTEM, text)
        }
      }

      "375", "372", "376" -> {
        // MOTD lines
        if (msg.trailing.isNotBlank()) {
          logStatus(p.id, MessageType.SYSTEM, msg.trailing)
        }
      }

      "433", "432", "436" -> {
        // Nickname in use / erroneous
        logStatus(p.id, MessageType.ERROR, "${msg.params.getOrNull(1) ?: currentNick}: ${msg.trailing}")
        nickAttemptIndex++
        currentNick = when {
          nickAttemptIndex == 1 && p.altNickname.isNotBlank() && p.altNickname != currentNick -> p.altNickname
          else -> "${p.nickname.ifBlank { "scuttle" }}_${nickAttemptIndex}"
        }
        sendRaw("NICK $currentNick")
        callbacks.onStatusChanged(
          serverId = p.id,
          status = ConnectionStatus.CONNECTING,
          detail = "Trying alternate nick $currentNick...",
          currentNick = currentNick,
          isSslActive = p.useSsl,
          isCertPinned = p.useSsl && p.hasPinnedCert
        )
      }

      "JOIN" -> {
        val channel = msg.params.firstOrNull() ?: return
        val who = msg.senderNick
        if (who.equals(currentNick, ignoreCase = true)) {
          callbacks.onChannelJoined(p.id, channel)
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = channel.lowercase(Locale.ROOT),
            bufferDisplayName = channel,
            bufferType = BufferType.CHANNEL,
            senderNick = who,
            messageType = MessageType.JOIN,
            rawContent = "Now talking in $channel"
          )
        } else {
          callbacks.onChannelUserAdd(p.id, channel, ChannelUser(who, null))
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = channel.lowercase(Locale.ROOT),
            bufferDisplayName = channel,
            bufferType = BufferType.CHANNEL,
            senderNick = who,
            messageType = MessageType.JOIN,
            rawContent = "$who (${msg.senderHostmask.substringAfter('!', "")}) joined $channel"
          )
        }
      }

      "PART" -> {
        val channel = msg.params.firstOrNull() ?: return
        val who = msg.senderNick
        val reason = msg.params.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        if (who.equals(currentNick, ignoreCase = true)) {
          callbacks.onChannelParted(p.id, channel)
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = channel.lowercase(Locale.ROOT),
            bufferDisplayName = channel,
            bufferType = BufferType.CHANNEL,
            senderNick = who,
            messageType = MessageType.PART,
            rawContent = "You left $channel$reason"
          )
        } else {
          callbacks.onChannelUserRemove(p.id, channel, who)
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = channel.lowercase(Locale.ROOT),
            bufferDisplayName = channel,
            bufferType = BufferType.CHANNEL,
            senderNick = who,
            messageType = MessageType.PART,
            rawContent = "$who left $channel$reason"
          )
        }
      }

      "KICK" -> {
        val channel = msg.params.getOrNull(0) ?: return
        val kicked = msg.params.getOrNull(1) ?: return
        val reason = msg.params.getOrNull(2) ?: ""
        val kicker = msg.senderNick
        if (kicked.equals(currentNick, ignoreCase = true)) {
          callbacks.onChannelParted(p.id, channel)
        } else {
          callbacks.onChannelUserRemove(p.id, channel, kicked)
        }
        callbacks.onLogLine(
          serverId = p.id,
          bufferKey = channel.lowercase(Locale.ROOT),
          bufferDisplayName = channel,
          bufferType = BufferType.CHANNEL,
          senderNick = kicker,
          messageType = MessageType.ERROR,
          rawContent = "$kicked was kicked from $channel by $kicker ($reason)"
        )
      }

      "QUIT" -> {
        val who = msg.senderNick
        val reason = msg.params.firstOrNull() ?: ""
        if (who.isNotBlank()) {
          callbacks.onUserQuitAllChannels(p.id, who, reason)
        }
      }

      "NICK" -> {
        val oldNick = msg.senderNick
        val newNick = msg.params.firstOrNull() ?: return
        val isSelf = oldNick.equals(currentNick, ignoreCase = true)
        if (isSelf) {
          currentNick = newNick
        }
        callbacks.onUserNickChanged(p.id, oldNick, newNick, isSelf)
      }

      "TOPIC" -> {
        val channel = msg.params.getOrNull(0) ?: return
        val topic = msg.params.getOrNull(1) ?: ""
        callbacks.onChannelTopic(p.id, channel, topic)
        callbacks.onLogLine(
          serverId = p.id,
          bufferKey = channel.lowercase(Locale.ROOT),
          bufferDisplayName = channel,
          bufferType = BufferType.CHANNEL,
          senderNick = msg.senderNick,
          messageType = MessageType.TOPIC,
          rawContent = "${msg.senderNick} changed topic to: $topic"
        )
      }

      "332" -> {
        // RPL_TOPIC: <me> <channel> :<topic>
        val channel = msg.params.getOrNull(1) ?: return
        val topic = msg.params.getOrNull(2) ?: ""
        callbacks.onChannelTopic(p.id, channel, topic)
        callbacks.onLogLine(
          serverId = p.id,
          bufferKey = channel.lowercase(Locale.ROOT),
          bufferDisplayName = channel,
          bufferType = BufferType.CHANNEL,
          senderNick = "",
          messageType = MessageType.TOPIC,
          rawContent = "Topic for $channel: $topic"
        )
      }

      "353" -> {
        // RPL_NAMREPLY: <me> (=|*|@) <channel> :<names>
        val channel = msg.params.getOrNull(2) ?: return
        val namesStr = msg.params.getOrNull(3) ?: return
        val chanKey = channel.lowercase(Locale.ROOT)
        val bucket = pendingNames.getOrPut(chanKey) { mutableListOf() }
        for (token in namesStr.split(' ')) {
          if (token.isBlank()) continue
          val first = token.first()
          val user = if (first in charArrayOf('~', '&', '@', '%', '+')) {
            ChannelUser(token.substring(1), first)
          } else {
            ChannelUser(token, null)
          }
          if (user.nick.isNotBlank()) bucket.add(user)
        }
      }

      "366" -> {
        // RPL_ENDOFNAMES: <me> <channel> :End of /NAMES list
        val channel = msg.params.getOrNull(1) ?: return
        val chanKey = channel.lowercase(Locale.ROOT)
        val users = pendingNames.remove(chanKey)?.sorted() ?: emptyList()
        callbacks.onChannelNamesReplace(p.id, channel, users)
      }

      "MODE" -> {
        val target = msg.params.getOrNull(0) ?: return
        val modeSpec = msg.params.getOrNull(1) ?: return
        val modeArgs = msg.params.drop(2)
        if (target.startsWith("#") || target.startsWith("&")) {
          applyChannelModes(p.id, target, modeSpec, modeArgs)
          val fullMode = (listOf(modeSpec) + modeArgs).joinToString(" ")
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = target.lowercase(Locale.ROOT),
            bufferDisplayName = target,
            bufferType = BufferType.CHANNEL,
            senderNick = msg.senderNick,
            messageType = MessageType.MODE,
            rawContent = "${msg.senderNick.ifBlank { p.host }} sets mode $fullMode on $target"
          )
        } else {
          logStatus(p.id, MessageType.MODE, "User mode for $target: $modeSpec")
        }
      }

      "PRIVMSG" -> {
        val target = msg.params.getOrNull(0) ?: return
        val text = msg.params.getOrNull(1) ?: ""
        val sender = msg.senderNick.ifBlank { p.host }
        val isChannel = target.startsWith("#") || target.startsWith("&")
        val bufferKey = if (isChannel) target.lowercase(Locale.ROOT) else sender.lowercase(Locale.ROOT)
        val bufferDisplay = if (isChannel) target else sender
        val bufferType = if (isChannel) BufferType.CHANNEL else BufferType.QUERY

        val ctcp = IrcProtocolParser.parseCtcp(text)
        if (ctcp != null) {
          if (ctcp.command == "ACTION") {
            callbacks.onLogLine(
              serverId = p.id,
              bufferKey = bufferKey,
              bufferDisplayName = bufferDisplay,
              bufferType = bufferType,
              senderNick = sender,
              messageType = MessageType.ACTION,
              rawContent = ctcp.argument,
              senderHostmask = msg.senderHostmask
            )
          } else {
            callbacks.onCtcpRequest(p.id, sender, target, ctcp, msg.senderHostmask)
          }
        } else {
          callbacks.onLogLine(
            serverId = p.id,
            bufferKey = bufferKey,
            bufferDisplayName = bufferDisplay,
            bufferType = bufferType,
            senderNick = sender,
            messageType = MessageType.PRIVMSG,
            rawContent = text,
            senderHostmask = msg.senderHostmask
          )
        }
      }

      "NOTICE" -> {
        val target = msg.params.getOrNull(0) ?: "*"
        val text = msg.params.getOrNull(1) ?: ""
        val sender = msg.senderNick.ifBlank { p.host }
        val ctcp = IrcProtocolParser.parseCtcp(text)
        if (ctcp != null) {
          callbacks.onCtcpReply(p.id, sender, target, ctcp)
          return
        }
        callbacks.onNoticeReceived(
          serverId = p.id,
          senderNick = sender,
          senderHostmask = msg.senderHostmask,
          target = target,
          text = text
        )
      }

      "305" -> {
        // RPL_UNAWAY
        callbacks.onAwayStateChanged(p.id, false, "")
        logStatus(p.id, MessageType.SYSTEM, msg.trailing.ifBlank { "You are no longer marked as away." })
      }

      "306" -> {
        // RPL_NOWAWAY
        callbacks.onAwayStateChanged(p.id, true, p.customAwayMessage)
        logStatus(p.id, MessageType.SYSTEM, msg.trailing.ifBlank { "You are now marked as away." })
      }

      "AWAY" -> {
        val who = msg.senderNick
        if (who != null && who.equals(currentNick, ignoreCase = true)) {
          val reason = msg.trailing.trim()
          callbacks.onAwayStateChanged(p.id, isAway = reason.isNotEmpty(), awayMessage = reason)
        }
      }

      "301" -> {
        // RPL_AWAY
        val who = msg.params.getOrNull(1) ?: ""
        logStatus(p.id, MessageType.SYSTEM, "$who is away: ${msg.trailing}")
      }

      "311", "312", "313", "317", "318", "319", "330" -> {
        // WHOIS responses
        val info = msg.params.drop(1).joinToString(" ")
        logStatus(p.id, MessageType.SYSTEM, "[WHOIS] $info")
      }

      "ERROR" -> {
        logStatus(p.id, MessageType.ERROR, "Server error: ${msg.trailing}")
      }

      else -> {
        val numeric = msg.command.toIntOrNull()
        if (numeric != null && numeric >= 400) {
          val errText = msg.params.drop(1).joinToString(" ")
          logStatus(p.id, MessageType.ERROR, "[$numeric] $errText")
        } else if (msg.params.size > 1) {
          val info = msg.params.drop(1).joinToString(" ")
          if (info.isNotBlank()) {
            logStatus(p.id, MessageType.SYSTEM, info)
          }
        }
      }
    }
  }

  private suspend fun handleCap(p: ServerProfileEntity, msg: IrcMessage) {
    val subCmd = msg.params.getOrNull(1)?.uppercase() ?: return
    val caps = msg.params.lastOrNull() ?: ""
    when (subCmd) {
      "LS" -> {
        if (saslInProgress && caps.contains("sasl", ignoreCase = true)) {
          sendRaw("CAP REQ :sasl")
        } else if (saslInProgress) {
          saslInProgress = false
          sendRaw("CAP END")
          logStatus(p.id, MessageType.ERROR, "Server does not advertise SASL capability; continuing without SASL.")
        }
      }
      "ACK" -> {
        if (saslInProgress && caps.contains("sasl", ignoreCase = true)) {
          sendRaw("AUTHENTICATE PLAIN")
        }
      }
      "NAK" -> {
        saslInProgress = false
        sendRaw("CAP END")
        logStatus(p.id, MessageType.ERROR, "Server rejected SASL capability request.")
      }
    }
  }

  private suspend fun handleAuthenticate(p: ServerProfileEntity, msg: IrcMessage) {
    if (!saslInProgress) return
    if (msg.params.firstOrNull() == "+") {
      val authUser = p.authUsername.ifBlank { currentNick }
      val rawCredentials = "$authUser\u0000$authUser\u0000${p.authPassword}"
      val encoded = Base64.encodeToString(
        rawCredentials.toByteArray(StandardCharsets.UTF_8),
        Base64.NO_WRAP
      )
      sendRaw("AUTHENTICATE $encoded")
    }
  }

  private fun applyChannelModes(serverId: Long, channel: String, modeSpec: String, args: List<String>) {
    var adding = true
    var argIdx = 0
    for (ch in modeSpec) {
      when (ch) {
        '+' -> adding = true
        '-' -> adding = false
        'q', 'a', 'o', 'h', 'v' -> {
          val nick = args.getOrNull(argIdx++) ?: continue
          val prefix = when (ch) {
            'q' -> '~'
            'a' -> '&'
            'o' -> '@'
            'h' -> '%'
            'v' -> '+'
            else -> continue
          }
          callbacks.onChannelUserModeChanged(serverId, channel, nick, prefix, adding)
        }
        'b', 'e', 'I', 'k' -> argIdx++
        'l' -> if (adding) argIdx++
      }
    }
  }

  private fun logStatus(serverId: Long, type: MessageType, text: String) {
    callbacks.onLogLine(
      serverId = serverId,
      bufferKey = STATUS_BUFFER_KEY,
      bufferDisplayName = "Status",
      bufferType = BufferType.STATUS,
      senderNick = "",
      messageType = type,
      rawContent = text
    )
  }

  private fun closeSocketQuietly() {
    keepaliveJob?.cancel()
    keepaliveJob = null
    lagTracker.clear()
    runCatching { writer?.close() }
    writer = null
    runCatching { socket?.close() }
    socket = null
  }
}
