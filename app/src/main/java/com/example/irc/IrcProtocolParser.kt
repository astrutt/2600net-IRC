package com.example.irc

data class IrcMessage(
  val tags: Map<String, String>,
  val prefix: String?,
  val command: String,
  val params: List<String>,
  val raw: String
) {
  val senderNick: String
    get() = prefix?.substringBefore('!')?.substringBefore('@') ?: ""

  val senderHostmask: String
    get() = prefix ?: ""

  val trailing: String
    get() = params.lastOrNull() ?: ""
}

data class CtcpPayload(
  val command: String,
  val argument: String
)

object IrcProtocolParser {
  fun parse(rawLine: String): IrcMessage? {
    val line = rawLine.trimEnd('\r', '\n')
    if (line.isBlank()) return null

    var idx = 0
    val len = line.length
    val tags = mutableMapOf<String, String>()

    // 1. Optional IRCv3 tags: @key=value;key2=value2
    if (idx < len && line[idx] == '@') {
      val spaceIdx = line.indexOf(' ', idx)
      if (spaceIdx == -1) return null
      val tagBlock = line.substring(idx + 1, spaceIdx)
      for (part in tagBlock.split(';')) {
        if (part.isEmpty()) continue
        val eq = part.indexOf('=')
        if (eq == -1) {
          tags[part] = ""
        } else {
          tags[part.substring(0, eq)] = part.substring(eq + 1)
        }
      }
      idx = spaceIdx + 1
      while (idx < len && line[idx] == ' ') idx++
    }

    // 2. Optional :prefix
    var prefix: String? = null
    if (idx < len && line[idx] == ':') {
      val spaceIdx = line.indexOf(' ', idx)
      if (spaceIdx == -1) return null
      prefix = line.substring(idx + 1, spaceIdx)
      idx = spaceIdx + 1
      while (idx < len && line[idx] == ' ') idx++
    }

    if (idx >= len) return null

    // 3. Command
    val cmdEnd = line.indexOf(' ', idx).let { if (it == -1) len else it }
    val command = line.substring(idx, cmdEnd).uppercase()
    idx = cmdEnd

    // 4. Parameters & optional :trailing
    val params = mutableListOf<String>()
    while (idx < len) {
      while (idx < len && line[idx] == ' ') idx++
      if (idx >= len) break
      if (line[idx] == ':') {
        params.add(line.substring(idx + 1))
        break
      }
      val nextSpace = line.indexOf(' ', idx).let { if (it == -1) len else it }
      params.add(line.substring(idx, nextSpace))
      idx = nextSpace
    }

    return IrcMessage(
      tags = tags,
      prefix = prefix,
      command = command,
      params = params,
      raw = line
    )
  }

  fun parseCtcp(text: String): CtcpPayload? {
    if (text.length < 2 || text.first() != '\u0001') return null
    val inner = text.trim('\u0001')
    if (inner.isBlank()) return null
    val space = inner.indexOf(' ')
    return if (space == -1) {
      CtcpPayload(inner.uppercase(), "")
    } else {
      CtcpPayload(inner.substring(0, space).uppercase(), inner.substring(space + 1))
    }
  }
}
