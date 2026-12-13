package com.example

import com.example.data.db.PasteKind
import com.example.irc.ScuttledPasteParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScuttledPasteParserTest {

  @Test
  fun parsePlainUrlResponse_extractsCleanUrlAndSlug() {
    val res = ScuttledPasteParser.parseUploadResponse("https://scuttled.net/paste/p-abc123\n")
    assertEquals("https://scuttled.net/paste/p-abc123", res.publicUrl)
    assertEquals("p-abc123", res.slug)
    assertNull(res.deleteToken)
  }

  @Test
  fun parseInlineTokenUrl_stripsTokenFromPublicUrlAndPreservesSecretToken() {
    val res = ScuttledPasteParser.parseUploadResponse(
      "https://scuttled.net/paste/p-xyz789?token=sec_98765\n"
    )
    assertEquals("https://scuttled.net/paste/p-xyz789", res.publicUrl)
    assertFalse(res.publicUrl.contains("token"))
    assertEquals("p-xyz789", res.slug)
    assertEquals("sec_98765", res.deleteToken)
  }

  @Test
  fun parseMultiLineUrlAndTokenLine_extractsBoth() {
    val body = """
      https://scuttled.net/paste/p-demo42
      Delete: https://scuttled.net/paste/p-demo42?token=tok_alpha
    """.trimIndent()
    val res = ScuttledPasteParser.parseUploadResponse(body)
    assertEquals("https://scuttled.net/paste/p-demo42", res.publicUrl)
    assertEquals("p-demo42", res.slug)
    assertEquals("tok_alpha", res.deleteToken)

    val tokenHeaderStyle = """
      https://scuttled.net/paste/p-demo99
      Token: tok_beta_123
    """.trimIndent()
    val res2 = ScuttledPasteParser.parseUploadResponse(tokenHeaderStyle)
    assertEquals("https://scuttled.net/paste/p-demo99", res2.publicUrl)
    assertEquals("tok_beta_123", res2.deleteToken)
  }

  @Test
  fun parseJsonResponseAndHeaders_extractsUrlAndToken() {
    val json = """{"url":"https:\/\/scuttled.net\/paste\/p-json1","token":"js_tok_55"}"""
    val res = ScuttledPasteParser.parseUploadResponse(json)
    assertEquals("https://scuttled.net/paste/p-json1", res.publicUrl)
    assertEquals("p-json1", res.slug)
    assertEquals("js_tok_55", res.deleteToken)

    val headerRes = ScuttledPasteParser.parseUploadResponse(
      body = "https://scuttled.net/paste/p-hdr2",
      headers = mapOf("X-Delete-Token" to "hdr_tok_77")
    )
    assertEquals("https://scuttled.net/paste/p-hdr2", headerRes.publicUrl)
    assertEquals("hdr_tok_77", headerRes.deleteToken)
  }

  @Test
  fun parseRejectsOffOriginOrNonHttpsUrls() {
    val badBodies = listOf(
      "http://scuttled.net/paste/p-insecure",
      "https://evil.example/paste/p-bad",
      "https://scuttled.net/paste/../admin",
      "not a url at all"
    )
    for (body in badBodies) {
      try {
        ScuttledPasteParser.parseUploadResponse(body)
        fail("Expected rejection for: $body")
      } catch (_: IllegalArgumentException) {
        // expected
      }
    }
  }

  @Test
  fun buildDeleteUrl_encodesTokenAndBlocksTraversal() {
    assertEquals(
      "https://scuttled.net/paste/p-abc123?token=tok%2B1%3D2",
      ScuttledPasteParser.buildDeleteUrl("p-abc123", "tok+1=2")
    )
    assertNull(ScuttledPasteParser.buildDeleteUrl("../secret", "tok"))
    assertNull(ScuttledPasteParser.buildDeleteUrl("p-abc?extra=1", "tok"))
    assertNull(ScuttledPasteParser.buildDeleteUrl("p-abc", ""))
  }

  @Test
  fun shouldPromptPasteUpload_detectsMultiLineAndLongPastesOnly() {
    assertTrue(ScuttledPasteParser.shouldPromptPasteUpload("", "line 1\nline 2"))
    assertTrue(ScuttledPasteParser.shouldPromptPasteUpload("hi ", "hi " + "a".repeat(300)))
    assertFalse(ScuttledPasteParser.shouldPromptPasteUpload("hello", "hello!"))
    assertFalse(ScuttledPasteParser.shouldPromptPasteUpload("hello world", "hello"))
    assertFalse(
      ScuttledPasteParser.shouldPromptPasteUpload(
        "",
        "https://scuttled.net/paste/" + "a".repeat(300)
      )
    )
  }

  @Test
  fun classifyKind_identifiesGifsImagesVideosTextAndFiles() {
    assertEquals(PasteKind.GIF, ScuttledPasteParser.classifyKind("image/gif", "party.gif"))
    assertEquals(PasteKind.IMAGE, ScuttledPasteParser.classifyKind("image/png", "shot.png"))
    assertEquals(PasteKind.VIDEO, ScuttledPasteParser.classifyKind("video/mp4", "demo.mp4"))
    assertEquals(PasteKind.TEXT, ScuttledPasteParser.classifyKind("text/plain", "notes.txt"))
    assertEquals(PasteKind.FILE, ScuttledPasteParser.classifyKind("application/zip", "logs.zip"))
  }

  @Test
  fun sanitizeDescription_stripsControlCharsCollapsesWhitespaceAndCapsLength() {
    assertEquals("", ScuttledPasteParser.sanitizeDescription("   \r\n\t  "))
    assertEquals(
      "Router firewall logs",
      ScuttledPasteParser.sanitizeDescription("  Router\tfirewall\r\nlogs\u0000  ")
    )
    val overLimit = "a".repeat(ScuttledPasteParser.MAX_DESCRIPTION_LENGTH + 45)
    assertEquals(
      ScuttledPasteParser.MAX_DESCRIPTION_LENGTH,
      ScuttledPasteParser.sanitizeDescription(overLimit).length
    )
  }

  @Test
  fun formatChatInsertion_includesOptionalDescriptionAlongsideUrl() {
    val url = "https://scuttled.net/paste/p-abc123"
    assertEquals(url, ScuttledPasteParser.formatChatInsertion(url, ""))
    assertEquals(url, ScuttledPasteParser.formatChatInsertion(url, "   "))
    assertEquals(
      "2600 meetup photo - $url",
      ScuttledPasteParser.formatChatInsertion(url, "  2600 meetup\nphoto ")
    )
  }
}
