package com.example

import com.example.data.db.IgnoreEntryEntity
import com.example.irc.IgnoreMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IgnoreMatcherTest {

  @Test
  fun exactAndWildcardNickMatchingIsCaseInsensitive() {
    val entries = listOf(
      IgnoreEntryEntity(id = 1, pattern = "TrollUser", serverId = 1L),
      IgnoreEntryEntity(id = 2, pattern = "spam_*", serverId = 1L),
      IgnoreEntryEntity(id = 3, pattern = "bot?", serverId = 1L)
    )

    assertTrue(IgnoreMatcher.isIgnored(1L, "trolluser", "trolluser!u@host", entries))
    assertTrue(IgnoreMatcher.isIgnored(1L, "SPAM_99", "SPAM_99!u@host", entries))
    assertTrue(IgnoreMatcher.isIgnored(1L, "bot7", "bot7!u@host", entries))
    assertFalse(IgnoreMatcher.isIgnored(1L, "bot77", "bot77!u@host", entries))
    assertFalse(IgnoreMatcher.isIgnored(1L, "friendly", "friendly!u@host", entries))
  }

  @Test
  fun wildcardHostmaskMatchingWorksAcrossNickUserAndHost() {
    val entries = listOf(
      IgnoreEntryEntity(id = 1, pattern = "*!*@*.spammer.net", serverId = 1L),
      IgnoreEntryEntity(id = 2, pattern = "*!badident@*", serverId = 1L),
      IgnoreEntryEntity(id = 3, pattern = "annoy*!*@10.0.?.1", serverId = 1L)
    )

    assertTrue(IgnoreMatcher.isIgnored(1L, "anynick", "anynick!u@node42.spammer.net", entries))
    assertTrue(IgnoreMatcher.isIgnored(1L, "other", "other!BADIDENT@clean.org", entries))
    assertTrue(IgnoreMatcher.isIgnored(1L, "annoying", "annoying!x@10.0.5.1", entries))
    assertFalse(IgnoreMatcher.isIgnored(1L, "annoying", "annoying!x@10.0.55.1", entries))
    assertFalse(IgnoreMatcher.isIgnored(1L, "legit", "legit!good@scuttled.net", entries))
  }

  @Test
  fun perServerAndGlobalScopingBehaveCorrectly() {
    val entries = listOf(
      IgnoreEntryEntity(id = 1, pattern = "localtroll", serverId = 10L),
      IgnoreEntryEntity(id = 2, pattern = "globaltroll", serverId = null)
    )

    assertTrue(IgnoreMatcher.isIgnored(10L, "localtroll", "localtroll!a@b", entries))
    assertFalse(IgnoreMatcher.isIgnored(20L, "localtroll", "localtroll!a@b", entries))

    assertTrue(IgnoreMatcher.isIgnored(10L, "globaltroll", "globaltroll!a@b", entries))
    assertTrue(IgnoreMatcher.isIgnored(20L, "globaltroll", "globaltroll!a@b", entries))
  }
}
