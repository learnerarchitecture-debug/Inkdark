package app.inkdark.reader.engines.docs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentInspectorTest {

    @Test
    fun `counts lines words paragraphs and reading time`() {
        val text = "Hello world\n\nSecond para line2\nThird line here"
        val facts = DocumentInspector.inspect(
            name = "sample.txt",
            sizeBytes = 1024L,
            formatLabel = "Text",
            encoding = "UTF-8",
            text = text,
            truncated = false,
        )
        assertEquals("sample.txt", facts.name)
        assertEquals(1024L, facts.sizeBytes)
        assertEquals("Text", facts.formatLabel)
        assertEquals("UTF-8", facts.encoding)
        assertEquals(text.length, facts.characters)
        assertEquals(4, facts.lines)
        assertEquals(8, facts.words) // Hello world | Second para line2 + Third line here
        assertEquals(2, facts.paragraphs) // blank line separates the two chunks
        assertEquals(1, facts.readingMinutes) // 8 words at 220 wpm rounds up to 1
        assertFalse(facts.truncated)
    }

    @Test
    fun `long text reads more minutes`() {
        val words = (1..440).joinToString(" ") { "word$it" }
        val facts = DocumentInspector.inspect("big.txt", 9999L, "Text", "UTF-8", words, false)
        assertEquals(440, facts.words)
        assertEquals(2, facts.readingMinutes) // 440 / 220 = 2
    }

    @Test
    fun `empty and blank text produce zero counts but blank still reads one minute`() {
        val empty = DocumentInspector.inspect("e.txt", 0L, "Text", "UTF-8", "", false)
        assertEquals(0, empty.lines)
        assertEquals(0, empty.words)
        assertEquals(0, empty.paragraphs)
        assertEquals(0, empty.readingMinutes)

        val blank = DocumentInspector.inspect("b.txt", 3L, "Text", "UTF-8", "   ", false)
        assertEquals(3, blank.characters)
        assertEquals(0, blank.words)
        assertEquals(0, blank.paragraphs)
        assertEquals(1, blank.readingMinutes)
    }

    @Test
    fun `CRLF and CR normalize to LF for line counts`() {
        val facts = DocumentInspector.inspect("w.txt", 9L, "Text", "UTF-8", "a\r\nb\rc\nd", false)
        assertEquals(4, facts.lines)
    }

    @Test
    fun `sha256 matches known test vectors`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            DocumentInspector.sha256Hex(""),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            DocumentInspector.sha256Hex("abc"),
        )
        val facts = DocumentInspector.inspect("x.txt", 1L, "Text", "UTF-8", "abc", false)
        assertEquals(64, facts.sha256.length)
        assertEquals(facts.sha256.lowercase(), facts.sha256)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", facts.sha256)
    }

    @Test
    fun `extras and truncated flag pass through`() {
        val extras = listOf("Pages" to "12", "Title" to "Hello")
        val facts = DocumentInspector.inspect(
            "book.epub", 50_000L, "EPUB", "UTF-8", "text", truncated = true, extras = extras,
        )
        assertTrue(facts.truncated)
        assertEquals(extras, facts.extraLines)
    }
}