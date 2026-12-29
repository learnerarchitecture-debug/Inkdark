package app.inkdark.reader.engines.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {

    @Test
    fun `findRanges locates every case-insensitive occurrence`() {
        assertEquals(listOf(1..2, 3..4), findRanges("banana", "an"))
        assertEquals(listOf(0..2, 8..10), findRanges("foo bar FOO", "foo"))
        assertEquals(emptyList<IntRange>(), findRanges("banana", ""))
        assertEquals(emptyList<IntRange>(), findRanges("", "an"))
        assertEquals(emptyList<IntRange>(), findRanges("banana", "zzz"))
    }

    @Test
    fun `findRanges respects case sensitivity and advances past matches`() {
        assertEquals(listOf(0..2), findRanges("Foo foo", "Foo", ignoreCase = false))
        assertEquals(listOf(0..1, 2..3), findRanges("aaaa", "aa"))
    }

    @Test
    fun `findLineMatches returns matching line indexes with a cap`() {
        val lines = listOf("alpha", "beta", "ALPHA beta", "gamma", "alphabet")
        assertEquals(listOf(0, 2, 4), findLineMatches(lines, "alpha"))
        assertEquals(listOf(0, 2), findLineMatches(lines, "alpha", max = 2))
        assertTrue(findLineMatches(lines, "").isEmpty())
    }
}
