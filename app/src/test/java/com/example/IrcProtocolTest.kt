package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.db.ServerProfileEntity
import com.example.irc.ChannelUser
import com.example.irc.IrcConnectionManager
import com.example.irc.IrcProtocolParser
import com.example.irc.MircFormatting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrcProtocolTest {

  @Test
  fun parsePrivmsgWithIrcv3TagsAndPrefix() {
    val line = "@time=2026-12-10T12:00:00Z;account=phreak :phreak!user@2600net.org PRIVMSG #2600 :Hello 2600net!"
    val msg = IrcProtocolParser.parse(line)
    assertNotNull(msg)
    assertEquals("2026-12-10T12:00:00Z", msg!!.tags["time"])
    assertEquals("phreak", msg.senderNick)
    assertEquals("PRIVMSG", msg.command)
    assertEquals(listOf("#2600", "Hello 2600net!"), msg.params)
  }

  @Test
  fun parseCtcpAction() {
    val payload = IrcProtocolParser.parseCtcp("\u0001ACTION waves to #2600\u0001")
    assertNotNull(payload)
    assertEquals("ACTION", payload!!.command)
    assertEquals("waves to #2600", payload.argument)
  }

  @Test
  fun stripMircColorsAndStyles() {
    val raw = "\u0002Bold\u0002 \u000304,01Red on Black\u0003 \u001FUnder\u000F Plain"
    assertEquals("Bold Red on Black Under Plain", MircFormatting.stripFormatting(raw))
  }

  @Test
  fun parseMircColorsToAnnotatedStringPreservesSpans() {
    val raw = "\u000311Cyan\u000F normal https://2600.com"
    val styled = MircFormatting.parseToAnnotatedString(
      input = raw,
      defaultForeground = Color.White,
      defaultBackground = Color.Black,
      renderColors = true
    )
    assertEquals("Cyan normal https://2600.com", styled.text)
    assertTrue(styled.spanStyles.isNotEmpty())
  }

  @Test
  fun channelUsersSortByModeRankThenNick() {
    val users = listOf(
      ChannelUser("zoe", null),
      ChannelUser("bob", '+'),
      ChannelUser("alice", '@'),
      ChannelUser("charlie", '~'),
      ChannelUser("dave", '@')
    ).sorted()
    assertEquals(listOf("charlie", "alice", "dave", "bob", "zoe"), users.map { it.nick })
  }

  @Test
  fun parsedAutoJoinChannelsPreservesDoubleHashChannelsAndKeys() {
    val profile = ServerProfileEntity(
      name = "2600net",
      host = "irc.scuttled.net",
      nickname = "scuttle1234",
      altNickname = "scuttle1234_",
      username = "scuttle",
      realName = "2600net IRC User",
      autoJoinChannels = "##2600, #secret mykey, help"
    )
    assertEquals(
      listOf("##2600" to null, "#secret" to "mykey", "#help" to null),
      profile.parsedAutoJoinChannels()
    )
  }

  @Test
  fun awayCommandMatchesStandardIrcBehavior() {
    assertEquals("AWAY", IrcConnectionManager.formatAwayRawCommand(""))
    assertEquals("AWAY", IrcConnectionManager.formatAwayRawCommand("   "))
    assertEquals("AWAY :Grabbing coffee", IrcConnectionManager.formatAwayRawCommand("Grabbing coffee"))
    assertEquals("AWAY :BRB", IrcConnectionManager.formatAwayRawCommand("  BRB  "))
  }
}
