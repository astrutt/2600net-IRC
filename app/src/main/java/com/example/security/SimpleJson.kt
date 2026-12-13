package com.example.security

/**
 * Compact RFC 8259 JSON serializer and recursive-descent parser with depth protection.
 * Avoids Android org.json stubs in JVM unit tests and avoids reflection/ProGuard pitfalls.
 */
object SimpleJson {

  private const val MAX_DEPTH = 32

  fun stringify(value: Any?, pretty: Boolean = false): String {
    val sb = StringBuilder()
    writeValue(value, sb, pretty, indentLevel = 0)
    return sb.toString()
  }

  fun parseObject(json: String): Map<String, Any?> {
    val parsed = parse(json)
    @Suppress("UNCHECKED_CAST")
    return parsed as? Map<String, Any?>
      ?: throw IllegalArgumentException("Expected top-level JSON object")
  }

  fun parse(json: String): Any? {
    val parser = Parser(json)
    val value = parser.parseValue(depth = 0)
    parser.skipWhitespace()
    if (!parser.isAtEnd()) {
      throw IllegalArgumentException("Unexpected trailing JSON content")
    }
    return value
  }

  private fun writeValue(value: Any?, sb: StringBuilder, pretty: Boolean, indentLevel: Int) {
    when (value) {
      null -> sb.append("null")
      is Boolean -> sb.append(if (value) "true" else "false")
      is Number -> sb.append(value.toString())
      is String -> writeEscapedString(value, sb)
      is Map<*, *> -> {
        sb.append('{')
        var first = true
        for ((k, v) in value) {
          if (!first) sb.append(',')
          first = false
          if (pretty) {
            sb.append('\n')
            appendIndent(sb, indentLevel + 1)
          }
          writeEscapedString(k.toString(), sb)
          sb.append(if (pretty) ": " else ":")
          writeValue(v, sb, pretty, indentLevel + 1)
        }
        if (pretty && !first) {
          sb.append('\n')
          appendIndent(sb, indentLevel)
        }
        sb.append('}')
      }
      is List<*> -> {
        sb.append('[')
        var first = true
        for (item in value) {
          if (!first) sb.append(',')
          first = false
          if (pretty) {
            sb.append('\n')
            appendIndent(sb, indentLevel + 1)
          }
          writeValue(item, sb, pretty, indentLevel + 1)
        }
        if (pretty && !first) {
          sb.append('\n')
          appendIndent(sb, indentLevel)
        }
        sb.append(']')
      }
      else -> writeEscapedString(value.toString(), sb)
    }
  }

  private fun appendIndent(sb: StringBuilder, level: Int) {
    repeat(level * 2) { sb.append(' ') }
  }

  private fun writeEscapedString(str: String, sb: StringBuilder) {
    sb.append('"')
    for (ch in str) {
      when (ch) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\b' -> sb.append("\\b")
        '\u000C' -> sb.append("\\f")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else -> {
          if (ch.code < 0x20) {
            sb.append(String.format("\\u%04x", ch.code))
          } else {
            sb.append(ch)
          }
        }
      }
    }
    sb.append('"')
  }

  private class Parser(private val src: String) {
    private var pos = 0

    fun isAtEnd(): Boolean = pos >= src.length

    fun skipWhitespace() {
      while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    fun parseValue(depth: Int): Any? {
      if (depth > MAX_DEPTH) throw IllegalArgumentException("JSON nesting exceeds limit")
      skipWhitespace()
      if (isAtEnd()) throw IllegalArgumentException("Unexpected end of JSON")
      return when (src[pos]) {
        '{' -> parseObj(depth + 1)
        '[' -> parseArr(depth + 1)
        '"' -> parseString()
        't' -> parseLiteral("true", true)
        'f' -> parseLiteral("false", false)
        'n' -> parseLiteral("null", null)
        '-', in '0'..'9' -> parseNumber()
        else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at index $pos")
      }
    }

    private fun parseObj(depth: Int): Map<String, Any?> {
      pos++ // '{'
      val map = LinkedHashMap<String, Any?>()
      skipWhitespace()
      if (!isAtEnd() && src[pos] == '}') {
        pos++
        return map
      }
      while (true) {
        skipWhitespace()
        if (isAtEnd() || src[pos] != '"') {
          throw IllegalArgumentException("Expected string key at index $pos")
        }
        val key = parseString()
        skipWhitespace()
        if (isAtEnd() || src[pos] != ':') {
          throw IllegalArgumentException("Expected ':' at index $pos")
        }
        pos++
        map[key] = parseValue(depth)
        skipWhitespace()
        if (isAtEnd()) throw IllegalArgumentException("Unterminated JSON object")
        when (src[pos]) {
          ',' -> pos++
          '}' -> {
            pos++
            return map
          }
          else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
        }
      }
    }

    private fun parseArr(depth: Int): List<Any?> {
      pos++ // '['
      val list = ArrayList<Any?>()
      skipWhitespace()
      if (!isAtEnd() && src[pos] == ']') {
        pos++
        return list
      }
      while (true) {
        list.add(parseValue(depth))
        skipWhitespace()
        if (isAtEnd()) throw IllegalArgumentException("Unterminated JSON array")
        when (src[pos]) {
          ',' -> pos++
          ']' -> {
            pos++
            return list
          }
          else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
        }
      }
    }

    private fun parseString(): String {
      pos++ // opening '"'
      val sb = StringBuilder()
      while (!isAtEnd()) {
        val ch = src[pos++]
        when (ch) {
          '"' -> return sb.toString()
          '\\' -> {
            if (isAtEnd()) throw IllegalArgumentException("Unterminated escape sequence")
            when (val esc = src[pos++]) {
              '"' -> sb.append('"')
              '\\' -> sb.append('\\')
              '/' -> sb.append('/')
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                val hex = src.substring(pos, pos + 4)
                val code = hex.toIntOrNull(16)
                  ?: throw IllegalArgumentException("Invalid unicode escape \\u$hex")
                sb.append(code.toChar())
                pos += 4
              }
              else -> throw IllegalArgumentException("Invalid escape \\$esc")
            }
          }
          else -> sb.append(ch)
        }
      }
      throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun parseLiteral(expected: String, value: Any?): Any? {
      if (!src.startsWith(expected, pos)) {
        throw IllegalArgumentException("Invalid literal at index $pos")
      }
      pos += expected.length
      return value
    }

    private fun parseNumber(): Number {
      val start = pos
      if (src[pos] == '-') pos++
      while (!isAtEnd() && src[pos] in '0'..'9') pos++
      var isFloat = false
      if (!isAtEnd() && src[pos] == '.') {
        isFloat = true
        pos++
        while (!isAtEnd() && src[pos] in '0'..'9') pos++
      }
      if (!isAtEnd() && (src[pos] == 'e' || src[pos] == 'E')) {
        isFloat = true
        pos++
        if (!isAtEnd() && (src[pos] == '+' || src[pos] == '-')) pos++
        while (!isAtEnd() && src[pos] in '0'..'9') pos++
      }
      val token = src.substring(start, pos)
      return if (isFloat) {
        token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number '$token'")
      } else {
        token.toLongOrNull() ?: throw IllegalArgumentException("Invalid integer '$token'")
      }
    }
  }
}
