package app.inkdark.reader.engines.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {

    @Test
    fun `plain mode keeps pattern null and matches literally`() {
        val q = SearchQueryParser.parse("Hello", regex = false)
        assertNull(q.error)
        assertNull(q.pattern)
        assertTrue(q.matches("say Hello world"))
        assertFalse(q.matches("say hello world", ignoreCase = false))
        assertTrue(q.matches("SAY HELLO", ignoreCase = true))
        assertFalse(q.matches("SAY HELLO", ignoreCase = false))
    }

    @Test
    fun `regex mode compiles and reports errors`() {
        val ok = SearchQueryParser.parse("a.c", regex = true)
        assertNull(ok.error)
        assertNotNull(ok.pattern)
        assertTrue(ok.matches("abc"))
        assertFalse(ok.matches("ac"))

        val bad = SearchQueryParser.parse("a(", regex = true)
        assertNull(bad.pattern)
        assertNotNull(bad.error)
        assertFalse(bad.matches("abc"))
        assertTrue(bad.findRanges("abc").isEmpty())
    }

    @Test
    fun `trailing slash-i toggles case-insensitive regex`() {
        val q = SearchQueryParser.parse("hello/i", regex = true)
        assertNull(q.error)
        assertTrue(q.matches("SAY HELLO"))
        val plain = SearchQueryParser.parse("hello", regex = true)
        assertFalse(plain.matches("HELLO"))
    }

    @Test
    fun `slash pattern slash flags syntax works even in plain mode`() {
        val q = SearchQueryParser.parse("/hello/i", regex = false)
        assertNull(q.error)
        assertNotNull(q.pattern)
        assertTrue(q.matches("SAY HELLO"))

        val global = SearchQueryParser.parse("/ab/g", regex = false)
        assertNull(global.error)
        assertEquals(listOf(0..1, 5..6), global.findRanges("ab x ab"))

        // A tail that isn't valid flags means the user typed a literal string containing
        // slashes (e.g. the path /usr/bin in a log) — search it literally, don't error.
        val literalPath = SearchQueryParser.parse("/ab/x", regex = false)
        assertNull(literalPath.error)
        assertNull(literalPath.pattern)
        assertTrue(literalPath.matches("open /ab/x now"))

        val usrBin = SearchQueryParser.parse("/usr/bin", regex = false)
        assertNull(usrBin.error)
        assertTrue(usrBin.matches("executed /usr/bin/env"))
    }

    @Test
    fun `trailing escaped slash keeps the whole query literal`() {
        // Raw query: /a\/ — the final slash is escaped, so there is no closing delimiter.
        val q = SearchQueryParser.parse("/a\\/", regex = false)
        assertNull(q.error)
        assertNull(q.pattern)
        assertTrue(q.matches("raw /a\\/ data"))
    }

    @Test
    fun `escaped closing slash is not treated as terminator`() {
        val q = SearchQueryParser.parse("/a\\/b/", regex = false)
        assertNull(q.error)
        assertTrue(q.matches("x a/b y"))
    }

    @Test
    fun `leading slash without closing slash stays literal`() {
        val q = SearchQueryParser.parse("/foo", regex = false)
        assertNull(q.error)
        assertNull(q.pattern)
        assertTrue(q.matches("path /foo/bar"))
    }

    @Test
    fun `blank queries never match`() {
        val q = SearchQueryParser.parse("  ", regex = false)
        assertFalse(q.matches("anything"))
        assertTrue(q.findRanges("anything").isEmpty())
        assertTrue(q.findLineMatches(listOf("anything")).isEmpty())
        val empty = SearchQueryParser.parse("", regex = true)
        assertNotNull(empty.error)
    }

    @Test
    fun `findRanges literal is non-overlapping and case-aware`() {
        val q = SearchQueryParser.parse("an", regex = false)
        assertEquals(listOf(1..2, 3..4), q.findRanges("banana"))
        val exact = SearchQueryParser.parse("Ban", regex = false)
        assertEquals(listOf(0..2), exact.findRanges("Banana ban", ignoreCase = false))
        assertEquals(listOf(0..2, 7..9), exact.findRanges("Banana ban"))
    }

    @Test
    fun `findRanges skips zero-length regex matches without looping`() {
        val q = SearchQueryParser.parse("a*", regex = true)
        // The empty matches around the real 'a' are skipped; scanning still advances.
        assertEquals(listOf(1..1), q.findRanges("bab"))
        val anchored = SearchQueryParser.parse("^a", regex = true)
        assertEquals(listOf(0..0), anchored.findRanges("aaa"))
    }

    @Test
    fun `findLineMatches respects max and ignoreCase`() {
        val lines = listOf("alpha", "beta", "ALPHA beta", "gamma")
        val q = SearchQueryParser.parse("alpha", regex = false)
        assertEquals(listOf(0, 2), q.findLineMatches(lines))
        assertEquals(listOf(0), q.findLineMatches(lines, max = 1))
        assertEquals(listOf(0), q.findLineMatches(lines, ignoreCase = false))
    }
}