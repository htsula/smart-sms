package org.fossify.messages.helpers.spam

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamTokenizerTest {
    @Test
    fun fnvMatchesReferenceVectors() {
        assertEquals(0x811c9dc5.toInt(), SpamTokenizer.fnv1a(""))
        assertEquals(0xe40c292c.toInt(), SpamTokenizer.fnv1a("a"))
        assertEquals(0xbf9cf968.toInt(), SpamTokenizer.fnv1a("foobar"))
    }

    @Test
    fun indicesAreDeterministicAndInRange() {
        val text = "Win \$500 now! Visit http://bit.ly/x1 today"
        val first = SpamTokenizer.indices(text)
        val second = SpamTokenizer.indices(text)
        assertArrayEquals(first, second)
        assertTrue(first.isNotEmpty())
        assertTrue(first.all { it in 0 until SpamTokenizer.BUCKETS })
    }

    @Test
    fun digitRunsAreCollapsed() {
        val a = SpamTokenizer.features("Your code arrives in 15 minutes, ref 123456")
        val b = SpamTokenizer.features("Your code arrives in 7 minutes, ref 9")
        assertEquals(a, b)
        assertTrue(a.contains("w:0"))
    }

    @Test
    fun urlsBecomeDomainAndGenericTokens() {
        val features = SpamTokenizer.features("Claim it at https://www.Bit.ly/AbC123?x=1 or visit example.com/offer")
        assertTrue(features.contains("dom:bit.ly"))
        assertTrue(features.contains("dom:example.com"))
        assertEquals(2, features.count { it == "url" })
        assertTrue(features.none { it.contains("abc") })
    }

    @Test
    fun producesUnigramsBigramsAndPaddedCharNgrams() {
        val features = SpamTokenizer.features("Free gift")
        assertTrue(features.contains("w:free"))
        assertTrue(features.contains("b:free gift"))
        assertTrue(features.contains("c:<fr"))
        assertTrue(features.contains("c:free"))
        assertTrue(features.contains("c:ree>"))
        assertTrue(features.contains("c:<free"))
    }

    @Test
    fun normalizeLowercasesAndCollapsesDigits() {
        assertEquals("order 0 shipped to 0", SpamTokenizer.normalize("Order 12345  SHIPPED to 77"))
    }
}
