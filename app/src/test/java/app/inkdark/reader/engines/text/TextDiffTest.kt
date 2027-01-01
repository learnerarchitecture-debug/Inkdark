package app.inkdark.reader.engines.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDiffTest {

    @Test
    fun `identical texts are all SAME with 1-based numbers`() {
        val result = TextDiff.lines("a\nb\nc", "a\nb\nc")
        assertEquals(3, result.size)
        assertTrue(result.all { it.kind == DiffLine.Kind.SAME })
        assertEquals(listOf(1, 2, 3), result.map { it.leftNo })
        assertEquals(listOf(1, 2, 3), result.map { it.rightNo })
        assertEquals("No changes", TextDiff.summary(result))
    }

    @Test
    fun `middle line change produces remove and add`() {
        val result = TextDiff.lines("a\nb\nc", "a\nB\nc")
        assertEquals(
            listOf(
                DiffLine.Kind.SAME, DiffLine.Kind.REMOVE, DiffLine.Kind.ADD, DiffLine.Kind.SAME,
            ),
            result.map { it.kind },
        )
        assertEquals(DiffLine(DiffLine.Kind.REMOVE, "b", 2, null), result[1])
        assertEquals(DiffLine(DiffLine.Kind.ADD, "B", null, 2), result[2])
        assertEquals("~1", TextDiff.summary(result))
    }

    @Test
    fun `pure additions and removals summarize separately`() {
        val added = TextDiff.lines("a", "a\nb\nc")
        assertEquals("+2", TextDiff.summary(added))
        val removed = TextDiff.lines("a\nb\nc", "a")
        assertEquals("-2", TextDiff.summary(removed))
    }

    @Test
    fun `CRLF and CR are normalized to LF`() {
        val result = TextDiff.lines("a\r\nb\rc", "a\nb\nc")
        assertEquals("No changes", TextDiff.summary(result))
        assertEquals(3, result.size)
    }

    @Test
    fun `trailing empty line difference is ignored`() {
        assertEquals("No changes", TextDiff.summary(TextDiff.lines("a\nb\n", "a\nb")))
        assertEquals("No changes", TextDiff.summary(TextDiff.lines("a\nb", "a\nb\n")))
        // A genuinely added empty line in the middle still shows.
        val result = TextDiff.lines("a\n\nb", "a\nb")
        assertEquals("-1", TextDiff.summary(result))
    }

    @Test
    fun `large inputs fall back without hanging`() {
        val left = (1..10_000).joinToString("\n") { "line $it" }
        val right = (1..10_000).joinToString("\n") { "other $it" }
        val result = TextDiff.lines(left, right)
        // No common prefix/suffix: everything removed then added.
        assertEquals(20_000, result.size)
        assertEquals(10_000, result.count { it.kind == DiffLine.Kind.REMOVE })
        assertEquals(10_000, result.count { it.kind == DiffLine.Kind.ADD })
    }

    @Test
    fun `fallback keeps common prefix and suffix`() {
        val left = (1..5_000).joinToString("\n") { "line $it" }
        val right = (1..5_000).joinToString("\n") { if (it == 2_500) "CHANGED" else "line $it" }
        val result = TextDiff.lines(left, right)
        // 2499 shared prefix lines + 1 remove + 1 add + 2500 shared suffix lines.
        assertEquals(5_001, result.size)
        assertEquals(2_499, result.take(2_499).count { it.kind == DiffLine.Kind.SAME })
        assertTrue(result.any { it.kind == DiffLine.Kind.REMOVE && it.text == "line 2500" })
        assertTrue(result.any { it.kind == DiffLine.Kind.ADD && it.text == "CHANGED" })
        assertEquals("~1", TextDiff.summary(result))
    }

    @Test
    fun `maxLines caps the compared input and reports the truncation`() {
        val left = (1..30).joinToString("\n")
        val right = (1..10).joinToString("\n")
        val result = TextDiff.lines(left, right, maxLines = 10)
        // The first 10 lines of both sides are identical, but 20 left lines went uncompared —
        // the result must say so instead of falsely claiming "No changes".
        assertEquals(11, result.size)
        val note = result.last()
        assertEquals(DiffLine.Kind.REMOVE, note.kind)
        assertTrue(note.text.contains("limited to the first 10 lines"))
        assertTrue(note.text.contains("20 more lines not compared"))
        assertTrue(TextDiff.summary(result) != "No changes")
    }

    @Test
    fun `uncapped identical inputs report no changes`() {
        val result = TextDiff.lines((1..30).joinToString("\n"), (1..30).joinToString("\n"))
        assertEquals("No changes", TextDiff.summary(result))
        assertTrue(result.none { it.text.contains("not compared") })
    }

    @Test
    fun `LCS path handles repeated lines and insertions`() {
        val left = "a\na\na\nb"
        val right = "a\nb\na"
        val result = TextDiff.lines(left, right)
        // LCS is [a, b] (length 2), so 4-2=2 removals and 3-2=1 addition.
        val sameLeft = result.filter { it.kind == DiffLine.Kind.SAME }.map { it.text }
        assertEquals(2, sameLeft.size)
        assertEquals(2, result.count { it.kind == DiffLine.Kind.REMOVE })
        assertEquals(1, result.count { it.kind == DiffLine.Kind.ADD })
    }
}